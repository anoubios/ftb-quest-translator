package com.fqt.fqtmod.client.ui;

import com.fqt.fqtmod.translation.QuestTranslationManager;
import dev.ftb.mods.ftblibrary.icon.Icons;
import dev.ftb.mods.ftblibrary.client.gui.widget.BaseScreen;
import dev.ftb.mods.ftblibrary.client.gui.widget.Panel;
import net.minecraft.network.chat.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/** Language picker. In target mode the first row follows the Minecraft language; otherwise it means every language. */
public class LanguageSelectorScreen extends PickerScreen {
    private static final Map<String, String> LANGUAGES = new LinkedHashMap<>();
    static {
        LANGUAGES.put("en", "English");
        LANGUAGES.put("uk", "Українська");
        LANGUAGES.put("ru", "Russian");
        LANGUAGES.put("es", "Spanish");
        LANGUAGES.put("fr", "French");
        LANGUAGES.put("de", "German");
        LANGUAGES.put("pl", "Polski");
        LANGUAGES.put("ja", "Japanese");
        LANGUAGES.put("zh", "Chinese (Simplified)");
        LANGUAGES.put("zh-TW", "Chinese (Traditional)");
        LANGUAGES.put("ko", "Korean");
        LANGUAGES.put("it", "Italian");
        LANGUAGES.put("pt", "Portuguese");
        LANGUAGES.put("nl", "Dutch");
        LANGUAGES.put("tr", "Turkish");
        LANGUAGES.put("af", "Afrikaans");
        LANGUAGES.put("sq", "Albanian");
        LANGUAGES.put("am", "Amharic");
        LANGUAGES.put("ar", "Arabic");
        LANGUAGES.put("hy", "Armenian");
        LANGUAGES.put("as", "Assamese");
        LANGUAGES.put("ay", "Aymara");
        LANGUAGES.put("az", "Azerbaijani");
        LANGUAGES.put("bm", "Bambara");
        LANGUAGES.put("eu", "Basque");
        LANGUAGES.put("be", "Belarusian");
        LANGUAGES.put("bn", "Bengali");
        LANGUAGES.put("bho", "Bhojpuri");
        LANGUAGES.put("bs", "Bosnian");
        LANGUAGES.put("bg", "Bulgarian");
        LANGUAGES.put("ca", "Catalan");
        LANGUAGES.put("ceb", "Cebuano");
        LANGUAGES.put("co", "Corsican");
        LANGUAGES.put("hr", "Croatian");
        LANGUAGES.put("cs", "Czech");
        LANGUAGES.put("da", "Danish");
        LANGUAGES.put("dv", "Dhivehi");
        LANGUAGES.put("eo", "Esperanto");
        LANGUAGES.put("et", "Estonian");
        LANGUAGES.put("ee", "Ewe");
        LANGUAGES.put("tl", "Filipino (Tagalog)");
        LANGUAGES.put("fi", "Finnish");
        LANGUAGES.put("fy", "Frisian");
        LANGUAGES.put("gl", "Galician");
        LANGUAGES.put("ka", "Georgian");
        LANGUAGES.put("el", "Greek");
        LANGUAGES.put("gn", "Guarani");
        LANGUAGES.put("gu", "Gujarati");
        LANGUAGES.put("ht", "Haitian Creole");
        LANGUAGES.put("ha", "Hausa");
        LANGUAGES.put("haw", "Hawaiian");
        LANGUAGES.put("hi", "Hindi");
        LANGUAGES.put("hmn", "Hmong");
        LANGUAGES.put("hu", "Hungarian");
        LANGUAGES.put("is", "Icelandic");
        LANGUAGES.put("ig", "Igbo");
        LANGUAGES.put("ilo", "Ilocano");
        LANGUAGES.put("id", "Indonesian");
        LANGUAGES.put("ga", "Irish");
        LANGUAGES.put("jv", "Javanese");
        LANGUAGES.put("kn", "Kannada");
        LANGUAGES.put("kk", "Kazakh");
        LANGUAGES.put("km", "Khmer");
        LANGUAGES.put("rw", "Kinyarwanda");
        LANGUAGES.put("kri", "Krio");
        LANGUAGES.put("ku", "Kurdish");
        LANGUAGES.put("ky", "Kyrgyz");
        LANGUAGES.put("lo", "Lao");
        LANGUAGES.put("la", "Latin");
        LANGUAGES.put("lv", "Latvian");
        LANGUAGES.put("ln", "Lingala");
        LANGUAGES.put("lt", "Lithuanian");
        LANGUAGES.put("lg", "Luganda");
        LANGUAGES.put("lb", "Luxembourgish");
        LANGUAGES.put("mk", "Macedonian");
        LANGUAGES.put("mg", "Malagasy");
        LANGUAGES.put("ms", "Malay");
        LANGUAGES.put("ml", "Malayalam");
        LANGUAGES.put("mt", "Maltese");
        LANGUAGES.put("mi", "Maori");
        LANGUAGES.put("mr", "Marathi");
        LANGUAGES.put("mn", "Mongolian");
        LANGUAGES.put("my", "Myanmar (Burmese)");
        LANGUAGES.put("ne", "Nepali");
        LANGUAGES.put("no", "Norwegian");
        LANGUAGES.put("ny", "Nyanja (Chichewa)");
        LANGUAGES.put("or", "Odia (Oriya)");
        LANGUAGES.put("om", "Oromo");
        LANGUAGES.put("ps", "Pashto");
        LANGUAGES.put("fa", "Persian");
        LANGUAGES.put("pa", "Punjabi");
        LANGUAGES.put("qu", "Quechua");
        LANGUAGES.put("ro", "Romanian");
        LANGUAGES.put("sm", "Samoan");
        LANGUAGES.put("sa", "Sanskrit");
        LANGUAGES.put("gd", "Scots Gaelic");
        LANGUAGES.put("nso", "Sepedi");
        LANGUAGES.put("sr", "Serbian");
        LANGUAGES.put("st", "Sesotho");
        LANGUAGES.put("sn", "Shona");
        LANGUAGES.put("sd", "Sindhi");
        LANGUAGES.put("si", "Sinhala");
        LANGUAGES.put("sk", "Slovak");
        LANGUAGES.put("sl", "Slovenian");
        LANGUAGES.put("so", "Somali");
        LANGUAGES.put("su", "Sundanese");
        LANGUAGES.put("sw", "Swahili");
        LANGUAGES.put("sv", "Swedish");
        LANGUAGES.put("tg", "Tajik");
        LANGUAGES.put("ta", "Tamil");
        LANGUAGES.put("tt", "Tatar");
        LANGUAGES.put("te", "Telugu");
        LANGUAGES.put("th", "Thai");
        LANGUAGES.put("ti", "Tigrinya");
        LANGUAGES.put("ts", "Tsonga");
        LANGUAGES.put("ak", "Twi (Akan)");
        LANGUAGES.put("ur", "Urdu");
        LANGUAGES.put("ug", "Uyghur");
        LANGUAGES.put("uz", "Uzbek");
        LANGUAGES.put("vi", "Vietnamese");
        LANGUAGES.put("cy", "Welsh");
        LANGUAGES.put("xh", "Xhosa");
        LANGUAGES.put("yi", "Yiddish");
        LANGUAGES.put("yo", "Yoruba");
        LANGUAGES.put("zu", "Zulu");
    }

    public static String languageName(String code) {
        if (code == null || code.isBlank()) return "";
        return LANGUAGES.getOrDefault(code, code.toUpperCase(java.util.Locale.ROOT));
    }

    private final Consumer<String> onSelect;
    private final boolean targetLanguageMode;

    public LanguageSelectorScreen(BaseScreen parent, Consumer<String> onSelect) {
        this(parent, onSelect, false);
    }

    public LanguageSelectorScreen(BaseScreen parent, Consumer<String> onSelect, boolean targetLanguageMode) {
        super(parent);
        this.onSelect = onSelect;
        this.targetLanguageMode = targetLanguageMode;
    }

    @Override public Component getTitle() { return text("destination"); }
    @Override protected Component searchHint() { return text("language_search"); }

    @Override protected void addRows(Panel list, String query) {
        String chosen = targetLanguageMode ? BatchMenuSettings.language() : null;
        if (targetLanguageMode) {
            Component automatic = text("automatic_language");
            if (matches(query, "auto", automatic.getString())) add(list, "auto", automatic, Component.literal("auto"), chosen);
        } else if (matches(query, "all", text("filter_all").getString())) {
            add(list, "ALL", text("filter_all"), Component.literal("ALL"), chosen);
        }
        // The language currently used for translations comes first.
        String current = QuestTranslationManager.getInstance().getTargetLanguage();
        if (LANGUAGES.containsKey(current) && matches(query, current, LANGUAGES.get(current))) {
            add(list, current, Component.literal(LANGUAGES.get(current)), text("language_current", current), chosen);
        }
        for (Map.Entry<String, String> entry : LANGUAGES.entrySet()) {
            if (entry.getKey().equals(current) || !matches(query, entry.getKey(), entry.getValue())) continue;
            add(list, entry.getKey(), Component.literal(entry.getValue()), Component.literal(entry.getKey()), chosen);
        }
    }

    private void add(Panel list, String code, Component name, Component hint, String chosen) {
        list.add(new Row(list, Icons.GLOBE, name, hint, code.equals(chosen), () -> onSelect.accept(code)));
    }

    private static Component text(String key, Object... arguments) {
        return Component.translatable("ftbquesttransl.batch.menu." + key, arguments);
    }
}

