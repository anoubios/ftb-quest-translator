package com.fqt.fqtmod.client.ui;

import static dev.ftb.mods.ftblibrary.client.icon.IconHelper.renderIcon;

import dev.ftb.mods.ftblibrary.icon.Icons;
import dev.ftb.mods.ftblibrary.client.gui.widget.Panel;
import dev.ftb.mods.ftblibrary.client.gui.input.MouseButton;
import dev.ftb.mods.ftbquests.client.gui.quests.QuestScreen;
import dev.ftb.mods.ftbquests.client.gui.quests.TabButton;
import dev.ftb.mods.ftbquests.quest.Chapter;
import net.minecraft.network.chat.Component;

public class TranslatorBatchConfigButton extends TabButton {
    public TranslatorBatchConfigButton(Panel panel) {
        super(panel, Component.translatable("ftbquesttransl.batch.title"), Icons.GLOBE);
    }

    public static Chapter getSelectedChapter(QuestScreen screen) {
        return screen.getSelectedChapter().orElse(null);
    }

    @Override
    public void onClicked(MouseButton button) {
        if (button.isLeft() && getGui() instanceof QuestScreen screen) {
            playClickSound();
            new TranslatorBatchConfigScreen(screen, getSelectedChapter(screen)).openGui();
        }
    }

    @Override
    public void draw(net.minecraft.client.gui.GuiGraphicsExtractor graphics, dev.ftb.mods.ftblibrary.client.gui.theme.Theme theme, int x, int y, int w, int h) {
        super.draw(graphics, theme, x, y, w, h);
        if (com.fqt.fqtmod.translation.BatchTranslationManager.getInstance().isBatchTranslationActive()) {
            renderIcon(Icons.ACCEPT, graphics, x + w - 8, y + h - 8, 8, 8);
        } else {
            renderIcon(Icons.SETTINGS, graphics, x + w - 8, y + h - 8, 8, 8);
        }
    }
}
