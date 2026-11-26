package com.fqt.fqtmod.client.ui;

import static dev.ftb.mods.ftblibrary.client.icon.IconHelper.renderIcon;

import dev.ftb.mods.ftblibrary.icon.Color4I;
import dev.ftb.mods.ftblibrary.icon.Icon;
import dev.ftb.mods.ftblibrary.icon.Icons;
import dev.ftb.mods.ftblibrary.client.gui.GuiHelper;
import dev.ftb.mods.ftblibrary.client.gui.theme.Theme;
import dev.ftb.mods.ftblibrary.util.TooltipList;
import dev.ftb.mods.ftbquests.quest.theme.property.ThemeProperties;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;

/**
 * TFQ menus are drawn with the quest book's own theme properties, so a quest pack's
 * custom FTB Quests theme restyles them together with the rest of the book.
 */
final class FtbStyle {
    /** FTB Library's boolean config colours (Tristate TRUE / FALSE). */
    static final Color4I ON = Color4I.rgb(0x33AA33);
    static final Color4I OFF = Color4I.rgb(0xD52834);
    /** FTB Library's config group header colour. */
    static final Color4I HEADER = Color4I.rgb(0xFFFF55);
    static final Color4I MUTED = Color4I.rgb(0xA0A0A0);
    static final Color4I WARNING = Color4I.rgb(0xFFAA00);
    private static final int TOOLTIP_WIDTH = 190;

    private FtbStyle() {}

    static Color4I border() { return ThemeProperties.WIDGET_BORDER.get(); }
    static Color4I shade() { return ThemeProperties.WIDGET_BACKGROUND.get(); }
    static Color4I separator() { return Color4I.WHITE.withAlpha(40); }

    /** The quest book window's 1px outline. */
    static void frame(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        GuiHelper.drawHollowRect(g, x, y, w, h, border(), false);
    }

    /** Title or footer strip, like the top and bottom panels of FTB config screens. */
    static void strip(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean lineBelow) {
        renderIcon(shade(), g, x, y, w, h);
        renderIcon(border(), g, x, lineBelow ? y + h - 1 : y, w, 1);
    }

    static void hover(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        renderIcon(Color4I.WHITE.withAlpha(33), g, x, y, w, h);
    }

    /** A checked box shows FTB's green tick; a ticked but inactive box shows the grey tick. */
    static void checkbox(GuiGraphicsExtractor g, int x, int y, int size, boolean checked, boolean active) {
        renderIcon(shade(), g, x, y, size, size);
        GuiHelper.drawHollowRect(g, x, y, size, size, Color4I.WHITE.withAlpha(90), false);
        if (checked) {
            Icon<?> tick = active ? Icons.ACCEPT : Icons.ACCEPT_GRAY;
            renderIcon(tick, g, x + 1, y + 1, size - 2, size - 2);
        }
    }

    static void progress(GuiGraphicsExtractor g, int x, int y, int w, int h, double fraction, Color4I fill) {
        renderIcon(shade(), g, x, y, w, h);
        int inner = (int) Math.round(Math.max(0D, Math.min(1D, fraction)) * (w - 2));
        if (inner > 0) renderIcon(fill, g, x + 1, y + 1, inner, h - 2);
        GuiHelper.drawHollowRect(g, x, y, w, h, Color4I.WHITE.withAlpha(60), false);
    }

    /** Vertical text offset that centres the Minecraft font in a row of the given height. */
    static int textY(int y, int h) { return y + (h - 7) / 2; }

    /** Shortens text to the width with an ellipsis, keeping its style (e.g. bold). */
    static Component fit(Theme theme, Component text, int width) {
        if (width <= 0) return Component.empty();
        if (theme.getStringWidth(text) <= width) return text;
        Component ellipsis = Component.literal("…").withStyle(text.getStyle());
        String value = text.getString();
        int end = theme.trimStringToWidth(value, width).length();
        while (end > 0 && theme.getStringWidth(Component.literal(value.substring(0, end)).withStyle(text.getStyle()))
                + theme.getStringWidth(ellipsis) > width) end--;
        return Component.literal(value.substring(0, end) + "…").withStyle(text.getStyle());
    }

    static int text(GuiGraphicsExtractor g, Theme theme, Component text, int x, int y, int width, Color4I color) {
        Component value = fit(theme, text, width);
        theme.drawString(g, value, x, y, color, 0);
        return theme.getStringWidth(value);
    }

    static int textRight(GuiGraphicsExtractor g, Theme theme, Component text, int right, int y, int width, Color4I color) {
        Component value = fit(theme, text, width);
        int w = theme.getStringWidth(value);
        theme.drawString(g, value, right - w, y, color, 0);
        return w;
    }

    static void textCentered(GuiGraphicsExtractor g, Theme theme, Component text, int x, int y, int width, Color4I color) {
        Component value = fit(theme, text, width);
        theme.drawString(g, value, x + (width - theme.getStringWidth(value)) / 2, y, color, 0);
    }

    /** Vanilla tooltips never wrap, so long hints are split like FTB config descriptions. */
    static void tooltip(TooltipList list, Component title, Component description) {
        if (title != null && !title.getString().isEmpty()) list.add(title);
        if (description == null || description.getString().isEmpty()) return;
        for (String paragraph : description.getString().split("\n")) {
            for (FormattedText line : Minecraft.getInstance().font.getSplitter()
                    .splitLines(paragraph, TOOLTIP_WIDTH, Style.EMPTY)) {
                list.add(Component.literal(line.getString()).withStyle(ChatFormatting.GRAY));
            }
        }
    }
}
