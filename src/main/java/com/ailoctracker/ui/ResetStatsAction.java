package com.ailoctracker.ui;

import com.ailoctracker.services.LocTrackerService;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import org.jetbrains.annotations.NotNull;

/**
 * Action to reset all LOC tracking data for the current project.
 */
public class ResetStatsAction extends AnAction {

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        if (project == null) return;

        int confirm = Messages.showYesNoDialog(
            project,
            "This will reset all AI and Manual LOC tracking data for this project.\n\nAre you sure?",
            "Reset LOC Statistics",
            Messages.getWarningIcon()
        );

        if (confirm == Messages.YES) {
            LocTrackerService.getInstance(project).resetAll();
            Messages.showInfoMessage(project, "LOC statistics have been reset.", "Reset Complete");
        }
    }
}
