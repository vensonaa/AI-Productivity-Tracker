package com.ailoctracker.services;

import com.ailoctracker.model.LocData;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.components.*;
import com.intellij.util.xmlb.XmlSerializerUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Application-level persistent service that stores LOC tracking data
 * across IDE sessions using IntelliJ's state persistence mechanism.
 */
@State(
    name = "AiLocTrackerPersistence",
    storages = @Storage("aiLocTracker.xml")
)
@Service(Service.Level.APP)
public final class LocPersistenceService implements PersistentStateComponent<LocPersistenceService.State> {

    /**
     * Serializable state class for XML persistence.
     */
    public static class State {
        // Map of projectPath -> Map of filePath -> [aiLines, manualLines]
        public Map<String, Map<String, int[]>> projectData = new HashMap<>();
    }

    private State state = new State();

    public static LocPersistenceService getInstance() {
        return ApplicationManager.getApplication().getService(LocPersistenceService.class);
    }

    @Override
    public @Nullable State getState() {
        return state;
    }

    @Override
    public void loadState(@NotNull State state) {
        XmlSerializerUtil.copyBean(state, this.state);
    }

    /**
     * Save LocData for a specific file within a project.
     */
    public void saveLocData(String projectPath, String filePath, LocData locData) {
        state.projectData
            .computeIfAbsent(projectPath, k -> new HashMap<>())
            .put(filePath, new int[]{locData.getAiLines(), locData.getManualLines()});
    }

    /**
     * Load LocData for a specific file within a project.
     */
    public LocData loadLocData(String projectPath, String filePath) {
        Map<String, int[]> files = state.projectData.get(projectPath);
        if (files == null) return new LocData(filePath);

        int[] data = files.get(filePath);
        if (data == null) return new LocData(filePath);

        LocData locData = new LocData(filePath);
        locData.setAiLines(data[0]);
        locData.setManualLines(data[1]);
        return locData;
    }

    /**
     * Get all saved file data for a project.
     */
    public Map<String, int[]> getAllProjectData(String projectPath) {
        return state.projectData.getOrDefault(projectPath, new HashMap<>());
    }

    /**
     * Reset all data for a project.
     */
    public void resetProjectData(String projectPath) {
        state.projectData.remove(projectPath);
    }
}
