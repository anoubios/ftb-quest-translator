package com.fqt.fqtmod.translation;

import java.util.List;

/** The text and voice language of the quest currently being viewed. */
public record QuestSpeechText(String language, String title, String subtitle, List<String> description) {
    public static QuestSpeechText resolve(QuestSpeechText original, QuestSpeechText batch, QuestSpeechText single) {
        // Match the renderer: a selected batch entry takes precedence over a single translation.
        String language = hasText(batch) ? batch.language : hasText(single) ? single.language : original.language;
        String title = firstText(batch == null ? null : batch.title, single == null ? null : single.title, original.title);
        String subtitle = firstText(batch == null ? null : batch.subtitle, single == null ? null : single.subtitle, original.subtitle);
        List<String> description = batch != null && batch.description != null ? batch.description
                : single != null && single.description != null ? single.description : original.description;
        return new QuestSpeechText(language, title, subtitle, description);
    }

    private static boolean hasText(QuestSpeechText translation) {
        return translation != null && translation.language != null && !translation.language.isEmpty()
                && (nonEmpty(translation.title) || nonEmpty(translation.subtitle)
                || translation.description != null && translation.description.stream().anyMatch(QuestSpeechText::nonEmpty));
    }

    private static boolean nonEmpty(String text) {
        return text != null && !text.isEmpty();
    }

    private static String firstText(String preferred, String fallback, String original) {
        return nonEmpty(preferred) ? preferred : nonEmpty(fallback) ? fallback : original;
    }
}
