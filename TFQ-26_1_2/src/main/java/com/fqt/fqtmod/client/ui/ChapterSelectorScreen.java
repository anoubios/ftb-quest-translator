package com.fqt.fqtmod.client.ui;

import dev.ftb.mods.ftblibrary.icon.Icons;
import dev.ftb.mods.ftblibrary.client.gui.widget.BaseScreen;
import dev.ftb.mods.ftblibrary.client.gui.widget.Panel;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import dev.ftb.mods.ftbquests.quest.Chapter;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/** Chapter picker; the first row means "all chapters" and is reported as {@code null}. Choosing never starts translation. */
public final class ChapterSelectorScreen extends PickerScreen {
    private final ClientQuestFile file;
    private final Chapter selected;
    private final boolean allSelected;
    private final Consumer<Chapter> onSelect;

    public ChapterSelectorScreen(BaseScreen parent, ClientQuestFile file, Chapter selected, boolean allSelected, Consumer<Chapter> onSelect) {
        super(parent);
        this.file = file;
        this.selected = selected;
        this.allSelected = allSelected;
        this.onSelect = onSelect;
    }

    @Override public Component getTitle() { return text("chapter_picker_title"); }
    @Override protected Component searchHint() { return text("chapter_search"); }

    @Override protected void addRows(Panel list, String query) {
        Component all = text("scope_all");
        if (matches(query, all.getString())) {
            int total = file.getAllChapters().stream().mapToInt(chapter -> chapter.getQuests().size()).sum();
            list.add(new Row(list, Icons.BOOK, all, text("quest_count", total), allSelected, () -> onSelect.accept(null)));
        }
        file.getAllChapters().stream().filter(chapter -> !chapter.getQuests().isEmpty())
                .filter(chapter -> matches(query, chapter.getTitle().getString()))
                .forEach(chapter -> list.add(new Row(list, chapter.getIcon(), chapter.getTitle(),
                        text("quest_count", chapter.getQuests().size()), !allSelected && chapter == selected, () -> onSelect.accept(chapter))));
    }

    private static Component text(String key, Object... arguments) {
        return Component.translatable("ftbquesttransl.batch.menu." + key, arguments);
    }
}
