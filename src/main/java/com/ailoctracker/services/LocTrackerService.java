package com.ailoctracker.services;

import com.ailoctracker.model.ChangeEvent;
import com.ailoctracker.model.LocData;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Project-level service that manages LOC tracking state.
 * Coordinates between document listeners and the UI.
 */
@Service(Service.Level.PROJECT)
public final class LocTrackerService {

    private final Project project;
    private final Map<String, LocData> fileLocMap = new ConcurrentHashMap<>();
    private final List<LocChangeListener> listeners = new CopyOnWriteArrayList<>();
    private final LocPersistenceService persistence;

    // Tracks last known non-empty line count per file
    private final Map<String, Integer> lastNonEmptyLineCountMap = new ConcurrentHashMap<>();

    // Copilot detection: tracks pending completions
    private final Map<String, Long> pendingCopilotTimestamps = new ConcurrentHashMap<>();

    // AI rollback detection: tracks recent AI insertions per file
    private static final long AI_ROLLBACK_WINDOW_MS = 15000L;
    private final Map<String, Deque<AiInsertion>> recentAiInsertions = new ConcurrentHashMap<>();

    private static final class AiInsertion {
        private int remainingLines;
        private final long timestamp;

        private AiInsertion(int remainingLines, long timestamp) {
            this.remainingLines = remainingLines;
            this.timestamp = timestamp;
        }
    }

    public interface LocChangeListener {
        void onLocChanged(String filePath, LocData locData);
    }

    public LocTrackerService(Project project) {
        this.project = project;
        this.persistence = LocPersistenceService.getInstance();
        loadPersistedData();
    }

    public static LocTrackerService getInstance(Project project) {
        return project.getService(LocTrackerService.class);
    }

    // =========================================================
    // Core tracking methods
    // =========================================================

    /**
     * Called when a document change is detected.
     * Determines if the change is from Copilot or manual editing.
     */
    public void recordChange(ChangeEvent event) {
        if (event.getLinesDelta() == 0) return;

        String filePath = event.getFilePath();
        LocData locData = fileLocMap.computeIfAbsent(filePath, LocData::new);

        int delta = event.getLinesDelta();

        if (event.getSource() == ChangeEvent.Source.AI_COPILOT) {
            if (delta > 0) {
                locData.addAiLines(delta);
                recordAiInsertion(filePath, delta);
            } else {
                // AI suggestion removed (e.g., undo): reduce AI lines
                locData.addAiLines(delta); // delta is negative
            }
        } else {
            // Manual or paste
            if (delta > 0) {
                locData.addManualLines(delta);
            } else {
                locData.addManualLines(delta); // delta is negative
            }
        }

        // Persist
        persistence.saveLocData(getProjectPath(), filePath, locData);

        // Notify UI
        notifyListeners(filePath, locData);
    }

    /**
     * Marks a file as having a pending Copilot completion.
     * The next document change for this file within the window will be
     * attributed to Copilot.
     */
    public void markCopilotCompletionPending(String filePath) {
        pendingCopilotTimestamps.put(filePath, System.currentTimeMillis());
    }

    /**
     * Checks if there is a pending Copilot completion for this file
     * within a 2-second window.
     */
    public boolean isCopilotCompletionPending(String filePath) {
        Long ts = pendingCopilotTimestamps.get(filePath);
        if (ts == null) return false;
        boolean pending = (System.currentTimeMillis() - ts) < 2000;
        if (!pending) {
            pendingCopilotTimestamps.remove(filePath);
        }
        return pending;
    }

    /**
     * Consumes the pending Copilot flag for a file (one-shot).
     */
    public boolean consumeCopilotPending(String filePath) {
        Long ts = pendingCopilotTimestamps.remove(filePath);
        return ts != null && (System.currentTimeMillis() - ts) < 2000;
    }

    /**
     * Returns true if the deletion can be attributed to a recent AI insertion.
     * If true, it consumes the rollback budget for that file.
     */
    public boolean consumeAiRollback(String filePath, int linesRemoved) {
        if (linesRemoved <= 0) return false;
        Deque<AiInsertion> deque = recentAiInsertions.get(filePath);
        if (deque == null) return false;

        long now = System.currentTimeMillis();
        synchronized (deque) {
            pruneOldInsertionsLocked(deque, now);
            int available = 0;
            for (AiInsertion insertion : deque) {
                available += insertion.remainingLines;
                if (available >= linesRemoved) break;
            }
            if (available < linesRemoved) {
                return false;
            }

            int remaining = linesRemoved;
            while (remaining > 0 && !deque.isEmpty()) {
                AiInsertion insertion = deque.peekLast();
                int used = Math.min(remaining, insertion.remainingLines);
                insertion.remainingLines -= used;
                remaining -= used;
                if (insertion.remainingLines == 0) {
                    deque.removeLast();
                }
            }
            if (deque.isEmpty()) {
                recentAiInsertions.remove(filePath);
            }
            return true;
        }
    }

    // =========================================================
    // Line count tracking
    // =========================================================

    public void updateLastNonEmptyLineCount(String filePath, int lineCount) {
        lastNonEmptyLineCountMap.put(filePath, lineCount);
    }

    public int getLastNonEmptyLineCount(String filePath) {
        return lastNonEmptyLineCountMap.getOrDefault(filePath, 0);
    }

    // =========================================================
    // Statistics queries
    // =========================================================

    public LocData getLocData(String filePath) {
        return fileLocMap.getOrDefault(filePath, new LocData(filePath));
    }

    public LocData getProjectTotals() {
        LocData totals = new LocData("__project__");
        for (LocData d : fileLocMap.values()) {
            totals.setAiLines(totals.getAiLines() + d.getAiLines());
            totals.setManualLines(totals.getManualLines() + d.getManualLines());
        }
        return totals;
    }

    public Map<String, LocData> getAllFileData() {
        return Collections.unmodifiableMap(fileLocMap);
    }

    public List<LocData> getTopFiles(int limit) {
        return fileLocMap.values().stream()
            .sorted(Comparator.comparingInt(LocData::getTotalLines).reversed())
            .limit(limit)
            .toList();
    }

    // =========================================================
    // Reset
    // =========================================================

    public void resetAll() {
        fileLocMap.clear();
        lastNonEmptyLineCountMap.clear();
        pendingCopilotTimestamps.clear();
        recentAiInsertions.clear();
        persistence.resetProjectData(getProjectPath());
        notifyListeners("__all__", new LocData("__all__"));
    }

    public void resetFile(String filePath) {
        LocData data = fileLocMap.get(filePath);
        if (data != null) {
            data.reset();
            persistence.saveLocData(getProjectPath(), filePath, data);
            notifyListeners(filePath, data);
        }
        recentAiInsertions.remove(filePath);
    }

    // =========================================================
    // Listeners
    // =========================================================

    public void addListener(LocChangeListener listener) {
        listeners.add(listener);
    }

    public void removeListener(LocChangeListener listener) {
        listeners.remove(listener);
    }

    private void notifyListeners(String filePath, LocData locData) {
        for (LocChangeListener listener : listeners) {
            listener.onLocChanged(filePath, locData);
        }
    }

    // =========================================================
    // Persistence helpers
    // =========================================================

    private void loadPersistedData() {
        String projectPath = getProjectPath();
        Map<String, int[]> saved = persistence.getAllProjectData(projectPath);
        for (Map.Entry<String, int[]> entry : saved.entrySet()) {
            LocData locData = new LocData(entry.getKey());
            locData.setAiLines(entry.getValue()[0]);
            locData.setManualLines(entry.getValue()[1]);
            fileLocMap.put(entry.getKey(), locData);
        }
    }

    private String getProjectPath() {
        return project.getBasePath() != null ? project.getBasePath() : project.getName();
    }

    private void recordAiInsertion(String filePath, int linesAdded) {
        if (linesAdded <= 0) return;
        Deque<AiInsertion> deque = recentAiInsertions.computeIfAbsent(
            filePath, k -> new ArrayDeque<>()
        );
        long now = System.currentTimeMillis();
        synchronized (deque) {
            pruneOldInsertionsLocked(deque, now);
            deque.addLast(new AiInsertion(linesAdded, now));
        }
    }

    private void pruneOldInsertionsLocked(Deque<AiInsertion> deque, long now) {
        while (!deque.isEmpty()) {
            AiInsertion first = deque.peekFirst();
            if (first == null) return;
            if (now - first.timestamp <= AI_ROLLBACK_WINDOW_MS) {
                return;
            }
            deque.removeFirst();
        }
    }
}
