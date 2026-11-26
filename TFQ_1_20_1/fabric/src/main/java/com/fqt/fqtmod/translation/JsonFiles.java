package com.fqt.fqtmod.translation;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * TFQ's JSON files are UTF-8. Plain FileReader/FileWriter use the system code page on Java 17
 * (Minecraft 1.20.x), which on Windows turns Cyrillic, CJK and most other scripts into '?'.
 */
final class JsonFiles {
    private JsonFiles() {}

    /** Reads UTF-8; files written by older versions in the system code page are read in that code page. */
    static Reader read(File file) throws IOException {
        byte[] bytes = Files.readAllBytes(file.toPath());
        try {
            return new StringReader(StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString());
        } catch (CharacterCodingException legacy) {
            return new StringReader(new String(bytes, Charset.defaultCharset()));
        }
    }

    /** Writes UTF-8 through a temporary file, so a crash mid-write never leaves a broken file behind. */
    static void write(File file, String json) throws IOException {
        Path target = file.toPath();
        Path parent = target.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        Path temporary = target.resolveSibling(target.getFileName() + ".tmp");
        Files.writeString(temporary, json, StandardCharsets.UTF_8);
        try {
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /**
     * True for text that older versions saved in a code page without its letters. Such cache
     * entries are dropped so they get translated again.
     * <p>With the original, any '?' the original does not have counts: translators keep question
     * marks, so an extra one is a lost letter (often only a few, e.g. Polish or Czech letters on a
     * Western code page). A wrongly dropped entry is only translated again.
     * <p>Without the original, a few question marks (a "???" quest title) are not enough: the text
     * must be mostly '?'.
     */
    static boolean lostToEncoding(String text, String original) {
        if (text == null) return false;
        if (original != null) return count(text, '?') > count(original, '?');
        int marks = count(text, '?');
        if (marks < 5) return false;
        int letters = 0;
        for (int i = 0; i < text.length(); i++) if (Character.isLetter(text.charAt(i))) letters++;
        return marks >= letters;
    }

    static int count(String text, char character) {
        int count = 0;
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) == character) count++;
        return count;
    }
}
