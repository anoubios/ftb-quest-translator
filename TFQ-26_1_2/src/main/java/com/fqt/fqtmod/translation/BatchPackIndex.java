package com.fqt.fqtmod.translation;

import com.fqt.fqtmod.FTBQuestTranslator;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.File;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collection;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Recognises a quest pack by its chapter ids, so batch translations belong to the pack and not to
 * a world or server. FTB Quests keeps chapter ids when a pack is updated and generates random ones
 * for every other pack, so packs are matched by overlap: an update that adds or removes a few
 * chapters keeps its id, a different pack never gets it.
 */
final class BatchPackIndex {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static final class Data {
        /** Pack id -> every chapter id seen in that pack. */
        Map<String, Set<Long>> packs = new LinkedHashMap<>();
        /** 1.5.0 per-world cache files whose translations were already imported. */
        Set<String> migrated = new LinkedHashSet<>();
    }

    private final File file;
    private Data data;

    BatchPackIndex(File file) {
        this.file = file;
    }

    /** The pack these chapters belong to, registered on first sight; null without chapters. */
    synchronized String resolve(Collection<Long> chapterIds) {
        Set<Long> chapters = new TreeSet<>();
        for (Long id : chapterIds) if (id != null) chapters.add(id);
        if (chapters.isEmpty()) return null;

        Data index = data();
        String best = null;
        int bestOverlap = 0;
        for (Map.Entry<String, Set<Long>> pack : index.packs.entrySet()) {
            int overlap = 0;
            for (Long id : pack.getValue()) if (chapters.contains(id)) overlap++;
            if (overlap > bestOverlap) {
                best = pack.getKey();
                bestOverlap = overlap;
            }
        }
        // At least half of the smaller pack: a pack that only shares a chapter or two copied
        // from another one keeps its own translations.
        if (best != null && bestOverlap * 2 >= Math.min(chapters.size(), index.packs.get(best).size())) {
            if (index.packs.get(best).addAll(chapters)) save();
            return best;
        }

        String id = newId(chapters);
        String unique = id;
        for (int n = 2; index.packs.containsKey(unique); n++) unique = id + "-" + n;
        index.packs.put(unique, chapters);
        save();
        return unique;
    }

    synchronized boolean isMigrated(String legacyScope) {
        return data().migrated.contains(legacyScope);
    }

    synchronized void markMigrated(String legacyScope) {
        if (data().migrated.add(legacyScope)) save();
    }

    /** Derived from the chapters, so a lost index gives an unchanged pack its old id back. */
    private static String newId(Set<Long> chapters) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update("tfq-quest-pack".getBytes(StandardCharsets.UTF_8));
            for (Long id : chapters) digest.update(("\n" + id).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest.digest(), 0, 16);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }

    private Data data() {
        if (data != null) return data;
        data = new Data();
        if (!file.isFile()) return data;
        try (Reader reader = JsonFiles.read(file)) {
            Data loaded = GSON.fromJson(reader, Data.class);
            if (loaded != null && loaded.packs != null) {
                loaded.packs.forEach((id, chapters) -> {
                    if (id == null || chapters == null) return;
                    Set<Long> clean = new TreeSet<>();
                    for (Long chapter : chapters) if (chapter != null) clean.add(chapter);
                    if (!clean.isEmpty()) data.packs.put(id, clean);
                });
            }
            if (loaded != null && loaded.migrated != null) {
                for (String scope : loaded.migrated) if (scope != null) data.migrated.add(scope);
            }
        } catch (Exception e) {
            // Unchanged packs get their old ids back (see newId); only the import marks are lost.
            FTBQuestTranslator.LOGGER.error("Failed to read the quest pack index", e);
        }
        return data;
    }

    private void save() {
        try {
            JsonFiles.write(file, GSON.toJson(data));
        } catch (Exception e) {
            FTBQuestTranslator.LOGGER.error("Failed to save the quest pack index", e);
        }
    }
}
