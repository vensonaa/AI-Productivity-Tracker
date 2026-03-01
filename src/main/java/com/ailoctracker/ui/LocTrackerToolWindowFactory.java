package com.ailoctracker.ui;

import com.ailoctracker.model.LocData;
import com.ailoctracker.services.LocTrackerService;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.fileEditor.FileEditorManager;
import com.intellij.openapi.fileEditor.FileEditorManagerListener;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowFactory;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.content.Content;
import com.intellij.ui.content.ContentFactory;
import com.intellij.util.ui.JBUI;
import com.intellij.util.ui.UIUtil;
import org.jetbrains.annotations.NotNull;

import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.geom.Arc2D;
import java.awt.geom.RoundRectangle2D;
import java.text.DecimalFormat;
import java.util.List;
import java.util.Map;

/**
 * Tool Window Factory that creates the AI LOC Tracker panel.
 */
public class LocTrackerToolWindowFactory implements ToolWindowFactory {

    @Override
    public void createToolWindowContent(@NotNull Project project, @NotNull ToolWindow toolWindow) {
        LocTrackerPanel panel = new LocTrackerPanel(project);
        ContentFactory contentFactory = ContentFactory.getInstance();
        Content content = contentFactory.createContent(panel.getRoot(), "", false);
        toolWindow.getContentManager().addContent(content);
    }

    // =========================================================
    // Main Panel
    // =========================================================

    static class LocTrackerPanel {

        private final Project project;
        private final LocTrackerService service;
        private final JPanel root;

        // Summary cards
        private final JLabel totalAiLabel = new JLabel("0");
        private final JLabel totalManualLabel = new JLabel("0");
        private final JLabel totalLinesLabel = new JLabel("0");
        private final JLabel aiPercentLabel = new JLabel("0%");

        // Current file labels
        private final JLabel fileAiLabel = new JLabel("0");
        private final JLabel fileManualLabel = new JLabel("0");
        private final JLabel fileNameLabel = new JLabel("No file open");

        // Donut chart
        private final DonutChartPanel donutChart = new DonutChartPanel();

        // File table
        private final DefaultTableModel tableModel;
        private final JTable fileTable;

        private static final Color AI_COLOR = new Color(99, 102, 241);
        private static final Color MANUAL_COLOR = new Color(34, 197, 94);
        private static final Color CARD_BG = new Color(30, 30, 35);
        private static final Color PANEL_BG = new Color(22, 22, 27);
        private static final Color TEXT_PRIMARY = new Color(240, 240, 245);
        private static final Color TEXT_SECONDARY = new Color(150, 150, 160);
        private static final DecimalFormat PCT_FMT = new DecimalFormat("0.0");

        LocTrackerPanel(Project project) {
            this.project = project;
            this.service = LocTrackerService.getInstance(project);

            // Table model
            tableModel = new DefaultTableModel(
                new String[]{"File", "AI Lines", "Manual Lines", "Total", "AI %"}, 0
            ) {
                @Override public boolean isCellEditable(int r, int c) { return false; }
            };
            fileTable = createFileTable();

            root = buildUI();
            registerListeners();
            refresh();
        }

        JPanel getRoot() { return root; }

        // ── Build UI ──────────────────────────────────────────────────────────

        private JPanel buildUI() {
            JPanel panel = new JPanel(new BorderLayout(0, 0));
            panel.setBackground(PANEL_BG);
            panel.setBorder(JBUI.Borders.empty(12));

            // Header
            JLabel title = new JLabel("AI LOC Tracker");
            title.setFont(new Font("Segoe UI", Font.BOLD, 16));
            title.setForeground(TEXT_PRIMARY);
            title.setBorder(JBUI.Borders.emptyBottom(12));

            JButton refreshBtn = new JButton("↻ Refresh");
            styleButton(refreshBtn, new Color(60, 60, 70));
            refreshBtn.addActionListener(e -> refresh());

            JButton resetBtn = new JButton("✕ Reset All");
            styleButton(resetBtn, new Color(180, 50, 50));
            resetBtn.addActionListener(e -> {
                int confirm = JOptionPane.showConfirmDialog(root,
                    "Reset all LOC tracking data?", "Confirm Reset",
                    JOptionPane.YES_NO_OPTION);
                if (confirm == JOptionPane.YES_OPTION) {
                    service.resetAll();
                    refresh();
                }
            });

            JPanel headerPanel = new JPanel(new BorderLayout());
            headerPanel.setOpaque(false);
            headerPanel.add(title, BorderLayout.WEST);
            JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            btns.setOpaque(false);
            btns.add(refreshBtn);
            btns.add(resetBtn);
            headerPanel.add(btns, BorderLayout.EAST);

            // Summary cards row
            JPanel cardsPanel = new JPanel(new GridLayout(1, 4, 10, 0));
            cardsPanel.setOpaque(false);
            cardsPanel.add(createCard("AI Lines", totalAiLabel, AI_COLOR));
            cardsPanel.add(createCard("Manual Lines", totalManualLabel, MANUAL_COLOR));
            cardsPanel.add(createCard("Total Lines", totalLinesLabel, new Color(250, 204, 21)));
            cardsPanel.add(createCard("AI %", aiPercentLabel, new Color(236, 72, 153)));

            // Middle: donut chart + current file
            JPanel middlePanel = new JPanel(new GridLayout(1, 2, 10, 0));
            middlePanel.setOpaque(false);
            middlePanel.add(buildDonutSection());
            middlePanel.add(buildCurrentFileSection());

            // File table
            JPanel tablePanel = new JPanel(new BorderLayout());
            tablePanel.setBackground(CARD_BG);
            tablePanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(50, 50, 60), 1),
                JBUI.Borders.empty(10)
            ));
            JLabel tableTitle = new JLabel("Per-File Breakdown");
            tableTitle.setFont(new Font("Segoe UI", Font.BOLD, 13));
            tableTitle.setForeground(TEXT_PRIMARY);
            tableTitle.setBorder(JBUI.Borders.emptyBottom(8));
            tablePanel.add(tableTitle, BorderLayout.NORTH);
            tablePanel.add(new JBScrollPane(fileTable), BorderLayout.CENTER);

            // Layout
            JPanel content = new JPanel();
            content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
            content.setOpaque(false);
            content.add(cardsPanel);
            content.add(Box.createVerticalStrut(12));
            content.add(middlePanel);
            content.add(Box.createVerticalStrut(12));
            content.add(tablePanel);

            panel.add(headerPanel, BorderLayout.NORTH);
            panel.add(content, BorderLayout.CENTER);
            return panel;
        }

        private JPanel createCard(String title, JLabel valueLabel, Color accentColor) {
            JPanel card = new JPanel(new BorderLayout(0, 4));
            card.setBackground(CARD_BG);
            card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(accentColor.darker(), 1),
                JBUI.Borders.empty(12, 16)
            ));

            JLabel titleLabel = new JLabel(title);
            titleLabel.setFont(new Font("Segoe UI", Font.PLAIN, 11));
            titleLabel.setForeground(TEXT_SECONDARY);

            valueLabel.setFont(new Font("Segoe UI", Font.BOLD, 24));
            valueLabel.setForeground(accentColor);

            // Accent bar
            JPanel bar = new JPanel();
            bar.setBackground(accentColor);
            bar.setPreferredSize(new Dimension(0, 3));

            card.add(titleLabel, BorderLayout.NORTH);
            card.add(valueLabel, BorderLayout.CENTER);
            card.add(bar, BorderLayout.SOUTH);
            return card;
        }

        private JPanel buildDonutSection() {
            JPanel panel = new JPanel(new BorderLayout());
            panel.setBackground(CARD_BG);
            panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(50, 50, 60), 1),
                JBUI.Borders.empty(10)
            ));
            JLabel title = new JLabel("Project Distribution");
            title.setFont(new Font("Segoe UI", Font.BOLD, 13));
            title.setForeground(TEXT_PRIMARY);
            title.setBorder(JBUI.Borders.emptyBottom(8));
            panel.add(title, BorderLayout.NORTH);
            panel.add(donutChart, BorderLayout.CENTER);

            // Legend
            JPanel legend = new JPanel(new FlowLayout(FlowLayout.CENTER, 16, 4));
            legend.setOpaque(false);
            legend.add(createLegendItem("AI Generated", AI_COLOR));
            legend.add(createLegendItem("Manual", MANUAL_COLOR));
            panel.add(legend, BorderLayout.SOUTH);
            return panel;
        }

        private JPanel buildCurrentFileSection() {
            JPanel panel = new JPanel(new BorderLayout(0, 8));
            panel.setBackground(CARD_BG);
            panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(50, 50, 60), 1),
                JBUI.Borders.empty(10)
            ));

            JLabel title = new JLabel("Current File");
            title.setFont(new Font("Segoe UI", Font.BOLD, 13));
            title.setForeground(TEXT_PRIMARY);

            fileNameLabel.setFont(new Font("Segoe UI", Font.ITALIC, 11));
            fileNameLabel.setForeground(TEXT_SECONDARY);

            JPanel nameRow = new JPanel(new BorderLayout());
            nameRow.setOpaque(false);
            nameRow.add(title, BorderLayout.NORTH);
            nameRow.add(fileNameLabel, BorderLayout.CENTER);

            JPanel statsRow = new JPanel(new GridLayout(2, 2, 8, 8));
            statsRow.setOpaque(false);
            statsRow.add(createMiniCard("AI Lines", fileAiLabel, AI_COLOR));
            statsRow.add(createMiniCard("Manual Lines", fileManualLabel, MANUAL_COLOR));

            panel.add(nameRow, BorderLayout.NORTH);
            panel.add(statsRow, BorderLayout.CENTER);
            return panel;
        }

        private JPanel createMiniCard(String title, JLabel valueLabel, Color color) {
            JPanel card = new JPanel(new BorderLayout(0, 2));
            card.setBackground(new Color(38, 38, 45));
            card.setBorder(JBUI.Borders.empty(8, 12));

            JLabel t = new JLabel(title);
            t.setFont(new Font("Segoe UI", Font.PLAIN, 10));
            t.setForeground(TEXT_SECONDARY);

            valueLabel.setFont(new Font("Segoe UI", Font.BOLD, 18));
            valueLabel.setForeground(color);

            card.add(t, BorderLayout.NORTH);
            card.add(valueLabel, BorderLayout.CENTER);
            return card;
        }

        private JPanel createLegendItem(String label, Color color) {
            JPanel item = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
            item.setOpaque(false);
            JPanel dot = new JPanel() {
                @Override protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g;
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(color);
                    g2.fillOval(0, 0, 12, 12);
                }
            };
            dot.setPreferredSize(new Dimension(12, 12));
            dot.setOpaque(false);
            JLabel lbl = new JLabel(label);
            lbl.setFont(new Font("Segoe UI", Font.PLAIN, 11));
            lbl.setForeground(TEXT_SECONDARY);
            item.add(dot);
            item.add(lbl);
            return item;
        }

        private JTable createFileTable() {
            JTable table = new JTable(tableModel);
            table.setBackground(CARD_BG);
            table.setForeground(TEXT_PRIMARY);
            table.setGridColor(new Color(45, 45, 55));
            table.setSelectionBackground(new Color(99, 102, 241, 80));
            table.setSelectionForeground(TEXT_PRIMARY);
            table.setRowHeight(28);
            table.setFont(new Font("Segoe UI", Font.PLAIN, 12));
            table.getTableHeader().setBackground(new Color(38, 38, 50));
            table.getTableHeader().setForeground(TEXT_SECONDARY);
            table.getTableHeader().setFont(new Font("Segoe UI", Font.BOLD, 11));

            // Renderer for AI % column with color bar
            table.getColumnModel().getColumn(4).setCellRenderer(new DefaultTableCellRenderer() {
                @Override
                public Component getTableCellRendererComponent(JTable t, Object value, boolean sel, boolean focus, int row, int col) {
                    JPanel cell = new JPanel(new BorderLayout(4, 0));
                    cell.setBackground(sel ? new Color(99, 102, 241, 80) : CARD_BG);
                    String pct = value != null ? value.toString() : "0%";
                    double pctVal = 0;
                    try { pctVal = Double.parseDouble(pct.replace("%", "")); } catch (Exception ignored) {}
                    JLabel lbl = new JLabel(pct);
                    lbl.setForeground(AI_COLOR);
                    lbl.setFont(new Font("Segoe UI", Font.BOLD, 11));
                    cell.add(lbl, BorderLayout.WEST);
                    return cell;
                }
            });
            return table;
        }

        private void styleButton(JButton btn, Color bg) {
            btn.setBackground(bg);
            btn.setForeground(Color.WHITE);
            btn.setFont(new Font("Segoe UI", Font.PLAIN, 11));
            btn.setBorderPainted(false);
            btn.setFocusPainted(false);
            btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            btn.setBorder(JBUI.Borders.empty(5, 12));
        }

        // ── Refresh ───────────────────────────────────────────────────────────

        private void refresh() {
            LocData totals = service.getProjectTotals();
            totalAiLabel.setText(String.valueOf(totals.getAiLines()));
            totalManualLabel.setText(String.valueOf(totals.getManualLines()));
            totalLinesLabel.setText(String.valueOf(totals.getTotalLines()));
            aiPercentLabel.setText(PCT_FMT.format(totals.getAiPercentage()) + "%");

            donutChart.setData(totals.getAiLines(), totals.getManualLines());

            // Update table
            tableModel.setRowCount(0);
            List<LocData> files = service.getTopFiles(50);
            for (LocData data : files) {
                String fname = data.getFilePath();
                int slash = fname.lastIndexOf('/');
                if (slash >= 0) fname = fname.substring(slash + 1);
                tableModel.addRow(new Object[]{
                    fname,
                    data.getAiLines(),
                    data.getManualLines(),
                    data.getTotalLines(),
                    PCT_FMT.format(data.getAiPercentage()) + "%"
                });
            }

            // Update current file
            refreshCurrentFile();
        }

        private void refreshCurrentFile() {
            VirtualFile[] files = FileEditorManager.getInstance(project).getSelectedFiles();
            if (files.length > 0) {
                String path = files[0].getPath();
                LocData data = service.getLocData(path);
                fileNameLabel.setText(files[0].getName());
                fileAiLabel.setText(String.valueOf(data.getAiLines()));
                fileManualLabel.setText(String.valueOf(data.getManualLines()));
            } else {
                fileNameLabel.setText("No file open");
                fileAiLabel.setText("0");
                fileManualLabel.setText("0");
            }
        }

        // ── Listeners ─────────────────────────────────────────────────────────

        private void registerListeners() {
            service.addListener((filePath, locData) ->
                ApplicationManager.getApplication().invokeLater(this::refresh)
            );

            project.getMessageBus().connect().subscribe(
                FileEditorManagerListener.FILE_EDITOR_MANAGER,
                new FileEditorManagerListener() {
                    @Override
                    public void fileOpened(@NotNull FileEditorManager source, @NotNull VirtualFile file) {
                        ApplicationManager.getApplication().invokeLater(() -> refreshCurrentFile());
                    }
                    @Override
                    public void selectionChanged(@NotNull com.intellij.openapi.fileEditor.FileEditorManagerEvent event) {
                        ApplicationManager.getApplication().invokeLater(() -> refreshCurrentFile());
                    }
                }
            );
        }
    }

    // =========================================================
    // Donut Chart Component
    // =========================================================

    static class DonutChartPanel extends JPanel {
        private int aiLines = 0;
        private int manualLines = 0;
        private static final Color AI_COLOR = new Color(99, 102, 241);
        private static final Color MANUAL_COLOR = new Color(34, 197, 94);
        private static final Color BG_COLOR = new Color(30, 30, 35);
        private static final Color EMPTY_COLOR = new Color(50, 50, 60);

        DonutChartPanel() {
            setOpaque(false);
            setPreferredSize(new Dimension(180, 180));
        }

        void setData(int ai, int manual) {
            this.aiLines = ai;
            this.manualLines = manual;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            int w = getWidth(), h = getHeight();
            int size = Math.min(w, h) - 20;
            int x = (w - size) / 2, y = (h - size) / 2;
            int stroke = size / 5;

            int total = aiLines + manualLines;

            if (total == 0) {
                g2.setColor(EMPTY_COLOR);
                g2.setStroke(new BasicStroke(stroke, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
                g2.drawOval(x + stroke / 2, y + stroke / 2, size - stroke, size - stroke);
            } else {
                double aiAngle = 360.0 * aiLines / total;
                double manualAngle = 360.0 - aiAngle;

                // Draw manual segment
                g2.setColor(MANUAL_COLOR);
                g2.setStroke(new BasicStroke(stroke, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
                g2.draw(new Arc2D.Double(x + stroke / 2, y + stroke / 2,
                    size - stroke, size - stroke, 90, -manualAngle, Arc2D.OPEN));

                // Draw AI segment
                g2.setColor(AI_COLOR);
                g2.draw(new Arc2D.Double(x + stroke / 2, y + stroke / 2,
                    size - stroke, size - stroke, 90 - manualAngle, -aiAngle, Arc2D.OPEN));
            }

            // Center text
            g2.setColor(new Color(240, 240, 245));
            String pct = total == 0 ? "0%" :
                new DecimalFormat("0").format(100.0 * aiLines / total) + "%";
            g2.setFont(new Font("Segoe UI", Font.BOLD, size / 5));
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(pct,
                (w - fm.stringWidth(pct)) / 2,
                h / 2 + fm.getAscent() / 2 - fm.getDescent());

            g2.setColor(new Color(150, 150, 160));
            g2.setFont(new Font("Segoe UI", Font.PLAIN, size / 9));
            fm = g2.getFontMetrics();
            String sub = "AI";
            g2.drawString(sub, (w - fm.stringWidth(sub)) / 2, h / 2 + fm.getAscent() + size / 14);

            g2.dispose();
        }
    }
}
