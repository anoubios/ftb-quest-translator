package com.fqt.fqtmod.translation;

import com.fqt.fqtmod.FTBQuestTranslator;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import de.marhali.json5.Json5Element;
import de.marhali.json5.Json5Object;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import dev.ftb.mods.ftbquests.quest.Chapter;
import dev.ftb.mods.ftbquests.quest.Quest;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.storage.LevelResource;

import java.io.File;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Batch translations of the current quest pack. They belong to the pack, not to a world: every
 * world and server with the same pack shares them (see {@link BatchPackIndex}). Each translation
 * keeps a hash of the text it was made from and is shown only while that text is unchanged, so a
 * pack update leaves just the changed quests untranslated.
 */
public class BatchTranslationCache {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type CACHE_TYPE = new TypeToken<Map<String, Map<Long, TranslatedQuest>>>(){}.getType();
    private static final Type NAMES_TYPE = new TypeToken<Map<String, String>>(){}.getType();
    private static final BatchTranslationCache INSTANCE = new BatchTranslationCache();

    public static class TranslatedQuest {
        public String title;
        public String subtitle;
        public List<String> description;
        // Absent in older cache files, which skipped complete JSON components.
        public int textFormatVersion;
        /** Hash of the pack text this was translated from (see {@link #sourceSignature}). */
        public String source;
    }

    // Keep the chapterId:language format used by the cache selection UI.
    private final Map<String, Map<Long, TranslatedQuest>> cache = new ConcurrentHashMap<>();
    private final Map<String, String> cacheNames = new ConcurrentHashMap<>();

    private final File configDir;
    private final File packCacheDir;
    /** Earlier builds kept a separate cache for every world and server; its files are imported once. */
    private final File legacyScopedDir;
    private final BatchPackIndex packs;
    private File cacheFile;
    private File metadataFile;
    private volatile String activeScopeId;
    /** The current pack's source text hashes by quest and chapter id; replaced, never modified. */
    private volatile Map<Long, String> sources = Map.of();
    private List<String> legacyScopes = List.of();
    private long revision;
    private ClientQuestFile observedQuestFile;
    private String observedContextId;

    private final ScheduledExecutorService saveExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "FTB-BatchCache-Save");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });
    private ScheduledFuture<?> pendingSaveTask;
    private final AtomicBoolean isDirty = new AtomicBoolean(false);

    private BatchTranslationCache() {
        configDir = new File(Minecraft.getInstance().gameDirectory, "config");
        packCacheDir = new File(configDir, "ftbqt-batch-packs");
        legacyScopedDir = new File(configDir, "ftbqt-batch-scoped");
        if (!packCacheDir.exists()) packCacheDir.mkdirs();
        packs = new BatchPackIndex(new File(packCacheDir, "packs.json"));
        // 1.4.0's global files have no pack identity and cannot be migrated safely. Leave them untouched.
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            flush();
            saveExecutor.shutdown();
        }, "FTB-BatchCache-Shutdown"));
    }

    public static BatchTranslationCache getInstance() { return INSTANCE; }

    public List<String> getUnsupportedLegacyFiles() {
        return LegacyBatchFiles.find(configDir);
    }

    /**
     * Call on the client thread when entering a world or starting a batch. Returns the current
     * quest pack's id, which is the same in every world and on every server with this pack.
     */
    public synchronized String activateForCurrentWorld() {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread()) return activeScopeId;

        String contextId = getContextId(mc);
        ClientQuestFile questFile = contextId == null ? null : QuestSourceText.clientFile();
        if (questFile == null) {
            observedQuestFile = null;
            observedContextId = null;
            switchPack(null, Map.of());
            legacyScopes = List.of();
        } else if (questFile != observedQuestFile || !contextId.equals(observedContextId)) {
            observedQuestFile = questFile;
            observedContextId = contextId;
            Map<Long, String> nextSources = sourceSignatures(questFile);
            switchPack(packs.resolve(chapterIds(questFile)), nextSources);
            legacyScopes = activeScopeId == null ? List.of() : importLegacyCaches(contextId, questFile);
        }
        return activeScopeId;
    }

    private void switchPack(String packId, Map<Long, String> nextSources) {
        boolean sourcesChanged = !nextSources.equals(sources);
        sources = nextSources;
        if (!Objects.equals(packId, activeScopeId)) {
            flush();
            isDirty.set(false);
            cache.clear();
            cacheNames.clear();
            activeScopeId = packId;
            cacheFile = packId == null ? null : new File(packCacheDir, packId + "-cache.json");
            metadataFile = packId == null ? null : new File(packCacheDir, packId + "-metadata.json");
            load();
            revision++;
        } else if (sourcesChanged) {
            revision++;
        }
    }

    /** Safe to call from a translation worker; does not read game state. */
    public String getActiveScopeId() { return activeScopeId; }

    /** FTB now synchronizes quest structure and language tables in separate packets. */
    public synchronized void invalidateSource() {
        observedQuestFile = null;
        // Recompute immediately after a client packet or editor change, so changed quests stop
        // showing their old translations and a result in flight for old text is not shown.
        if (Minecraft.getInstance().isSameThread()) activateForCurrentWorld();
    }

    /** Safe to call from a translation worker; does not read game state. */
    public boolean isActiveScope(String scopeId) {
        return scopeId != null && scopeId.equals(activeScopeId);
    }

    /**
     * Hash of the current text of a quest (or of a chapter's title), stored with its translation.
     * Safe to call from a translation worker; does not read game state.
     */
    public String sourceSignature(long id) {
        return sources.get(id);
    }

    /** Per-world scope ids of earlier builds with files for the current pack, so the batch queue and selection can continue. */
    public synchronized List<String> getLegacyScopes() {
        return legacyScopes;
    }

    private static String getContextId(Minecraft mc) {
        if (mc.level == null || mc.player == null) return null;
        if (mc.getSingleplayerServer() != null) {
            return "world:" + mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        }
        if (mc.getCurrentServer() != null && mc.getCurrentServer().ip != null) {
            return "server:" + mc.getCurrentServer().ip.toLowerCase(Locale.ROOT);
        }
        if (mc.getConnection() != null) {
            return "remote:" + mc.getConnection().getConnection().getRemoteAddress();
        }
        return null;
    }

    /** The same identity as getContextId for every singleplayer world in this game folder. */
    private static List<String> savedWorldContexts() {
        File[] worlds = new File(Minecraft.getInstance().gameDirectory, "saves").listFiles(File::isDirectory);
        if (worlds == null) return List.of();
        List<String> contexts = new ArrayList<>();
        for (File world : worlds) contexts.add("world:" + world.toPath().toAbsolutePath().normalize());
        return contexts;
    }

    private static List<Long> chapterIds(ClientQuestFile file) {
        List<Long> ids = new ArrayList<>();
        try {
            for (Chapter chapter : file.getAllChapters()) ids.add(chapter.id);
        } catch (Exception e) {
            FTBQuestTranslator.LOGGER.warn("Could not read the current quest pack's chapters", e);
        }
        return ids;
    }

    /**
     * Hashes of the text every translation is made from, by quest and chapter id. A quest that
     * cannot be read gets none, so its translations are not shown and not stored.
     */
    private static Map<Long, String> sourceSignatures(ClientQuestFile file) {
        Map<Long, String> result = new HashMap<>();
        List<Chapter> chapters;
        try {
            chapters = new ArrayList<>(file.getAllChapters());
        } catch (Exception e) {
            FTBQuestTranslator.LOGGER.warn("Could not read the current quest pack", e);
            return Map.of();
        }
        for (Chapter chapter : chapters) {
            try {
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                updateDigest(digest, file.getFallbackLocale());
                updateDigest(digest, "chapter");
                updateDigest(digest, QuestSourceText.rawTitle(chapter));
                result.put(chapter.id, signature(digest));
                for (Quest quest : chapter.getQuests()) {
                    try {
                        MessageDigest questDigest = MessageDigest.getInstance("SHA-256");
                        updateDigest(questDigest, file.getFallbackLocale());
                        updateDigest(questDigest, "quest");
                        updateQuestDigest(questDigest, quest);
                        result.put(quest.id, signature(questDigest));
                    } catch (Exception e) {
                        FTBQuestTranslator.LOGGER.warn("Could not read quest " + Long.toHexString(quest.id), e);
                    }
                }
            } catch (Exception e) {
                FTBQuestTranslator.LOGGER.warn("Could not read chapter " + Long.toHexString(chapter.id), e);
            }
        }
        return Map.copyOf(result);
    }

    private static String signature(MessageDigest digest) {
        return HexFormat.of().formatHex(digest.digest(), 0, 16);
    }

    /** The per-world fingerprint of earlier builds, unchanged: it names their cache files. */
    private static String fingerprint(ClientQuestFile file) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            updateDigest(digest, file.getFallbackLocale());
            List<Chapter> chapters = new ArrayList<>(file.getAllChapters());
            chapters.sort(Comparator.comparingLong(chapter -> chapter.id));
            for (Chapter chapter : chapters) {
                updateDigest(digest, "chapter");
                updateDigest(digest, Long.toString(chapter.id));
                updateDigest(digest, QuestSourceText.rawTitle(chapter));
                List<Quest> quests = new ArrayList<>(chapter.getQuests());
                quests.sort(Comparator.comparingLong(quest -> quest.id));
                for (Quest quest : quests) {
                    updateDigest(digest, "quest");
                    updateDigest(digest, Long.toString(quest.id));
                    updateQuestDigest(digest, quest);
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (Exception e) {
            // Matches no earlier file, so nothing is imported from an incomplete quest file.
            FTBQuestTranslator.LOGGER.warn("Could not fingerprint the current quest pack", e);
            return "session-" + UUID.randomUUID();
        }
    }

    /** A quest's source text, as the fingerprint has always read it. */
    private static void updateQuestDigest(MessageDigest digest, Quest quest) {
        updateDigest(digest, QuestSourceText.rawTitle(quest));
        if (QuestSourceText.rawTitle(quest).isEmpty() && !quest.getTasks().isEmpty()) {
            // The first task supplies an unnamed quest's visible title.
            // Hash its authored title and serialized settings, rather than
            // its localized item/task display name.
            var task = quest.getTasks().iterator().next();
            updateDigest(digest, "fallback-task");
            updateDigest(digest, Long.toString(task.id));
            updateDigest(digest, task.getType().getTypeId().toString());
            updateDigest(digest, QuestSourceText.rawTitle(task));
            Json5Object settings = new Json5Object();
            task.writeData(settings, task.holderLookup());
            updateJsonDigest(digest, settings);
        }
        updateDigest(digest, QuestSourceText.subtitle(quest));
        List<String> description = QuestSourceText.description(quest);
        updateDigest(digest, Integer.toString(description == null ? -1 : description.size()));
        if (description != null) {
            for (String line : description) updateDigest(digest, line);
        }
    }

    private static void updateDigest(MessageDigest digest, String value) {
        byte[] bytes = value == null ? new byte[0] : value.getBytes(StandardCharsets.UTF_8);
        int size = value == null ? -1 : bytes.length;
        digest.update((byte) (size >>> 24));
        digest.update((byte) (size >>> 16));
        digest.update((byte) (size >>> 8));
        digest.update((byte) size);
        digest.update(bytes);
    }

    /** JSON object order must not change the pack identity between game sessions. */
    private static void updateJsonDigest(MessageDigest digest, Json5Element value) {
        if (value == null || value.isJson5Null()) {
            updateDigest(digest, "null");
        } else if (value.isJson5Object()) {
            updateDigest(digest, "object");
            var entries = new java.util.TreeMap<>(value.getAsJson5Object().asMap());
            updateDigest(digest, Integer.toString(entries.size()));
            entries.forEach((key, child) -> {
                updateDigest(digest, key);
                updateJsonDigest(digest, child);
            });
        } else if (value.isJson5Array()) {
            updateDigest(digest, "array");
            updateDigest(digest, Integer.toString(value.getAsJson5Array().size()));
            value.getAsJson5Array().forEach(child -> updateJsonDigest(digest, child));
        } else {
            var primitive = value.getAsJson5Primitive();
            updateDigest(digest, primitive.isString() ? "string" : primitive.isBoolean() ? "boolean" : primitive.isInstant() ? "instant" : "number");
            updateDigest(digest, primitive.getAsString());
        }
    }

    private static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }

    /**
     * Earlier builds kept batch translations separately for every world and server. Their files
     * made from exactly this pack text are imported once: those of the current world or server
     * and of every singleplayer world in this game folder. Returns the scope ids of all such files.
     */
    private List<String> importLegacyCaches(String contextId, ClientQuestFile questFile) {
        String[] legacyFiles = legacyScopedDir.list((dir, name) -> name.endsWith("-cache.json"));
        if (legacyFiles == null || legacyFiles.length == 0) return List.of();
        String fingerprint = fingerprint(questFile);
        Set<String> contexts = new LinkedHashSet<>();
        contexts.add(contextId);
        contexts.addAll(savedWorldContexts());
        List<String> found = new ArrayList<>();
        int imported = 0;
        for (String context : contexts) {
            String legacyScope = sha256(context + "\n" + fingerprint);
            File legacyCache = new File(legacyScopedDir, legacyScope + "-cache.json");
            if (!legacyCache.isFile()) continue;
            found.add(legacyScope);
            if (packs.isMigrated(legacyScope)) continue;
            try {
                imported += importLegacyCache(legacyCache, new File(legacyScopedDir, legacyScope + "-metadata.json"));
                packs.markMigrated(legacyScope);
            } catch (Exception e) {
                FTBQuestTranslator.LOGGER.error("Failed to import batch translations from " + legacyCache.getName(), e);
            }
        }
        if (imported > 0) {
            FTBQuestTranslator.LOGGER.info("Imported {} batch translations that were kept per world", imported);
            dropIncompleteJsonTranslations();
            revision++;
            scheduleSave();
        }
        return List.copyOf(found);
    }

    /** The file's text is the current pack text (same fingerprint), so its entries are stamped with it. */
    private int importLegacyCache(File legacyCache, File legacyMetadata) throws Exception {
        Map<String, Map<Long, TranslatedQuest>> loaded;
        try (java.io.Reader reader = JsonFiles.read(legacyCache)) {
            loaded = GSON.fromJson(reader, CACHE_TYPE);
        }
        if (loaded == null) return 0;
        Map<String, String> names = null;
        if (legacyMetadata.isFile()) {
            try (java.io.Reader reader = JsonFiles.read(legacyMetadata)) {
                names = GSON.fromJson(reader, NAMES_TYPE);
            } catch (Exception e) {
                FTBQuestTranslator.LOGGER.warn("Failed to read " + legacyMetadata.getName(), e);
            }
        }
        List<String> damagedTerms = damagedGlossaryTerms();
        int imported = 0;
        for (Map.Entry<String, Map<Long, TranslatedQuest>> chapter : loaded.entrySet()) {
            String key = chapter.getKey();
            if (BatchCacheSelection.parse(key) == null || chapter.getValue() == null) continue;
            for (Map.Entry<Long, TranslatedQuest> entry : chapter.getValue().entrySet()) {
                Long id = entry.getKey();
                TranslatedQuest translated = entry.getValue();
                String source = id == null ? null : sources.get(id);
                if (source == null || translated == null || isDamaged(translated, damagedTerms)) continue;
                Map<Long, TranslatedQuest> target = cache.get(key);
                if (target != null && isCurrent(id, target.get(id))) continue; // A newer translation wins.
                translated.source = source;
                cache.computeIfAbsent(key, k -> new ConcurrentHashMap<>()).put(id, translated);
                imported++;
            }
            if (names != null && names.get(key) != null && cache.containsKey(key)) cacheNames.putIfAbsent(key, names.get(key));
        }
        return imported;
    }

    private void refreshScopeOnClientThread() {
        if (Minecraft.getInstance().isSameThread()) activateForCurrentWorld();
    }

    private void load() {
        if (cacheFile != null && cacheFile.exists()) {
            try (java.io.Reader reader = JsonFiles.read(cacheFile)) {
                Map<String, Map<Long, TranslatedQuest>> loaded = GSON.fromJson(reader, CACHE_TYPE);
                if (loaded != null) cache.putAll(loaded);
            } catch (Exception e) {
                FTBQuestTranslator.LOGGER.error("Failed to load batch cache", e);
            }
        }
        if (metadataFile != null && metadataFile.exists()) {
            try (java.io.Reader reader = JsonFiles.read(metadataFile)) {
                Map<String, String> loaded = GSON.fromJson(reader, NAMES_TYPE);
                if (loaded != null) cacheNames.putAll(loaded);
            } catch (Exception e) {
                FTBQuestTranslator.LOGGER.error("Failed to load batch metadata", e);
            }
        }
        dropDamagedTranslations();
        dropIncompleteJsonTranslations();
    }

    /**
     * Before JSON components were supported, a successful batch could still save
     * an entire English component unchanged. Retry only those quests: translated
     * components, technical JSON and unrelated chapters remain usable.
     */
    private void dropIncompleteJsonTranslations() {
        if (observedQuestFile == null) return;
        int dropped = 0;
        for (Map<Long, TranslatedQuest> quests : cache.values()) {
            int before = quests.size();
            quests.entrySet().removeIf(entry -> needsJsonTranslation(entry.getKey(), entry.getValue()));
            dropped += before - quests.size();
        }
        cache.values().removeIf(Map::isEmpty);
        cacheNames.keySet().retainAll(cache.keySet());
        if (dropped > 0) {
            FTBQuestTranslator.LOGGER.info("Retrying {} older batch translations containing skipped JSON text", dropped);
            scheduleSave();
        }
    }

    private boolean needsJsonTranslation(long questId, TranslatedQuest translated) {
        if (translated == null || translated.textFormatVersion >= TextFormatUtils.JSON_COMPONENT_TRANSLATION_VERSION) return false;
        var source = observedQuestFile.get(questId);
        if (source instanceof Quest quest) {
            if (unchangedJsonText(QuestSourceText.title(quest), translated.title)
                    || unchangedJsonText(QuestSourceText.subtitle(quest), translated.subtitle)) return true;
            List<String> original = QuestSourceText.description(quest);
            if (translated.description != null) {
                for (int i = 0; i < Math.min(original.size(), translated.description.size()); i++) {
                    if (unchangedJsonText(original.get(i), translated.description.get(i))) return true;
                }
            }
        } else if (source instanceof Chapter chapter) {
            return unchangedJsonText(QuestSourceText.title(chapter), translated.title);
        }
        return false;
    }

    private static boolean unchangedJsonText(String source, String translated) {
        String resolved = TextFormatUtils.resolveTranslationKeys(source);
        return Objects.equals(resolved, translated) && TextFormatUtils.hasRenderableJsonText(resolved);
    }

    /**
     * Quests that older versions saved without their letters (see JsonFiles), or with a glossary
     * term that had lost its letters (see GlossaryManager), are left to translate again.
     */
    private void dropDamagedTranslations() {
        List<String> damagedTerms = damagedGlossaryTerms();
        int dropped = 0;
        for (Map<Long, TranslatedQuest> quests : cache.values()) {
            int before = quests.size();
            quests.values().removeIf(quest -> isDamaged(quest, damagedTerms));
            dropped += before - quests.size();
        }
        cache.values().removeIf(Map::isEmpty);
        cacheNames.keySet().retainAll(cache.keySet());
        if (dropped > 0) {
            FTBQuestTranslator.LOGGER.warn("Dropped {} batch translations with letters lost by an older version", dropped);
            scheduleSave();
        }
    }

    private List<String> damagedGlossaryTerms() {
        GlossaryManager.getInstance().init(); // Moves damaged terms aside before they are looked up.
        return GlossaryManager.damagedTranslations(configDir);
    }

    private static boolean isDamaged(TranslatedQuest quest, List<String> damagedTerms) {
        if (quest == null) return true;
        String text = String.join("\n", quest.title == null ? "" : quest.title, quest.subtitle == null ? "" : quest.subtitle,
                quest.description == null ? "" : String.join("\n", quest.description));
        if (JsonFiles.lostToEncoding(text, null)) return true;
        for (String term : damagedTerms) if (text.contains(term)) return true;
        return false;
    }

    /** Made from the quest's current text; anything else is left untranslated until translated again. */
    private boolean isCurrent(long id, TranslatedQuest quest) {
        return quest != null && quest.source != null && quest.source.equals(sources.get(id));
    }

    public synchronized void flush() {
        if (!isDirty.get() || cacheFile == null || metadataFile == null) return;
        try {
            if (pendingSaveTask != null && !pendingSaveTask.isDone()) pendingSaveTask.cancel(false);
            JsonFiles.write(cacheFile, GSON.toJson(cache));
            JsonFiles.write(metadataFile, GSON.toJson(cacheNames));
            isDirty.set(false);
        } catch (Exception e) {
            FTBQuestTranslator.LOGGER.error("Failed to save batch cache", e);
        }
    }

    /**
     * Saves within 5 seconds of the first unsaved change. A running batch adds results every few
     * seconds, so postponing the save on each change would keep everything in memory until it ends.
     */
    private synchronized void scheduleSave() {
        isDirty.set(true);
        if (pendingSaveTask != null && !pendingSaveTask.isDone()) return;
        pendingSaveTask = saveExecutor.schedule(this::flush, 5, TimeUnit.SECONDS);
    }

    public String makeKey(long chapterId, String targetLang) { return chapterId + ":" + targetLang; }

    public synchronized void putQuest(long chapterId, String chapterName, String targetLang, long questId, TranslatedQuest q) {
        refreshScopeOnClientThread();
        putQuestForScope(activeScopeId, chapterId, chapterName, targetLang, questId, q);
    }

    /**
     * Returns false if the batch belongs to a pack that is no longer active. A result without a
     * source hash is taken as made from the current text; the batch sets the hash of the text it
     * actually translated, so a result that was in flight while the pack changed is not shown.
     */
    public synchronized boolean putQuestForScope(String scopeId, long chapterId, String chapterName, String targetLang, long questId, TranslatedQuest q) {
        if (scopeId == null || !scopeId.equals(activeScopeId)) return false;
        if (q.source == null) q.source = sources.get(questId);
        String key = makeKey(chapterId, targetLang);
        cache.computeIfAbsent(key, k -> new ConcurrentHashMap<>()).put(questId, q);
        cacheNames.put(key, chapterName + " - " + targetLang);
        revision++;
        scheduleSave();
        return true;
    }

    public synchronized TranslatedQuest getQuest(long chapterId, String targetLang, long questId) {
        refreshScopeOnClientThread();
        Map<Long, TranslatedQuest> chapterCache = cache.get(makeKey(chapterId, targetLang));
        TranslatedQuest quest = chapterCache == null ? null : chapterCache.get(questId);
        return isCurrent(questId, quest) ? quest : null;
    }

    public synchronized boolean hasChapter(long chapterId, String targetLang) {
        refreshScopeOnClientThread();
        Map<Long, TranslatedQuest> chapterCache = cache.get(makeKey(chapterId, targetLang));
        if (chapterCache == null) return false;
        for (Map.Entry<Long, TranslatedQuest> entry : chapterCache.entrySet()) {
            if (isCurrent(entry.getKey(), entry.getValue())) return true;
        }
        return false;
    }

    public synchronized void removeChapter(String key) {
        refreshScopeOnClientThread();
        if (activeScopeId == null) return;
        cache.remove(key);
        cacheNames.remove(key);
        revision++;
        scheduleSave();
    }


    public record Summary(String key, String name, int quests) {}

    public synchronized long getRevision() {
        refreshScopeOnClientThread();
        return revision;
    }

    /** Chapters of the current pack with at least one translation made from their current text. */
    public synchronized List<Summary> getSummaries() {
        refreshScopeOnClientThread();
        List<Summary> result = new ArrayList<>();
        cache.forEach((key, quests) -> {
            BatchCacheSelection.Key parsed = BatchCacheSelection.parse(key);
            if (parsed == null) return;
            boolean current = false;
            int count = 0;
            for (Map.Entry<Long, TranslatedQuest> entry : quests.entrySet()) {
                if (!isCurrent(entry.getKey(), entry.getValue())) continue;
                current = true;
                if (entry.getKey() != parsed.chapterId()) count++;
            }
            if (current) result.add(new Summary(key, cacheNames.getOrDefault(key, key), count));
        });
        return result;
    }
}
