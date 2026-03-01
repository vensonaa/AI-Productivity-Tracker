package com.ailoctracker.model;

import java.io.Serializable;

/**
 * Holds LOC statistics for a single file or the entire project.
 */
public class LocData implements Serializable {
    private int aiLines;
    private int manualLines;
    private String filePath;
    private long lastModified;

    public LocData() {
        this.aiLines = 0;
        this.manualLines = 0;
        this.lastModified = System.currentTimeMillis();
    }

    public LocData(String filePath) {
        this();
        this.filePath = filePath;
    }

    public int getAiLines() { return aiLines; }
    public int getManualLines() { return manualLines; }
    public String getFilePath() { return filePath; }
    public long getLastModified() { return lastModified; }
    public int getTotalLines() { return aiLines + manualLines; }

    public void addAiLines(int count) {
        this.aiLines = Math.max(0, this.aiLines + count);
        this.lastModified = System.currentTimeMillis();
    }

    public void addManualLines(int count) {
        this.manualLines = Math.max(0, this.manualLines + count);
        this.lastModified = System.currentTimeMillis();
    }

    public void setAiLines(int aiLines) {
        this.aiLines = Math.max(0, aiLines);
        this.lastModified = System.currentTimeMillis();
    }

    public void setManualLines(int manualLines) {
        this.manualLines = Math.max(0, manualLines);
        this.lastModified = System.currentTimeMillis();
    }

    public double getAiPercentage() {
        int total = getTotalLines();
        return total == 0 ? 0.0 : (double) aiLines / total * 100.0;
    }

    public double getManualPercentage() {
        int total = getTotalLines();
        return total == 0 ? 0.0 : (double) manualLines / total * 100.0;
    }

    public void reset() {
        this.aiLines = 0;
        this.manualLines = 0;
        this.lastModified = System.currentTimeMillis();
    }

    @Override
    public String toString() {
        return String.format("LocData{file='%s', ai=%d, manual=%d}", filePath, aiLines, manualLines);
    }
}
