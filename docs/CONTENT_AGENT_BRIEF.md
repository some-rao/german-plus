# Content agent brief — German+ A1 curriculum

Read this once, then write. Everything the app needs to know about the format is
here; you do not need to reverse-engineer the repository.

---

## 1. How the app gets its content

The app is a native Android app (`com.germanflow.app`). It never talks to a CMS and
never stores content in Firebase. It reads **JSON** from two places:

1. **Bundled assets** — `app/src/main/assets/curriculum/` inside the APK. This is the
   offline fallback and the copy a fresh install starts with.
2. **OTA overlay** — the public repo `some-rao/curriculum-data`, fetched raw from `main`
   and cached in `filesDir/curriculum/`. The cache **wins over** the bundled copy.

`manifest.json` is the entry point. It lists chapters and a `version` per chapter;
`ContentSyncManager` downloads only files whose version it has not seen yet. That is
why versions are generated, never hand-edited (see §7).

```
content/chapter_NN/*.yaml          ← the source of truth, what you write
        │  python tools/content/build.py
        ▼
app/src/main/assets/curriculum/    ← generated JSON the app parses
        │  build.py also rewrites manifest.json (versions + content hashes)
        ▼
APK  +  OTA from some-rao/curriculum-data
```

You write **YAML**. `build.py` compiles it to the app's JSON. Do not edit the JSON by hand.

---

## 2. Files you produce

For your chapter (`NN`, e.g. `06`):

```
content/chapter_NN/index.yaml              chapter meta + section list
content/chapter_NN/vocab.yaml              every word card for the chapter
content/chapter_NN/exam.yaml               chapter exam (compiled to exam.json)
content/chapter_NN/sections/p01.yaml       textbook page 1  → section id p01
content/chapter_NN/sections/p02.yaml
...
content/chapter_NN/sections/p10.yaml       textbook page 10 → section id p10
```

Exactly **10 sections, `p01`…`p10`, in page order**. One source page = one section.
Do not add or skip files.

Golden samples (copy their shape and voice, not their text):
`content/chapter_01/` … `content/chapter_05/`.

---

## 3. Page types — what belongs in a section

Each section is one textbook page with **one job**. Blocks inside a section follow this
logic (array order = screen order):

| Source page | Section contents |
|---|---|
| Opening / objectives / picture vocabulary | `NOTE` + `VOCAB` / `EXAMPLES` |
| Dialogue or reading | `LESSON_PAGE` (variant `DIALOGUE` with `turns`, or `READING`) + an orientation paragraph |
| Grammar presentation | `GRAMMAR` (rule, explanation, `examples` table, optional `builder`) |
| Word list / phrases | `VOCAB` + `EXAMPLES` |
| Practice page | `EXERCISE` blocks only (2–4, mixed variants) |
| Culture / strategy / pronunciation | `NOTE` or `LESSON_PAGE` `PRONUNCIATION` |
| Final page ("kurz und klar") | `SUMMARY` with `bullets` + key-phrase `paragraphs`, plus one closing `GRAMMAR` if the page has a grammar table |

Rules:
- Every section: **≥1 block, ≥1 prose paragraph**.
- A page that genuinely mixes jobs may hold two block families, never the whole taxonomy.
- Do not put exercises on a dialogue page, or grammar teaching on a practice page.

---

## 4. Language law (the one thing reviewers reject most)

> **A paragraph is written in exactly one language.**

Every prose paragraph is `{lang: en|de, text: …}`. German never shares a paragraph with
English — not a sentence, not a clause.

- Short German term/quoted phrase inside English → inline tag:
  `{{de:ich heiße}}`, `{{de:Sie wohnen in Frankfurt}}`. Indigo styling in the app.
- A full German sentence or a list of forms → its own `lang: de` paragraph.
- Fields that are single-language by construction: `bodyEnglish`, `bodyGerman`,
  `explanationEnglish`, `promptEnglish`, `bullets` = English; `formula`,
  `ruleHeadline`, `targetSentenceGerman`, `passage` = German.
- `SavedConcept.rule` is **English only**; German goes in `exampleGerman`, translation in
  `exampleEnglish`.
- No language detection exists in the app; the tag is the fact. Unbalanced or unknown
  tags fail the build.
- No literal `\n` inside a paragraph. One paragraph = one entry.

---

## 5. Block reference (only these families exist)

Every block needs `type`, `variant` and a unique `id` within its file.

```yaml
- type: NOTE                       # callout
  variant: TIP                    # TIP | USAGE | CULTURE | MISTAKE
  id: p03_n1
  title: du und Sie
  paragraphs:
    - lang: en
      text: >
        du is for friends, family and classmates. Sie is for everyone you would
        address by last name: teachers, offices, neighbours you do not know.
    - lang: de
      text: Wie heißt du? · Wie heißen Sie?

- type: LESSON_PAGE               # reading / dialogue / vocab page
  variant: DIALOGUE               # DIALOGUE | GRAMMAR | VOCAB | PRONUNCIATION | READING | ROLEPLAY
  id: p04_d1
  headline: Eine Überraschung für Sofia
  paragraphs:
    - lang: en
      text: >
        Marc and Anne are planning a birthday. Read for the plan, not for every
        word: when does it happen, and what is the gift?
  vocabHighlight:
    - german: die Einladung
      english: invitation
  turns:                          # the only place German and English sit together
    - speaker: Marc
      german: Wann wollen wir feiern?
      english: When do we want to celebrate?

- type: GRAMMAR                   # teaching block
  variant: RULE
  id: p05_g1
  ruleHeadline: Trennbare Verben — an, auf, ein, mit
  paragraphs:
    - lang: en
      text: >
        Verbs like anfangen, abholen, einladen and mitbringen split in a main
        clause. The prefix leaves the verb and stands at the end of the sentence.
    - lang: de
      text: Der Film fängt um acht Uhr an. · Wir laden Sofia ein.
    - lang: en
      text: >
        In the infinitive and with a modal verb the prefix stays attached:
        Wir wollen Sofia abholen.
  englishBridge: English keeps the particle with the verb (pick up); German sends it to the end.
  targetSentenceGerman: Marc und Anne laden alle Freunde ein.
  targetSentenceEnglish: Marc and Anne invite all their friends.
  examples:                       # paradigm table, one form per row
    - german: ich lade ein
      english: I invite
  builder:                        # optional word-order drill
    fixedPrefix: Wir
    solutionWords: [laden, Sofia, ein]
    wordPool: [laden, Sofia, ein, lädt, ab, an]

- type: EXAMPLES                  # phrase list / example box
  variant: PHRASE_LIST            # PHRASE_LIST | EXAMPLE_BOX
  id: p02_ex1
  title: Freizeitaktivitäten
  items:
    - german: Fahrrad fahren
      english: to cycle

- type: VOCAB                     # pull cards from vocab.yaml
  variant: CARD_SET
  id: p02_v1
  title: Freizeit
  wordIds: [w_freizeit, w_wandern]

- type: PATTERN                   # reusable sentence frame
  variant: FORMULA
  id: p03_pat1
  title: Wann hast du Geburtstag?
  formula: Ich habe am + [Ordinalzahl] + [Monat] Geburtstag.
  paragraphs:
    - lang: en
      text: >
        Dates use am plus an ordinal number written with a dot: am dritten März.
  examples:
    - german: Ich habe am dritten März Geburtstag.
      english: My birthday is on 3 March.

- type: BREAKDOWN                 # word-by-word gloss
  variant: WORD_BY_WORD
  id: p06_bd1
  sentenceGerman: Ich hätte gern eine Apfelsaftschorle.
  sentenceEnglish: I would like an apple juice spritzer.
  tokens:                         # every token must occur literally in the sentence
    - token: hätte
      english: would have
    - token: gern
      english: gladly

- type: EXERCISE                  # graded practice, points must be > 0
  variant: MULTIPLE_CHOICE        # MULTIPLE_CHOICE | FILL_BLANK | MATCH | REORDER
  id: p07_q1
  points: 2
  topic: Im Restaurant
  passage: Sie sind im Restaurant und möchten zahlen.
  prompt: Which sentence asks for the bill?
  options: [Können wir bitte zahlen?, Was kostet das Essen?, Wo ist die Toilette?]
  correctIndex: 0
  explanationEnglish: >
    zahlen means to pay; the polite frame können wir bitte … makes it a request.
  concept:                        # saveable concept — English rule
    title: Im Restaurant bezahlen
    rule: Use können wir bitte zahlen? for the bill. Stimmt so means keep the change.
    exampleGerman: Entschuldigung, können wir bitte zahlen?
    exampleEnglish: Excuse me, could we pay, please?

- type: EXERCISE
  variant: FILL_BLANK
  id: p07_q2
  points: 3
  prompt: Fill the gaps with the right form of the separable verb.
  items:
    - sentence: Der Kurs ___ um neun Uhr ___.
      answers: [fängt, fängt an]
      hint: anfangen
    - sentence: Ich ___ dich um sieben ___.
      answers: [hole, hole ab]
      hint: abholen

- type: EXERCISE
  variant: MATCH
  id: p08_q1
  points: 3
  prompt: Match the words.
  pairs:
    - german: die Einladung
      english: invitation
    - german: der Gast
      english: guest

- type: EXERCISE
  variant: REORDER
  id: p08_q2
  points: 4
  prompt: Put the sentence in order.
  builder:
    fixedPrefix: Wir
    solutionWords: [laden, alle, Freunde, ein]
    wordPool: [laden, alle, Freunde, ein, lädt, ab]

- type: WRITING                   # word-pool writing, no typing
  variant: WORD_POOL
  id: p07_w1
  promptEnglish: Write an invitation for Saturday at seven.
  solutionWords: [Am, Samstag, feiern, wir, um, sieben, Uhr]
  wordPool: [Am, Samstag, feiern, wir, um, sieben, Uhr, an, ein]

- type: SUMMARY                   # final page only
  variant: RECAP
  id: p10_sum
  title: Was du kannst
  bullets:                        # English recap, one sentence per line
    - You can say when your birthday is and ask about somebody else's.
    - You can invite friends to a party and reply to an invitation.
  paragraphs:
    - lang: de
      text: >
        Wann hast du Geburtstag? · Am dritten März. · Wir feiern am Samstag.
    - lang: en
      text: These are the three sentences the whole lesson builds towards.
```

House style that gets flagged:
- `NOTE.bodyEnglish` (if used instead of `paragraphs`) is 2–4 short `\n`-separated
  **lines**, ≤ ~18 words each.
- `LESSON_PAGE` `VOCAB` must not be a German-only word wall; every word goes in
  `vocabHighlight`, using the exact `article + word` (or bare word) form from `vocab.yaml`.
- `GRAMMAR` must teach: `ruleHeadline`, 3–5 lines of explanation with the paradigm and
  the trap, and an `examples` table (one row per form) or a `builder`.
- `GRAMMAR` with neither `examples` nor `builder` is a warning; fix it.
- `SUMMARY` is **not** retired — it is the closing page of every chapter.

---

## 6. `index.yaml`, `vocab.yaml`, `exam.yaml`

```yaml
# content/chapter_06/index.yaml
schemaVersion: 2
chapterId: chapter_06
number: 6
level: A1
titleGerman: Zeit mit Freunden
titleEnglish: Time with Friends
descriptionEnglish: >
  Free time and hobbies, dates and birthdays, invitations, ordering and paying
  in a restaurant, talking about an event.
vocabFile: vocab.json
examFile: exam.json
sections:
  - id: p01
    title: "Freizeit - was machst du gern?"
    file: p01.json
    version: 1
    estimatedMin: 7
  # … p02 … p10, same order, same ids
```

```yaml
# content/chapter_06/vocab.yaml
schemaVersion: 2
chapterId: chapter_06
words:
  - id: w_freizeit
    word: Freizeit
    partOfSpeech: NOUN          # NOUN | VERB | ADJECTIVE | PHRASE | OTHER
    level: A1
    article: die
    gender: FEMININE             # MASCULINE | FEMININE | NEUTER
    plural: Freizeitbeschäftigungen
    ipa: /ˈfʁaɪ̯t͡saɪ̯t/
    meaningsEnglish: [free time]
    domainTags: [Leisure]
    definitionGerman: Die Zeit, in der man nicht arbeitet.
    exampleGerman: In meiner Freizeit wandere ich gern.
    exampleEnglish: In my free time I like hiking.
    sectionIds: [p01, p02]

  - id: w_wandern
    word: wandern
    partOfSpeech: VERB
    level: A1
    regular: true
    ipa: /ˈvandɐn/
    meaningsEnglish: [to hike, to ramble]
    domainTags: [Leisure]
    definitionGerman: In der Natur zu Fuß gehen.
    exampleGerman: Wir wandern am Wochenende.
    exampleEnglish: We hike at the weekend.
    sectionIds: [p01]

  - id: w_gerne
    word: gern
    partOfSpeech: OTHER
    level: A1
    ipa: /ɡɛʁn/
    meaningsEnglish: [gladly, like doing something]
    domainTags: [Leisure]
    definitionGerman: Etwas mag.
    exampleGerman: Ich koche gern.
    exampleEnglish: I like cooking.
    sectionIds: [p01, p02]
```

Card rules:
- `id: w_<lemma>` lowercase, umlauts transliterated (`w_heissen`, `w_wuerstchen`),
  unique per chapter.
- Nouns: `article` must be der/die/das and `gender` is required.
- Verbs: set `regular: true|false`.
- Every card: `id`, `word`, `partOfSpeech`, `meaningsEnglish`, `ipa`, plus `level`,
  `definitionGerman`, `exampleGerman`, `exampleEnglish`, `domainTags`, `sectionIds`.
- `sectionIds` may only reference p01…p10 of your chapter.
- Every id used by a `VOCAB` block must exist here. Aim for **45–60 cards** per chapter,
  covering every word you highlight plus the chapter's headline words.

```yaml
# content/chapter_06/exam.yaml
schemaVersion: 2
chapterId: chapter_06
title: Kapitel 6 — Goethe-Test
timeLimitMin: 12
passPercent: 70
blocks:
  - type: LESSON_PAGE
    variant: READING
    id: q0_intro
    headline: Zeit mit Freunden
    bodyGerman: >
      Am Samstag feiern wir Sofias Geburtstag. Wir treffen uns um zehn Uhr am
      Bahnhof und machen eine Fahrradtour.
    bodyEnglish: Read the short text, then answer the questions. Every question saves a concept.
  - type: EXERCISE
    variant: MULTIPLE_CHOICE
    id: q1
    points: 2
    topic: Trennbare Verben
    prompt: Choose the correct sentence.
    options:
      - Wir laden Sofia ein.
      - Wir einladen Sofia.
      - Wir laden ein Sofia.
    correctIndex: 0
    explanationEnglish: >
      In a main clause the prefix ein moves to the end: wir laden … ein.
    concept:
      title: Trennbare Verben
      rule: In a main clause the prefix goes to the end of the sentence.
      exampleGerman: Wir laden Sofia ein.
      exampleEnglish: We invite Sofia.
  # q2 … q6, 5–6 exercises total, mixed variants, each with a concept
```

Exam rules: 5–6 exercises, mixed variants, each with `explanationEnglish` and a
`concept`; cover the chapter's grammar points; `timeLimitMin` 10–15.

---

## 7. IDs, YAML, versions

- Section id: `pNN` in both filename and file (`p07.yaml` → `id: p07`).
- Block id: `<section>_<role><n>`, e.g. `p05_g1`, `p07_q2`, `p10_sum`; unique per file.
- Exam block ids: `q1`, `q2`, … plus `q0_intro`.
- **You do not set versions** in the generated JSON. Sections carry `version: 1` in
  `index.yaml` for a first release; `build.py` derives the chapter and manifest
  versions from content hashes. Never hand-edit `manifest.json`.
- YAML: UTF-8, 2-space indent, quote strings containing `:`, `#`, `»«`, or starting
  with `*`, `✗`, `✓`, `>`. Use folded scalars `>` for paragraphs; no blank lines inside.
- German typography: `»…«` for quotes, `…` for ellipsis, no emoji, no English words in
  German example sentences (except loanwords that are part of the lesson).

---

## 8. Voice and depth

Write like a good textbook, not like a form. One idea per paragraph, 2–4 paragraphs per
teaching page. Explain *why* before *what*; speak to the reader ("you", "notice");
let the German do the teaching and the English frame it.

Banned stock phrasing (the build fails on these): `Trap:`, `Learn every …`,
`German never …`, and repeated sentence shapes across pages. Say a trap as a sentence
("You will want to build 14 as vierundzehn, but …").

Every German sentence gets an English translation somewhere: `turns.english`,
`examples.english`, `exampleEnglish`, `sentenceEnglish`, `targetSentenceEnglish`.

A1 discipline:
- Only A1 vocabulary and structures; ≤2 new grammar points per section.
- Distractors in multiple choice must be the mistake a learner would actually make.
- `explanationEnglish` explains *why*, never restates the answer.
- Culture and register notes (`du`/`Sie`, `bitte`, regional habits) are welcome where
  the page raises them; keep them factual and short.

---

## 9. Source material — rules

You are given OCR text of the source lesson. Use it for:
- the topic and communicative goals of each page,
- the grammar sequence and the vocabulary field,
- the situations (birthday, restaurant, doctor, flat viewing …).

You must NOT:
- mention the source book, publisher, ISBN, authors, or "the textbook",
- copy long passages, dialogues or exercise texts verbatim,
- reproduce page layout or page numbers.

Write **original** dialogues, readings and exercises at the same level, covering the
same knowledge. Names may change. Extract the teaching, not the text.

---

## 10. Build, validate, accept

From the repository root (`D:\learn german`):

```powershell
python tools/content/build.py --check
```

This parses every YAML file in `content/`, enforces the rules above, and prints
`OK - checked … (0 warning(s))`. It writes nothing, so it is safe while other authors
work on other chapters: **ignore errors that name a chapter other than yours**.

When you are done, run a full build once (only if you are the last one; otherwise leave
it to the lead):

```powershell
python tools/content/build.py
python tools/curriculum/validate.py --root app/src/main/assets/curriculum
```

Acceptance = build exits 0 with no errors, and the final `validate.py` says
`PASS: 0 error(s)`.

Common failures and the fix:
- `section must have ≥1 block` → add blocks.
- `section has no prose paragraph at all` → add a `paragraphs` entry.
- `solutionsWords not present in wordPool` (typo in the checker) means
  `solutionWords ⊆ wordPool`; add the missing words to the pool.
- `wordIds references unknown word` → the id is missing or spelled differently in
  `vocab.yaml`.
- `unknown block type` / `unknown EXERCISE variant` → check the lists in §5.
- `lang must be 'en' or 'de'` → `lang: deu` is wrong.
- Inline tag error → close every `{{de:…}}`, no nested tags, no empty tags.
- Duplicate block id → ids are unique per file, including across block families.

---

## 11. Your chapter

Pull the exact assignment from the task message. Fixed for all chapters:
10 sections, `p01`…`p10`, `level: A1`, `number` = the chapter number, file paths as in §2.

Deliverable: the YAML files only. Report back with the chapter id, the section titles,
word count, and the exact output of `build.py --check`.
