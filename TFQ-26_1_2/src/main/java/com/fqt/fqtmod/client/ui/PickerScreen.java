package com.fqt.fqtmod.client.ui;

import static dev.ftb.mods.ftblibrary.client.icon.IconHelper.renderIcon;

import dev.ftb.mods.ftblibrary.icon.Color4I;
import dev.ftb.mods.ftblibrary.icon.Icon;
import dev.ftb.mods.ftblibrary.icon.Icons;
import dev.ftb.mods.ftblibrary.client.gui.WidgetType;
import dev.ftb.mods.ftblibrary.client.gui.theme.Theme;
import dev.ftb.mods.ftblibrary.client.gui.widget.*;
import dev.ftb.mods.ftblibrary.client.gui.input.Key;
import dev.ftb.mods.ftblibrary.client.gui.input.MouseButton;
import dev.ftb.mods.ftblibrary.util.TooltipList;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/** Searchable single-choice list drawn with the quest book's theme. Choosing a row returns to the parent screen. */
abstract class PickerScreen extends BaseScreen {
    private static final int TITLE = 18;
    private static final int ROW = 18;
    protected final BaseScreen parent;
    private TextBox search;
    private Panel list;
    private PanelScrollBar scroll;
    private String query = "";

    PickerScreen(BaseScreen parent) { this.parent = parent; }

    protected abstract Component searchHint();
    /** Adds one {@link Row} per choice that matches the lower-case query. */
    protected abstract void addRows(Panel list, String query);

    protected static boolean matches(String query, String... values) {
        if (query.isEmpty()) return true;
        for (String value : values) if (value != null && value.toLowerCase(Locale.ROOT).contains(query)) return true;
        return false;
    }

    @Override public Theme getTheme() { return parent.getTheme(); }
    @Override public boolean onInit() {
        setSize(Math.max(160, Math.min(300, getWindow().getGuiScaledWidth() - 16)),
                Math.max(140, Math.min(250, getWindow().getGuiScaledHeight() - 16)));
        return true;
    }
    @Override public boolean shouldCloseOnEsc() { return false; }
    @Override public boolean onClosedByKey(Key key) {
        if (!key.escOrInventory()) return false;
        returnToParent();
        return true;
    }
    @Override public void onBack() { returnToParent(); }

    protected void returnToParent() {
        closeGui(false);
        parent.openGui();
    }

    @Override public void addWidgets() {
        SimpleButton back = new SimpleButton(this, Component.translatable("ftbquesttransl.batch.menu.back_menu"), Icons.LEFT,
                (button, mouse) -> returnToParent()) {
            @Override public void draw(GuiGraphicsExtractor g, Theme theme, int x, int y, int w, int h) {
                if (isMouseOver()) FtbStyle.hover(g, x, y, w, h);
                renderIcon(Icons.LEFT, g, x + 1, y + 1, w - 2, h - 2);
            }
        };
        back.setPosAndSize(2, 2, 14, 14);
        add(back);
        search = new TextBox(this) {
            @Override public void onTextChanged() {
                query = getText().trim().toLowerCase(Locale.ROOT);
                if (list != null) list.refreshWidgets();
                if (scroll != null) scroll.setValue(0);
            }
        };
        search.ghostText = searchHint().getString();
        search.setMaxLength(128);
        search.setText(query, false);
        search.setPosAndSize(4, TITLE + 4, width - 8, 16);
        add(search);
        list = new Panel(this) {
            @Override public void addWidgets() { addRows(this, query); }
            @Override public void alignWidgets() {
                int y = 0;
                for (Widget widget : getWidgets()) {
                    widget.setPosAndSize(0, y, width, ROW);
                    y += ROW + 1;
                }
            }
        };
        list.setOnlyRenderWidgetsInside(true);
        list.setOnlyInteractWithWidgetsInside(true);
        int top = TITLE + 24;
        list.setPosAndSize(4, top, width - 18, Math.max(8, height - top - 4));
        add(list);
        scroll = new PanelScrollBar(this, list);
        scroll.setScrollStep(ROW + 1);
        scroll.setPosAndSize(width - 12, top, 8, list.height);
        add(scroll);
    }

    @Override public void alignWidgets() { list.alignWidgets(); }

    @Override public void drawBackground(GuiGraphicsExtractor g, Theme theme, int x, int y, int w, int h) {
        super.drawBackground(g, theme, x, y, w, h);
        FtbStyle.strip(g, x, y, w, TITLE, true);
        FtbStyle.text(g, theme, getTitle().copy().withStyle(ChatFormatting.BOLD), x + 20, FtbStyle.textY(y, TITLE), w - 24,
                theme.getContentColor(WidgetType.NORMAL));
    }

    @Override public void drawForeground(GuiGraphicsExtractor g, Theme theme, int x, int y, int w, int h) {
        FtbStyle.frame(g, x, y, w, h);
        super.drawForeground(g, theme, x, y, w, h);
    }

    /** Icon, name and a grey hint on the right; the current choice is ticked. */
    protected final class Row extends Button {
        private final Component name;
        private final Component hint;
        private final boolean current;
        private final Runnable choose;

        Row(Panel list, Icon<?> icon, Component name, Component hint, boolean current, Runnable choose) {
            super(list, name, icon);
            this.name = name;
            this.hint = hint;
            this.current = current;
            this.choose = choose;
        }

        @Override public void onClicked(MouseButton button) {
            if (!button.isLeft()) return;
            playClickSound();
            choose.run();
            returnToParent();
        }

        @Override public void addMouseOverText(TooltipList tooltip) { tooltip.add(name); }

        @Override public void draw(GuiGraphicsExtractor g, Theme theme, int x, int y, int w, int h) {
            boolean hovered = isMouseOver();
            if (hovered) FtbStyle.hover(g, x, y, w, h);
            else if (current) renderIcon(FtbStyle.ON.withAlpha(30), g, x, y, w, h);
            renderIcon(icon, g, x + 2, y + 1, 16, 16);
            int textY = FtbStyle.textY(y, h);
            int right = x + w - 4;
            if (current) {
                renderIcon(Icons.ACCEPT, g, right - 10, y + (h - 10) / 2, 10, 10);
                right -= 14;
            }
            right -= FtbStyle.textRight(g, theme, hint, right, textY, w / 3, FtbStyle.MUTED) + 6;
            Color4I color = current && !hovered ? FtbStyle.HEADER : theme.getContentColor(WidgetType.mouseOver(hovered));
            FtbStyle.text(g, theme, name, x + 22, textY, right - x - 22, color);
        }
    }
}
