# AI LOC Tracker — IntelliJ IDEA Plugin

Track **AI-generated** vs **manually written** lines of code in real time, with GitHub Copilot integration.

---

## Features

| Feature | Description |
|---------|-------------|
| 🤖 AI Line Tracking | Detects lines inserted by GitHub Copilot |
| ✍ Manual Line Tracking | Counts lines typed by the developer |
| 📊 Donut Chart | Visual project-wide distribution |
| 📁 Per-File Breakdown | Table showing AI/Manual split for each file |
| 💾 Persistent Storage | Data survives IDE restarts |
| 📌 Status Bar Widget | Quick `🤖 N | ✍ M` readout at the bottom |
| 🔧 Tools Menu | Quick access to stats and reset |

---

Empty or whitespace-only lines are ignored in LOC counts.

## How Copilot Detection Works

The plugin uses a **multi-layered heuristic approach**:

### Layer 1: Lookup Listener (Primary)
When a GitHub Copilot completion popup is shown in IntelliJ, the plugin registers a
`LookupListener`. When the user accepts a suggestion (`Tab` / `Enter`), the lookup item's
class name is inspected for Copilot-specific identifiers.  
→ Next document change = **AI lines**

### Layer 2: Large Atomic Insertion Heuristic (Fallback)
Copilot inserts multi-line completions as a **single atomic** `DocumentEvent`.  
Manual typing generates one character per event.  
If a single event adds **3+ lines** of non-empty content, it's classified as AI.

### Layer 3: Everything else = Manual
Single-line edits, deletions, refactors — attributed to the human developer.

---

## Project Structure

```
ai-loc-tracker/
├── build.gradle
├── settings.gradle
├── README.md
└── src/main/
    ├── java/com/ailoctracker/
    │   ├── listeners/
    │   │   └── EditorDocumentListener.java   ← Core change detector
    │   ├── model/
    │   │   ├── LocData.java                  ← Data model
    │   │   └── ChangeEvent.java              ← Change event model
    │   ├── services/
    │   │   ├── LocTrackerService.java         ← Project-level service
    │   │   └── LocPersistenceService.java     ← XML persistence
    │   └── ui/
    │       ├── LocTrackerToolWindowFactory.java ← Main UI panel
    │       ├── LocStatusBarWidgetFactory.java   ← Status bar widget
    │       ├── ShowStatsAction.java             ← Tools > Show stats
    │       └── ResetStatsAction.java            ← Tools > Reset
    └── resources/
        ├── META-INF/plugin.xml
        └── icons/plugin_icon.svg
```

---

## Build & Run

### Prerequisites
- JDK 17+
- Gradle 8+
- IntelliJ IDEA (for running the sandbox)

### Commands

```bash
# Build the plugin
./gradlew build

# Run in a sandboxed IntelliJ instance
./gradlew runIde

# Build a distributable .zip
./gradlew buildPlugin
```

The distributable will be at:
```
build/distributions/ai-loc-tracker-1.0.0.zip
```

### Install Manually
1. Go to **Settings → Plugins → ⚙ → Install Plugin from Disk…**
2. Select the `.zip` file
3. Restart IntelliJ

---

## Usage

1. Open any project with **GitHub Copilot** installed
2. The **AI LOC Tracker** panel appears at the bottom of the IDE
3. Start coding — AI and manual lines are tracked automatically
4. Click the status bar widget (`🤖 N | ✍ M`) to open the panel
5. Access **Tools → AI LOC Tracker** for quick stats or reset

---

## Compatibility

| IntelliJ Version | Status |
|-----------------|--------|
| 2023.3+ | ✅ Supported |
| 2024.x | ✅ Supported |

---

## Architecture Notes

- **`LocTrackerService`** is a **project-level** service (one per open project)
- **`LocPersistenceService`** is an **application-level** service (shared, saves to `aiLocTracker.xml`)
- The plugin hooks into IntelliJ's `DocumentListener` framework — no private APIs used
- Copilot detection uses reflection on lookup item class names for robustness across Copilot versions
