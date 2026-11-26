package com.fqt.fqtmod.client.ui;

import com.fqt.fqtmod.FabricConfig;

/** Shares the existing TFQ settings with every menu entry point. */
final class BatchMenuSettings {
    private BatchMenuSettings() {}
    static String language() { return FabricConfig.getTargetLanguage(); }
    static void setLanguage(String value) { FabricConfig.setTargetLanguage(value); }
    static String provider() { return FabricConfig.getTranslationProvider().name(); }
    static void setProvider(String value) { FabricConfig.setTranslationProvider(FabricConfig.TranslationProvider.valueOf(value)); }
    static boolean showTts() { return FabricConfig.isEnableTtsButton(); }
    static void setShowTts(boolean value) { FabricConfig.setEnableTtsButton(value); }
    static boolean showTranslate() { return FabricConfig.isEnableTranslateButton(); }
    static void setShowTranslate(boolean value) { FabricConfig.setEnableTranslateButton(value); }
    static boolean warnLarge() { return FabricConfig.isEnableLargeTextWarning(); }
    static void setWarnLarge(boolean value) { FabricConfig.setEnableLargeTextWarning(value); }
}
