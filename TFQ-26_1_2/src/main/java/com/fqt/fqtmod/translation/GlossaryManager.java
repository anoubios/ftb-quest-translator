package com.fqt.fqtmod.translation;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import net.minecraft.client.Minecraft;
import java.io.File;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import com.fqt.fqtmod.FTBQuestTranslator;

public class GlossaryManager {
    private static final GlossaryManager INSTANCE = new GlossaryManager();
    /** Terms removed because an older version lost their letters; kept so nothing the player typed is lost. */
    static final String DAMAGED_FILE_NAME = "tfq_glossary-damaged.json";

    public static class GlossaryTerm {
        public String original;
        public String translated;
        public String targetLang;

        public GlossaryTerm() {}
        public GlossaryTerm(String original, String translated, String targetLang) {
            this.original = original;
            this.translated = translated;
            this.targetLang = targetLang;
        }
    }

    private final List<GlossaryTerm> glossary = new ArrayList<>();
    private File configFile = null;
    private volatile boolean initialized = false;

    public static GlossaryManager getInstance() { return INSTANCE; }

    // Translation workers and the batch cache may both be first to need the glossary.
    public synchronized void init() {
        if (initialized) return;
        try {
            File configDir = Minecraft.getInstance().gameDirectory.toPath().resolve("config").toFile();
            if (!configDir.exists()) {
                configDir.mkdirs();
            }
            configFile = new File(configDir, "tfq_glossary.json");
            load();
            initialized = true;
        } catch (Exception e) {
            FTBQuestTranslator.LOGGER.error("Failed to initialize glossary manager", e);
        }
    }

    public void load() {
        if (configFile == null) return;
        if (!configFile.exists()) {
            save();
            return;
        }
        try (java.io.Reader reader = JsonFiles.read(configFile)) {
            JsonElement root = JsonParser.parseReader(reader);
            glossary.clear();
            if (root.isJsonObject()) {
                // Backwards compatibility for Map<String, String>
                Type type = new TypeToken<Map<String, String>>(){}.getType();
                Map<String, String> loadedMap = new Gson().fromJson(root, type);
                if (loadedMap != null) {
                    for (Map.Entry<String, String> entry : loadedMap.entrySet()) {
                        glossary.add(new GlossaryTerm(entry.getKey(), entry.getValue(), "ALL"));
                    }
                }
                // Save the new format immediately
                save();
            } else if (root.isJsonArray()) {
                Type type = new TypeToken<List<GlossaryTerm>>(){}.getType();
                List<GlossaryTerm> loadedList = new Gson().fromJson(root, type);
                if (loadedList != null) {
                    glossary.addAll(loadedList);
                }
            }
            sortGlossary();
        } catch (Exception e) {
            FTBQuestTranslator.LOGGER.error("Failed to load glossary", e);
        }
        dropDamagedTerms();
    }

    /**
     * Before 1.5.0, Minecraft 1.20.x on Windows saved the glossary in the system code page, which
     * turned letters outside it into '?'. Such a term would paste '?' into every new translation,
     * so it is removed here and kept in {@value #DAMAGED_FILE_NAME}. Batch translations that
     * already contain it are translated again (see {@link #damagedTranslations}).
     */
    private void dropDamagedTerms() {
        List<GlossaryTerm> damaged = new ArrayList<>();
        for (GlossaryTerm term : glossary) if (isDamaged(term)) damaged.add(term);
        if (damaged.isEmpty()) return;
        File backup = new File(configFile.getParentFile(), DAMAGED_FILE_NAME);
        List<GlossaryTerm> kept = new ArrayList<>(readTerms(backup));
        kept.addAll(damaged);
        try {
            JsonFiles.write(backup, new Gson().toJson(kept));
        } catch (Exception e) {
            // Without the copy, keep the terms rather than lose what the player typed.
            FTBQuestTranslator.LOGGER.error("Failed to keep damaged glossary terms", e);
            return;
        }
        glossary.removeAll(damaged);
        save();
        FTBQuestTranslator.LOGGER.warn("Removed {} glossary terms saved without their letters by an older version; they are kept in {}",
                damaged.size(), DAMAGED_FILE_NAME);
    }

    static boolean isDamaged(GlossaryTerm term) {
        if (term == null || term.original == null || term.translated == null) return false;
        return JsonFiles.lostToEncoding(term.translated, term.original) || onlyQuestionMarks(term.original);
    }

    /** A source term whose letters were all lost, e.g. "????" for a Chinese item name. */
    private static boolean onlyQuestionMarks(String text) {
        if (JsonFiles.count(text, '?') < 2) return false;
        for (int i = 0; i < text.length(); i++) if (Character.isLetterOrDigit(text.charAt(i))) return false;
        return true;
    }

    /** Removed terms' translations, as older translations contain them ('?' instead of letters). */
    static List<String> damagedTranslations(File configDir) {
        List<String> result = new ArrayList<>();
        for (GlossaryTerm term : readTerms(new File(configDir, DAMAGED_FILE_NAME))) {
            // A shorter piece would also match ordinary question marks.
            if (term != null && term.translated != null && term.translated.indexOf('?') >= 0
                    && term.translated.strip().length() >= 3) {
                result.add(term.translated);
            }
        }
        return result;
    }

    private static List<GlossaryTerm> readTerms(File file) {
        if (!file.isFile()) return List.of();
        try (java.io.Reader reader = JsonFiles.read(file)) {
            List<GlossaryTerm> terms = new Gson().fromJson(reader, new TypeToken<List<GlossaryTerm>>(){}.getType());
            return terms == null ? List.of() : terms;
        } catch (Exception e) {
            FTBQuestTranslator.LOGGER.error("Failed to read " + file.getName(), e);
            return List.of();
        }
    }

    public void sortGlossary() {
        // Sort by length descending to prevent partial matches
        glossary.sort((t1, t2) -> Integer.compare(t2.original.length(), t1.original.length()));
    }

    public void save() {
        if (configFile == null) return;
        try {
            sortGlossary();
            JsonFiles.write(configFile, new Gson().toJson(glossary));
        } catch (Exception e) {
            FTBQuestTranslator.LOGGER.error("Failed to save glossary", e);
        }
    }

    public List<GlossaryTerm> getGlossary() {
        if (!initialized) init();
        return glossary;
    }
}
