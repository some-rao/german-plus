# Content guide — writing a lesson page

Read this before writing anything. It is the contract between the writer and
the app: the app renders what it finds here and nothing else, and the
validator refuses to ship content that breaks these rules.

---

## 1. One lesson = 10 pages = 10 sections

A lesson comes from a textbook (Menschen A1). It has **exactly 10 pages**, and
each page becomes **exactly one section file**, in page order:

```
content/chapter_0N/sections/p01_<slug>.yaml   ← textbook page 1
content/chapter_0N/sections/p02_<slug>.yaml   ← textbook page 2
...
content/chapter_0N/sections/p10_<slug>.yaml   ← textbook page 10
```

### The rule that makes this work

**A section contains only what is on its own page.**

The old content stuffed every kind of block into 4 big sections — a grammar
table, a dialogue, six exercises and a vocabulary set in one file — so a
learner had no idea what page they were on. Now each section is one page with
**one job**:

| Page type | Section contains |
|---|---|
| Opening / objectives / picture vocabulary | `NOTE` + `VOCAB` or `EXAMPLES` |
| Dialogue | `LESSON_PAGE` (variant `DIALOGUE`, with `turns`) |
| Grammar presentation | `GRAMMAR` (with `examples` as the paradigm table) |
| Word list / phrases | `VOCAB` + `EXAMPLES` |
| Practice page | `EXERCISE` blocks only |
| Culture / tips | `NOTE` |
| **Final page** | `SUMMARY` — recaps the whole lesson |

Do **not** put grammar on a practice page. Do **not** put exercises on a
dialogue page. If a page genuinely mixes two jobs, one section may hold two
block families — but never the whole taxonomy.

Every section: **at least one block, at least one prose paragraph.**

---

## 2. The language rule (this is the important one)

> **A paragraph is written in exactly one language.**

German never shares a paragraph with English. Not a sentence, not a clause.

Every prose paragraph is tagged:

```yaml
paragraphs:
  - lang: en
    text: The verb always stands in position two.
  - lang: de
    text: HeuteIch lerne Deutsch.
  - lang: en
    text: Everything else comes before or after it.
```

The app turns each same-language run into its own card — English in the
English card, German in the German card. Write them in reading order; the app
keeps the order while keeping the surfaces separate.

### Inline German: mark it with `{{de:…}}`

When an English paragraph has to quote German — a term, an example, a
phrase — wrap the German in an inline tag:

```yaml
- lang: en
  text: >
    heißen means be called. You use it to introduce yourself with
    {{de:Ich heiße Jatin}}.
```

The app draws every `{{de:…}}` span in German styling — indigo, one type
step up — so a gloss reads as a deliberate quote rather than as the colour
changing for no reason mid-sentence.

**There is no language detection anywhere.** The tag *is* the fact, stated
by you. The validator only checks that tags are balanced, known and
non-empty; an unbalanced or unknown tag fails CI.

### Tag it, or split it

- **A word, term or short phrase** → `{{de:…}}` inside the English
  paragraph. It stays where you put it, in reading order.
- **A full German sentence, or a list of forms** → its own `lang: de`
  entry, so it gets its own card and the English stays clean.

```yaml
# ✗ unmarked — this is the mixing everyone complained about
- lang: en
  text: >
    The ending marks the person. For example ich heiße, du heißt,
    er/sie/es heißt.

# ✓ tagged — English paragraph, German visibly quoted
- lang: en
  text: >
    The ending marks the person: {{de:ich heiße}}, {{de:du heißt}},
    {{de:er/sie/es heißt}}.

# ✓ split — each language on its own card
- lang: en
  text: The ending marks the person. The -e and -t endings tell you who is speaking.
- lang: de
  text: ich heiße · du heißt · er/sie/es heißt
```

Rule of thumb: **short and quoted → tag. Full sentence or list of forms →
its own paragraph.**

### Fields that are already single-language

These are plain strings, not paragraphs — one language by construction:

| Field | Language |
|---|---|
| `bodyEnglish`, `explanationEnglish`, `promptEnglish`, `bullets` | English |
| `bodyGerman`, `formula`, `ruleHeadline`, `targetSentenceGerman` | German |
| `passage` (a German stimulus, e.g. `Sie sprechen mit Ihrem Lehrer.`) | German |

`SavedConcept.rule` is **English only** — the German example belongs in
`exampleGerman`, the translation in `exampleEnglish`. All three are rendered
on separate surfaces.

---

## 3. Voice

The previous content read like a form being filled in. This is what it should
sound like instead.

**Write like a good textbook, not like a reference table.**

- One idea per paragraph. Short, complete sentences.
- Explain *why* before *what*. A learner can memorise `du heißt`; they need
  a reason to remember it.
- Speak to the reader: "you", "your", "notice", "look at".
- Let the German do the teaching. The English frames it; the German proves it.

**Do not use formulaic scaffolding.** These are banned:

- `Trap: ✗ … → ✓ …` (as a fixed open-phrasal formula)
- `Learn every noun with its article:`
- `German never needs it:` / `English has X. German splits it into Y.` as
  stock openers
- Repeated sentence shapes across pages. If two pages on the same chapter
  open identically, rewrite one.

A trap is a real observation worth making — just say it as a sentence, not as
a stamped label:

```yaml
# ✗ stamped
text: "Trap: ✗ vierundzehn → ✓ vierzehn. The part -und never appears below 21."

# ✓ said like a person
text: >
  You will want to build 14 as vierundzehn, but that is wrong. The -und
  piece only appears from 21 upward: vierzehn, not vierundzehn.
```

**Depth.** A page that teaches something should teach it in 2–4 paragraphs,
not one line. One-liners are what made the old content feel thin.

---

## 4. Block reference

Blocks are an ordered array — **array order is screen order**.

### `NOTE` — a callout

```yaml
- type: NOTE
  variant: TIP          # TIP | USAGE | CULTURE | MISTAKE
  id: p03_n1
  title: du und Sie
  paragraphs:
    - lang: en
      text: du is the informal form...
    - lang: de
      text: Wie heißt du?
```

### `LESSON_PAGE` — reading, dialogue, vocabulary

```yaml
- type: LESSON_PAGE
  variant: DIALOGUE      # DIALOGUE | GRAMMAR | VOCAB | PRONUNCIATION | READING | ROLEPLAY
  id: p04_d1
  headline: Im Büro
  paragraphs:
    - lang: en
      text: Nina and Oliver meet at work for the first time.
  vocabHighlight:
    - german: Guten Morgen!
      english: Good morning!
  turns:                 # optional — renders turn by turn
    - speaker: Nina Weber
      german: Guten Morgen. Mein Name ist Nina Weber.
      english: Good morning. My name is Nina Weber.
```

**`turns` are the one place German and English sit together** — a line and its
translation, which is how a textbook prints a dialogue. Use them for
dialogues; use `paragraphs` for everything else.

### `GRAMMAR` — rule + paradigm

```yaml
- type: GRAMMAR
  variant: RULE
  id: p05_g1
  ruleHeadline: Verb und Personalpronomen
  paragraphs:
    - lang: en
      text: The personal pronoun decides the verb ending.
    - lang: de
      text: ich wohne · du wohnst · er/sie wohnt
    - lang: en
      text: The -e, -st and -t endings are regular for most verbs.
  englishBridge: English uses do or does. German never needs it.
  targetSentenceGerman: Sie heißen Oliver Hansen.
  targetSentenceEnglish: Your name is Oliver Hansen.
  examples:              # rendered as a two-column German | English table
    - german: ich wohne
      english: I live
  builder:               # optional sentence-order builder
    fixedPrefix: Sie
    solutionWords: [heißen, Oliver Hansen]
    wordPool: [heißen, heiße, heißt, Oliver Hansen, Nina Weber]
```

### `EXAMPLES` — a phrase or pair list

```yaml
- type: EXAMPLES
  variant: PHRASE_LIST    # PHRASE_LIST | EXAMPLE_BOX
  id: p02_ex1
  title: Grüßen und verabschieden
  items:
    - german: Guten Morgen!
      english: Good morning!
```

### `VOCAB` — pull chapter word cards into the lesson

```yaml
- type: VOCAB
  variant: CARD_SET
  id: p02_v1
  title: Begrüßungen
  wordIds: [w_guten_tag, w_auf_wiedersehen]   # must exist in vocab.yaml
```

### `EXERCISE` — graded practice

`points` must be a positive integer. `variant` decides the payload.

```yaml
# MULTIPLE_CHOICE
- type: EXERCISE
  variant: MULTIPLE_CHOICE
  id: p07_q1
  points: 2
  topic: du und Sie
  passage: Sie sprechen mit Ihrem Lehrer.     # German stimulus
  prompt: Which question is correct?           # English
  options: [Wie heißt du?, Wie heißen Sie?, Wie heißt Sie?]
  correctIndex: 1
  explanationEnglish: The teacher is formal, so the Sie-form takes -en.
  paragraphs:                                  # optional, replaces explanationEnglish
    - lang: en
      text: The teacher is formal, so the Sie-form takes -en.
  concept:
    title: du und Sie
    rule: du + first name is informal. Sie + Herr/Frau + last name is formal.  # ENGLISH ONLY
    exampleGerman: Wie heißen Sie? — Ich heiße Nina Weber.
    exampleEnglish: What is your name? — My name is Nina Weber.
```

```yaml
# FILL_BLANK
- type: EXERCISE
  variant: FILL_BLANK
  id: p07_q2
  points: 3
  topic: Grußformeln
  prompt: Fill the gap:
  items:
    - sentence: ___ Morgen, Frau Weber!
      answers: [Guten]
      hint: der Morgen
```

```yaml
# MATCH
- type: EXERCISE
  variant: MATCH
  id: p08_q1
  points: 3
  topic: Vokabeln
  prompt: Match the pairs:
  pairs:
    - german: der Koffer
      english: suitcase
```

```yaml
# REORDER
- type: EXERCISE
  variant: REORDER
  id: p08_q2
  points: 3
  topic: Wortstellung
  prompt: Put the sentence in order:
  builder:
    fixedPrefix: Auf
    solutionWords: [Wiedersehen, Herr, Hansen]
    wordPool: [Wiedersehen, Herr, Hansen, Frau, Weber, Guten]
```

### `SUMMARY` — the final page

```yaml
- type: SUMMARY
  variant: RECAP
  id: p10_sum
  title: Was du kannst
  bullets:                # ENGLISH ONLY, numbered recap lines
    - You can introduce yourself and say what you are called.
    - You can greet and take your leave in formal and informal situations.
  paragraphs:             # German key phrases, on their own surface
    - lang: de
      text: Hallo! · Guten Tag! · Auf Wiedersehen! · Tschüs!
    - lang: en
      text: These are the four closings you have met in this lesson.
```

---

## 5. IDs

- **Section id**: `p01` … `p10`, matching the page. Filenames use
  `pNN_<shortslug>.yaml` and the id inside is just `pNN`.
- **Block id**: `<sectionid>_<role><n>`, e.g. `p03_n1`, `p05_g1`, `p07_q2`,
  `p10_sum`. Must be unique **within the file**.
- **Word id**: `w_<lemma>`, lowercase, `ä/ö/ü/ß` transliterated
  (`w_heissen`, `w_wuerstchen`).

---

## 6. YAML conventions

- One paragraph per list entry. For a long paragraph use folded style:

  ```yaml
  - lang: en
    text: >
      First sentence continues
      onto further lines and folds
      into one paragraph.
  ```
- Use `>-` when you do not want a trailing newline.
- Do not put blank lines inside a folded scalar.
- **Do not** write `\n` escapes — a paragraph is one paragraph.
- Strings starting with `✗`, `✓`, `*`, `>` or containing `:` need quoting.
- Write files as UTF-8.

---

## 7. Checklist before you finish

- [ ] 10 section files, `p01` … `p10`, in page order
- [ ] `index.yaml` lists all 10 with matching `file:` entries
- [ ] Every section has ≥ 1 block and ≥ 1 prose paragraph
- [ ] No `lang: en` paragraph holds a German sentence or list of forms
      unmarked — `{{de:…}}` for quotes, `lang: de` entries for full examples
- [ ] `SavedConcept.rule` is English; German is in `exampleGerman`
- [ ] Every `EXERCISE` has `points: > 0`
- [ ] Every block id unique within its file
- [ ] Every `wordIds` entry exists in `vocab.yaml`
- [ ] Final page is a `SUMMARY` recapping the lesson
- [ ] No banned stock phrasings from §3
- [ ] Sections contain only their own page's content
