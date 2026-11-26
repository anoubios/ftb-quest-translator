package com.fqt.fqtmod.client.ui;

import static dev.ftb.mods.ftblibrary.client.icon.IconHelper.renderIcon;

import com.fqt.fqtmod.translation.*;
import dev.ftb.mods.ftblibrary.icon.Color4I;
import dev.ftb.mods.ftblibrary.icon.Icon;
import dev.ftb.mods.ftblibrary.icon.Icons;
import dev.ftb.mods.ftblibrary.client.gui.WidgetType;
import dev.ftb.mods.ftblibrary.client.gui.theme.Theme;
import dev.ftb.mods.ftblibrary.client.gui.widget.*;
import dev.ftb.mods.ftblibrary.client.gui.input.Key;
import dev.ftb.mods.ftblibrary.client.gui.input.MouseButton;
import dev.ftb.mods.ftblibrary.util.TooltipList;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import dev.ftb.mods.ftbquests.client.gui.quests.QuestScreen;
import dev.ftb.mods.ftbquests.quest.Chapter;
import dev.ftb.mods.ftbquests.quest.Quest;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * The single entry point for starting, viewing and managing mass translations.
 * Drawn with the quest book's FTB theme: one display switch on top, then Translate / Saved / Settings.
 */
public final class TranslatorBatchConfigScreen extends BaseScreen {
    private enum Tab { TRANSLATE, SAVED, SETTINGS }
    private static final int ROW = 16;
    private static final int GAP = 4;

    private final QuestScreen previousScreen;
    private final ClientQuestFile sourceFile;
    private final String scope;
    private final BatchTranslationManager manager = BatchTranslationManager.getInstance();
    private final BatchTranslationCache cache = BatchTranslationCache.getInstance();
    private Chapter chapter;
    private boolean allChapters;
    private BatchTranslationStatus status;
    private BatchTranslationStatus.Phase shownPhase;
    private BatchMenuLayout layout;
    private Tab tab = Tab.TRANSLATE;
    private Panel content;
    private PanelScrollBar scrollBar;
    private TextBox search;
    private Control closeButton, displaySwitch, filterButton, toggleAllBox, deleteAllButton;
    private final List<Control> tabs = new ArrayList<>();
    private Map<String, Entry> entries = new LinkedHashMap<>();
    private List<String> legacyFiles = List.of();
    private Set<String> selected = Set.of();
    private String filterLanguage = "";
    private String searchText = "";
    private long lastRevision = -1;
    private int refreshTicks;
    private Component notice = Component.empty();
    private long noticeUntil;
    private boolean showingTranslations;

    private record Entry(String key, String name, String language, int count, int total, Icon<?> icon) {}

    public TranslatorBatchConfigScreen(QuestScreen previousScreen, Chapter chapter) {
        this.previousScreen = previousScreen;
        this.chapter = chapter;
        sourceFile = ClientQuestFile.exists() ? ClientQuestFile.getInstance() : null;
        if (this.chapter == null && sourceFile != null) {
            this.chapter = sourceFile.getAllChapters().stream().filter(next -> !next.getQuests().isEmpty()).findFirst().orElse(null);
        }
        status = manager.getStatus();
        scope = cache.getActiveScopeId();
    }

    @Override public Theme getTheme() { return previousScreen.getTheme(); }
    @Override public Component getTitle() { return text("title"); }
    @Override public boolean shouldCloseOnEsc() { return false; }
    @Override public boolean onClosedByKey(Key key) {
        if (!key.escOrInventory()) return false;
        returnToQuests();
        return true;
    }
    @Override public void onBack() { returnToQuests(); }

    @Override public boolean onInit() {
        layout = BatchMenuLayout.forWindow(getWindow().getGuiScaledWidth(), getWindow().getGuiScaledHeight());
        setSize(layout.width(), layout.height());
        updateData(true);
        return true;
    }

    private boolean hasWorld() {
        return Minecraft.getInstance().level != null && Minecraft.getInstance().player != null
                && sourceFile != null && ClientQuestFile.exists()
                && ClientQuestFile.getInstance() == sourceFile && cache.isActiveScope(scope);
    }

    @Override public void tick() {
        status = manager.getStatus();
        if (!hasWorld()) {
            closeGui(false);
            return;
        }
        // Progress controls depend on the job phase; the tab is rebuilt only when it changes.
        if (tab == Tab.TRANSLATE && content != null && status.phase() != shownPhase) refreshList();
        if (++refreshTicks >= 5) {
            refreshTicks = 0;
            updateData(false);
        }
        super.tick();
    }

    private void updateData(boolean force) {
        status = manager.getStatus();
        selected = manager.getSelectedCachesForView();
        showingTranslations = manager.isBatchTranslationActive();
        long revision = cache.getRevision();
        List<String> oldFiles = cache.getUnsupportedLegacyFiles();
        boolean legacyChanged = !oldFiles.equals(legacyFiles);
        legacyFiles = oldFiles;
        if (!force && revision == lastRevision && !legacyChanged) return;
        lastRevision = revision;
        List<Entry> ordered = new ArrayList<>();
        for (var summary : cache.getSummaries()) {
            var key = BatchCacheSelection.parse(summary.key());
            if (key == null) continue;
            Chapter savedChapter = sourceFile == null ? null : sourceFile.getChapter(key.chapterId());
            if (savedChapter == null) continue;
            String name = TextFormatUtils.resolveTranslationKeys(savedChapter.getRawTitle());
            if (name == null || name.isEmpty()) name = savedChapter.getTitle().getString();
            ordered.add(new Entry(summary.key(), name, key.language(), summary.quests(),
                    savedChapter.getQuests().size(), savedChapter.getIcon()));
        }
        ordered.sort(Comparator.comparing((Entry entry) -> entry.name.toLowerCase(Locale.ROOT)).thenComparing(entry -> entry.language));
        entries = new LinkedHashMap<>();
        ordered.forEach(entry -> entries.put(entry.key, entry));
        if (content != null && tab == Tab.SAVED) refreshList();
    }

    // ---------------------------------------------------------------- widgets

    @Override public void addWidgets() {
        tabs.clear();
        closeButton = new Control(this, Style.ICON, Component::empty, this::returnToQuests)
                .icon(Icons.CANCEL).tooltip(() -> text("back"), null);
        add(closeButton);
        displaySwitch = new Control(this, Style.SWITCH, () -> text("display"), this::toggleView)
                .enabled(this::hasWorld).checked(() -> showingTranslations)
                .icon(() -> showingTranslations ? Icons.ACCEPT : Icons.ACCEPT_GRAY)
                .value(() -> text(showingTranslations ? "on" : "off"), () -> showingTranslations ? FtbStyle.ON : FtbStyle.OFF)
                .tooltip(() -> text("display"), () -> text("display_tooltip"));
        add(displaySwitch);
        for (Tab value : Tab.values()) {
            Control button = new Control(this, Style.TAB, () -> tabLabel(value), () -> switchTab(value)).checked(() -> tab == value);
            tabs.add(button);
            add(button);
        }
        if (tab == Tab.SAVED) addSavedToolbar();
        content = new Panel(this) {
            @Override public void addWidgets() {
                switch (tab) {
                    case TRANSLATE -> addTranslateTab(this);
                    case SAVED -> addSavedTab(this);
                    case SETTINGS -> addSettingsTab(this);
                }
            }
            @Override public void alignWidgets() {
                int y = 0;
                for (Widget widget : getWidgets()) {
                    widget.setPosAndSize(0, y, width, widget.height);
                    if (widget instanceof Panel panel) panel.alignWidgets();
                    y += widget.height + (widget instanceof CacheRow ? 1 : GAP);
                }
            }
        };
        content.setOnlyRenderWidgetsInside(true);
        content.setOnlyInteractWithWidgetsInside(true);
        add(content);
        scrollBar = new PanelScrollBar(this, content);
        scrollBar.setScrollStep(ROW + GAP);
        add(scrollBar);
    }

    private void addSavedToolbar() {
        search = new TextBox(this) {
            @Override public void onTextChanged() {
                searchText = getText();
                if (content != null) {
                    scrollBar.setValue(0);
                    refreshList();
                }
            }
        };
        search.ghostText = text("search").getString();
        search.setMaxLength(128);
        search.setText(searchText, false);
        add(search);
        filterButton = new Control(this, Style.DROPDOWN, () -> filterLanguage.isEmpty() ? text("filter_all")
                : Component.literal(LanguageSelectorScreen.languageName(filterLanguage)), this::openFilter)
                .icon(Icons.GLOBE).tooltip(() -> text("filter_all"), () -> text("filter_tooltip"));
        add(filterButton);
        toggleAllBox = new Control(this, Style.CHECK, () -> text("col.chapter"), this::toggleAllFiltered)
                .enabled(() -> !filtered().isEmpty()).checked(this::allFilteredSelected).active(() -> showingTranslations)
                .tooltip(() -> text("toggle_all"), () -> text("toggle_all_tooltip"));
        add(toggleAllBox);
        deleteAllButton = new Control(this, Style.ICON, Component::empty, () -> deleteCaches(filtered().stream().map(Entry::key).toList()))
                .icon(Icons.BIN).enabled(() -> !status.running() && !filtered().isEmpty())
                .tooltip(() -> text("delete_filtered"), () -> text(status.running() ? "delete_locked" : "delete_filtered_tooltip"));
        add(deleteAllButton);
    }

    private void addTranslateTab(Panel panel) {
        shownPhase = status.phase();
        int labelWidth = labelWidth(text("field.language"), text("field.chapter"));
        panel.add(new FieldRow(panel, labelWidth, () -> text("field.language"), row -> new Control(row, Style.DROPDOWN,
                () -> Component.literal(LanguageSelectorScreen.languageName(targetLanguage())), this::languagePicker)
                .icon(Icons.GLOBE).value(() -> Component.literal(targetLanguage()), () -> FtbStyle.MUTED)
                .enabled(() -> !status.running())
                .tooltip(() -> text("field.language"), () -> text(status.running() ? "start_locked" : "language_tooltip"))));
        panel.add(new FieldRow(panel, labelWidth, () -> text("field.chapter"), row -> new Control(row, Style.DROPDOWN,
                this::chapterLabel, this::chapterPicker)
                .icon(() -> allChapters ? Icons.BOOK : chapter == null ? Icons.BOOK : chapter.getIcon())
                .value(() -> text("quest_count", plannedQuestCount()), () -> FtbStyle.MUTED)
                .enabled(() -> !status.running())
                .tooltip(() -> text("field.chapter"), () -> text(status.running() ? "start_locked" : "chapter_picker_tooltip"))));
        panel.add(new Control(panel, Style.CHECK, () -> text("auto_show"),
                () -> manager.setAutoShowResults(!manager.isAutoShowResults()))
                .checked(manager::isAutoShowResults).height(14)
                .tooltip(() -> text("auto_show"), () -> text("auto_show_tooltip")));
        panel.add(new Control(panel, Style.PRIMARY, () -> text("translate_count", plannedQuestCount()), () -> start(allChapters))
                .enabled(() -> !status.running() && plannedQuestCount() > 0 && startProblem(targetLanguage()) == null)
                .height(20).tooltip(() -> text("translate_count", plannedQuestCount()), this::startHint));
        if (status.phase() != BatchTranslationStatus.Phase.IDLE) {
            panel.add(new SectionHeader(panel, text("progress")));
            panel.add(new ProgressBlock(panel));
        }
    }

    private void addSavedTab(Panel panel) {
        if (!legacyFiles.isEmpty()) panel.add(new LegacyFilesNotice(panel));
        List<Entry> visible = filtered();
        if (visible.isEmpty()) panel.add(new EmptyState(panel));
        else visible.forEach(entry -> panel.add(new CacheRow(panel, entry.key)));
    }

    private void addSettingsTab(Panel panel) {
        panel.add(new SectionHeader(panel, text("group.display")));
        setting(panel, "auto_show", "auto_show_tooltip", manager::isAutoShowResults, () -> manager.setAutoShowResults(!manager.isAutoShowResults()));
        setting(panel, "remember", "remember_tooltip", manager::isRememberStateConfigured,
                () -> manager.setRememberStateConfigured(!manager.isRememberStateConfigured()));
        panel.add(new SectionHeader(panel, text("group.buttons")));
        setting(panel, "button_tts", "tts_tooltip", BatchMenuSettings::showTts, () -> BatchMenuSettings.setShowTts(!BatchMenuSettings.showTts()));
        setting(panel, "button_translate", "single_tooltip", BatchMenuSettings::showTranslate,
                () -> BatchMenuSettings.setShowTranslate(!BatchMenuSettings.showTranslate()));
        setting(panel, "large_warning", "large_tooltip", BatchMenuSettings::warnLarge, () -> BatchMenuSettings.setWarnLarge(!BatchMenuSettings.warnLarge()));
        panel.add(new SectionHeader(panel, text("group.service")));
        panel.add(new Control(panel, Style.ROW, () -> text("service"), this::providerPicker)
                .value(() -> Component.literal(BatchMenuSettings.provider() + " ▼"), () -> FtbStyle.HEADER)
                .enabled(() -> !status.running()).height(14)
                .tooltip(() -> text("service"), () -> text(status.running() ? "start_locked" : "provider_tooltip")));
        panel.add(new Control(panel, Style.ROW, () -> text("all_settings"), () -> TranslatorConfigButton.openSettings(this))
                .value(() -> Component.literal("›"), () -> FtbStyle.HEADER).height(14)
                .tooltip(() -> text("all_settings"), () -> text("more_hint")));
    }

    private void setting(Panel panel, String label, String tooltip, BooleanSupplier value, Runnable toggle) {
        panel.add(new Control(panel, Style.ROW, () -> text(label), toggle)
                .value(() -> text(value.getAsBoolean() ? "on" : "off"), () -> value.getAsBoolean() ? FtbStyle.ON : FtbStyle.OFF)
                .height(14).tooltip(() -> text(label), () -> text(tooltip)));
    }

    @Override public void alignWidgets() {
        int pad = BatchMenuLayout.PAD;
        closeButton.setPosAndSize(width - 17, 2, 14, 14);
        displaySwitch.setPosAndSize(pad, layout.switchTop(), width - pad * 2, BatchMenuLayout.SWITCH);
        int tabWidth = (width - pad * 2 - 4) / 3;
        for (int i = 0; i < tabs.size(); i++) {
            int x = pad + i * (tabWidth + 2);
            tabs.get(i).setPosAndSize(x, layout.tabsTop(), i == tabs.size() - 1 ? width - pad - x : tabWidth, BatchMenuLayout.TABS);
        }
        boolean saved = tab == Tab.SAVED;
        int top = layout.contentTop(saved);
        content.setPosAndSize(pad, top, layout.contentWidth(), layout.contentHeight(saved));
        scrollBar.setPosAndSize(width - pad - BatchMenuLayout.SCROLLBAR, top, BatchMenuLayout.SCROLLBAR, content.height);
        if (saved) {
            int filterWidth = Math.min(110, (width - pad * 2) / 3);
            search.setPosAndSize(pad, layout.toolbarTop(), width - pad * 3 - filterWidth, BatchMenuLayout.TOOLBAR);
            filterButton.setPosAndSize(width - pad - filterWidth, layout.toolbarTop(), filterWidth, BatchMenuLayout.TOOLBAR);
            toggleAllBox.setPosAndSize(pad, layout.headerTop(), layout.contentWidth() - 18, BatchMenuLayout.HEADER);
            deleteAllButton.setPosAndSize(pad + layout.contentWidth() - 16, layout.headerTop(), 14, BatchMenuLayout.HEADER);
        }
        content.alignWidgets();
    }

    @Override public void drawBackground(GuiGraphicsExtractor graphics, Theme theme, int x, int y, int w, int h) {
        super.drawBackground(graphics, theme, x, y, w, h);
        FtbStyle.strip(graphics, x, y, w, BatchMenuLayout.TITLE, true);
        renderIcon(Icons.GLOBE, graphics, x + 4, y + 2, 13, 13);
        FtbStyle.text(graphics, theme, getTitle().copy().withStyle(ChatFormatting.BOLD), x + 21, FtbStyle.textY(y, BatchMenuLayout.TITLE),
                w - 42, theme.getContentColor(WidgetType.NORMAL));
        if (tab == Tab.SAVED) renderIcon(FtbStyle.separator(), graphics, x + 4, y + layout.headerTop() + BatchMenuLayout.HEADER, layout.contentWidth(), 1);
        int footer = y + layout.footerTop();
        FtbStyle.strip(graphics, x, footer, w, BatchMenuLayout.FOOTER, false);
        boolean noticeVisible = System.currentTimeMillis() < noticeUntil;
        FtbStyle.text(graphics, theme, noticeVisible ? notice : footerHint(), x + 5, FtbStyle.textY(footer, BatchMenuLayout.FOOTER),
                w - 10, noticeVisible ? FtbStyle.WARNING : FtbStyle.MUTED);
    }

    @Override public void drawForeground(GuiGraphicsExtractor graphics, Theme theme, int x, int y, int w, int h) {
        FtbStyle.frame(graphics, x, y, w, h);
        super.drawForeground(graphics, theme, x, y, w, h);
    }

    @Override public void addMouseOverText(TooltipList list) {
        super.addMouseOverText(list);
        if (System.currentTimeMillis() < noticeUntil && isMouseOver(getX(), getY() + layout.footerTop(), width, BatchMenuLayout.FOOTER)) {
            FtbStyle.tooltip(list, null, notice);
        }
    }

    private Component footerHint() {
        if (status.running() && tab != Tab.TRANSLATE) {
            return text("footer_running", status.processed(), status.total());
        }
        return switch (tab) {
            case TRANSLATE -> text("hint.translate");
            case SAVED -> text(entries.isEmpty() ? "hint.saved_empty" : "hint.saved");
            case SETTINGS -> text("saved_immediately");
        };
    }

    private Component tabLabel(Tab value) {
        return switch (value) {
            case TRANSLATE -> text("tab.translate");
            case SAVED -> entries.isEmpty() ? text("tab.saved") : text("tab.saved_count", entries.size());
            case SETTINGS -> text("tab.settings");
        };
    }

    private Component chapterLabel() {
        if (allChapters) return text("scope_all");
        return chapter == null ? text("choose_chapter") : chapter.getTitle();
    }

    private int labelWidth(Component... labels) {
        int widest = 0;
        for (Component label : labels) widest = Math.max(widest, getTheme().getStringWidth(label.getString()));
        return Math.min(layout.contentWidth() / 3, widest + 10);
    }

    // ---------------------------------------------------------------- actions

    private void switchTab(Tab value) {
        if (tab == value) return;
        tab = value;
        content = null;
        search = null;
        refreshWidgets();
    }

    private void refreshList() {
        double scroll = scrollBar.getValue();
        content.refreshWidgets();
        content.alignWidgets();
        scrollBar.setValue(Math.max(0, Math.min(scroll, scrollBar.getMaxValue())));
    }

    private List<Entry> filtered() {
        String query = searchText.toLowerCase(Locale.ROOT).trim();
        return entries.values().stream()
                .filter(entry -> filterLanguage.isEmpty() || entry.language.equals(filterLanguage))
                .filter(entry -> query.isEmpty() || entry.name.toLowerCase(Locale.ROOT).contains(query)
                        || entry.language.toLowerCase(Locale.ROOT).contains(query)).toList();
    }

    private void openFilter() {
        List<ContextMenuItem> items = new ArrayList<>();
        items.add(new ContextMenuItem(text("filter_all"), filterLanguage.isEmpty() ? Icons.ACCEPT : Icons.GLOBE, button -> setFilter("")));
        entries.values().stream().map(entry -> entry.language).distinct().sorted().forEach(language ->
                items.add(new ContextMenuItem(Component.literal(LanguageSelectorScreen.languageName(language) + " (" + language + ")"),
                        language.equals(filterLanguage) ? Icons.ACCEPT : Icons.GLOBE, button -> setFilter(language))));
        openContextMenu(new ContextMenu(this, items));
    }

    private void setFilter(String language) {
        filterLanguage = language;
        scrollBar.setValue(0);
        refreshList();
    }

    private void applySelection(Set<String> selection, boolean enable) {
        manager.setSelectedCachesForView(selection);
        manager.setBatchTranslationActive(enable && !selection.isEmpty());
        markViewChanged();
    }

    private void markViewChanged() {
        sourceFile.clearCachedData();
        selected = manager.getSelectedCachesForView();
        showingTranslations = manager.isBatchTranslationActive();
    }

    private void toggleView() {
        if (manager.isBatchTranslationActive()) {
            manager.setBatchTranslationActive(false);
            // An explicit switch to originals also stops automatically enabling future results.
            manager.setAutoShowResults(false);
            markViewChanged();
        } else {
            Set<String> choice = new LinkedHashSet<>(manager.getSelectedCachesForView());
            choice.retainAll(entries.keySet());
            if (choice.isEmpty()) choice = BatchCacheSelection.preferred(entries.keySet(), selected, targetLanguage());
            if (choice.isEmpty()) {
                notifyUser("no_translations");
                switchTab(Tab.TRANSLATE);
            } else {
                applySelection(choice, true);
            }
        }
    }

    private void toggleChapter(String key) {
        if (selected.contains(key) && !showingTranslations) {
            applySelection(new LinkedHashSet<>(selected), true);
            return;
        }
        Set<String> next = BatchCacheSelection.toggle(selected, key);
        applySelection(next, !next.isEmpty());
    }

    private boolean allFilteredSelected() {
        List<Entry> visible = filtered();
        return !visible.isEmpty() && visible.stream().allMatch(entry -> selected.contains(entry.key));
    }

    private void toggleAllFiltered() {
        if (allFilteredSelected() && showingTranslations) {
            Set<String> remaining = new LinkedHashSet<>(selected);
            filtered().forEach(entry -> remaining.remove(entry.key));
            applySelection(remaining, !remaining.isEmpty());
        } else {
            useFiltered();
        }
    }

    private void useFiltered() {
        Set<String> choice = BatchCacheSelection.preferred(filtered().stream().map(entry -> entry.key).toList(), selected, targetLanguage());
        Set<String> combined = new LinkedHashSet<>(selected);
        for (String key : choice) {
            var parsed = BatchCacheSelection.parse(key);
            combined.removeIf(existing -> {
                var other = BatchCacheSelection.parse(existing);
                return other == null || other.chapterId() == parsed.chapterId();
            });
        }
        combined.addAll(choice);
        applySelection(combined, true);
    }

    private void deleteCaches(List<String> keys) {
        if (status.running() || keys.isEmpty()) return;
        openYesNo(text("confirm_delete", keys.size()), text("confirm_delete_desc"), () -> {
            if (!hasWorld() || manager.getStatus().running()) return;
            keys.forEach(cache::removeChapter);
            Set<String> remaining = manager.getSelectedCachesForView();
            remaining.removeAll(keys);
            applySelection(remaining, manager.isBatchTranslationActive());
            updateData(true);
            notifyUser("deleted");
        });
    }

    private void start(boolean all) {
        if (!hasWorld() || manager.getStatus().running()) return;
        List<Long> quests = new ArrayList<>();
        List<Long> chapters = new ArrayList<>();
        if (all) {
            for (Chapter next : sourceFile.getAllChapters()) {
                if (next.getQuests().isEmpty()) continue;
                chapters.add(next.id);
                next.getQuests().forEach(quest -> quests.add(quest.id));
            }
        } else if (chapter != null) {
            chapters.add(chapter.id);
            chapter.getQuests().forEach(quest -> quests.add(quest.id));
        }
        if (quests.isEmpty()) { notifyUser("no_quests"); return; }
        String language = targetLanguage();
        if (startProblem(language) != null) { notice(startProblem(language)); return; }
        boolean replacesCache = chapters.stream().anyMatch(id -> cache.hasChapter(id, language));
        BatchTranslationStatus current = manager.getStatus();
        Runnable action = () -> {
            if (!hasWorld() || manager.getStatus().running()) return;
            if (startProblem(language) != null) { notice(startProblem(language)); return; }
            if (replacesCache) chapters.forEach(id -> cache.removeChapter(cache.makeKey(id, language)));
            manager.startBatch(language, quests);
            status = manager.getStatus();
            updateData(true);
        };
        if (replacesCache || current.canResume()) {
            Component description = text(replacesCache ? "confirm_restart_desc" : "confirm_discard_desc");
            if (replacesCache && current.canResume()) description = description.copy().append("\n\n").append(text("confirm_discard_desc"));
            openYesNo(text("confirm_start", quests.size(), LanguageSelectorScreen.languageName(language)), description, action);
        } else action.run();
    }

    private Component startProblem(String language) {
        if ("DEEPL".equals(BatchMenuSettings.provider()) && (com.fqt.fqtmod.SecretsConfig.getDeepLApiKey() == null
                || com.fqt.fqtmod.SecretsConfig.getDeepLApiKey().isBlank())) {
            return Component.translatable("ftbquesttransl.error.missing_api_desc");
        }
        if (!QuestTranslationManager.getInstance().getActiveProvider().supportsLanguage(language)) {
            return Component.translatable("ftbquesttransl.error.unsupported_desc");
        }
        return null;
    }

    private Component startHint() {
        if (status.running()) return text("start_locked");
        if (!allChapters && chapter == null) return text("no_chapter");
        Component problem = startProblem(targetLanguage());
        return problem == null ? text(allChapters ? "start_all_tooltip" : "start_chapter_tooltip") : problem;
    }

    private void pauseOrResume() {
        if (status.running()) {
            manager.stopBatch();
        } else {
            Component problem = startProblem(status.language());
            if (problem != null) { notice(problem); return; }
            manager.resumeBatch();
        }
        status = manager.getStatus();
    }

    private void retry() {
        Component problem = startProblem(status.language());
        if (problem != null) { notice(problem); return; }
        manager.retryFailed();
        status = manager.getStatus();
    }

    private void cancel() {
        openYesNo(text("confirm_cancel"), text("confirm_cancel_desc"), () -> {
            if (!hasWorld()) return;
            manager.cancelBatch();
            status = manager.getStatus();
        });
    }

    private void returnToQuests() {
        if (!hasWorld()) { closeGui(false); return; }
        sourceFile.clearCachedData();
        previousScreen.refreshWidgets();
        previousScreen.openGui();
    }

    private void languagePicker() {
        if (status.running()) return;
        new LanguageSelectorScreen(this, BatchMenuSettings::setLanguage, true).openGui();
    }

    private void chapterPicker() {
        if (!hasWorld() || status.running()) return;
        new ChapterSelectorScreen(this, sourceFile, chapter, allChapters, selectedChapter -> {
            allChapters = selectedChapter == null;
            if (selectedChapter != null) chapter = selectedChapter;
        }).openGui();
    }

    private void providerPicker() {
        List<ContextMenuItem> items = new ArrayList<>();
        for (String provider : List.of("AUTO", "GOOGLE", "MYMEMORY", "DEEPL")) {
            items.add(new ContextMenuItem(Component.literal(provider), provider.equals(BatchMenuSettings.provider()) ? Icons.ACCEPT : Icons.GLOBE,
                    button -> BatchMenuSettings.setProvider(provider)));
        }
        openContextMenu(new ContextMenu(this, items));
    }

    private int plannedQuestCount() {
        return allChapters ? sourceFile.getAllChapters().stream().mapToInt(next -> next.getQuests().size()).sum()
                : chapter == null ? 0 : chapter.getQuests().size();
    }

    private String targetLanguage() { return QuestTranslationManager.getInstance().getTargetLanguage(); }
    private void notifyUser(String key) { notice(text(key)); }
    private void notice(Component message) { notice = message; noticeUntil = System.currentTimeMillis() + 7000; }
    private static Component text(String key, Object... arguments) {
        return Component.translatable("ftbquesttransl.batch.menu." + key, arguments);
    }

    // ---------------------------------------------------------------- widgets drawn with the FTB theme

    private enum Style { BUTTON, PRIMARY, TAB, DROPDOWN, SWITCH, CHECK, ROW, ICON }

    /** One clickable control; its look follows the active quest book theme. */
    private static final class Control extends Button {
        private final Style style;
        private final Supplier<Component> label;
        private final Runnable action;
        private Supplier<Component> tooltipTitle = Component::empty, tooltipText;
        private BooleanSupplier enabled = () -> true, checked = () -> false, active = () -> true;
        private Supplier<Icon<?>> icon;
        private Supplier<Component> value;
        private Supplier<Color4I> valueColor = () -> FtbStyle.MUTED;
        private Icon<?> dimmedSource, dimmed;

        Control(Panel parent, Style style, Supplier<Component> label, Runnable action) {
            super(parent, Component.empty(), Icon.empty());
            this.style = style;
            this.label = label;
            this.action = action;
            setHeight(ROW);
        }

        Control enabled(BooleanSupplier value) { enabled = value; return this; }
        Control checked(BooleanSupplier value) { checked = value; return this; }
        /** A ticked box stays grey while its setting has no visible effect. */
        Control active(BooleanSupplier value) { active = value; return this; }
        Control icon(Icon<?> value) { icon = () -> value; return this; }
        Control icon(Supplier<Icon<?>> value) { icon = value; return this; }
        Control height(int value) { setHeight(value); return this; }
        Control value(Supplier<Component> text, Supplier<Color4I> color) { value = text; valueColor = color; return this; }
        Control tooltip(Supplier<Component> title, Supplier<Component> text) { tooltipTitle = title; tooltipText = text; return this; }

        @Override public Component getTitle() { return label.get(); }
        @Override public boolean isEnabled() { return enabled.getAsBoolean(); }
        @Override public WidgetType getWidgetType() { return isEnabled() ? WidgetType.mouseOver(isMouseOver()) : WidgetType.DISABLED; }
        // Disabled controls still explain why they are disabled.
        @Override public boolean shouldAddMouseOverText() { return isMouseOver(); }
        @Override public void addMouseOverText(TooltipList list) {
            FtbStyle.tooltip(list, tooltipTitle.get(), tooltipText == null ? null : tooltipText.get());
        }
        @Override public void onClicked(MouseButton button) {
            if (!button.isLeft() || !isEnabled()) return;
            playClickSound();
            action.run();
        }

        @Override public void draw(GuiGraphicsExtractor g, Theme theme, int x, int y, int w, int h) {
            boolean on = isEnabled(), hovered = on && isMouseOver(), isChecked = checked.getAsBoolean();
            WidgetType type = !on ? WidgetType.DISABLED : WidgetType.mouseOver(hovered);
            Color4I color = theme.getContentColor(type);
            Component title = label.get();
            Icon<?> currentIcon = icon == null ? null : icon.get();
            int textY = FtbStyle.textY(y, h);
            switch (style) {
                case ICON -> {
                    if (hovered) FtbStyle.hover(g, x, y, w, h);
                    int size = Math.max(4, Math.min(12, Math.min(w, h) - 2));
                    if (currentIcon != null) renderIcon(iconFor(currentIcon, on), g, x + (w - size) / 2, y + (h - size) / 2, size, size);
                }
                case TAB -> {
                    if (isChecked) {
                        renderIcon(FtbStyle.shade(), g, x, y, w, h);
                        renderIcon(Color4I.WHITE.withAlpha(40), g, x, y, w, h);
                        renderIcon(Color4I.WHITE.withAlpha(170), g, x, y + h - 1, w, 1);
                        color = theme.getContentColor(WidgetType.NORMAL);
                    } else {
                        theme.drawButton(g, x, y, w, h, type);
                        if (!hovered) color = FtbStyle.MUTED;
                    }
                    FtbStyle.textCentered(g, theme, title, x + 2, textY, w - 4, color);
                }
                case PRIMARY -> {
                    theme.drawButton(g, x, y, w, h, type);
                    if (on) renderIcon(FtbStyle.ON.withAlpha(hovered ? 170 : 120), g, x + 1, y + 1, w - 2, h - 2);
                    FtbStyle.textCentered(g, theme, title, x + 4, textY, w - 8, on ? Color4I.WHITE : color);
                }
                case BUTTON -> {
                    theme.drawButton(g, x, y, w, h, type);
                    FtbStyle.textCentered(g, theme, title, x + 3, textY, w - 6, color);
                }
                case DROPDOWN -> {
                    theme.drawButton(g, x, y, w, h, type);
                    int left = x + 4;
                    if (currentIcon != null) {
                        renderIcon(iconFor(currentIcon, on), g, left, y + (h - 12) / 2, 12, 12);
                        left += 16;
                    }
                    int right = x + w - 4 - FtbStyle.textRight(g, theme, Component.literal("▼"), x + w - 4, textY, 10, FtbStyle.MUTED) - 5;
                    if (value != null) right -= FtbStyle.textRight(g, theme, value.get(), right, textY, (right - left) / 3, FtbStyle.MUTED) + 6;
                    FtbStyle.text(g, theme, title, left, textY, right - left, color);
                }
                case SWITCH -> {
                    theme.drawButton(g, x, y, w, h, type);
                    if (isChecked) renderIcon(FtbStyle.ON.withAlpha(hovered ? 70 : 45), g, x + 1, y + 1, w - 2, h - 2);
                    if (currentIcon != null) renderIcon(currentIcon, g, x + 4, y + (h - 12) / 2, 12, 12);
                    int valueWidth = value == null ? 0 : FtbStyle.textRight(g, theme, value.get().copy().withStyle(ChatFormatting.BOLD),
                            x + w - 6, textY, w / 3, valueColor.get()) + 8;
                    FtbStyle.text(g, theme, title, x + 20, textY, w - 26 - valueWidth, color);
                }
                case CHECK -> {
                    if (hovered) FtbStyle.hover(g, x, y, w, h);
                    FtbStyle.checkbox(g, x + 2, y + (h - 10) / 2, 10, isChecked, on && active.getAsBoolean());
                    FtbStyle.text(g, theme, title, x + 16, textY, w - 18, color);
                }
                case ROW -> {
                    if (hovered) FtbStyle.hover(g, x, y, w, h);
                    int valueWidth = value == null ? 0 : FtbStyle.textRight(g, theme, value.get(), x + w - 4, textY, w / 3,
                            on ? valueColor.get() : FtbStyle.MUTED) + 8;
                    FtbStyle.text(g, theme, title, x + 4, textY, w - 8 - valueWidth, color);
                }
            }
        }

        private Icon<?> iconFor(Icon<?> source, boolean enabled) {
            if (enabled) return source;
            if (dimmedSource != source) {
                dimmedSource = source;
                dimmed = source.withTint(Color4I.GRAY.withAlpha(150));
            }
            return dimmed;
        }
    }

    /** "Label   [control]" form row; labels share one column so the controls line up. */
    private static final class FieldRow extends Panel {
        private final int labelWidth;
        private final Supplier<Component> label;
        private final Function<Panel, Control> factory;
        private Control control;

        FieldRow(Panel parent, int labelWidth, Supplier<Component> label, Function<Panel, Control> factory) {
            super(parent);
            this.labelWidth = labelWidth;
            this.label = label;
            this.factory = factory;
            setHeight(ROW);
        }

        @Override public void addWidgets() {
            control = factory.apply(this);
            add(control);
        }
        @Override public void alignWidgets() { control.setPosAndSize(labelWidth, 0, width - labelWidth, height); }
        @Override public void drawBackground(GuiGraphicsExtractor g, Theme theme, int x, int y, int w, int h) {
            FtbStyle.text(g, theme, label.get(), x + 2, FtbStyle.textY(y, h), labelWidth - 6, theme.getContentColor(WidgetType.NORMAL));
        }
    }

    /** Yellow group title, as in FTB config screens. */
    private static final class SectionHeader extends Widget {
        private final Component label;
        SectionHeader(Panel parent, Component label) { super(parent); this.label = label; setHeight(14); }
        @Override public void draw(GuiGraphicsExtractor g, Theme theme, int x, int y, int w, int h) {
            int textWidth = FtbStyle.text(g, theme, label, x + 2, y + 5, w - 4, FtbStyle.HEADER);
            if (w - textWidth - 10 > 0) renderIcon(FtbStyle.separator(), g, x + textWidth + 8, y + 9, w - textWidth - 10, 1);
        }
    }

    private final class ProgressBlock extends Panel {
        private final List<Control> actions = new ArrayList<>();

        ProgressBlock(Panel parent) {
            super(parent);
            setHeight(switch (status.phase()) { case RUNNING, PAUSED, COMPLETED_WITH_ERRORS -> 64; default -> 44; });
        }

        @Override public void addWidgets() {
            actions.clear();
            switch (status.phase()) {
                case RUNNING, PAUSED -> {
                    action(() -> text(status.running() ? "pause" : "resume"), TranslatorBatchConfigScreen.this::pauseOrResume, "pause_tooltip");
                    action(() -> text("cancel"), TranslatorBatchConfigScreen.this::cancel, "cancel_tooltip");
                }
                case COMPLETED_WITH_ERRORS -> action(() -> text("retry"), TranslatorBatchConfigScreen.this::retry, "retry_tooltip");
                default -> {}
            }
        }

        private void action(Supplier<Component> label, Runnable run, String tooltip) {
            Control button = new Control(this, Style.BUTTON, label, run).tooltip(label, () -> text(tooltip));
            actions.add(button);
            add(button);
        }

        @Override public void alignWidgets() {
            if (actions.isEmpty()) return;
            int buttonWidth = Math.min(110, (width - (actions.size() - 1) * GAP) / actions.size());
            for (int i = 0; i < actions.size(); i++) actions.get(i).setPosAndSize(i * (buttonWidth + GAP), height - ROW, buttonWidth, ROW);
        }

        @Override public void drawBackground(GuiGraphicsExtractor g, Theme theme, int x, int y, int w, int h) {
            Color4I phaseColor = switch (status.phase()) {
                case COMPLETED -> FtbStyle.ON;
                case COMPLETED_WITH_ERRORS -> FtbStyle.OFF;
                case PAUSED -> FtbStyle.WARNING;
                default -> theme.getContentColor(WidgetType.NORMAL);
            };
            int percent = (int) Math.floor(status.fraction() * 100);
            int right = FtbStyle.textRight(g, theme, Component.literal(status.processed() + "/" + status.total() + " · " + percent + "%"),
                    x + w - 2, y + 1, w / 2, FtbStyle.MUTED);
            FtbStyle.text(g, theme, text("status." + status.phase().name().toLowerCase(Locale.ROOT)), x + 2, y + 1, w - right - 10, phaseColor);
            FtbStyle.progress(g, x, y + 12, w, 7, status.fraction(), status.failed() > 0 ? FtbStyle.WARNING : FtbStyle.ON);
            FtbStyle.text(g, theme, text("counts", status.successful(), status.failed(), status.pending()), x + 2, y + 23, w - 4, FtbStyle.MUTED);
            FtbStyle.text(g, theme, detailLine(), x + 2, y + 34, w - 4, FtbStyle.MUTED);
        }

        private Component detailLine() {
            var object = !status.running() || sourceFile == null || status.currentQuestId() == 0 ? null : sourceFile.get(status.currentQuestId());
            if (object instanceof Quest quest) return text("current_quest", quest.getTitle().getString());
            return text("job_language", LanguageSelectorScreen.languageName(status.language()), status.provider());
        }
    }

    /** One saved chapter translation: click the row to show or hide it, the bin deletes it. */
    private final class CacheRow extends Panel {
        private final String key;
        private Control trash;

        CacheRow(Panel parent, String key) {
            super(parent);
            this.key = key;
            setHeight(18);
        }

        @Override public void addWidgets() {
            trash = new Control(this, Style.ICON, Component::empty, () -> deleteCaches(List.of(key)))
                    .icon(Icons.BIN).enabled(() -> !status.running())
                    .tooltip(() -> text("delete"), () -> text(status.running() ? "delete_locked" : "delete_one"));
            add(trash);
        }

        @Override public void alignWidgets() { trash.setPosAndSize(width - 16, 2, 14, 14); }

        private boolean overRow() { return isMouseOver() && (trash == null || !trash.isMouseOver()); }

        @Override public boolean mousePressed(MouseButton button) {
            if (super.mousePressed(button)) return true;
            if (!button.isLeft() || !overRow() || !entries.containsKey(key)) return false;
            playClickSound();
            toggleChapter(key);
            return true;
        }

        @Override public void drawBackground(GuiGraphicsExtractor g, Theme theme, int x, int y, int w, int h) {
            Entry entry = entries.get(key);
            if (entry == null) return;
            boolean hovered = overRow(), isSelected = selected.contains(key);
            if (hovered) FtbStyle.hover(g, x, y, w, h);
            else if (isSelected && showingTranslations) renderIcon(FtbStyle.ON.withAlpha(30), g, x, y, w, h);
            FtbStyle.checkbox(g, x + 2, y + 4, 10, isSelected, showingTranslations);
            renderIcon(entry.icon, g, x + 16, y + 1, 16, 16);
            int textY = FtbStyle.textY(y, h);
            Color4I countColor = entry.count >= entry.total ? FtbStyle.ON : FtbStyle.WARNING;
            int right = x + w - 20;
            right -= FtbStyle.textRight(g, theme, Component.literal(entry.count + "/" + entry.total), right, textY, 50, countColor) + 6;
            right -= FtbStyle.textRight(g, theme, Component.literal(entry.language.toUpperCase(Locale.ROOT)), right, textY, 40, FtbStyle.MUTED) + 6;
            FtbStyle.text(g, theme, Component.literal(entry.name), x + 36, textY, right - x - 36,
                    theme.getContentColor(WidgetType.mouseOver(hovered)));
        }

        @Override public void addMouseOverText(TooltipList list) {
            if (!overRow()) {
                super.addMouseOverText(list);
                return;
            }
            Entry entry = entries.get(key);
            if (entry == null) return;
            list.add(Component.literal(entry.name));
            list.add(text("row_language", LanguageSelectorScreen.languageName(entry.language), entry.language).copy().withStyle(ChatFormatting.GRAY));
            list.add(text("row_quests", entry.count, entry.total).copy().withStyle(ChatFormatting.GRAY));
            FtbStyle.tooltip(list, null, text(!selected.contains(key) ? "row_show" : showingTranslations ? "row_hide" : "row_display_off"));
        }
    }

    private final class LegacyFilesNotice extends Widget {
        LegacyFilesNotice(Panel parent) { super(parent); setHeight(24); }

        @Override public void draw(GuiGraphicsExtractor g, Theme theme, int x, int y, int w, int h) {
            renderIcon(FtbStyle.WARNING.withAlpha(25), g, x, y, w, h);
            renderIcon(Icons.INFO, g, x + 2, y + 6, 12, 12);
            FtbStyle.text(g, theme, text("legacy_title", legacyFiles.size()), x + 18, y + 3, w - 20, FtbStyle.WARNING);
            FtbStyle.text(g, theme, text("legacy_hint"), x + 18, y + 14, w - 20, FtbStyle.MUTED);
        }

        @Override public void addMouseOverText(TooltipList list) {
            if (!isMouseOver()) return;
            FtbStyle.tooltip(list, text("legacy_title", legacyFiles.size()), text("legacy_kept"));
            legacyFiles.forEach(name -> list.add(Component.literal("config/" + name).withStyle(ChatFormatting.DARK_GRAY)));
        }
    }

    private final class EmptyState extends Widget {
        EmptyState(Panel parent) { super(parent); setHeight(40); }

        @Override public void draw(GuiGraphicsExtractor g, Theme theme, int x, int y, int w, int h) {
            FtbStyle.textCentered(g, theme, text(entries.isEmpty() ? "empty" : "no_matches"), x, y + 10, w, theme.getContentColor(WidgetType.NORMAL));
            FtbStyle.textCentered(g, theme, text(entries.isEmpty() ? "empty_hint" : "search_hint"), x, y + 24, w, FtbStyle.MUTED);
        }
    }
}
