# P6 — Screens: Home, Learn, Vocab SRS, Exam, Profile

**Commit:** `ceec007` · 2026-10-09 · 30 files, +4,640 / −97

## Goal

Build the real application: every tab a working screen backed by a ViewModel reading real
content and real progress — no placeholders.

## What was built

### The 6 screens + 6 ViewModels

| Screen | ViewModel | Responsibility |
|---|---|---|
| `HomeScreen` | `HomeViewModel` | dashboard: streak, due count, chapter shortcuts, review summary |
| `LearnScreen` | `LearnViewModel` | chapter roadmap → sections, completion state |
| `SectionScreen` | `SectionViewModel` | **the lesson runner**: core pages, grammar, patterns, writing, practice |
| `VocabScreen` | `VocabViewModel` | SRS review queue — card front, reveal, rating |
| `ExamScreen` | `ExamViewModel` | exam session: questions, grading, results, concept saving |
| `ProfileScreen` | `ProfileViewModel` | stats, settings, backup/restore, badges |

Plus `Widgets.kt` (517 lines) — screen-agnostic composables shared by all of them.

### Architecture pattern (repeated in all six)

```kotlin
class XxxViewModel(private val c: AppContainer) : ViewModel() {
    private val _uiState = MutableStateFlow(XxxUiState())
    val uiState: StateFlow<XxxUiState> = _uiState.asStateFlow()

    companion object {
        val Factory = viewModelFactory { initializer { XxxViewModel(container) } }
    }
}
```

- Screen: `val state by vm.uiState.collectAsState()` → branches on state fields.
- No screen imports a repository directly — everything goes through the ViewModel.
- **Invariant I5 holds by construction:** screens render whatever `ContentRepository`
  returned; nothing is hardcoded.

### Content flow into screens

```
HomeViewModel.bootstrap()
  ├─ ContentRepository.loadManifest → per chapter: loadIndex → seedRoadmap (Room)
  └─ ContentSyncManager.sync → OTA refresh (Outcome logged)
```

Roadmap seeding is idempotent: first section `ACTIVE`, rest `LOCKED`.

### Widgets.kt — shared pieces

Stat tiles, section cards, progress rows, empty/loading states, glass card wrappers — the
vocabulary that keeps the six screens visually consistent.

## Verification

- All five tabs reachable and functional.
- Reading a section advances progress; completing it activates the next.
- SRS queue fills from content and grades via SM-2.
- Exam grades and records attempts; concepts save.
- 31/31 tests still green.

## Design issues found in this phase (fixed later)

| Issue | Where | Fixed |
|---|---|---|
| Silent failures — VMs `Logger.w` instead of surfacing an error state | `HomeViewModel`, `VocabViewModel` | **P7b (planned)** |
| `StatTile` label clipped: "exam s", "exams passed" | `Widgets.kt` `maxLines = 2` + ellipsis; also `HomeScreen` 3-tile row, `ProfileScreen` "exams passed" | **P7b (planned)** |
| Loading skeleton too static | Home | `82995c6` pulsing skeleton |
| Card/glass chrome not matching the theme | all | `74cf5bb`, `63e27fd` |
| Profile text legibility | `ProfileScreen` | `63e27fd` |

## Where it shows up later

- P7b is *entirely* about hardening what this phase shipped.
- Full signatures → [`../api/06-viewmodels.md`](../api/06-viewmodels.md),
  [`../api/07-screens.md`](../api/07-screens.md)
