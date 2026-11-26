package com.fqt.fqtmod.translation;

import java.io.File;
import java.util.List;

/** Detects unsupported batch files for display only; never reads or changes their contents. */
public final class LegacyBatchFiles {
    private static final List<String> NAMES = List.of(
            "ftbqt-batch-cache.json", "ftbqt-batch-metadata.json",
            "tfq_batch_progress.json", "tfq_batch_selection.json");

    private LegacyBatchFiles() {}

    public static List<String> find(File configDirectory) {
        return NAMES.stream().filter(name -> new File(configDirectory, name).isFile()).toList();
    }
}
