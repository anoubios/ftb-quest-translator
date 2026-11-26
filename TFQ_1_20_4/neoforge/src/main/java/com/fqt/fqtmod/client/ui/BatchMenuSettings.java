package com.fqt.fqtmod.client.ui;

import com.fqt.fqtmod.Config;

/** Shares the existing TFQ settings with every menu entry point. */
final class BatchMenuSettings {
    private BatchMenuSettings() {}
    static String language() { return Config.TARGET_LANGUAGE.get(); }
    static void setLanguage(String value) { Config.TARGET_LANGUAGE.set(value); }
    static String provider() { return Config.TRANSLATION_PROVIDER.get().name(); }
    static void setProvider(String value) { Config.TRANSLATION_PROVIDER.set(Config.TranslationProvider.valueOf(value)); }
    static boolean showTts() { return Config.ENABLE_TTS_BUTTON.get(); }
    static void setShowTts(boolean value) { Config.ENABLE_TTS_BUTTON.set(value); }
    static boolean showTranslate() { return Config.ENABLE_TRANSLATE_BUTTON.get(); }
    static void setShowTranslate(boolean value) { Config.ENABLE_TRANSLATE_BUTTON.set(value); }
    static boolean warnLarge() { return Config.ENABLE_LARGE_TEXT_WARNING.get(); }
    static void setWarnLarge(boolean value) { Config.ENABLE_LARGE_TEXT_WARNING.set(value); }
}
