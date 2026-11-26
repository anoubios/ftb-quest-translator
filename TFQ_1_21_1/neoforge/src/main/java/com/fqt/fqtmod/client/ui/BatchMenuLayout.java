package com.fqt.fqtmod.client.ui;

/** GUI pixels, independent of the game's physical resolution or scale setting. */
public record BatchMenuLayout(int width, int height) {
    public static final int PAD = 4;
    public static final int TITLE = 18;
    public static final int SWITCH = 18;
    public static final int TABS = 16;
    public static final int TOOLBAR = 16;
    public static final int HEADER = 14;
    public static final int FOOTER = 16;
    public static final int SCROLLBAR = 8;

    public static BatchMenuLayout forWindow(int width, int height) {
        return new BatchMenuLayout(Math.max(200, Math.min(360, width - 16)), Math.max(170, Math.min(260, height - 16)));
    }

    public int switchTop() { return TITLE + PAD; }
    public int tabsTop() { return switchTop() + SWITCH + PAD; }
    /** Search field and language filter of the Saved tab. */
    public int toolbarTop() { return tabsTop() + TABS + PAD; }
    /** "Select all" row above the saved translation list. */
    public int headerTop() { return toolbarTop() + TOOLBAR + PAD; }
    public int contentTop(boolean saved) { return saved ? headerTop() + HEADER + 2 : tabsTop() + TABS + PAD; }
    public int contentHeight(boolean saved) { return Math.max(10, height - FOOTER - PAD - contentTop(saved)); }
    public int contentWidth() { return width - PAD * 2 - SCROLLBAR - 2; }
    public int footerTop() { return height - FOOTER; }
}
