package com.fqt.fqtmod.client.ui;

import dev.ftb.mods.ftblibrary.icon.Icons;
import dev.ftb.mods.ftblibrary.ui.Panel;
import dev.ftb.mods.ftblibrary.ui.input.MouseButton;
import dev.ftb.mods.ftbquests.client.gui.quests.QuestScreen;
import dev.ftb.mods.ftbquests.client.gui.quests.TabButton;
import dev.ftb.mods.ftbquests.quest.Chapter;
import net.minecraft.network.chat.Component;

import java.lang.reflect.Field;

public class TranslatorBatchConfigButton extends TabButton {
    public TranslatorBatchConfigButton(Panel panel) {
        super(panel, Component.translatable("ftbquesttransl.batch.title"), Icons.GLOBE);
    }

    public static Chapter getSelectedChapter(QuestScreen screen) {
        try {
            for (Field field : screen.getClass().getDeclaredFields()) {
                if (Chapter.class.isAssignableFrom(field.getType())) {
                    field.setAccessible(true);
                    return (Chapter) field.get(screen);
                }
            }
        } catch (ReflectiveOperationException ignored) {
            // All-chapter translation remains available if no chapter field is exposed.
        }
        return null;
    }

    @Override
    public void onClicked(MouseButton button) {
        if (button.isLeft() && getGui() instanceof QuestScreen screen) {
            playClickSound();
            new TranslatorBatchConfigScreen(screen, getSelectedChapter(screen)).openGui();
        }
    }

    @Override
    public void draw(net.minecraft.client.gui.GuiGraphics graphics, dev.ftb.mods.ftblibrary.ui.Theme theme, int x, int y, int w, int h) {
        super.draw(graphics, theme, x, y, w, h);
        if (com.fqt.fqtmod.translation.BatchTranslationManager.getInstance().isBatchTranslationActive()) {
            Icons.ACCEPT.draw(graphics, x + w - 8, y + h - 8, 8, 8);
        } else {
            Icons.SETTINGS.draw(graphics, x + w - 8, y + h - 8, 8, 8);
        }
    }
}
