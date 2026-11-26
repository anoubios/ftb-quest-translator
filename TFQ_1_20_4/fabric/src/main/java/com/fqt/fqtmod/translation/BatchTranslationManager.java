package com.fqt.fqtmod.translation;

import com.fqt.fqtmod.FTBQuestTranslator;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import com.fqt.fqtmod.translation.TextFormatUtils.TranslatableText;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import dev.ftb.mods.ftbquests.quest.Chapter;

import java.io.File;
import java.lang.reflect.Type;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

public class BatchTranslationManager {
    /** Minimum pause between two requests to the translation service (unchanged from earlier versions). */
    private static final long REQUEST_INTERVAL_MS = 1500;
    /** After failed requests the pause doubles, up to this limit. */
    private static final long MAX_BACKOFF_MS = 30_000;
    /** Consecutive failed requests that pause the batch instead of failing the rest of the queue. */
    private static final int FAILURES_BEFORE_PAUSE = 4;
    /** Most quests in one request, so a failed group is cheap to retry quest by quest. */
    private static final int MAX_PACKED_QUESTS = 10;
    private static final long REQUEST_TIMEOUT_MINUTES = 3;
    // Not final only so the worker test can shorten the pause.
    private static long requestIntervalMs = REQUEST_INTERVAL_MS;
    private static final BatchTranslationManager INSTANCE = new BatchTranslationManager();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final ExecutorService BATCH_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "FTB-Translator-Batch");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });
    
    private File progressFile;
    private File selectionFile;
    private File stateDir;
    private String activeStateScope;
    private BatchProgress progress = new BatchProgress();
    private java.util.Set<String> selectedCachesToView = new java.util.HashSet<>();
    private boolean rememberState = true;
    private boolean savedActiveState = false;
    private boolean autoShowResults = true;
    private long currentQuestId;
    private long lastRequestFinishedAt; // worker thread only
    private AtomicBoolean isRunning = new AtomicBoolean(false);
    private final AtomicLong batchGeneration = new AtomicLong();
    private boolean isBatchTranslationActive = false; // State for toggling translated view
    private Future<?> workerFuture;

    private boolean isCurrentBatch(long runId, ClientQuestFile sourceFile, String scopeId) {
        return isRunning.get() && batchGeneration.get() == runId
                && ClientQuestFile.INSTANCE == sourceFile
                && BatchTranslationCache.getInstance().isActiveScope(scopeId);
    }

    public static class SelectionState {
        public java.util.Set<String> selectedCaches = new java.util.HashSet<>();
        public boolean rememberState = true;
        public boolean savedActiveState = false;
        public boolean autoShowResults = true;
    }

    public static class BatchProgress {
        public String targetLang = "";
        public List<Long> pendingQuestIds = new ArrayList<>();
        public int totalQuests = 0;
        public int completedQuests = 0;
        public List<Long> failedQuestIds = new ArrayList<>();
        public String providerName = "";
    }

    public static BatchTranslationManager getInstance() {
        if (!INSTANCE.initialized) INSTANCE.init();
        return INSTANCE;
    }

    private boolean initialized = false;
    public void init() {
        if (initialized) return;
        initialized = true;
        File configDir = new File(Minecraft.getInstance().gameDirectory, "config");
        if (!configDir.exists()) configDir.mkdirs();
        stateDir = new File(configDir, "tfq-batch-state");
        if (!stateDir.exists()) stateDir.mkdirs();
        activateStateForCurrentWorld();
    }

    private synchronized void activateStateForCurrentWorld() {
        if (!Minecraft.getInstance().isSameThread()) return;
        String scope = BatchTranslationCache.getInstance().activateForCurrentWorld();
        if (java.util.Objects.equals(scope, activeStateScope)) return;

        batchGeneration.incrementAndGet();
        isRunning.set(false); currentQuestId = 0;
        if (workerFuture != null) workerFuture.cancel(true);
        saveProgress();
        saveSelection();

        activeStateScope = scope;
        progressFile = scope == null ? null : new File(stateDir, scope + "-progress.json");
        selectionFile = scope == null ? null : new File(stateDir, scope + "-selection.json");
        adoptLegacyState(progressFile, "-progress.json");
        adoptLegacyState(selectionFile, "-selection.json");
        progress = new BatchProgress();
        selectedCachesToView = new java.util.HashSet<>();
        savedActiveState = false;
        autoShowResults = true;
        isBatchTranslationActive = false;
        loadProgress();
        loadSelection();
        if (isRememberStateConfigured()) isBatchTranslationActive = savedActiveState;
    }

    /**
     * 1.5.0 kept the queue and the chosen chapters per world. On a pack's first visit after the
     * update, the most recently saved of them continues for the whole pack.
     */
    private void adoptLegacyState(File target, String suffix) {
        if (target == null || target.exists()) return;
        File latest = null;
        for (String legacyScope : BatchTranslationCache.getInstance().getLegacyScopes()) {
            File candidate = new File(stateDir, legacyScope + suffix);
            if (candidate.isFile() && (latest == null || candidate.lastModified() > latest.lastModified())) latest = candidate;
        }
        if (latest == null) return;
        try {
            java.nio.file.Files.copy(latest.toPath(), target.toPath());
        } catch (Exception e) {
            FTBQuestTranslator.LOGGER.error("Failed to continue the batch state saved per world", e);
        }
    }

    private void loadSelection() {
        if (selectionFile != null && selectionFile.exists()) {
            try (java.io.Reader reader = JsonFiles.read(selectionFile)) {
                Type type = new TypeToken<SelectionState>(){}.getType();
                SelectionState loaded = GSON.fromJson(reader, type);
                if (loaded != null) {
                    if (loaded.selectedCaches != null) selectedCachesToView = loaded.selectedCaches;
                    this.rememberState = loaded.rememberState;
                    this.savedActiveState = loaded.savedActiveState;
                    this.autoShowResults = loaded.autoShowResults;
                    selectedCachesToView = BatchCacheSelection.normalize(selectedCachesToView);
                }
            } catch (Exception e) {
                try (java.io.Reader reader = JsonFiles.read(selectionFile)) {
                    Type type = new TypeToken<java.util.HashSet<String>>(){}.getType();
                    java.util.Set<String> loaded = GSON.fromJson(reader, type);
                    if (loaded != null) selectedCachesToView = loaded;
                } catch (Exception ignored) {}
            }
        }
    }

    public void saveSelection() {
        if (selectionFile == null) return;
        try {
            SelectionState state = new SelectionState();
            state.selectedCaches = selectedCachesToView;
            state.rememberState = isRememberStateConfigured();
            state.savedActiveState = savedActiveState;
            state.autoShowResults = autoShowResults;
            JsonFiles.write(selectionFile, GSON.toJson(state));
        } catch (Exception e) {
            FTBQuestTranslator.LOGGER.error("Failed to save batch selection", e);
        }
    }

    private void loadProgress() {
        if (progressFile != null && progressFile.exists()) {
            try (java.io.Reader reader = JsonFiles.read(progressFile)) {
                Type type = new TypeToken<BatchProgress>(){}.getType();
                BatchProgress loaded = GSON.fromJson(reader, type);
                if (loaded != null) {
                    if (loaded.pendingQuestIds == null) loaded.pendingQuestIds = new ArrayList<>();
                    loaded.pendingQuestIds.removeIf(java.util.Objects::isNull);
                    if (loaded.failedQuestIds == null) loaded.failedQuestIds = new ArrayList<>();
                    loaded.failedQuestIds.removeIf(java.util.Objects::isNull);
                    loaded.completedQuests = Math.max(0, loaded.completedQuests);
                    loaded.totalQuests = Math.max(loaded.completedQuests + loaded.pendingQuestIds.size(), loaded.totalQuests);
                    progress = loaded;
                }
            } catch (Exception e) {
                FTBQuestTranslator.LOGGER.error("Failed to load batch progress", e);
            }
        }
    }

    private synchronized void saveProgress() {
        if (progressFile == null) return;
        try {
            JsonFiles.write(progressFile, GSON.toJson(progress));
        } catch (Exception e) {
            FTBQuestTranslator.LOGGER.error("Failed to save batch progress", e);
        }
    }


    public synchronized void stopBatch() {
        activateStateForCurrentWorld();
        batchGeneration.incrementAndGet();
        isRunning.set(false); currentQuestId = 0;
        if (workerFuture != null && !workerFuture.isDone()) {
            workerFuture.cancel(true);
        }
        saveProgress();
        sendChat(net.minecraft.network.chat.Component.translatable("ftbquesttransl.batch.chat_stopped"));
    }

    public synchronized void startBatch(String targetLang, List<Long> questIds) {
        activateStateForCurrentWorld();
        if (activeStateScope == null) return;
        if (isRunning.get()) return;

        BatchProgress nextProgress = new BatchProgress();
        nextProgress.targetLang = targetLang;
        nextProgress.pendingQuestIds = new ArrayList<>(questIds);
        nextProgress.totalQuests = questIds.size();
        progress = nextProgress;
        saveProgress();
        
        resumeBatch();
    }

    public synchronized void resumeBatch() {
        activateStateForCurrentWorld();
        if (activeStateScope == null) return;
        if (progress.pendingQuestIds.isEmpty() || !isRunning.compareAndSet(false, true)) return;

        ClientQuestFile sourceFile = ClientQuestFile.INSTANCE;
        if (sourceFile == null) { isRunning.set(false); currentQuestId = 0; return; }
        long runId = batchGeneration.incrementAndGet();
        BatchProgress runProgress = progress;
        String runScope = activeStateScope;
        TranslationProvider provider = QuestTranslationManager.getInstance().getActiveProvider();
        runProgress.providerName = provider.getName();
        sendChatForRun(runId, sourceFile, runScope, Component.translatable("ftbquesttransl.batch.chat_started", runProgress.targetLang, runProgress.pendingQuestIds.size()));
        workerFuture = BATCH_EXECUTOR.submit(() -> runQueue(runId, sourceFile, runScope, runProgress, provider));
    }

    /**
     * Translates the queue head first. Small quests share one request (up to the provider's
     * {@link TranslationProvider#packedRequestLimit()}), requests stay at least
     * {@link #REQUEST_INTERVAL_MS} apart, and quests that need no request don't wait at all.
     */
    private void runQueue(long runId, ClientQuestFile sourceFile, String runScope, BatchProgress runProgress, TranslationProvider provider) {
        String language = runProgress.targetLang;
        int failures = 0;
        int soloQuests = 0; // after a group fails, its quests are retried one request each
        boolean pausedByErrors = false;
        try {
            while (true) {
                List<Long> head;
                synchronized (this) {
                    if (!isCurrentBatch(runId, sourceFile, runScope) || runProgress.pendingQuestIds.isEmpty()) break;
                    head = new ArrayList<>(runProgress.pendingQuestIds.subList(0, Math.min(MAX_PACKED_QUESTS, runProgress.pendingQuestIds.size())));
                    currentQuestId = head.get(0);
                }
                int budget = soloQuests > 0 ? 0 : provider.packedRequestLimit();
                List<QueuedQuest> group = takeGroup(head, sourceFile, language, budget);
                List<String> texts = new ArrayList<>();
                Map<String, Integer> slots = new HashMap<>();
                for (QueuedQuest queued : group) {
                    for (Job job : queued.jobs) {
                        // Identical lines (e.g. repeated hints) are sent once.
                        for (String text : job.texts) job.slots.add(slots.computeIfAbsent(text, key -> { texts.add(key); return texts.size() - 1; }));
                    }
                }

                List<String> translated = List.of();
                if (!texts.isEmpty()) {
                    awaitRequestSlot(failures);
                    if (!isCurrentBatch(runId, sourceFile, runScope)) break;
                    try {
                        // Providers have their own network timeouts; this only guards against a request that never ends.
                        translated = provider.translateAll(texts, language).get(REQUEST_TIMEOUT_MINUTES, TimeUnit.MINUTES);
                        if (translated == null || translated.size() != texts.size()) {
                            throw new IllegalStateException("Provider returned " + (translated == null ? 0 : translated.size()) + " texts for " + texts.size());
                        }
                        failures = 0;
                    } catch (ExecutionException | TimeoutException | IllegalStateException e) {
                        failures++;
                        FTBQuestTranslator.LOGGER.error("Failed to translate quests " + group.stream().map(q -> Long.toHexString(q.questId)).toList(), e);
                        if (group.size() > 1) { soloQuests = group.size(); continue; }
                        if (failures >= FAILURES_BEFORE_PAUSE) { pausedByErrors = true; break; }
                    } finally {
                        lastRequestFinishedAt = System.currentTimeMillis();
                    }
                    if (!isCurrentBatch(runId, sourceFile, runScope)) break;
                }

                boolean failed = !texts.isEmpty() && failures > 0;
                if (!failed) {
                    boolean stored = true;
                    for (QueuedQuest queued : group) {
                        for (Job job : queued.jobs) {
                            BatchTranslationCache.TranslatedQuest result = job.result(translated);
                            if (result != null) stored &= storeBatchResult(runId, sourceFile, runScope, job.chapterId, job.chapterName, language, job.id, result);
                        }
                    }
                    if (!stored) break;
                }
                synchronized (this) {
                    if (!isCurrentBatch(runId, sourceFile, runScope) || progress != runProgress) break;
                    int before = runProgress.completedQuests;
                    for (QueuedQuest queued : group) {
                        if (runProgress.pendingQuestIds.isEmpty() || runProgress.pendingQuestIds.get(0) != queued.questId) break;
                        runProgress.pendingQuestIds.remove(0);
                        runProgress.completedQuests++;
                        if (failed) runProgress.failedQuestIds.add(queued.questId);
                    }
                    if (soloQuests > 0) soloQuests = Math.max(0, soloQuests - group.size());
                    saveProgress();
                    if (before / 10 != runProgress.completedQuests / 10) {
                        int percent = (int) ((runProgress.completedQuests / (float) runProgress.totalQuests) * 100);
                        sendChatForRun(runId, sourceFile, runScope, Component.translatable("ftbquesttransl.batch.chat_progress", percent, runProgress.completedQuests, runProgress.totalQuests));
                    }
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            FTBQuestTranslator.LOGGER.error("Batch worker error", e);
        }

        synchronized (this) {
            if (isCurrentBatch(runId, sourceFile, runScope) && progress == runProgress) {
                isRunning.set(false); currentQuestId = 0;
                saveProgress();

                if (runProgress.pendingQuestIds.isEmpty()) {
                    sendChatForRun(runId, sourceFile, runScope, runProgress.failedQuestIds.isEmpty() ? Component.translatable("ftbquesttransl.batch.chat_completed")
                            : Component.translatable("ftbquesttransl.batch.chat_completed_errors", runProgress.failedQuestIds.size()));
                } else {
                    // The service kept failing: keep the rest of the queue instead of failing every quest.
                    sendChatForRun(runId, sourceFile, runScope, Component.translatable(pausedByErrors
                            ? "ftbquesttransl.batch.chat_paused_errors" : "ftbquesttransl.batch.chat_paused"));
                }
            }
        }
    }

    /** Waits until the previous request is {@link #REQUEST_INTERVAL_MS} old, longer after failures. */
    private void awaitRequestSlot(int failures) throws InterruptedException {
        long pause = failures == 0 ? requestIntervalMs : Math.min(MAX_BACKOFF_MS, requestIntervalMs << Math.min(failures, 5));
        long wait = lastRequestFinishedAt + pause - System.currentTimeMillis();
        if (wait > 0) Thread.sleep(wait);
    }

    /** The queue head, packed while the provider's request limit allows; always at least one quest. */
    private List<QueuedQuest> takeGroup(List<Long> head, ClientQuestFile sourceFile, String language, int budget) {
        List<QueuedQuest> group = new ArrayList<>();
        Set<Long> titledChapters = new HashSet<>();
        int used = 0;
        for (Long questId : head) {
            List<Job> jobs = new ArrayList<>();
            Quest quest = sourceFile.get(questId) instanceof Quest found ? found : null;
            Chapter chapter = quest == null ? null : quest.getQuestChapter();
            if (chapter != null) {
                if (!titledChapters.contains(chapter.id)
                        && BatchTranslationCache.getInstance().getQuest(chapter.id, language, chapter.id) == null) {
                    jobs.add(Job.chapterTitle(chapter, language));
                }
                jobs.add(Job.quest(quest, chapter, language));
            }
            int cost = jobs.stream().mapToInt(Job::cost).sum();
            if (!group.isEmpty() && (budget <= 0 || used + cost > budget)) break;
            group.add(new QueuedQuest(questId, jobs));
            if (chapter != null) titledChapters.add(chapter.id);
            used += cost;
        }
        return group;
    }

    private record QueuedQuest(long questId, List<Job> jobs) {}

    /** A quest, or a chapter title stored under the chapter's own id, with its prepared text. */
    private static final class Job {
        final long id, chapterId;
        final String chapterName;
        final boolean chapterTitle;
        final String title, subtitle;
        final List<String> description;
        final TranslatableText titlePrep, subtitlePrep;
        final List<TranslatableText> descPreps;
        final List<String> texts = new ArrayList<>();
        final List<int[]> mapping = new ArrayList<>(); // {source, first text, count}; source 0 = title, 1 = subtitle, 2+ = description line
        final List<Integer> slots = new ArrayList<>(); // position of each text in the shared request
        /** Hash of the text read now; if the pack changes before the result arrives, the result is not shown. */
        final String source;

        private Job(long id, Chapter chapter, boolean chapterTitle, String title, String subtitle, List<String> description, String language) {
            this.id = id;
            this.source = BatchTranslationCache.getInstance().sourceSignature(id);
            this.chapterId = chapter.id;
            this.chapterName = chapter.getRawTitle();
            this.chapterTitle = chapterTitle;
            this.title = title;
            this.subtitle = subtitle;
            this.description = description;
            titlePrep = TextFormatUtils.prepareForTranslation(title, language);
            subtitlePrep = TextFormatUtils.prepareForTranslation(subtitle, language);
            descPreps = TextFormatUtils.prepareDescriptionForTranslation(description, language);
            collect(0, titlePrep);
            collect(1, subtitlePrep);
            for (int d = 0; d < descPreps.size(); d++) collect(d + 2, descPreps.get(d));
        }

        static Job chapterTitle(Chapter chapter, String language) {
            String raw = chapter.getRawTitle();
            if (raw.isEmpty()) raw = chapter.getTitle().getString();
            return new Job(chapter.id, chapter, true, TextFormatUtils.resolveTranslationKeys(raw), "", List.of(), language);
        }

        static Job quest(Quest quest, Chapter chapter, String language) {
            String rawTitle = quest.getRawTitle();
            if (rawTitle.isEmpty()) rawTitle = quest.getTitle().getString();
            String rawSubtitle = quest.getRawSubtitle();
            if (rawSubtitle.isEmpty() && quest.getSubtitle() != null) rawSubtitle = quest.getSubtitle().getString();
            List<String> description = new ArrayList<>();
            for (String line : quest.getRawDescription()) description.add(TextFormatUtils.resolveTranslationKeys(line));
            return new Job(quest.id, chapter, false, TextFormatUtils.resolveTranslationKeys(rawTitle),
                    TextFormatUtils.resolveTranslationKeys(rawSubtitle), description, language);
        }

        private void collect(int source, TranslatableText prep) {
            List<String> segment = prep.getTextsForTranslation();
            if (segment.isEmpty()) return;
            mapping.add(new int[]{source, texts.size(), segment.size()});
            texts.addAll(segment);
        }

        /** URL-encoded size, as the request will carry it. */
        int cost() {
            int cost = 0;
            for (String text : texts) cost += URLEncoder.encode(text, StandardCharsets.UTF_8).length() + 16;
            return cost;
        }

        /** Rebuilds the formatted text from the shared request's results; null when there is nothing to store. */
        BatchTranslationCache.TranslatedQuest result(List<String> shared) {
            List<String> own = new ArrayList<>(texts.size());
            for (int slot : slots) own.add(shared.get(slot));
            BatchTranslationCache.TranslatedQuest result = new BatchTranslationCache.TranslatedQuest();
            result.textFormatVersion = TextFormatUtils.JSON_COMPONENT_TRANSLATION_VERSION;
            result.source = source;
            if (chapterTitle) {
                if (texts.isEmpty() && titlePrep.skip()) return null;
                result.title = texts.isEmpty() ? title : titlePrep.reconstruct(own);
                return result;
            }
            result.title = title;
            result.subtitle = subtitle;
            result.description = new ArrayList<>();
            for (int[] part : mapping) {
                List<String> segment = own.subList(part[1], part[1] + part[2]);
                if (part[0] == 0) result.title = titlePrep.reconstruct(segment);
                else if (part[0] == 1) result.subtitle = subtitlePrep.reconstruct(segment);
            }
            for (int d = 0; d < descPreps.size(); d++) {
                TranslatableText prep = descPreps.get(d);
                String line = prep.original();
                if (!prep.skip()) {
                    for (int[] part : mapping) {
                        if (part[0] == d + 2) { line = prep.reconstruct(own.subList(part[1], part[1] + part[2])); break; }
                    }
                }
                result.description.add(line);
            }
            if (titlePrep.skip()) result.title = titlePrep.original();
            if (subtitlePrep.skip()) result.subtitle = subtitlePrep.original() != null ? subtitlePrep.original() : subtitle;
            return result;
        }
    }

    public synchronized void pauseBatch() {
        batchGeneration.incrementAndGet();
        isRunning.set(false); currentQuestId = 0;
        if (workerFuture != null) {
            workerFuture.cancel(true);
        }
        saveProgress();
    }

    public synchronized void cancelBatch() {
        activateStateForCurrentWorld();
        pauseBatch();
        progress.pendingQuestIds.clear();
        progress.completedQuests = 0;
        progress.totalQuests = 0;
        progress.failedQuestIds.clear();
        saveProgress();
        sendChat(Component.translatable("ftbquesttransl.batch.chat_cancelled"));
    }


    public synchronized BatchTranslationStatus getStatus() {
        activateStateForCurrentWorld();
        return new BatchTranslationStatus(isRunning.get(), progress.totalQuests, progress.completedQuests,
                progress.pendingQuestIds.size(), progress.failedQuestIds.size(), currentQuestId,
                progress.targetLang, progress.providerName);
    }

    public synchronized void retryFailed() {
        activateStateForCurrentWorld();
        if (isRunning.get() || !progress.pendingQuestIds.isEmpty() || progress.failedQuestIds.isEmpty()) return;
        startBatch(progress.targetLang, new ArrayList<>(progress.failedQuestIds));
    }

    public boolean isAutoShowResults() { activateStateForCurrentWorld(); return autoShowResults; }
    public void setAutoShowResults(boolean enabled) {
        activateStateForCurrentWorld();
        autoShowResults = enabled;
        saveSelection();
    }

    private synchronized boolean storeBatchResult(long runId, ClientQuestFile sourceFile, String scopeId,
            long chapterId, String chapterName, String language, long questId, BatchTranslationCache.TranslatedQuest translation) {
        if (!isCurrentBatch(runId, sourceFile, scopeId)) return false;
        if (!BatchTranslationCache.getInstance().putQuestForScope(scopeId, chapterId, chapterName, language, questId, translation)) return false;
        if (questId != chapterId) {
            Minecraft.getInstance().execute(() -> {
                synchronized (BatchTranslationManager.this) {
                    if (batchGeneration.get() != runId || ClientQuestFile.INSTANCE != sourceFile
                            || !BatchTranslationCache.getInstance().isActiveScope(scopeId) || !autoShowResults) return;
                    String key = BatchTranslationCache.getInstance().makeKey(chapterId, language);
                    java.util.Set<String> next = new java.util.HashSet<>(selectedCachesToView);
                    next.removeIf(existing -> existing.startsWith(chapterId + ":"));
                    next.add(key);
                    setSelectedCachesForView(next);
                    setBatchTranslationActive(true);
                    sourceFile.clearCachedData();
                }
            });
        }
        return true;
    }

    public boolean isRunning() { activateStateForCurrentWorld(); return isRunning.get(); }

    public boolean isRememberStateConfigured() {
        try {
            return com.fqt.fqtmod.FabricConfig.isRememberBatchTranslationState();
        } catch (Throwable e) {
            return rememberState;
        }
    }

    public void setRememberStateConfigured(boolean remember) {
        activateStateForCurrentWorld();
        this.rememberState = remember;
        try {
            com.fqt.fqtmod.FabricConfig.setRememberBatchTranslationState(remember);
        } catch (Throwable ignored) {}
        if (remember) {
            this.savedActiveState = isBatchTranslationActive;
        }
        saveSelection();
    }

    public boolean isBatchTranslationActive() { activateStateForCurrentWorld(); return isBatchTranslationActive; }
    public void setBatchTranslationActive(boolean active) {
        activateStateForCurrentWorld();
        this.isBatchTranslationActive = active;
        if (isRememberStateConfigured()) {
            this.savedActiveState = active;
            saveSelection();
        }
    }

    public String getSelectedLangForChapter(long chapterId) {
        activateStateForCurrentWorld();
        if (!isBatchTranslationActive) return null;
        for (String key : selectedCachesToView) {
            String prefix = chapterId + ":";
            if (key.startsWith(prefix)) {
                return key.substring(prefix.length());
            }
        }
        return null;
    }

    public void setSelectedCachesForView(java.util.Set<String> caches) {
        activateStateForCurrentWorld();
        this.selectedCachesToView = BatchCacheSelection.normalize(caches);
        saveSelection();
    }

    public java.util.Set<String> getSelectedCachesForView() {
        activateStateForCurrentWorld();
        return new java.util.HashSet<>(selectedCachesToView);
    }

    private void sendChat(Component msg) {
        Minecraft.getInstance().execute(() -> {
            if (Minecraft.getInstance().player != null) {
                Minecraft.getInstance().player.displayClientMessage(msg, false);
            }
        });
    }

    private void sendChatForRun(long runId, ClientQuestFile sourceFile, String scopeId, Component msg) {
        Minecraft.getInstance().execute(() -> {
            if (batchGeneration.get() == runId
                    && java.util.Objects.equals(activeStateScope, scopeId)
                    && ClientQuestFile.INSTANCE == sourceFile
                    && Minecraft.getInstance().player != null) {
                Minecraft.getInstance().player.displayClientMessage(msg, false);
            }
        });
    }
}
