package com.fqt.fqtmod.translation;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

public interface TranslationProvider {
    CompletableFuture<String> translate(String text, String targetLang);

    /**
     * Quickly ping the translation server to check if it's reachable.
     */
    CompletableFuture<Boolean> checkConnectionAsync();

    /**
     * Check if a specific language code is supported by this provider.
     */
    boolean supportsLanguage(String langCode);

    /**
     * Translate multiple texts. Default: parallel requests.
     * Providers that can send several texts in one request should override this.
     */
    default CompletableFuture<List<String>> translateAll(List<String> texts, String targetLang) {
        if (texts.isEmpty()) {
            return CompletableFuture.completedFuture(List.of());
        }
        List<CompletableFuture<String>> futures = texts.stream()
                .map(text -> translate(text, targetLang))
                .collect(Collectors.toList());
        return CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]))
                .thenApply(v -> futures.stream()
                        .map(CompletableFuture::join)
                        .collect(Collectors.toList()));
    }

    /**
     * How much text (in URL-encoded characters) batch translation may pack into one
     * {@link #translateAll} call when it groups several small quests together.
     * 0 keeps one quest per call: providers that send one request per text gain nothing from grouping.
     */
    default int packedRequestLimit() {
        return 0;
    }

    String getName();
}
