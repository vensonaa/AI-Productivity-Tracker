package com.ailoctracker.model;

/**
 * Represents a document change event with metadata about its source.
 */
public class ChangeEvent {

    public enum Source {
        AI_COPILOT,   // GitHub Copilot suggestion accepted
        MANUAL,       // Human typed code
        PASTE,        // Pasted code (treated as manual by default)
        UNKNOWN
    }

    private final String filePath;
    private final int linesDelta;      // positive = added, negative = removed (non-empty lines)
    private final Source source;
    private final long timestamp;
    private final String changedText;

    public ChangeEvent(String filePath, int linesDelta, Source source, String changedText) {
        this.filePath = filePath;
        this.linesDelta = linesDelta;
        this.source = source;
        this.changedText = changedText;
        this.timestamp = System.currentTimeMillis();
    }

    public String getFilePath() { return filePath; }
    public int getLinesDelta() { return linesDelta; }
    public Source getSource() { return source; }
    public long getTimestamp() { return timestamp; }
    public String getChangedText() { return changedText; }

    @Override
    public String toString() {
        return String.format("ChangeEvent{file='%s', delta=%d, source=%s}", filePath, linesDelta, source);
    }
}
