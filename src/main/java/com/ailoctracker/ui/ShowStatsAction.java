package com.ailoctracker.ui;

import com.ailoctracker.model.LocData;
import com.ailoctracker.services.LocTrackerService;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;
import java.awt.*;
import java.text.DecimalFormat;

/**
 * Action to show a quick LOC statistics dialog from the Tools menu.
 */
public class ShowStatsAction extends AnAction {

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        if (project == null) return;

        LocTrackerService service = LocTrackerService.getInstance(project);
        LocData totals = service.getProjectTotals();

        new StatsDialog(project, totals).show();
    }

    static class StatsDialog extends DialogWrapper {
        private final LocData totals;

        protected StatsDialog(Project project, LocData totals) {
            super(project);
            this.totals = totals;
            setTitle("AI LOC Tracker — Project Statistics");
            init();
        }

        @Override
        protected @Nullable JComponent createCenterPanel() {
            JPanel panel = new JPanel(new GridLayout(5, 2, 16, 8));
            panel.setBorder(BorderFactory.createEmptyBorder(16, 24, 16, 24));

            DecimalFormat fmt = new DecimalFormat("0.0");

            addRow(panel, "🤖 AI Generated Lines:", String.valueOf(totals.getAiLines()));
            addRow(panel, "✍  Manual Lines:", String.valueOf(totals.getManualLines()));
            addRow(panel, "📄 Total Lines:", String.valueOf(totals.getTotalLines()));
            addRow(panel, "🎯 AI Percentage:", fmt.format(totals.getAiPercentage()) + "%");
            addRow(panel, "💪 Manual Percentage:", fmt.format(totals.getManualPercentage()) + "%");

            return panel;
        }

        private void addRow(JPanel panel, String label, String value) {
            JLabel lbl = new JLabel(label);
            lbl.setFont(new Font("Segoe UI", Font.PLAIN, 13));
            JLabel val = new JLabel(value);
            val.setFont(new Font("Segoe UI", Font.BOLD, 13));
            panel.add(lbl);
            panel.add(val);
        }
    }
}
