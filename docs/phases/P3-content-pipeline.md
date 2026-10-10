# P3 — Content Pipeline: split schema, repo, sync v2, validator

**Commit:** `8fe2832` · 2026-10-09 · 15 files, +1,333 / −1

## Goal

Make curriculum a **versioned, split, over-the-air-updatable** asset sourced from a public
GitHub repo — with zero content in Firebase and zero content hardcoded in screens.

This phase establishes **invariant I2** and **I5**.

## What was done

### 1. Split schema (`data/content/models/Curriculum.kt`)

Instead of one giant content blob, content is split so sync only fetches what changed:

```
manifest.json                 → chapters[] (id, number, title, level, indexFile, version)
  chapter_NN/index.json       → sections[] + vocabFile + examFile refs
    chapter_NN/sN_*.json      → blocks[]          (v2 — was corePages/grammar/patterns/writing/practice)
    chapter_NN/vocab.json     → full word cards (Stimmung-style)
    chapter_NN/exam.json      → blocks[]          (v2 — was questions[])
```

> **Superseded shape.** P3 shipped `SUPPORTED_SCHEMA_VERSION = 1` with five fixed named slots
> on `Section` and `questions: List<ExamQuestion>` on `ExamPaper`. Those were replaced in
> **P8** by the ordered typed-block array, and `SUPPORTED_SCHEMA_VERSION` became `2`.
> The split *file layout*, the tiered read and the sync contract below are all unchanged —
> only the inner shape of the section and exam files moved. See `phases/P8-content-blocks.md`.

Every file carries `schemaVersion`. `SUPPORTED_SCHEMA_VERSION = 2`.

**Forward-compat rule:** a file with a *higher* `schemaVersion` is **skipped, not fatal** —
old clients keep working on old content. That's what makes OTA safe. Inside a file, an
unrecognised block *type* degrades to `UnknownBlock` and renders nothing, so a single
forward-looking field cannot blank a whole lesson.

### 2. `ContentRepository` — tiered read (cache ⇐ asset)

```
readTiered(path):
  1. filesDir/curriculum/path   ← OTA cache WINS
  2. assets/curriculum/path     ← bundled fallback
  3. neither → AppResult.Failure(AppError.Parse)
```

Parsing is `kotlinx-serialization` with `ignoreUnknownKeys = true`; a malformed file becomes
`AppResult.Failure(Parse)`, never a crash.

**Why cache-first:** an OTA update takes effect immediately, while the bundle guarantees
first-run and offline function. Proven on-device: chapter 2 exists *only* in the repo, so it
appearing in the roadmap proves the network path, not the bundle.

### 3. `ContentSyncManager` — sync v2

Steps: `GET manifest` → schema guard → per-file **version diff** against local bookkeeping →
download changed only → prune stale → write cached manifest → write bookkeeping.

```
filesDir/curriculum/            ← cache
filesDir/curriculum_sync.json   ← {"manifestVersion":1,"files":{"chapter_01/index.json":1,...}}
```

- `remoteBaseUrl` in the manifest supplies file URLs; `DEFAULT_REMOTE_MANIFEST` supplies the
  entry point.
- Failure contract: every step returns `AppResult`; nothing throws.

### 4. Authoring toolchain (`tools/curriculum/`)

| File | Role |
|---|---|
| `validate.py` | stdlib-only schema validator (exit 1 = fail) |
| `validate.yml` | GitHub Actions workflow — **PR gate** |
| `README.md` | repo layout, schema rules, content style guide |

Validator enforces: `schemaVersion`; section file `id` == index id; `correctIndex` in range;
`writing.solutionWords ⊆ wordPool`; nouns need `article`+`gender`; every card needs `ipa` +
`meaningsEnglish`; word ids unique per chapter; exam `concept` needs `title`+`rule`.

### 5. Chapter 1 authored to the new schema

`s1_begruessung`, `s2_satzbau`, `s3_aussprache` + `vocab.json` + `exam.json`, shipped in
`app/src/main/assets/curriculum/` as the offline bundle.

## Contracts this phase established

> **I2 — curriculum is never in Firebase.** Content = public GitHub repo. Flow: PR → CI
> validator → review → merge = live.

> **I5 — no hardcoded content in screens.** Screens render whatever the manifest declares.

Plus the change contract: bump `manifest.contentVersion` for any change, a chapter's
`version` when its index/vocab/exam changes, a section's `version` when the section file
changes. **Forget the bump = users don't get the update.**

## Verification

- `python tools/curriculum/validate.py --root .` → 0 errors, 0 warnings.
- Offline first-run renders chapter 1 from assets.

## Where it shows up later

- P4 reads content to seed progress and SRS.
- P7d publishes the content repo (`curriculum-data`) and the OTA test.

## Full detail

- Schema models → [`../api/02-data.md`](../api/02-data.md)
- Data flow → [`../architecture/02-dataflow.md`](../architecture/02-dataflow.md)
- PR → device sequence → [`../behavior/sequence.md`](../behavior/sequence.md) §6
