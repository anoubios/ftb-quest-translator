package com.fqt.fqtmod.translation;

import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.QuestObjectBase;
import dev.ftb.mods.ftbquests.quest.translation.TranslationKey;

import java.util.List;

/**
 * Reads the pack author's source text from FTB Quests' separate language tables.
 * The fallback locale is stable when the player changes Minecraft's language, and
 * these reads never pass through TFQ's translated display getters.
 */
public final class QuestSourceText {
    private QuestSourceText() {}

    public static ClientQuestFile clientFile() {
        return ClientQuestFile.exists() ? ClientQuestFile.getInstance() : null;
    }

    public static String language(QuestObjectBase object) {
        return object.getQuestFile().getFallbackLocale();
    }

    public static String rawTitle(QuestObjectBase object) {
        return object.getQuestFile().getTranslationManager()
                .getStringTranslation(object, language(object), TranslationKey.TITLE).orElse("");
    }

    public static String title(QuestObjectBase object) {
        String raw = rawTitle(object);
        if (!raw.isEmpty()) return raw;
        // FTB's unnamed quest title comes from its first task. Resolve an authored
        // task title from the same source locale, bypassing the task display cache.
        if (object instanceof Quest quest && !quest.getTasks().isEmpty()) {
            return title(quest.getTasks().iterator().next());
        }
        return object.getAltTitle().getString();
    }

    public static String subtitle(Quest quest) {
        return quest.getQuestFile().getTranslationManager()
                .getStringTranslation(quest, language(quest), TranslationKey.QUEST_SUBTITLE).orElse("");
    }

    public static List<String> description(Quest quest) {
        return quest.getQuestFile().getTranslationManager()
                .getStringListTranslation(quest, language(quest), TranslationKey.QUEST_DESC)
                .map(List::copyOf).orElse(List.of());
    }

    /** Native FTB localization, before applying TFQ's single or batch display overlays. */
    public static String viewTitle(QuestObjectBase object) {
        String raw = object.getRawTitle();
        return raw.isEmpty() ? object.getAltTitle().getString() : raw;
    }

    public static String viewSubtitle(Quest quest) {
        return quest.getRawSubtitle();
    }

    public static List<String> viewDescription(Quest quest) {
        return List.copyOf(quest.getRawDescription());
    }

    public static String viewLanguage(Quest quest) {
        var file = quest.getQuestFile();
        var translations = file.getTranslationManager();
        String locale = file.getLocale();
        for (TranslationKey key : List.of(TranslationKey.TITLE, TranslationKey.QUEST_SUBTITLE, TranslationKey.QUEST_DESC)) {
            // getEntry deliberately has no fallback: a missing current-locale table
            // must read the pack's fallback text using that text's voice language.
            if (translations.getEntry(quest, locale, key).map(
                    text -> !text.isBlank(), lines -> lines.stream().anyMatch(text -> !text.isBlank()))) {
                return locale;
            }
        }
        if (rawTitle(quest).isBlank() && subtitle(quest).isBlank() && description(quest).isEmpty()) {
            return locale; // FTB's alternate item/task title follows the current UI locale.
        }
        return language(quest);
    }
}
