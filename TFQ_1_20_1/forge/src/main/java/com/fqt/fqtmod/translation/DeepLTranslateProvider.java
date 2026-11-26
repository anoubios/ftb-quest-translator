package com.fqt.fqtmod.translation;

import com.fqt.fqtmod.FTBQuestTranslator;
import com.fqt.fqtmod.SecretsConfig;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

public class DeepLTranslateProvider implements TranslationProvider {

    /** DeepL accepts up to 50 texts in one request. */
    private static final int MAX_TEXTS_PER_REQUEST = 50;
    /** POST bodies may be large; this only bounds how many quests batch translation groups together. */
    private static final int PACKED_REQUEST_LIMIT = 20000;
    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private static final Gson GSON = new Gson();

    private String getEndpoint() {
        String key = SecretsConfig.getDeepLApiKey();
        if (key != null && key.endsWith(":fx")) {
            return "https://api-free.deepl.com/v2/translate";
        }
        return "https://api.deepl.com/v2/translate";
    }

    @Override
    public CompletableFuture<String> translate(String text, String targetLang) {
        if (text == null || text.trim().isEmpty()) {
            return CompletableFuture.completedFuture(text);
        }
        return translateAll(List.of(text), targetLang).thenApply(result -> result.get(0));
    }

    /**
     * All texts go in one request (50 per request). Errors fail the future: returning the source
     * text instead would be stored as a finished translation and never retried.
     */
    @Override
    public CompletableFuture<List<String>> translateAll(List<String> texts, String targetLang) {
        if (texts.isEmpty()) return CompletableFuture.completedFuture(List.of());
        String apiKey = SecretsConfig.getDeepLApiKey();
        if (apiKey == null || apiKey.trim().isEmpty()) {
            FTBQuestTranslator.LOGGER.error("DeepL API key is missing in configuration!");
            return CompletableFuture.failedFuture(new IllegalStateException("DeepL API key is missing"));
        }
        List<String> request = List.copyOf(texts);
        return CompletableFuture.supplyAsync(() -> {
            List<String> results = new ArrayList<>(request.size());
            for (int start = 0; start < request.size(); start += MAX_TEXTS_PER_REQUEST) {
                results.addAll(send(apiKey, request.subList(start, Math.min(request.size(), start + MAX_TEXTS_PER_REQUEST)), targetLang));
            }
            return results;
        }, QuestTranslationManager.HTTP_EXECUTOR);
    }

    private List<String> send(String apiKey, List<String> texts, String targetLang) {
        JsonObject payload = new JsonObject();
        JsonArray textArr = new JsonArray();
        texts.forEach(textArr::add);
        payload.add("text", textArr);
        payload.addProperty("target_lang", targetCode(targetLang));
        payload.addProperty("tag_handling", "xml");

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(getEndpoint()))
                .header("Authorization", "DeepL-Auth-Key " + apiKey)
                .header("Content-Type", "application/json")
                .header("User-Agent", "FTBQuestTranslator/1.3")
                .timeout(Duration.ofSeconds(30))
                .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(payload)))
                .build();
        HttpResponse<String> response;
        try {
            response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("DeepL request interrupted", e);
        } catch (Exception e) {
            FTBQuestTranslator.LOGGER.error("DeepL Translate failed: {}", e.getMessage());
            throw new IllegalStateException("DeepL request failed", e);
        }
        if (response.statusCode() != 200) {
            // 429 = too many requests, 456 = quota exceeded, 403 = wrong key.
            String body = response.body();
            FTBQuestTranslator.LOGGER.error("DeepL API returned status {}: {}", response.statusCode(),
                    body.length() > 300 ? body.substring(0, 300) + "..." : body);
            throw new IllegalStateException("DeepL API returned status " + response.statusCode());
        }
        JsonArray translations = JsonParser.parseString(response.body()).getAsJsonObject().getAsJsonArray("translations");
        if (translations == null || translations.size() != texts.size()) {
            throw new IllegalStateException("DeepL returned " + (translations == null ? 0 : translations.size())
                    + " translations for " + texts.size() + " texts");
        }
        List<String> results = new ArrayList<>(texts.size());
        for (int i = 0; i < translations.size(); i++) {
            results.add(translations.get(i).getAsJsonObject().get("text").getAsString());
        }
        return results;
    }

    /** DeepL target codes: uppercase, scripts for Chinese, and Bokmål for Norwegian. */
    private static String targetCode(String targetLang) {
        String code = targetLang.replace('_', '-').toUpperCase(Locale.ROOT);
        return switch (code) {
            case "ZH", "ZH-CN" -> "ZH-HANS";
            case "ZH-TW" -> "ZH-HANT";
            case "NO" -> "NB";
            default -> code;
        };
    }

    @Override
    public int packedRequestLimit() { return PACKED_REQUEST_LIMIT; }

    @Override
    public String getName() {
        return "DeepL API";
    }

    @Override
    public CompletableFuture<Boolean> checkConnectionAsync() {
        return CompletableFuture.supplyAsync(() -> {
            try {
                String apiKey = SecretsConfig.getDeepLApiKey();
                if (apiKey == null || apiKey.trim().isEmpty()) return false;

                // DeepL has a usage endpoint indicating connection is OK
                String endpoint = getEndpoint().replace("/translate", "/usage");
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(endpoint))
                        .header("Authorization", "DeepL-Auth-Key " + apiKey)
                        .header("User-Agent", "FTBQuestTranslator/1.3")
                        .timeout(Duration.ofSeconds(4))
                        .GET()
                        .build();
                HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
                return response.statusCode() == 200;
            } catch (Exception e) {
                return false;
            }
        }, QuestTranslationManager.HTTP_EXECUTOR);
    }

    private static final java.util.Set<String> SUPPORTED_LANGUAGES = java.util.Set.of(
        "ar", "bg", "cs", "da", "de", "el", "en", "es", "et", "fi", "fr", "hu", "id", "it", "ja", "ko", "lt", "lv", "nb", "nl", "pl", "pt", "ro", "ru", "sk", "sl", "sv", "tr", "uk", "zh"
    );

    @Override
    public boolean supportsLanguage(String langCode) {
        if (langCode == null) return false;
        // Target codes look like "uk", "zh-CN" or "zh_tw"; DeepL calls Norwegian "nb".
        String baseCode = langCode.split("[-_]")[0].toLowerCase(Locale.ROOT);
        return SUPPORTED_LANGUAGES.contains("no".equals(baseCode) ? "nb" : baseCode);
    }
}
