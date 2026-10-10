# German+

> Native Android app that teaches German (A1 → A2, B1/B2 later) to self-learners.
> Everything is explained in English, structured like the textbook, delivered with an
> Apple-HIG × liquid-glass design language.

**Display label:** German+ · **Package:** `com.germanflow.app` (kept deliberately — renaming a
package touches every import for no runtime benefit)

**Stack:** Kotlin · Jetpack Compose · minSdk 26 · Room · DataStore · kotlinx-serialization ·
Firebase (Auth/Firestore/Crashlytics — *all optional*) · manual DI (no Hilt)

---

## Documentation

> **Full docs live in [`docs/`](docs/README.md)** — architecture, UML diagrams, per-phase
> history, and complete API reference for all 97 source files.

| I want… | Go to |
|---|---|
| Orientation / architecture | [`docs/architecture/00-overview.md`](docs/architecture/00-overview.md) |
| What was built, phase by phase | [`docs/phases/README.md`](docs/phases/README.md) |
| Function signatures | [`docs/api/`](docs/api/) |
| Data flow, sequences, state machines | [`docs/architecture/02-dataflow.md`](docs/architecture/02-dataflow.md), [`docs/behavior/`](docs/behavior/) |

---

## App map (v1)

| Tab | Contents |
| --- | --- |
| 🏠 Home | Streak · daily goal ring · current lesson hero card · due reviews · achievement showcase |
| 📖 Learn | Chapter roadmap → sections with modules: Core Learning (paged, light, English-bridged) · Grammar · Vocab · Pattern · Writing (word-pool builder) · Practice questions |
| 🎴 Vocab | Daily SRS deck · chapter-wise decks · search · rich word cards (level, gender, IPA, plural, English meanings, examples) |
| 📝 Exam | Goethe A2 simulation per chapter · "Save concept" from any question |
| 👤 Profile | Stats · exams passed · badges · settings · reminders · theme · backup/restore |

**Not in v1 (future):** Speaking Lab, AI tutor, B1/B2 levels.

---

## Architecture

```
app/src/main/java/com/germanflow/app/
├── GermanFlowApplication.kt, MainActivity.kt
├── core/          AppResult · Logger · Analytics · Crash · FirebaseGate · ReminderScheduler
├── di/            AppContainer · LocalAppContainer          # manual DI, no framework magic
├── data/
│   ├── auth/      AuthRepository                            # anonymous-first
│   ├── cloud/     ProgressSnapshot · ProgressSyncRepository # explicit-direction backup
│   ├── content/   ContentRepository · models/Curriculum     # tiered cache ⇐ asset
│   ├── db/        AppDatabase · Daos · Entities             # Room, 8 entities
│   ├── progress/  ProgressRepository · StreakLogic · Badges
│   ├── settings/  SettingsRepository                        # DataStore
│   ├── srs/       Sm2 · SrsRepository                       # SM-2 spaced repetition
│   └── sync/      ContentSyncManager                        # OTA: changed files only
└── ui/
    ├── components/  IOS* kit · Atmosphere · Motion
    ├── glass/       liquid-glass render engine (35 files)
    ├── navigation/  GermanFlowApp · GlassTabBar · Routes
    ├── screens/     6 screens · 6 ViewModels · Widgets
    ├── theme/       GermanFlowTheme
    └── tokens/      Color · Spacing · Typography             # DESIGN.md as code
```

### The four invariants

1. **Errors are values, not exceptions** — every fallible call returns `AppResult<T>`
   with a typed `AppError`. No silent catch, no surprise crash.
2. **Curriculum is never in Firebase** — content is a public GitHub repo; PR → CI validator
   → review → merge = live. Bundled fallback keeps the app 100% offline-capable.
3. **Firebase is optional** — anonymous-first auth, Google upgrade optional; the app runs
   fully as guest with Firebase absent.
4. **Backup never auto-overwrites** — backup and restore are explicit user directions;
   restore always previews the snapshot first.

Plus **I5:** no hardcoded content in screens — screens render whatever the manifest declares.

### Storage

| Store | What |
|---|---|
| APK assets | curriculum, read-only, ships with the app |
| `filesDir/curriculum/` | OTA cache — **wins over assets**, plus sync bookkeeping |
| Room | progress, SRS deck, review log, concepts, exam attempts, streaks |
| DataStore | `AppSettings` (theme, reminder, blur, prefs) |
| Firestore | progress snapshots **only** — never curriculum |

**API ladder:** phones below API 31 get solid surfaces, API 31+ real glass blur, API 33+ full
refraction.

---

## Build & test

```bash
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest --console=plain
# → 31/31 unit tests passing
```

Content validation (runs in CI on every PR):

```bash
python3 tools/curriculum/validate.py --root .
```

---

## Phase status

- [x] P0 — Reset: fresh project, git, deps
- [x] P1 — Design system (tokens + components)
- [x] P2 — Glass shell (render engine + 5-tab nav)
- [x] P3 — Content pipeline (split schema + sync v2 + validator)
- [x] P4 — Data layer (Room + SM-2 + DataStore + manual DI)
- [x] P5 — Firebase (auth + backup + telemetry + graceful degradation)
- [x] P6 — Screens (Home · Learn · Vocab · Exam · Profile)
- [ ] P7 — Ship · **P7a ✅** identity, backup fix ✅, content repo ✅, docs 🔄 · P7b/P7c pending

Details per phase → [`docs/phases/`](docs/phases/README.md)

---

## Repos

| Repo | Purpose |
|---|---|
| `some-rao/german-plus` | this app (source) |
| `some-rao/curriculum-data` | public curriculum content — PR → CI → merge = live on devices |

## References

- `DESIGN.md` — the design system spec (Apple HIG for Compose)
- `docs/P7_SHIP_PLAN.md` — the active ship plan
- `docs/FIREBASE_SETUP.md` — Firebase console setup
- `tools/curriculum/README.md` — content authoring guide
- `bitchord_reference/` — UI components from [BitChord](https://github.com/kushagrasinghx/BitChord) (GPL-3.0) used as reference/donors; see `bitchord_reference/REUSE_GUIDE.md`
- `_legacy_deutschflow/` — archived pre-rebuild code (gitignored, not compiled)
