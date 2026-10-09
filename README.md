# GermanFlow

> Temp name — a native Android app that teaches German (A1 → A2, B1/B2 later) to self-learners.
> Everything is explained in English, structured like the textbook, delivered with an
> Apple-HIG × liquid-glass design language.

**Stack:** Kotlin · Jetpack Compose · minSdk 26 · Room · DataStore · kotlinx-serialization · Firebase (Auth/Firestore/Analytics/Crashlytics)

## App map (v1)

| Tab | Contents |
| --- | --- |
| 🏠 Home | Streak · daily goal ring · current lesson hero card · due reviews · achievement showcase |
| 📖 Learn | Chapter roadmap → sections with modules: Core Learning (paged, light, English-bridged) · Grammar · Vocab · Pattern · Writing (word-pool builder) · Practice questions |
| 🎴 Vocab | Daily SRS deck · chapter-wise decks · search · rich word cards (level, gender, IPA, plural, English meanings, examples) |
| 📝 Exam | Goethe A2 simulation per chapter · "Save concept" from any question |
| 👤 Profile | Stats · exams passed · badges · settings · reminders · theme · backup sign-in |

**Not in v1 (future):** Speaking Lab, AI tutor, B1/B2 levels.

## Architecture

```
app/src/main/java/com/germanflow/app/
├── ui/
│   ├── tokens/          # Design tokens (Color, Typography, Spacing) — DESIGN.md as code
│   ├── theme/           # GermanFlowTheme (light / dark / system)
│   ├── components/      # Reusable components (BitChord-quality craft)
│   ├── navigation/      # 5-tab shell + routes
│   └── screens/         # home/ learn/ vocab/ exam/ profile/
├── data/
│   ├── content/         # Curriculum JSON models + ContentRepository
│   ├── progress/        # Room: SRS, progress, badges, saved concepts
│   ├── sync/            # OTA: manifest → changed files only, tiered cache
│   └── settings/        # DataStore: theme, goal, reminders
└── di/                  # Manual DI container (no framework magic)
```

- **Content** (lessons, vocab, exams) = JSON in a public GitHub repo, PR + CI validator + review → merge = live. Bundled fallback keeps the app 100% offline-capable.
- **Progress** (streaks, SRS state, badges) = Room on device, source of truth; optionally synced to Firestore when the user signs in.
- **API ladder:** phones below API 31 get solid surfaces, API 31+ real glass blur, API 33+ full refraction.

## Phase status

- [x] P0 — Reset: fresh project, git, deps
- [ ] P1 — Design system (tokens + components, written fresh)
- [ ] P2 — Glass shell (BitChord backdrop engine + 5-tab nav)
- [ ] P3 — Content pipeline (split schema + sync v2 + validator)
- [ ] P4 — Data layer (Room + SRS)
- [ ] P5 — Firebase (auth + sync + telemetry)
- [ ] P6 — Screens (Home · Learn · Vocab · Exam · Profile · Onboarding)
- [ ] P7 — Ship (notifications, polish, internal track)

## References

- `DESIGN.md` — the design system spec (Apple HIG for Compose)
- `bitchord_reference/` — UI components from [BitChord](https://github.com/kushagrasinghx/BitChord) (GPL-3.0) used as reference/donors; see `bitchord_reference/REUSE_GUIDE.md`
- `_legacy_deutschflow/` — archived pre-rebuild code (gitignored, not compiled)
