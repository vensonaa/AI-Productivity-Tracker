package com.ailoctracker.listeners;

import com.ailoctracker.model.ChangeEvent;
import com.ailoctracker.services.LocTrackerService;
import com.intellij.codeInsight.lookup.LookupEvent;
import com.intellij.codeInsight.lookup.LookupListener;
import com.intellij.codeInsight.lookup.LookupManagerListener;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.editor.EditorFactory;
import com.intellij.openapi.editor.event.*;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.project.ProjectManagerListener;
import com.intellij.openapi.vfs.VirtualFile;
import org.jetbrains.annotations.NotNull;

/**
 * Listens for document changes across all open editors in a project.
 * 
 * Copilot Detection Strategy:
 * ─────────────────────────────────────────────────────────────────────────────
 * GitHub Copilot works through IntelliJ's standard completion framework.
 * When a user accepts a Copilot suggestion:
 *   1. A LookupItem is finalized (LookupEvent.itemSelected)
 *   2. A DocumentChange is fired immediately after
 * 
 * By listening to LookupManagerListener we can detect when a completion
 * popup is shown that originates from Copilot (identified by the lookup
 * element's provider ID containing "copilot" or by the timing heuristic).
 * 
 * Additionally we track large multi-line insertions that arrive in a single
 * DocumentEvent (Copilot inserts completions atomically, while manual typing
 * is character-by-character).
 * ─────────────────────────────────────────────────────────────────────────────
 */
public class EditorDocumentListener implements ProjectManagerListener {

    @Override
    public void projectOpened(@NotNull Project project) {
        LocTrackerService service = LocTrackerService.getInstance(project);

        // ── 1. Copilot Lookup Listener ────────────────────────────────────────
        // Subscribe to completion lookup events to detect Copilot acceptances
        project.getMessageBus().connect().subscribe(
            LookupManagerListener.TOPIC,
            (oldLookup, newLookup) -> {
                if (newLookup == null) return;
                newLookup.addLookupListener(new LookupListener() {
                    @Override
                    public void itemSelected(@NotNull LookupEvent event) {
                        if (event.getItem() == null) return;

                        // Detect Copilot items by class name or presentation text
                        String lookupClass = event.getItem().getClass().getName().toLowerCase();
                        String lookupString = event.getItem().getLookupString();
                        boolean isCopilot = lookupClass.contains("copilot")
                            || lookupClass.contains("github")
                            || isCopilotLookupItem(event.getItem());

                        if (isCopilot) {
                            Editor editor = newLookup.getEditor();
                            VirtualFile file = getVirtualFile(editor.getDocument());
                            if (file != null) {
                                // Mark this file: next document change = AI
                                service.markCopilotCompletionPending(file.getPath());
                            }
                        }
                    }
                });
            }
        );

        // ── 2. Document Change Listener ───────────────────────────────────────
        EditorFactory.getInstance().getEventMulticaster().addDocumentListener(
            new DocumentListener() {
                @Override
                public void beforeDocumentChange(@NotNull DocumentEvent event) {
                    // Capture line counts before change
                    Document doc = event.getDocument();
                    VirtualFile file = getVirtualFile(doc);
                    if (file == null || !isProjectFile(file, project)) return;
                    String filePath = file.getPath();
                    service.updateLastNonEmptyLineCount(filePath, countNonEmptyLines(doc));
                }

                @Override
                public void documentChanged(@NotNull DocumentEvent event) {
                    ApplicationManager.getApplication().executeOnPooledThread(() -> {
                        Document doc = event.getDocument();
                        VirtualFile file = getVirtualFile(doc);
                        if (file == null || !isProjectFile(file, project)) return;

                        String filePath = file.getPath();
                        int previousNonEmptyLineCount = service.getLastNonEmptyLineCount(filePath);
                        int currentNonEmptyLineCount = countNonEmptyLines(doc);
                        int linesDelta = currentNonEmptyLineCount - previousNonEmptyLineCount;

                        if (linesDelta == 0) {
                            service.updateLastNonEmptyLineCount(filePath, currentNonEmptyLineCount);
                            return; // no non-empty line change, skip
                        }

                        // ── Determine Source ──────────────────────────────────
                        ChangeEvent.Source source = determineSource(
                            event, filePath, linesDelta, service
                        );

                        ChangeEvent changeEvent = new ChangeEvent(
                            filePath,
                            linesDelta,
                            source,
                            event.getNewFragment().toString()
                        );

                        service.recordChange(changeEvent);
                        service.updateLastNonEmptyLineCount(filePath, currentNonEmptyLineCount);
                    });
                }
            },
            project // disposable parent
        );
    }

    // =========================================================
    // Source detection helpers
    // =========================================================

    /**
     * Determines whether a document change came from Copilot or manual input.
     *
     * Heuristics used (in order of priority):
     * 1. A Copilot lookup item was accepted just before this change.
     * 2. The change is a large multi-line block inserted atomically (>=3 lines).
     * 3. Everything else is treated as manual.
     */
    private ChangeEvent.Source determineSource(
        DocumentEvent event,
        String filePath,
        int linesDelta,
        LocTrackerService service
    ) {
        // Priority 1: Explicit Copilot flag set by lookup listener
        if (service.consumeCopilotPending(filePath)) {
            return ChangeEvent.Source.AI_COPILOT;
        }

        // Priority 2: Rollback of a recent AI insertion
        if (linesDelta < 0) {
            int removedLines = -linesDelta;
            if (service.consumeAiRollback(filePath, removedLines)) {
                return ChangeEvent.Source.AI_COPILOT;
            }
        }

        // Priority 3: Large atomic insertion heuristic
        // Copilot inserts multi-line completions as a single DocumentEvent.
        // Manual typing inserts one character at a time.
        if (linesDelta >= 3) {
            String newText = event.getNewFragment().toString();
            // Copilot completions are typically syntactically complete blocks
            if (looksLikeCopilotInsertion(newText, linesDelta)) {
                return ChangeEvent.Source.AI_COPILOT;
            }
        }

        return ChangeEvent.Source.MANUAL;
    }

    /**
     * Heuristic: Copilot completions tend to be multi-line, syntactically
     * structured, and do not end with a single newline only.
     */
    private boolean looksLikeCopilotInsertion(String text, int linesDelta) {
        if (text == null || text.isEmpty()) return false;
        // Multi-line insertions with actual code content
        long actualContentLines = text.lines()
            .filter(l -> !l.trim().isEmpty())
            .count();
        return actualContentLines >= 2 && linesDelta >= 3;
    }

    /**
     * Attempts to identify if a lookup item is from GitHub Copilot
     * by inspecting class hierarchy via reflection.
     */
    private boolean isCopilotLookupItem(com.intellij.codeInsight.lookup.LookupElement item) {
        try {
            Class<?> cls = item.getClass();
            while (cls != null) {
                if (cls.getName().toLowerCase().contains("copilot")
                    || cls.getName().toLowerCase().contains("github")) {
                    return true;
                }
                // Check interfaces too
                for (Class<?> iface : cls.getInterfaces()) {
                    if (iface.getName().toLowerCase().contains("copilot")) return true;
                }
                cls = cls.getSuperclass();
            }
        } catch (Exception ignored) {}
        return false;
    }

    private VirtualFile getVirtualFile(Document document) {
        return FileDocumentManager.getInstance().getFile(document);
    }

    private boolean isProjectFile(VirtualFile file, Project project) {
        String basePath = project.getBasePath();
        if (basePath == null) return false;
        String filePath = file.getPath();
        return filePath.startsWith(basePath) && !filePath.contains("/.idea/");
    }

    private int countNonEmptyLines(Document document) {
        CharSequence text = document.getCharsSequence();
        int count = 0;
        boolean hasNonWhitespace = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\n') {
                if (hasNonWhitespace) {
                    count++;
                }
                hasNonWhitespace = false;
            } else if (c != '\r' && !Character.isWhitespace(c)) {
                hasNonWhitespace = true;
            }
        }
        if (hasNonWhitespace) {
            count++;
        }
        return count;
    }
}
