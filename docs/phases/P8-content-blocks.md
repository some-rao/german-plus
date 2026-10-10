# P8 — Typed, ordered content blocks

**Status:** shipped
**Commits:** see `git log --oneline`
**Establishes:** schema v2 · `SUPPORTED_SCHEMA_VERSION = 2`
**Extends:** invariant **I5** ("no hardcoded content in screens") to its logical conclusion
**Supersedes:** the fixed-slot shape introduced in `P3-content-pipeline.md` §1

---

## 1. The problem

P3 gave each section five *named* slots and a renderer that walked them in a baked order:

```kotlin
// SectionViewModel.kt (v1), lines 93–97
if (corePages.isNotEmpty()) add(Step.Core)
grammar?.let { add(Step.Grammar) }
patterns.forEachIndexed { i, _ -> add(Step.Pattern(i)) }
writing?.let { add(Step.Writing) }
practice.forEachIndexed { i, _ -> add(Step.Practice(i) }
```

Order and cardinality were properties of the *code*, not the *content*:

| Wanted | Blocked by |
|---|---|
| Two culture notes in one section | Culture was only a `PageKind` **inside** `corePages` |
| A second grammar module | `grammar` was a nullable singleton |
| A match exercise before a fill-the-blank | Order was baked into the `Step` walk |
| Fill-blank / match / reorder exercises | `PracticeQuestion` was MCQ-shaped only |
| A standalone "common mistakes" block | It was a **field** on `GrammarModule` — impossible without one |
| Word-by-word sentence breakdown | No such concept in v1 |

I5 said screens must not hardcode *content*. It had not yet said screens must not hardcode
*structure* — and the fixed slots meant every lesson had to fit one shape.

## 2. The change

A section is now **one ordered array of typed blocks**, and the array order *is* the screen order.

```json
{
  "schemaVersion": 2,
  "id": "s1_zeit",
  "title": "Die Uhrzeit",
  "blocks": [
    { "type": "LESSON_PAGE", "variant": "DIALOGUE", "id": "s1p1", "turns": [ … ] },
    { "type": "NOTE", "variant": "CULTURE", "id": "s1_n_fragen", "title": "Wie spät ist es?" },
    { "type": "NOTE", "variant": "MISTAKE", "id": "s1_n_mistake", "title": "halb neun ≠ 9:30" },
    { "type": "EXERCISE", "variant": "REORDER", "id": "s1_ex_reorder", "points": 3 },
    { "type": "EXERCISE", "variant": "FILL_BLANK", "id": "s1_ex_fill", "points": 3 },
    { "type": "SUMMARY", "variant": "RECAP", "id": "s1_sum", "bullets": [ … ] }
  ]
}
```

Three consequences fall out of the array:

- **Reordering is an authoring edit.** Swap the `REORDER` and `FILL_BLANK` rows and the lesson
  reorders with no code change. Chapter 2 section 1 ships them in that order deliberately.
- **A family may repeat.** Chapter 1 section 1 has two `NOTE`/`CULTURE` blocks, so the lesson
  shows two culture pages. Nothing in the app knows how many there should be.
- **The screen is a dispatch table**, not a template.

```mermaid
flowchart LR
    A["blocks[]"] --> B{"type"}
    B -->|NOTE| C[NoteContent]
    B -->|LESSON_PAGE| D[LessonPageContent]
    B -->|EXAMPLES| E[ExamplesContent]
    B -->|GRAMMAR| F[GrammarContent]
    B -->|PATTERN| G[PatternContent]
    B -->|BREAKDOWN| H[BreakdownContent]
    B -->|VOCAB| I[VocabBlockContent]
    B -->|EXERCISE| J{variant}
    B -->|WRITING| K[WritingContent]
    B -->|SUMMARY| L[SummaryContent]
    B -->|anything else| M["UnknownBlock → renders nothing"]
    J -->|MULTIPLE_CHOICE| N[MultipleChoiceContent]
    J -->|FILL_BLANK| O[FillBlankContent]
    J -->|MATCH| P[MatchContent]
    J -->|REORDER| Q[ReorderContent]
```

## 3. Family + variant

A block declares a **family** in `type` and a **flavour** in `variant`. This split is the whole
design, so it is worth being explicit about why:

| | `type` (family) | `variant` (flavour) |
|---|---|---|
| Chooses | The renderer | Only the styling and required payload |
| Unknown value | Error — needs a renderer and a release | Warning — falls back to the family default |
| Adding one | Schema change (`SUPPORTED_SCHEMA_VERSION` bump) | **JSON edit only** |

Your original list of 25 candidate types had four callouts (Tip, Usage Note, Culture Note,
Common Mistakes) and three example-lists (Phrase List, Example Box, Usage Note) that were
structurally identical. Modelling them as separate families would have meant seven renderers
for two shapes. As variants, they are two renderers and five flavours — and the sixth callout
flavour added next month costs nothing.

| Family | Absorbs the original candidates |
|---|---|
| `NOTE` | 10 Tip · 11 Usage Note · 12 Culture Note · 13 Common Mistakes |
| `LESSON_PAGE` | 1 Core Lesson · 2 Dialogue · 9 Pronunciation · 21 Reading Passage · 23 Roleplay |
| `EXAMPLES` | 4 Phrase List · 5 Example Box |
| `GRAMMAR` | 7 Grammar Note |
| `PATTERN` | 6 Sentence Pattern |
| `BREAKDOWN` | 8 Sentence Breakdown |
| `VOCAB` | 3 Vocabulary |
| `EXERCISE` | 14 Quick Check + 15 Multiple Choice · 16 Fill Blank · 17 Match · 18 Reorder |
| `WRITING` | 22 Writing Prompt |
| `SUMMARY` | 25 Lesson Summary |

**Deliberately out of scope:** 19 Listening and 20 Speaking Drill (both need audio/TTS/ASR
infrastructure that does not exist), and 24 Flashcards (already the entire Vocab tab + SRS
deck; duplicating it inside a section would split the same work across two surfaces).

**Roleplay** (23) is a `LESSON_PAGE` variant rather than its own family: it reuses the dialogue
page with `turns`, revealed one line at a time on tap. Non-branching — if branching choices are
needed later, that is genuinely a new family.

**Reorder** (18) was unified with the sentence builder that already lived inside the grammar
module. There is one builder, one mechanic, and `EXERCISE`/`REORDER` is its graded form.

## 4. Scoring: points per exercise

"Question count" stopped meaning anything once an exercise could be ten match pairs or one
sentence. Every `EXERCISE` now declares `points`, and the score is `earned * 100 / totalPoints`:

| Variant | How the points split |
|---|---|
| `MULTIPLE_CHOICE` | All-or-nothing |
| `REORDER` | All-or-nothing, on the builder reporting solved |
| `FILL_BLANK` | `points * correct / items` |
| `MATCH` | `points * correct / pairs` |

This lives in `data/progress/ExerciseGrader.kt` and is used by both the section runner and the
exam. **No Room migration was needed** — `practiceBestPercent` and `scorePercent` were already
`Int` percentage columns; only their derivation changed.

## 5. Forward compatibility

Two independent rules, both cheap:

1. **Per file** — a file whose `schemaVersion` exceeds `SUPPORTED_SCHEMA_VERSION` is skipped,
   as in P3.
2. **Per block** — `Block` deserialises through a hand-written `BlockSerializer` rather than
   the generated sealed serializer. The generated one throws on an unknown `type`, which would
   fail the *entire file*; the hand-written one degrades the single block to `UnknownBlock`
   and lets the rest of the lesson render.

The second rule is what makes the guarantee real. An old build reading a section that contains
a family it has never seen shows that lesson minus one block, not a blank screen.

## 6. Migration

Content and app had to move together, because a v1 file parses into an *empty* block array —
it does not fail loudly, it just renders nothing. So the bundled assets, the published repo and
the app all moved to v2 in one change.

The migration was deliberately a **re-authoring, not a mechanical conversion**. A mechanical
one would have produced v2 files that still had exactly one culture note and the same exercise
order, proving nothing. Each of the six sections instead exercises the new capability:

| Section | Deliberate change |
|---|---|
| `chapter_01/s1` | Two `NOTE`/`CULTURE` blocks; `SUMMARY` cap |
| `chapter_01/s2` | `BREAKDOWN` of the V2 example sentence; standalone `NOTE`/`MISTAKE` |
| `chapter_01/s3` | Two `EXAMPLES`/`PHRASE_LIST` blocks; `NOTE`/`TIP` |
| `chapter_02/s1` | `REORDER` **before** `FILL_BLANK` (proves ordering); dialogue via `turns` |
| `chapter_02/s2` | `VOCAB`/`CARD_SET` pulling real `vocab.json` ids; `MATCH` |
| `chapter_02/s3` | `EXAMPLES`/`EXAMPLE_BOX` of spoken prices |

Both exams gained a non-MCQ exercise (chapter 1 a `REORDER`, chapter 2 a `FILL_BLANK`), both
still carrying a saveable `concept` — which is how "save concept" was proven type-agnostic.

The sync contract from P3 is unchanged and was honoured: section `version` bumped `1 → 2` in
both chapter indexes, chapter `version` bumped in the manifest, `contentVersion 1 → 2`.

## 7. What did **not** change

- The split file layout and the tiered cache-then-asset read
- The OTA sync contract (`contentVersion` / chapter `version` / section `version`)
- `pagesRead` — still a persisted index, now into `blocks` instead of the old `Step` list, so
  resume behaves identically
- `vocab.json`, the Room schema, `SavedConcept`
- The exam attempt columns

## 8. Verification

**Automated** — 38 tests green (up from 31). `CurriculumSchemaTest` now additionally asserts
unique block ids per file, positive `points` on every exercise, per-variant payload shape on
bundled content, and four block-system behaviours: family dispatch, unknown-type degradation,
malformed-block degradation, unknown-*variant* survival, and a serializer round trip.

`ExerciseGraderTest` behaviour is covered inside `CurriculumSchemaTest` (even point splits for
`FILL_BLANK` and `MATCH`).

The CI gate `tools/validate.py` was rewritten for v2 and verified against a negative copy with
four injected faults — unknown family, duplicate id, `points: 0`, unknown variant — where the
first three failed the build and the fourth correctly only warned.

**On device — still to verify:**

1. Chapter 1 section 1 shows **two** culture notes as two separate pages.
2. Chapter 2 section 1 presents `REORDER` *before* `FILL_BLANK`.
3. All four exercise variants grade, and `practiceBestPercent` on the Learn roadmap is a
   points-based percentage.
4. `BREAKDOWN` renders the gloss rows; `VOCAB`/`CARD_SET` resolves real cards in chapter 2
   section 2.
5. Both exams complete with mixed question types, and "Save this concept" works on the
   non-MCQ exercise.
6. After `pm clear com.germanflow.app`, the OTA sync pulls chapter 2's v2 content and nothing
   crashes.
