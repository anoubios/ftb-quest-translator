package com.fqt.fqtmod.translation;

import com.fqt.fqtmod.FTBQuestTranslator;
import com.google.gson.JsonArray;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public class GoogleTranslateProvider implements TranslationProvider {

    /** Several texts share one GET request; this keeps the URL well below Google's and the DoH path's limits. */
    private static final int PACKED_REQUEST_LIMIT = 4000;
    private static final String SEPARATOR = "\n█\n"; // Block character as a unique separator
    private static final String API_URL = "https://translate.googleapis.com/translate_a/single?client=%s&sl=auto&tl=%s&dt=t&q=%s";
    private static final String GOOGLE_HOST = "translate.googleapis.com";
    private static final String[] CLIENTS = {
        "dict-chrome-ex",
        "it",
        "p"
    };
    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/123.0.0.0 Safari/537.36";
    private static final String[] PROXY_FALLBACKS = {
        "", // Direct first
        "https://api.codetabs.com/v1/proxy/?quest=" // Proxy fallback
    };
    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    @Override
    public CompletableFuture<String> translate(String text, String targetLang) {
        if (text == null || text.trim().isEmpty()) {
            return CompletableFuture.completedFuture(text);
        }
        return CompletableFuture.supplyAsync(() -> {
            String encodedText = URLEncoder.encode(text, StandardCharsets.UTF_8);

            // 1. Try direct requests with rotating client IDs
            for (String client : CLIENTS) {
                String directUrl = String.format(API_URL, client, targetLang, encodedText);
                try {
                    String result = fetchDirect(directUrl, "direct (" + client + ")");
                    if (result != null && !result.isEmpty()) return result;
                } catch (Exception e) {
                    FTBQuestTranslator.LOGGER.warn("Google Direct ({}) failed: {}", client, e.getMessage());
                }
            }

            // 2. Try DoH with rotating client IDs
            for (String client : CLIENTS) {
                try {
                    String result = translateViaDoH(text, targetLang, client);
                    if (result != null && !result.isEmpty()) return result;
                } catch (Exception e) {
                    FTBQuestTranslator.LOGGER.warn("Google DoH ({}) failed: {}", client, e.getMessage());
                }
            }

            // 3. Try Proxy with short timeout
            for (String client : CLIENTS) {
                try {
                    String directUrl = String.format(API_URL, client, targetLang, encodedText);
                    String proxyUrl = PROXY_FALLBACKS[1] + URLEncoder.encode(directUrl, StandardCharsets.UTF_8);
                    String result = fetchDirectWithTimeout(proxyUrl, "proxy (" + client + ")", Duration.ofSeconds(3));
                    if (result != null && !result.isEmpty()) return result;
                } catch (Exception e) {
                    FTBQuestTranslator.LOGGER.warn("Google Proxy ({}) failed: {}", client, e.getMessage());
                }
            }

            FTBQuestTranslator.LOGGER.error("All Google Translate attempts failed.");
            throw new RuntimeException("All Google Translate attempts failed (network or rate-limit).");
        }, QuestTranslationManager.HTTP_EXECUTOR);
    }

    private String fetchDirectWithTimeout(String url, String via, Duration timeout) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", USER_AGENT)
                    .timeout(timeout)
                    .GET()
                    .build();
            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200) {
                return parseGoogleResponse(response.body());
            } else {
                FTBQuestTranslator.LOGGER.warn("Google Translate API returned status {} via {}", response.statusCode(), via);
            }
        } catch (Exception e) {
            FTBQuestTranslator.LOGGER.warn("Google Translate failed via {}: {}", via, e.getMessage());
        }
        return null;
    }

    private String fetchDirect(String url, String via) {
        return fetchDirectWithTimeout(url, via, Duration.ofSeconds(10));
    }

    private String translateViaDoH(String text, String targetLang, String client) throws Exception {
        String ip = DoHResolver.resolve(GOOGLE_HOST);
        if (ip == null) {
            throw new Exception("DoH resolution failed for " + GOOGLE_HOST);
        }
        String encodedText = URLEncoder.encode(text, StandardCharsets.UTF_8);
        String path = "/translate_a/single?client=" + client + "&sl=auto&tl=" + targetLang + "&dt=t&q=" + encodedText;
        if (path.length() > 8000) {
            throw new Exception("URL too long for DoH (" + path.length() + " chars)");
        }

        // Create InetAddress with hostname (for SNI) but DoH-resolved IP (bypasses system DNS)
        String[] ipParts = ip.split("\\.");
        byte[] addr = new byte[4];
        for (int i = 0; i < 4; i++) addr[i] = (byte) Integer.parseInt(ipParts[i]);
        java.net.InetAddress address = java.net.InetAddress.getByAddress(GOOGLE_HOST, addr);

        FTBQuestTranslator.LOGGER.info("DoH bypass: connecting to {} ({}) via raw SSL socket", GOOGLE_HOST, ip);

        // Create SSL socket - Java automatically uses hostname from InetAddress for SNI
        javax.net.ssl.SSLContext ctx = javax.net.ssl.SSLContext.getInstance("TLS");
        ctx.init(null, null, null);
        javax.net.ssl.SSLSocket socket = (javax.net.ssl.SSLSocket) ctx.getSocketFactory().createSocket(address, 443);
        socket.setSoTimeout(10000);

        try {
            socket.startHandshake();

            // Build raw HTTP/1.1 request with proper Host header
            String httpRequest = "GET " + path + " HTTP/1.1\r\n" +
                    "Host: " + GOOGLE_HOST + "\r\n" +
                    "User-Agent: " + USER_AGENT + "\r\n" +
                    "Accept: */*\r\n" +
                    "Connection: close\r\n" +
                    "\r\n";

            socket.getOutputStream().write(httpRequest.getBytes(StandardCharsets.UTF_8));
            socket.getOutputStream().flush();

            // Chunk sizes count bytes: collect the body as bytes and decode it once (see RawHttpResponse).
            RawHttpResponse response = RawHttpResponse.read(socket.getInputStream());
            String body = response.body();

            if (response.status() == 200) {
                String result = parseGoogleResponse(body);
                FTBQuestTranslator.LOGGER.info("Google DoH bypass SUCCESSFUL via IP {} (response: {} chars)", ip, body.length());
                return result;
            }

            FTBQuestTranslator.LOGGER.warn("DoH raw socket returned {} (body: {})", response.status(),
                    body.length() > 200 ? body.substring(0, 200) : body);
            throw new Exception("DoH request returned " + response.status());
        } finally {
            socket.close();
        }
    }

    private String parseGoogleResponse(String json) {
        try {
            // Clean raw response: trim whitespace and trailing non-JSON content (chunked encoding remnants)
            json = json.trim();
            // Find the end of the JSON array - match the outermost closing bracket
            int depth = 0;
            int jsonEnd = -1;
            for (int i = 0; i < json.length(); i++) {
                char c = json.charAt(i);
                if (c == '[') depth++;
                else if (c == ']') { depth--; if (depth == 0) { jsonEnd = i + 1; break; } }
                else if (c == '"') { // skip strings
                    i++;
                    while (i < json.length() && json.charAt(i) != '"') {
                        if (json.charAt(i) == '\\') i++; // skip escaped chars
                        i++;
                    }
                }
            }
            if (jsonEnd > 0 && jsonEnd < json.length()) {
                json = json.substring(0, jsonEnd);
            }

            // Parse with lenient reader
            com.google.gson.stream.JsonReader reader = new com.google.gson.stream.JsonReader(new java.io.StringReader(json));
            reader.setLenient(true);
            JsonArray root = JsonParser.parseReader(reader).getAsJsonArray();
            JsonArray sentences = root.get(0).getAsJsonArray();
            StringBuilder result = new StringBuilder();
            for (int i = 0; i < sentences.size(); i++) {
                var sentence = sentences.get(i);
                if (sentence.isJsonArray()) {
                    JsonArray sentenceArr = sentence.getAsJsonArray();
                    if (sentenceArr.size() > 0 && !sentenceArr.get(0).isJsonNull()) {
                        result.append(sentenceArr.get(0).getAsString());
                    }
                }
            }
            return result.toString();
        } catch (Exception e) {
            // Never return the raw body as a "translation": the caller tries the next route instead.
            FTBQuestTranslator.LOGGER.error("Failed to parse Google Translate response: {} | raw: {}", e.getMessage(),
                    json.length() > 300 ? json.substring(0, 300) + "..." : json);
            return null;
        }
    }

    @Override
    public String getName() { return "Google Translate"; }

    @Override
    public CompletableFuture<Boolean> checkConnectionAsync() {
        return CompletableFuture.supplyAsync(() -> {
            for (String client : CLIENTS) {
                String directUrl = String.format(API_URL, client, "en", "test");
                try {
                    HttpRequest request = HttpRequest.newBuilder().uri(URI.create(directUrl)).header("User-Agent", USER_AGENT).timeout(Duration.ofSeconds(4)).GET().build();
                    HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
                    if (response.statusCode() == 200) return true;
                } catch (Exception e) { /* Direct failed for this client */ }
                try {
                    String result = translateViaDoH("test", "en", client);
                    if (result != null && !result.isEmpty()) return true;
                } catch (Exception e) { /* DoH failed for this client */ }
            }
            return false;
        }, QuestTranslationManager.HTTP_EXECUTOR);
    }

    public static final java.util.Set<String> SUPPORTED_LANGUAGES = java.util.Set.of(
        "af", "sq", "am", "ar", "hy", "az", "eu", "be", "bn", "bs", "bg", "ca", "ceb", "ny", "zh", "co", "hr", "cs", "da", "nl", "en", "eo", "et", "tl", "fi", "fr", "fy", "gl", "ka", "de", "el", "gu", "ht", "ha", "haw", "he", "hi", "hmn", "hu", "is", "ig", "id", "ga", "it", "ja", "jv", "kn", "kk", "km", "rw", "ko", "ku", "ky", "lo", "la", "lv", "lt", "lb", "mk", "mg", "ms", "ml", "mt", "mi", "mr", "mn", "my", "ne", "no", "or", "ps", "fa", "pl", "pt", "pa", "ro", "ru", "sm", "gd", "sr", "st", "sn", "sd", "si", "sk", "sl", "so", "es", "su", "sw", "sv", "tg", "ta", "tt", "te", "th", "tr", "tk", "uk", "ur", "ug", "uz", "vi", "cy", "xh", "yi", "yo", "zu"
    );

    @Override
    public boolean supportsLanguage(String langCode) {
        if (langCode == null) return false;
        String apiCode = LanguageMapper.getApiLanguageCode(langCode).toLowerCase();
        if (apiCode.equals("zh-cn") || apiCode.equals("zh-tw")) return true;
        return SUPPORTED_LANGUAGES.contains(apiCode.split("-")[0]);
    }

    @Override
    public int packedRequestLimit() { return PACKED_REQUEST_LIMIT; }

    /**
     * Batch translate: join all texts with a separator line, send 1 request, split the result back.
     * If Google drops or translates a separator, each half is retried on its own, one request
     * after another, so a bad split never turns into a burst of parallel requests.
     */
    @Override
    public CompletableFuture<List<String>> translateAll(List<String> texts, String targetLang) {
        if (texts.isEmpty()) return CompletableFuture.completedFuture(List.of());
        if (texts.size() == 1) return translate(texts.get(0), targetLang).thenApply(List::of);
        return translate(String.join(SEPARATOR, texts), targetLang).thenCompose(result -> {
            List<String> parts = split(result, texts.size());
            if (parts != null) return CompletableFuture.completedFuture(parts);
            FTBQuestTranslator.LOGGER.warn("Google batch split failed for {} texts, retrying in two halves", texts.size());
            int middle = texts.size() / 2;
            List<String> firstHalf = List.copyOf(texts.subList(0, middle));
            List<String> secondHalf = List.copyOf(texts.subList(middle, texts.size()));
            return translateAll(firstHalf, targetLang).thenCompose(first -> translateAll(secondHalf, targetLang).thenApply(second -> {
                List<String> results = new ArrayList<>(first);
                results.addAll(second);
                return results;
            }));
        });
    }

    /** Splits by the separator (kept or reformatted by Google), then by plain newlines; null if the count differs. */
    private static List<String> split(String result, int expected) {
        String[] parts = result.split("\\s*\u2588\\s*", -1);
        if (parts.length != expected) parts = result.split("\\n", -1);
        if (parts.length != expected) return null;
        List<String> results = new ArrayList<>(parts.length);
        for (String part : parts) results.add(part.trim());
        return results;
    }
}
