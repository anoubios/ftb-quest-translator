package com.fqt.fqtmod.translation;

import com.fqt.fqtmod.FTBQuestTranslator;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * DNS-over-HTTPS resolver that bypasses ISP-level DNS blocking.
 * Uses Cloudflare DoH as primary, Google DoH as fallback.
 * Results are cached for 10 minutes.
 */
public class DoHResolver {

    private static final String CLOUDFLARE_DOH = "https://cloudflare-dns.com/dns-query";
    private static final String GOOGLE_DOH = "https://dns.google/resolve";

    private static final long CACHE_TTL_MS = 10 * 60 * 1000; // 10 minutes

    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private static final Map<String, CachedIP> cache = new ConcurrentHashMap<>();

    /**
     * Resolves a hostname to an IP address via DoH.
     * Tries Cloudflare first, then Google DoH as fallback.
     *
     * @param hostname the hostname to resolve (e.g. "translate.googleapis.com")
     * @return the resolved IPv4 address, or null if resolution failed
     */
    public static String resolve(String hostname) {
        // 1. Check cache
        CachedIP cached = cache.get(hostname);
        if (cached != null && !cached.isExpired()) {
            return cached.ip;
        }

        // 2. Try Cloudflare DoH
        String ip = queryDoH(CLOUDFLARE_DOH, hostname);
        if (ip == null) {
            // 3. Fallback to Google DoH
            ip = queryDoH(GOOGLE_DOH, hostname);
        }

        if (ip != null) {
            cache.put(hostname, new CachedIP(ip, System.currentTimeMillis()));
        }
        return ip;
    }

    /**
     * Clears the DNS cache. Useful for testing or when network conditions change.
     */
    public static void clearCache() {
        cache.clear();
    }

    private static String queryDoH(String dohServer, String hostname) {
        try {
            String url = dohServer + "?name=" + hostname + "&type=A";
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("accept", "application/dns-json")
                    .timeout(Duration.ofSeconds(4))
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200) {
                JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
                if (json.has("Answer")) {
                    JsonArray answers = json.getAsJsonArray("Answer");
                    for (JsonElement element : answers) {
                        JsonObject answer = element.getAsJsonObject();
                        // type 1 = A record (IPv4)
                        if (answer.has("type") && answer.get("type").getAsInt() == 1) {
                            String ip = answer.get("data").getAsString();
                            FTBQuestTranslator.LOGGER.debug("DoH resolved {} -> {} via {}",
                                    hostname, ip, dohServer.contains("cloudflare") ? "Cloudflare" : "Google");
                            return ip;
                        }
                    }
                }
            }
        } catch (Exception e) {
            FTBQuestTranslator.LOGGER.debug("DoH query to {} for {} failed: {}",
                    dohServer.contains("cloudflare") ? "Cloudflare" : "Google", hostname, e.getMessage());
        }
        return null;
    }

    private static class CachedIP {
        final String ip;
        final long timestamp;

        CachedIP(String ip, long timestamp) {
            this.ip = ip;
            this.timestamp = timestamp;
        }

        boolean isExpired() {
            return System.currentTimeMillis() - timestamp > CACHE_TTL_MS;
        }
    }
}
