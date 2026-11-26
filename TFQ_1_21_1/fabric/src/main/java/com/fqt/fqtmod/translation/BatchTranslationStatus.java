package com.fqt.fqtmod.translation;

/** An immutable, coherent snapshot for the live batch menu. */
public record BatchTranslationStatus(boolean running, int total, int processed, int pending, int failed,
                                     long currentQuestId, String language, String provider) {
    public enum Phase { IDLE, RUNNING, PAUSED, COMPLETED, COMPLETED_WITH_ERRORS }

    public BatchTranslationStatus {
        total = Math.max(0, total);
        processed = Math.min(total, Math.max(0, processed));
        pending = Math.max(0, pending);
        failed = Math.min(processed, Math.max(0, failed));
        language = language == null ? "" : language;
        provider = provider == null ? "" : provider;
    }

    public Phase phase() {
        if (running) return Phase.RUNNING;
        if (pending > 0) return Phase.PAUSED;
        if (total == 0) return Phase.IDLE;
        return failed > 0 ? Phase.COMPLETED_WITH_ERRORS : Phase.COMPLETED;
    }

    public int successful() { return processed - failed; }
    public double fraction() { return total == 0 ? 0 : processed / (double) total; }
    public boolean canResume() { return !running && pending > 0; }
    public boolean canRetry() { return !running && pending == 0 && failed > 0; }
}
