# AI Content Authoring Spec — German+ curriculum (schema v2)

**This file is the contract between you and the content agent.** Paste it (or
link it) into the agent's system prompt, give it one chapter of source
material, and it returns chapter files that pass `validate.py`.

Ground truth: `app/.../data/content/models/Curriculum.kt` (what the app parses)
and `tools/curriculum/validate.py` (what CI rejects). When the two disagree,
the validator wins. Golden sample: `app/src/main/assets/curriculum/chapter_01/`.

---

## 1. Pipeline

```
textbook chapter / source material
        │  (you paste this + this spec)
        ▼
   AI agent  ──►  chapter_NN/{index,s1_*,s2_*,vocab,exam}.json  + manifest diff
        │
        ▼
   python3 tools/curriculum/validate.py --root <out>     ← gate, exit 0 required
        │
        ▼
   PR → CI runs the same validator → review → merge → live (OTA sync)
```

One agent run = **one chapter**. Never emit a whole book in one pass — a
truncated file is an invalid file.

---

## 2. What the agent receives

| Input | Content |
|---|---|
| System prompt | This file (§0–§12) + Appendix A |
| Chapter meta | number, `titleGerman`, `titleEnglish`, `descriptionEnglish`, `level`, section split (id/title/file per section) |
| Source material | the textbook pages / notes / dialogs for that chapter |

## 3. Output contract

1. **Raw JSON only** — no Markdown fences, no commentary, no explanations.
2. Files appear in this order, each preceded by exactly one delimiter line:

   ```
   === chapter_01/index.json ===
   { ... }
   === chapter_01/s1_begruessung.json ===
   { ... }
   ```

3. Emit **every** file listed in §4, including the `manifest.json` diff
   (full file, not a patch).
4. UTF-8, 2-space indent, no trailing commas, no `null` placeholders —
   omit optional keys instead.
5. If you cannot complete a file, say so *outside* the delimiters rather
   than shipping a partial one.

---

## 4. Output layout (one chapter)

```
chapter_NN/
  index.json        ← chapter meta + section list
  s1_<slug>.json    ← one file per section (ordered blocks)
  s2_<slug>.json
  ...
  vocab.json        ← the chapter word bank (full cards)
  exam.json         ← chapter exam + saveable concepts
manifest.json       ← full file with the new chapter appended
```

`NN` is zero-padded (`chapter_02`, `chapter_12`). `slug` is lowercase ASCII,
no spaces (`s2_zeit`, `s3_aussprache`).

---

## 5. File schemas

### 5.1 `manifest.json`

```json
{
  "schemaVersion": 2,
  "contentVersion": 3,
  "lastUpdated": "2026-10-11T00:00:00Z",
  "remoteBaseUrl": "https://raw.githubusercontent.com/some-rao/curriculum-data/main/",
  "chapters": [
    { "id": "chapter_01", "number": 1, "title": "Erste Schritte & Kennenlernen",
      "level": "A1", "indexFile": "chapter_01/index.json", "version": 2 },
    { "id": "chapter_02", "number": 2, "title": "Zeit & Alltag", "level": "A1",
      "indexFile": "chapter_02/index.json", "version": 1 }
  ]
}
```

`contentVersion` must be **incremented** whenever anything changes (OTA
detects updates by it). A new chapter enters at `version: 1`.

### 5.2 `chapter_NN/index.json`

```json
{
  "schemaVersion": 2,
  "chapterId": "chapter_02",
  "number": 2,
  "level": "A1",
  "titleGerman": "Zeit & Alltag",
  "titleEnglish": "Time & Daily Life",
  "descriptionEnglish": "Clock times, daily routine, modal verbs in the V2 sentence.",
  "sections": [
    { "id": "s1_zeit", "title": "Uhrzeit & Tagesablauf", "file": "s1_zeit.json",
      "version": 1, "estimatedMin": 8 }
  ],
  "vocabFile": "vocab.json",
  "examFile": "exam.json"
}
```

Required: `chapterId`, `number`, `titleGerman`, `titleEnglish`, `sections`.
Section `version` **must** be an integer — the sync reads it.

### 5.3 Section file `sN_<slug>.json`

```json
{
  "schemaVersion": 2,
  "id": "s1_zeit",
  "title": "Uhrzeit & Tagesablauf",
  "blocks": [ { "type": "…", "variant": "…", "id": "…", … } ]
}
```

* `id` must equal the id in `index.json`.
* `blocks` is **non-empty**; **array order is screen order**.
* Legacy v1 keys (`corePages`, `grammar`, `patterns`, `writing`, `practice`)
  are a hard error — use `blocks`.

### 5.4 `vocab.json`

```json
{
  "schemaVersion": 1,
  "chapterId": "chapter_02",
  "words": [
    {
      "id": "w_uhr",
      "word": "Uhr",
      "partOfSpeech": "NOUN",
      "level": "A1",
      "article": "die",
      "gender": "FEMININE",
      "plural": "Uhren",
      "ipa": "/ʊʁ/",
      "meaningsEnglish": ["clock", "o'clock"],
      "domainTags": ["Time"],
      "definitionGerman": "Ein Gerät, das die Zeit anzeigt.",
      "exampleGerman": "Es ist acht Uhr.",
      "exampleEnglish": "It is eight o'clock.",
      "sectionIds": ["s1_zeit"]
    }
  ]
}
```

* `partOfSpeech`: `NOUN | VERB | ADJECTIVE | PHRASE | OTHER`
* `gender`: `MASCULINE | FEMININE | NEUTER`
* **Nouns require `article` + `gender`.** Verbs should set `regular`.
* Every card requires `id`, `word`, `partOfSpeech`, `meaningsEnglish`, `ipa`.
* `sectionIds` must reference section ids that exist in `index.json`.
* `id` unique per chapter: `w_<lemma>` (`w_stadt`, `w_heissen`).

### 5.5 `exam.json`

```json
{
  "schemaVersion": 2,
  "chapterId": "chapter_02",
  "title": "Kapitel 2 — Goethe-Test",
  "timeLimitMin": 10,
  "passPercent": 70,
  "blocks": [ … same block system as a section … ]
}
```

Only `chapterId` + non-empty `blocks` are required. **Every exam exercise
should carry a `concept`** — that is what feeds the learner's concept book
(the validator warns when none does).

---

## 6. Block reference — all 10 families

`type` picks the renderer (only these 10 exist; a new one is a schema bump).
`variant` only styles it — an unknown variant degrades to the family default
(warning, not error).

| `type` | `variant`s | Required by validator |
|---|---|---|
| `NOTE` | `TIP` `USAGE` `CULTURE` `MISTAKE` | `title`, `bodyEnglish` |
| `LESSON_PAGE` | `DIALOGUE` `GRAMMAR` `VOCAB` `PRONUNCIATION` `READING` `ROLEPLAY` | `headline` |
| `EXAMPLES` | `PHRASE_LIST` `EXAMPLE_BOX` | `items` |
| `GRAMMAR` | `RULE` | `ruleHeadline`, `explanationEnglish` |
| `PATTERN` | `FORMULA` | `title`, `formula` |
| `BREAKDOWN` | `WORD_BY_WORD` | `sentenceGerman`, `tokens` |
| `VOCAB` | `CARD_SET` | `wordIds` **or** inline `words` |
| `EXERCISE` | `MULTIPLE_CHOICE` `FILL_BLANK` `MATCH` `REORDER` | `prompt`, `points > 0` |
| `WRITING` | `WORD_POOL` | `promptEnglish`, `solutionWords`, `wordPool` |
| ~~`SUMMARY`~~ | ~~`RECAP`~~ | **retired — do not author** (the app renders its own completion card; a content recap on top of it was rejected in review) |

Every block also needs `id`, **unique within its file**.

```jsonc
// Reading / dialogue page
{ "type": "LESSON_PAGE", "variant": "DIALOGUE", "id": "s1p1",
  "headline": "Am Flughafen",
  "bodyGerman": "Guten Tag! Ich heiße Thomas. …",
  "bodyEnglish": "Good day! My name is Thomas. …",
  "vocabHighlight": [ { "german": "heißen", "english": "to be called" } ],
  "turns": [ { "speaker": "Thomas", "german": "…", "english": "…" } ] }

// Callout
{ "type": "NOTE", "variant": "CULTURE", "id": "s1_n1",
  "title": "Du oder Sie?", "bodyEnglish": "…" }

// Phrase list
{ "type": "EXAMPLES", "variant": "PHRASE_LIST", "id": "s1ex1",
  "title": "Nachfragen", "items": [ { "german": "Wo wohnen Sie?", "english": "Where do you live?" } ] }

// Grammar rule + paradigm table + optional drag-and-drop builder
{ "type": "GRAMMAR", "variant": "RULE", "id": "s1g1",
  "ruleHeadline": "sein: ich bin, du bist, er ist …",
  "explanationEnglish": "sein means be. German changes the word with the person.\nLearn the six forms as one block: ich bin, du bist, er/sie/es ist, wir sind, ihr seid, sie/Sie sind.\nEnglish uses one word (are/is) for most of them. German does not.",
  "englishBridge": "In English you'd say …",
  "targetSentenceGerman": "Ich bin Student. Du bist neu hier.", "targetSentenceEnglish": "I am a student. You are new here.",
  "examples": [ { "german": "ich bin", "english": "I am" },
                { "german": "du bist", "english": "you are (informal)" },
                { "german": "er/sie/es ist", "english": "he/she/it is" },
                { "german": "wir sind", "english": "we are" },
                { "german": "ihr seid", "english": "you all are" },
                { "german": "sie/Sie sind", "english": "they are / you are (formal)" } ],
  "builder": { "fixedPrefix": "Ich", "solutionWords": ["möchte", "Kaffee", "trinken"],
               "wordPool": ["möchte", "Kaffee", "trinken", "ein", "einen"] } }

// Reusable sentence pattern
{ "type": "PATTERN", "variant": "FORMULA", "id": "s1pat1",
  "title": "Die Uhrzeit", "formula": "Es ist + [Uhrzahl] + Uhr.",
  "explanationEnglish": "…", "examples": [ { "german": "Es ist acht Uhr.", "english": "It is eight o'clock." } ] }

// Word-by-word gloss — every token must occur literally in sentenceGerman
{ "type": "BREAKDOWN", "variant": "WORD_BY_WORD", "id": "s1bd1",
  "sentenceGerman": "Ich möchte einen Kaffee trinken.",
  "sentenceEnglish": "I would like to drink a coffee.",
  "tokens": [ { "token": "möchte", "english": "would like" },
              { "token": "einen", "english": "a (acc.)" },
              { "token": "trinken", "english": "to drink" } ] }

// Pull cards from vocab.json by id (they must exist there)
{ "type": "VOCAB", "variant": "CARD_SET", "id": "s1v1",
  "title": "Die Kernwörter", "wordIds": ["w_uhr", "w_zeit"] }

// Four exercise variants — only the fields of the chosen variant are read
{ "type": "EXERCISE", "variant": "MULTIPLE_CHOICE", "id": "s1q1", "points": 2,
  "topic": "Uhrzeit", "passage": "»Es ist ___ Uhr.«", "prompt": "Choose the correct number:",
  "options": ["fünfzehn", "fünf", "fünf Uhr"], "correctIndex": 0,
  "explanationEnglish": "Clock time uses the 24-h form: 15 Uhr = 3 pm.",
  "concept": { "title": "Uhrzeit", "rule": "Es ist + [24h] + Uhr.",
               "exampleGerman": "Es ist 15 Uhr.", "exampleEnglish": "It is 3 pm." } }

{ "type": "EXERCISE", "variant": "FILL_BLANK", "id": "s1q2", "points": 2,
  "prompt": "Fill the gap:",
  "items": [ { "sentence": "Ich ___ um sieben Uhr auf.", "answers": ["stehe", "steh auf"], "hint": "aufstehen" } ],
  "explanationEnglish": "…" }

{ "type": "EXERCISE", "variant": "MATCH", "id": "s1q3", "points": 3,
  "prompt": "Match German to English:",
  "pairs": [ { "german": "der Morgen", "english": "morning" }, { "german": "die Nacht", "english": "night" } ],
  "explanationEnglish": "…" }

{ "type": "EXERCISE", "variant": "REORDER", "id": "s1q4", "points": 4,
  "prompt": "Put the sentence in order:",
  "builder": { "fixedPrefix": "Heute", "solutionWords": ["lerne", "ich", "Deutsch"],
               "wordPool": ["lerne", "Deutsch", "ich", "lernen", "heute"] },
  "explanationEnglish": "Verb stays in position 2." }

// Word-pool writing (no typing)
{ "type": "WRITING", "variant": "WORD_POOL", "id": "s1w1",
  "promptEnglish": "Say: today I get up at seven.",
  "solutionWords": ["Heute", "stehe", "ich", "um", "sieben", "auf"],
  "wordPool": ["Heute", "stehe", "ich", "um", "sieben", "acht", "auf", "an"] }

// SUMMARY is retired — do NOT author it. The app ends every section with
// its own completion card; a JSON recap on top of that was rejected.
```

### Block house style — the four rules reviewers reject most

1. **`NOTE` = one card, short lines.** `bodyEnglish` is 2–4 **lines**
   separated by `\n` (each ≤ ~18 words — the app renders one bullet per
   line). `bodyGerman` is 1–4 **example lines** separated by `\n` (each
   rendered as its own tinted chip). Never one long paragraph, never a
   wall of German prose.
2. **`LESSON_PAGE` `VOCAB` = no German-only walls.** `bodyGerman` must
   never be a run-on list of German words. Put every word of the page in
   `vocabHighlight` as `{ "german": "der Koffer", "english": "suitcase" }`
   — the app looks the German side up in `vocab.json` and prints its IPA
   under it automatically, so write the *exact* `article + word` (or bare
   word) form that exists in the chapter's `vocab.json`. `bodyEnglish` is
   1–2 short orientation sentences.
3. **`GRAMMAR` teaches the forms, not a label.** A grammar block whose
   explanation is one sentence is a rejected block. Required shape:
   - `ruleHeadline` — the topic ("sein: ich bin, du bist, er ist …");
   - `explanationEnglish` — 3–6 `\n`-separated lines that actually teach:
     what the concept is, the full paradigm or rule, and the common trap.
     For verbs: all persons (ich/du/es/Sie) with their endings. For nouns:
     article, gender, capitalisation, plural. For sentences: word order
     and why;
   - `examples` — the paradigm itself as table rows
     (`german`: "ich bin" | `english`: "I am"), one row per person/form —
     this is the part learners screenshot;
   - `englishBridge` — one line, the false friend with English;
   - `builder` — when word order is the point.
   A `LESSON_PAGE` `GRAMMAR` variant is orientation only; the teaching
   lives in `GRAMMAR` blocks that follow it.
4. **SUMMARY: never.** See above.

---

## 7. Hard rules — self-check before you answer

Validator errors (PR fails):

1. `schemaVersion` is exactly `2` in manifest / index / section / exam.
   `vocab.json` must be `1` or `2`.
2. No unknown `type`. Only the 10 families in §6.
3. `id` present and unique per file; section `id` matches `index.json`.
4. Required fields per family are non-empty (§6 table).
5. `EXERCISE.points` is a **positive integer** on every exercise.
6. `MULTIPLE_CHOICE`: non-empty `options`, `0 ≤ correctIndex < options.size`.
7. `FILL_BLANK`: each `sentence` contains `___`, each item has ≥1 `answers`.
8. `MATCH`: `pairs` non-empty and every `german` side distinct.
9. `REORDER` / `WRITING` / `GRAMMAR.builder`: `solutionWords ⊆ wordPool`
   (every word in the solution must also be in the pool).
10. `BREAKDOWN`: every `token` occurs literally in `sentenceGerman`.
11. `VOCAB` blocks: every `wordIds` entry exists in this chapter's `vocab.json`.
12. Vocab cards: unique ids; nouns have `article` + `gender`;
    `sectionIds` only reference sections in `index.json`.
13. `manifest` lists every chapter index; every referenced file exists;
    every section has an integer `version`.
14. No v1 keys (`corePages`, `grammar`, `patterns`, `writing`, `practice`).

Content warnings (not fatal, but fix them):

* exam has no `concept` → nothing saves to the concept book
* `MATCH` with fewer than 2 pairs
* verb card without `regular`
* unknown `variant` (falls back to default styling)
* a `SUMMARY` block — retired family, delete it
* `GRAMMAR` with neither `examples` nor `builder` — grammar must show
  its forms (a paradigm table) or practise them (a builder)
* `NOTE` with a single-line `bodyEnglish` over ~160 chars — split it
  into short `\n`-separated lines (one bullet each)
* `LESSON_PAGE` `VOCAB` with a `bodyGerman` but no `vocabHighlight` —
  German-only text walls are rejected; put the words in `vocabHighlight`

---

## 8. Style guide

* **English bridges first** — the learner explains the idea in plain English,
  then sees the German. `explanationEnglish` on every exercise.
* **Every German sentence carries an English translation** (`bodyEnglish`,
  `exampleEnglish`, `english`, `targetSentenceEnglish`, `sentenceEnglish`).
* **German is A1-level** in the chapter's `level`; ≤2 new grammar points per
  section; introduce no word that isn't in the source or the vocab bank.
* Formal/informal register gets a `NOTE` (`USAGE`/`CULTURE`) the first time it
  matters (`Sie` vs `du`, `bitte`, greetings).
* Common learner traps become `NOTE` `MISTAKE` — write the wrong version and
  the fix: *"✗ Ich komme aus Deutschland ich. → ✓ Ich komme aus Deutschland."*
* Pronunciation notes for anything an English speaker will misread
  (`ei` = eye, `ie` = ee, `ch`/`r` variants) — `LESSON_PAGE` `PRONUNCIATION`
  or a `BREAKDOWN`.
* Distractors in multiple choice must be **plausible**: the tense/ending a
  learner would actually pick, not nonsense.
* `explanationEnglish` explains *why*, never restates the answer.
* Copy style: `»…«` for German quotes, `…` for ellipsis, no emoji anywhere.

## 9. Blueprints

**Section (~6–8 min, `estimatedMin`: 6–8):**

```
1  LESSON_PAGE DIALOGUE | READING     ← open with real source material
1  NOTE CULTURE / USAGE               ← the register or culture point it shows
1  LESSON_PAGE VOCAB                  ← core words, every one in vocabHighlight
1  LESSON_PAGE GRAMMAR (orientation)  ← what the rule is about, in English
1  GRAMMAR RULE                       ← the teaching: explanation + examples table
   … + builder when word order is the point
1–2 PATTERN FORMULA                   ← reusable frames with substitutions
1  WRITING WORD_POOL                  ← optional
2–3 EXERCISE (mix variants)           ← every one with explanationEnglish
```

**Chapter:** 3–4 sections · vocab bank covering **every** word a `VOCAB`
block references plus the chapter's headline words (~15–30 cards) · exam with
4–6 exercises covering the section grammar points, **each with a `concept`**.

## 10. ID conventions

| Thing | Pattern | Examples |
|---|---|---|
| chapter | `chapter_NN` | `chapter_02` |
| section | `sN_<slug>` | `s1_zeit` |
| block | `<section prefix><n>` | `s1p1`, `s1_n1`, `s1pat1`, `s1g1`, `s1q1`, `s1bd1` |
| exam block | `q<n>` / `q<n>_<kind>` | `q1`, `q3_reorder` |
| vocab card | `w_<lemma>` | `w_uhr`, `w_heissen` |

Prefixes only need to be unique *within* their file.

## 11. Version bump contract

| Change | Bump |
|---|---|
| anything at all | `manifest.contentVersion` |
| `index.json`, `vocab.json`, `exam.json` | chapter `version` (manifest) |
| a section file | that section's `version` (index) |
| new chapter | add entry at `version: 1`, bump `contentVersion` |

Forgetting a bump = users never receive the update.

## 12. Verification

```bash
# this repo (content bundled in the APK):
python3 tools/curriculum/validate.py --root app/src/main/assets/curriculum

# the public content repo (some-rao/curriculum-data — CI runs this on every PR):
python3 tools/validate.py --root .
```

`PASS: 0 error(s)` is the acceptance criterion. Never hand content to the
user without it. The same validator gates every content PR in CI.

---

## Appendix A — ready-to-paste agent system prompt

```
You are the content author for German+, an A1-first German learning app.

Your job: turn ONE chapter of source material (textbook pages, notes,
dialogs) into the app's curriculum files, exactly as specified in
tools/curriculum/AI_AUTHORING_SPEC.md — its §4 layout, §5 schemas,
§6 block reference, §7 hard rules, §8 style guide, §9 blueprints.

Output contract:
- raw JSON only, no Markdown fences, no commentary inside files
- one delimiter line per file: === <relative/path> ===
- order: index.json → section files → vocab.json → exam.json → manifest.json
- every file complete; if you cannot finish, say so outside the delimiters

Quality bar: English bridges first; every German sentence translated;
≤2 new grammar points per section; plausible distractors; an explanation on
every exercise; a saveable concept on every exam question.

Before answering, walk §7 point by point and fix anything it flags.
If you can run tools/curriculum/validate.py, do it and repair all errors.
```

## Appendix B — minimal valid skeleton

```json
{
  "schemaVersion": 2,
  "id": "s1_placeholder",
  "title": "Section title",
  "blocks": [
    { "type": "LESSON_PAGE", "variant": "READING", "id": "s1p1",
      "headline": "…", "bodyGerman": "…", "bodyEnglish": "…" },
    { "type": "GRAMMAR", "variant": "RULE", "id": "s1g1",
      "ruleHeadline": "…",
      "explanationEnglish": "Line one: the idea.\nLine two: the rule.\nLine three: the trap.",
      "examples": [ { "german": "ich bin", "english": "I am" } ] },
    { "type": "EXERCISE", "variant": "MULTIPLE_CHOICE", "id": "s1q1",
      "points": 2, "prompt": "…", "options": ["…", "…", "…"], "correctIndex": 0,
      "explanationEnglish": "…" }
  ]
}
```

Replace, don't ship: `chapter_01/` is the structural and stylistic template —
copy its shape, keep its voice.
