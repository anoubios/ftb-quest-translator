package com.fqt.fqtmod.translation;

import java.util.*;

/** One language per chapter, with deterministic selection across menu entry points. */
public final class BatchCacheSelection {
    private BatchCacheSelection() {}

    public record Key(long chapterId, String language) {}

    public static Key parse(String value) {
        if (value == null) return null;
        int split = value.indexOf(':');
        if (split <= 0 || split == value.length() - 1) return null;
        try {
            String language = value.substring(split + 1);
            if (!language.matches("[A-Za-z0-9_-]+")) return null;
            return new Key(Long.parseLong(value.substring(0, split)), language);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    public static Set<String> normalize(Collection<String> keys) {
        Map<Long, String> byChapter = new TreeMap<>();
        if (keys != null) {
            keys.stream().filter(Objects::nonNull).sorted().forEach(key -> {
                Key parsed = parse(key);
                if (parsed != null) byChapter.putIfAbsent(parsed.chapterId, key);
            });
        }
        return new LinkedHashSet<>(byChapter.values());
    }

    public static Set<String> toggle(Collection<String> selected, String key) {
        Set<String> result = normalize(selected);
        Key parsed = parse(key);
        if (parsed == null) return result;
        boolean wasSelected = result.contains(key);
        result.removeIf(existing -> parse(existing).chapterId == parsed.chapterId);
        if (!wasSelected) result.add(key);
        return result;
    }

    public static Set<String> preferred(Collection<String> available, Collection<String> selected, String language) {
        Set<String> existing = normalize(selected);
        List<String> keys = new ArrayList<>(normalizeKeys(available));
        keys.sort(Comparator.comparingInt((String key) -> parse(key).language.equalsIgnoreCase(language) ? 0 : existing.contains(key) ? 1 : 2)
                .thenComparing(Comparator.naturalOrder()));
        Map<Long, String> result = new TreeMap<>();
        for (String key : keys) result.putIfAbsent(parse(key).chapterId, key);
        return new LinkedHashSet<>(result.values());
    }

    private static Set<String> normalizeKeys(Collection<String> keys) {
        Set<String> result = new TreeSet<>();
        if (keys != null) for (String key : keys) if (parse(key) != null) result.add(key);
        return result;
    }
}
