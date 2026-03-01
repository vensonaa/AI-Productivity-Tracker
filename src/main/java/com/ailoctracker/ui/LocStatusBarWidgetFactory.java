package com.ailoctracker.ui;

import com.ailoctracker.model.LocData;
import com.ailoctracker.services.LocTrackerService;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.fileEditor.FileEditorManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.wm.StatusBar;
import com.intellij.openapi.wm.StatusBarWidget;
import com.intellij.openapi.wm.StatusBarWidgetFactory;
import com.intellij.util.Consumer;
import org.jetbrains.annotations.Nls;
import org.jetbrains.annotations.NonNls;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.event.MouseEvent;

/**
 * Status bar widget showing live AI vs Manual LOC for the current file.
 * Format: "🤖 42 | ✍ 108"
 */
public class LocStatusBarWidgetFactory implements StatusBarWidgetFactory {

    @Override
    public @NonNls @NotNull String getId() {
        return "AiLocStatusBar";
    }

    @Override
    public @Nls @NotNull String getDisplayName() {
        return "AI LOC Tracker";
    }

    @Override
    public boolean isAvailable(@NotNull Project project) {
        return true;
    }

    @Override
    public @NotNull StatusBarWidget createWidget(@NotNull Project project) {
        return new LocStatusBarWidget(project);
    }

    @Override
    public void disposeWidget(@NotNull StatusBarWidget widget) {
        widget.dispose();
    }

    @Override
    public boolean canBeEnabledOn(@NotNull StatusBar statusBar) {
        return true;
    }

    // =========================================================
    // Widget implementation
    // =========================================================

    static class LocStatusBarWidget implements StatusBarWidget, StatusBarWidget.TextPresentation {

        private final Project project;
        private StatusBar statusBar;
        private String text = "🤖 0 | ✍ 0";

        LocStatusBarWidget(Project project) {
            this.project = project;

            // Listen for LOC changes and update widget
            LocTrackerService service = LocTrackerService.getInstance(project);
            service.addListener((filePath, locData) ->
                ApplicationManager.getApplication().invokeLater(this::updateText)
            );
        }

        @Override
        public @NonNls @NotNull String ID() {
            return "AiLocStatusBar";
        }

        @Override
        public @Nullable WidgetPresentation getPresentation() {
            return this;
        }

        @Override
        public void install(@NotNull StatusBar statusBar) {
            this.statusBar = statusBar;
        }

        @Override
        public void dispose() {}

        @Override
        public @NotNull String getText() {
            return text;
        }

        @Override
        public float getAlignment() {
            return 0;
        }

        @Override
        public @Nullable String getTooltipText() {
            LocData totals = LocTrackerService.getInstance(project).getProjectTotals();
            return String.format(
                "AI LOC Tracker (Project)\n🤖 AI Lines: %d (%.1f%%)\n✍ Manual Lines: %d (%.1f%%)\nTotal: %d",
                totals.getAiLines(), totals.getAiPercentage(),
                totals.getManualLines(), totals.getManualPercentage(),
                totals.getTotalLines()
            );
        }

        @Override
        public @Nullable Consumer<MouseEvent> getClickConsumer() {
            return event -> {
                // Open the tool window on click
                com.intellij.openapi.wm.ToolWindowManager.getInstance(project)
                    .getToolWindow("AI LOC Tracker")
                    .show(null);
            };
        }

        private void updateText() {
            VirtualFile[] files = FileEditorManager.getInstance(project).getSelectedFiles();
            if (files.length > 0) {
                LocData data = LocTrackerService.getInstance(project).getLocData(files[0].getPath());
                text = String.format("🤖 %d | ✍ %d", data.getAiLines(), data.getManualLines());
            } else {
                LocData totals = LocTrackerService.getInstance(project).getProjectTotals();
                text = String.format("🤖 %d | ✍ %d", totals.getAiLines(), totals.getManualLines());
            }
            if (statusBar != null) {
                statusBar.updateWidget(ID());
            }
        }
    }
}
