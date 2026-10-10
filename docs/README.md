# German+ — Documentation

> Complete technical documentation for the German+ Android app (package `com.germanflow.app`).
> Written so the project can be **understood, maintained, and recreated** from docs alone.

**Status:** P0–P6 shipped · P7a done · P7b/P7c pending · docs = P7d

---

## How to read this

| If you want… | Go to |
|---|---|
| A 10-minute orientation | [`architecture/00-overview.md`](architecture/00-overview.md) |
| The build history, phase by phase | [`phases/README.md`](phases/README.md) |
| Exact function signatures | [`api/`](api/) |
| How data moves | [`architecture/02-dataflow.md`](architecture/02-dataflow.md) |
| Call order for a specific flow | [`behavior/sequence.md`](behavior/sequence.md) |
| To **recreate** the project | read phases in order → then `api/` per package |

### Reading order for a new maintainer

1. **`architecture/00-overview`** — layers, the four invariants, content pipeline.
2. **`phases/README`** — what was built when, and the bug archaeology.
3. **`architecture/01-packages`** — package + class structure.
4. **`api/`** for the package you're touching.
5. **`behavior/`** when you need to reason about ordering or state.

---

## Architecture

| Doc | Contents |
|---|---|
| [00-overview.md](architecture/00-overview.md) | layered architecture, **the four invariants**, module shape, content pipeline, decision log |
| [01-packages.md](architecture/01-packages.md) | package diagram, class diagrams per layer, Room entity diagram, glass-engine class diagram |
| [02-dataflow.md](architecture/02-dataflow.md) | the four stores, content flow, progress flow, SRS flow, backup flow, settings, Firebase degradation |
| [03-deployment.md](architecture/03-deployment.md) | deployment diagram, process boundaries, debug vs release, storage locations, external deps |
| [04-composite-structure.md](architecture/04-composite-structure.md) | composite structure of `AppContainer`, the UI shell, `ContentRepository`, sync, the glass engine |
| [05-object-diagrams.md](architecture/05-object-diagrams.md) | object snapshots: cold start, post-sync, VM+UiState, SRS deck, back stack, backup |

## Behaviour

| Doc | Contents |
|---|---|
| [sequence.md](behavior/sequence.md) | 7 sequence diagrams — cold start, lesson, SRS, exam, backup/restore, PR→device, error contract |
| [activity.md](behavior/activity.md) | 5 activity diagrams — sync decisions, lesson completion, SM-2 branches, auth gating, reminder re-arm |
| [state-machines.md](behavior/state-machines.md) | 7 state machines — section/chapter status, SRS lifecycle, UI state, auth, sync outcome, pager |

## Phases

| Doc | Phase |
|---|---|
| [phases/README.md](phases/README.md) | **index** — timeline, build order, bug archaeology, test suite |
| [P0-rebuild.md](phases/P0-rebuild.md) | fresh skeleton, `AppResult`, manual DI |
| [P1-design-system.md](phases/P1-design-system.md) | tokens, theme, IOS* component kit |
| [P2-glass-shell.md](phases/P2-glass-shell.md) | glass render engine port + 5-tab nav |
| [P3-content-pipeline.md](phases/P3-content-pipeline.md) | split schema, repo, sync v2, validator |
| [P4-progress-srs.md](phases/P4-progress-srs.md) | Room, SM-2, DataStore, DI |
| [P5-firebase.md](phases/P5-firebase.md) | auth, backup, telemetry, degradation |
| [P6-screens.md](phases/P6-screens.md) | all real screens |
| [P7-ship.md](phases/P7-ship.md) | identity, polish, hardening, release |

## API reference — all 97 Kotlin sources, full signatures

| Doc | Files | Covers |
|---|---:|---|
| [01-core-di.md](api/01-core-di.md) | 11 | `AppResult`/`AppError`, `Logger`, `Analytics`, `Crash`, `FirebaseGate`, `ReminderScheduler`, `Tasks`, `AppContainer`, `MainActivity`, `GermanFlowApplication` |
| [02-data.md](api/02-data.md) | 15 | `ContentRepository`, `Curriculum` schema, `ContentSyncManager`, Room entities/DAOs, `ProgressRepository`, `SrsRepository`, `Sm2`, `StreakLogic`, `Badges`, `SettingsRepository`, `AuthRepository`, `ProgressSyncRepository`, `ProgressSnapshot` |
| [03-glass-backdrop.md](api/03-glass-backdrop.md) | 32 | the liquid-glass engine: backdrops, effects, highlight/shadow, AGSL shaders, internal recorder/cache |
| [04-navigation-glass-ui.md](api/04-navigation-glass-ui.md) | 7 | `FloatingTabBar`, `GlassSelectionPill`, `GlassSpring`, `GermanFlowApp`, `GlassTabBar`, `Routes`, `NavSignals` |
| [05-components-tokens.md](api/05-components-tokens.md) | 13 | IOS* component kit, `Atmosphere`, `Motion`, `Theme`, and complete token tables (colors/spacing/type) |
| [06-viewmodels.md](api/06-viewmodels.md) | 6 | every ViewModel: `UiState` fields, flows, factories, user actions |
| [07-screens.md](api/07-screens.md) | 7 | every screen composable + `Widgets.kt` shared library |
| [08-tests.md](api/08-tests.md) | 6 | the 31 unit tests: what each asserts |

---

## The four invariants

Recreate the app, keep these:

1. **Errors are values, not exceptions** — every fallible call returns `AppResult<T>`.
2. **Curriculum is never in Firebase** — public GitHub repo, PR → CI validator → merge = live.
3. **Firebase is optional** — anonymous-first auth, app runs fully as guest.
4. **Backup never auto-overwrites** — explicit directions; restore previews first.

Plus **I5:** no hardcoded content in screens.

---

## Repository layout

```
app/src/main/java/com/germanflow/app/
├── GermanFlowApplication.kt, MainActivity.kt
├── core/          AppResult · Logger · Analytics · Crash · FirebaseGate · ReminderScheduler · Tasks
├── di/            AppContainer · LocalAppContainer          (manual DI, no Hilt)
├── data/
│   ├── auth/      AuthRepository
│   ├── cloud/     ProgressSnapshot · ProgressSyncRepository
│   ├── content/   ContentRepository · models/Curriculum
│   ├── db/        AppDatabase · Daos · Entities             (Room, 8 entities)
│   ├── progress/  ProgressRepository · StreakLogic · Badges
│   ├── settings/  SettingsRepository                        (DataStore)
│   ├── srs/       Sm2 · SrsRepository
│   └── sync/      ContentSyncManager                        (OTA)
└── ui/
    ├── components/  IOS* kit · Atmosphere · Motion
    ├── glass/       liquid-glass engine (35 files)
    ├── navigation/  GermanFlowApp · GlassTabBar · Routes · NavSignals
    ├── screens/     6 screens · 6 ViewModels · Widgets
    ├── theme/       Theme
    └── tokens/      Color · Spacing · Typography

app/src/test/       31 unit tests
tools/curriculum/   validate.py · validate.yml (CI gate) · README
docs/               this documentation set
```

## Key facts

| | |
|---|---|
| Package | `com.germanflow.app` (display label **German+**) |
| Sources | 97 Kotlin files, ~12.8k lines |
| Tests | 31/31 (`.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest`) |
| Content repo | `github.com/some-rao/curriculum-data` (public) |
| Remote | `github.com/some-rao/german-plus` |
| Build system | Gradle Kotlin DSL, single `:app` module, version catalog |
| DI | manual `AppContainer` — no Hilt |
| Min SDK target | Android 15 device verified |

## Other docs

- [`P7_SHIP_PLAN.md`](P7_SHIP_PLAN.md) — the active ship plan with per-phase checklists.
- [`FIREBASE_SETUP.md`](FIREBASE_SETUP.md) — console setup: Firestore rules, UI call table.
- [`../DESIGN.md`](../DESIGN.md) — design spec (title/roadmap stale; code is authority).
- [`../tools/curriculum/README.md`](../tools/curriculum/README.md) — content authoring guide.
