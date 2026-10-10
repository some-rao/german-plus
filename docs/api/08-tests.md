# Test Suite

Unit tests for `GermanFlow` are written in **JUnit 4** (`org.junit.Test`, `org.junit.Assert.*` — not `kotlin.test`) and live under `app/src/test/java/com/germanflow/app/`. There are **31 tests across 6 files, all passing**.

Run them with:

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest --console=plain
```

| Test file | Tests | Exercises |
| --- | ---: | --- |
| `core/AppResultTest.kt` | 4 | `AppResult` combinator contracts (`map`, `fold`, `getOrNull`, `errorOrNull`, `isSuccess`) on both branches |
| `data/cloud/ProgressSnapshotTest.kt` | 5 | Cloud backup JSON codec: full-field round-trip, version gating, forward compatibility, typed parse failures |
| `data/content/CurriculumSchemaTest.kt` | 4 | Bundled curriculum JSON assets parse into the Kotlin models with referential/content invariants |
| `data/progress/BadgesTest.kt` | 5 | Badge unlock thresholds and which `UserStateEntity` field gates each badge |
| `data/progress/StreakLogicTest.kt` | 6 | Day-boundary streak rules, longest-streak monotonicity, daily-goal comparison |
| `data/srs/Sm2Test.kt` | 7 | SM-2 spaced-repetition scheduling: interval progression, ease bounds, lapse/reps/lapses behaviour, due time |
| **Total** | **31** | |

---

### `core/AppResultTest.kt` — `AppResult` sealed-class combinator contracts on both branches (4 tests)

**Fixtures:** `ok = AppResult.Success(42)`; `failed = AppResult.Failure(AppError.Network("offline"))`.

#### `@Test fun \`success exposes data and reports state\`()`
- **Arranges:** `ok` = `AppResult.Success(42)`.
- **Acts:** Read `getOrNull()`, `errorOrNull()`, `isSuccess`.
- **Asserts:** `assertEquals(42, ok.getOrNull())`; `assertNull(ok.errorOrNull())`; `assertTrue(ok.isSuccess)`.
- **Guards:** Success branch contract — payload reachable, error slot is `null`, `isSuccess` is `true`. (`getOrNull` on Success must NOT return null.)

#### `@Test fun \`failure exposes error and reports state\`()`
- **Arranges:** `failed` = `AppResult.Failure(AppError.Network("offline"))`.
- **Acts:** Read `getOrNull()`, `errorOrNull()`, `isSuccess`.
- **Asserts:** `assertNull(failed.getOrNull())`; `assertTrue(failed.errorOrNull() is AppError.Network)`; `assertTrue(!failed.isSuccess)`.
- **Guards:** Failure branch contract — data slot is `null`, the original typed error is preserved (not wrapped/erased), `isSuccess` is `false`.

#### `@Test fun \`map transforms success and skips failure\`()`
- **Arranges:** `ok` (42), `failed` widened to `AppResult<Int>` via `val failedInt: AppResult<Int> = failed`.
- **Acts:** `ok.map { it * 2 }` and `failedInt.map { it * 2 }`.
- **Asserts:** `assertEquals(AppResult.Success(84), ok.map { it * 2 })`; `assertEquals(failed, failedInt.map { it * 2 })`.
- **Guards:** `map` contract — Success is transformed (`42 * 2 = 84`, and result must equal `AppResult.Success(84)` by structural equality); Failure is passed through **unchanged and untransformed** (lambda never applied to the error).

#### `@Test fun \`fold routes to the correct branch\`()`
- **Arranges:** `ok` (42) and `failed`.
- **Acts:** `fold(onSuccess = { it.toString() }, onFailure = { "err" })` on each.
- **Asserts:** `assertEquals("42", ok.fold(...))`; `assertEquals("err", failed.fold(...))`.
- **Guards:** `fold` contract — Success runs only `onSuccess` (`42.toString() = "42"`); Failure runs only `onFailure` (`"err"`). Exhaustive single-branch dispatch.

---

### `data/cloud/ProgressSnapshotTest.kt` — cloud backup codec: field-fidelity round-trip, version handling, forward compatibility (5 tests)

**Fixtures/helpers:**
- `sampleSnapshot()` builds a `ProgressSnapshot` with `uid = "abc123"`, `savedAt = 1_700_000_000_000L`, a populated `UserStateEntity` (`currentStreak=7, longestStreak=12, lastStudyDate="2026-10-09", totalMinutes=340, totalReviews=210, conceptsSaved=3, examsPassed=1`), 1 chapter (`ChapterProgressEntity("chapter_01", 1, "ACTIVE", 42L)`), 2 sections (`("chapter_01","s1_begruessung",0,"DONE",4,100,43L)` and `("chapter_01","s2_satzbau",1,"ACTIVE",2,66,0L)`), 2 SRS cards (see below), 1 study day (`StudyDayEntity("2026-10-09",15,20,true)`), and `emptyList()` for `examAttempts` and `concepts`.
- SRS card A: `SrsCardEntity(id=9L, chapterId="chapter_01", wordId="w_stadt", ease=2.65f, intervalDays=6, reps=2, lapses=1, dueAt=123L)`; card B: `SrsCardEntity(id=10L, chapterId="chapter_01", wordId="w_name")` (defaults).
- `String.insertBeforeLastBrace(suffix)` — splices text just before the final `}` of the encoded JSON (used for the unknown-field test).

#### `@Test fun \`round trip preserves every field\`()`
- **Arranges:** `original = sampleSnapshot()`.
- **Acts:** `ProgressSnapshot.decode(original.encode())`.
- **Asserts:** `assertTrue(decoded is AppResult.Success)` and `assertEquals(original, (decoded as AppResult.Success).data)` — structural equality of the entire object graph.
- **Guards:** **Round-trip property:** `decode(encode(x)) == x` for every field of every nested entity (uid, savedAt, userState, chapters, sections, srsCards, studyDays, examAttempts, concepts). Any dropped, renamed, or default-corrupted field breaks this. Class KDoc: a regression here means backups silently lose fields or restores crash — release blocker.

#### `@Test fun \`future snapshot version is rejected not crashed\`()`
- **Arranges:** Encoded JSON string with `'"version":1'` replaced by `'"version":99'`.
- **Acts:** `ProgressSnapshot.decode(raw)`.
- **Asserts:** `assertTrue("future version must fail typed", result is AppResult.Failure)`.
- **Guards:** **Version handling:** a snapshot from a *newer* schema version decodes to a typed `AppResult.Failure`, not an exception and not a silent success. (Encoded format contains `"version":1` today.)

#### `@Test fun \`unknown fields from a newer app are ignored\`()`
- **Arranges:** Encoded JSON with `',"someFutureField":{"nested":true}'` inserted before the last `}`.
- **Acts:** `ProgressSnapshot.decode(raw)`.
- **Asserts:** `assertTrue("forward-compat decode must succeed", result is AppResult.Success)`.
- **Guards:** **Round-trip/forward-compat property:** decoding ignores unknown keys (kotlinx `ignoreUnknownKeys`), so a backup written by a newer app still restores.

#### `@Test fun \`garbage input is a typed parse failure\`()`
- **Arranges:** The literal malformed string `"{not json"`.
- **Acts:** `ProgressSnapshot.decode(raw)`.
- **Asserts:** `assertTrue(result is AppResult.Failure)`.
- **Guards:** Malformed input yields a typed `Failure` — decode never throws out of its API.

#### `@Test fun \`srs scheduling state survives backup\`()`
- **Arranges:** `decode(sampleSnapshot().encode())`, then select the card where `wordId == "w_stadt"`.
- **Acts:** Read `ease`, `intervalDays`, `reps`, `lapses`.
- **Asserts:** `assertEquals(2.65f, card.ease, 0.001f)`; `assertEquals(6, card.intervalDays)`; `assertEquals(2, card.reps)`; `assertEquals(1, card.lapses)`.
- **Guards:** **Round-trip field fidelity for float/int scheduling state** — SM-2 ease must not be truncated/rounded and interval/reps/lapses must not reset across backup/restore (float tolerance `0.001f`).

---

### `data/content/CurriculumSchemaTest.kt` — schema guard for bundled curriculum assets; JVM twin of `tools/curriculum/validate.py` (4 tests)

**Fixtures/helpers:**
- `json = Json { ignoreUnknownKeys = true; isLenient = true }`.
- `assets = File("src/main/assets/curriculum")` — reads assets directly from the source tree (unit tests run against the module directory).
- `read(rel: String)` — reads `assets/<rel>` as text.

#### `@Test fun \`manifest parses and points at an existing index\`()`
- **Arranges:** `src/main/assets/curriculum/manifest.json`.
- **Acts:** Decode as `Manifest`, then check every chapter ref.
- **Asserts:** `assertTrue(manifest.contentVersion >= 1)`; `assertTrue(manifest.chapters.isNotEmpty())`; for each ref: `assertTrue("index must exist for ${ref.id}", File(assets.parentFile.parentFile, "assets/curriculum/${ref.indexFile}").exists())`.
- **Guards:** **Schema invariant:** manifest is deserializable, `contentVersion` is ≥ 1, the chapter list is non-empty, and every referenced `indexFile` exists on disk (no dangling index references).

#### `@Test fun \`chapter one index parses with valid section refs\`()`
- **Arranges:** `src/main/assets/curriculum/chapter_01/index.json` plus every section file it references.
- **Acts:** Decode `ChapterIndex`, then decode each `Section` from `chapter_01/<ref.file>`.
- **Asserts:** `assertEquals("chapter_01", index.chapterId)`; `assertTrue(index.sections.isNotEmpty())`; per section: `assertEquals("section file id must match its index ref", ref.id, section.id)`; `assertTrue(section.corePages.isNotEmpty())`; per practice question: `assertTrue("practice correctIndex in range for ${q.id}", q.correctIndex in q.options.indices)`; if `writing` present: `assertTrue("writing solution words ⊆ pool", w.solutionWords.all { it in w.wordPool })`.
- **Guards:** **Schema invariants:** index → section referential integrity (id match, file exists because decode succeeds), non-empty `corePages`, `correctIndex` always a valid index into `options`, and writing `solutionWords` is a subset of `wordPool`.

#### `@Test fun \`vocab bank parses with full card fields\`()`
- **Arranges:** `src/main/assets/curriculum/chapter_01/vocab.json`.
- **Acts:** Decode as `VocabBank`, inspect every card.
- **Asserts:** `assertEquals("chapter_01", bank.chapterId)`; `assertTrue(bank.words.isNotEmpty())`; `assertEquals("word ids must be unique", ids.size, ids.toSet().size)`; per card: `assertTrue("ipa required for ${card.id}", card.ipa.isNotBlank())`, `assertTrue("meanings required for ${card.id}", card.meaningsEnglish.isNotEmpty())`; if `partOfSpeech == PartOfSpeech.NOUN` then `assertNotNull("article required for noun ${card.id}", card.article)` and `assertNotNull("gender required for noun ${card.id}", card.gender)`; finally `assertNotNull("Stadt card (spec example) must exist", bank.words.find { it.word == "Stadt" })` and `assertEquals(Gender.FEMININE, stimmung?.gender)`.
- **Guards:** **Schema invariants:** non-empty chapter, globally unique word ids, non-blank IPA and at least one English meaning on every card, nouns carry both `article` and `gender`, and the signature spec card `"Stadt"` exists with `Gender.FEMININE`.

#### `@Test fun \`exam paper parses with in-range answers and concepts\`()`
- **Arranges:** `src/main/assets/curriculum/chapter_01/exam.json`.
- **Acts:** Decode as `ExamPaper`, inspect every question.
- **Asserts:** `assertEquals("chapter_01", paper.chapterId)`; `assertTrue(paper.questions.size >= 4)`; per question: `assertTrue("correctIndex in range for ${q.id}", q.correctIndex in q.options.indices)`; `assertNotNull("concept block expected on ${q.id}", q.concept)`; `assertTrue("concept rule required on ${q.id}", !q.concept!!.rule.isBlank())`.
- **Guards:** **Schema invariants:** correct chapter id, at least 4 exam questions, every `correctIndex` in `options` range, and every question carries a non-blank `concept.rule`.

---

### `data/progress/BadgesTest.kt` — badge unlock thresholds and the exact `UserStateEntity` field each badge gates on (5 tests)

**Fixtures/helpers:**
- `state(streak=0, reviews=0, minutes=0, exams=0)` — builds a `UserStateEntity` where **`currentStreak` and `longestStreak` are both set to `streak`**, plus `totalReviews=reviews`, `totalMinutes=minutes`, `examsPassed=exams`.
- `unlocked(ids: Set<String>, state, sections, exams)` — calls `Badges.compute(state, sections, exams)`, keeps entries with `unlocked == true`, maps to their `id`s as a `Set<String>`. (`ids` param is passed but unused.)

#### `@Test fun \`fresh learner has nothing unlocked\`()`
- **Arranges:** `state()` (all zeros), `sections = 0`, `exams = 0`.
- **Acts:** `unlocked(...)`.
- **Asserts:** `assertTrue("expected no badges, got $ids", ids.isEmpty())` — the set must be empty.
- **Guards:** Every badge has a strictly-above-zero threshold; no badge unlocks at the all-zero starting state.

#### `@Test fun \`first lesson unlocks first steps only\`()`
- **Arranges:** `state()` (zeros), `sections = 1`, `exams = 0`.
- **Acts:** `unlocked(...)`.
- **Asserts:** `assertTrue("first_lesson" in ids)`; `assertTrue(ids.none { it.startsWith("streak") })`.
- **Guards:** Badge id `first_lesson` is gated on **completed section count ≥ 1**, and a single lesson must not incidentally unlock any `streak*` badge (streak badges gated solely on streak, which is 0 here).

#### `@Test fun \`streak badges gate on longest streak not current\`()`
- **Arranges:** `state(streak = 7)` — because the fixture sets both `currentStreak` and `longestStreak` to 7; the comment states `currentStreak` would be irrelevant here. `sections = 0`, `exams = 0`.
- **Acts:** `unlocked(...)`.
- **Asserts:** `assertTrue("streak_3" in ids)`; `assertTrue("streak_7" in ids)`; `assertFalse("streak_30" in ids)`.
- **Guards:** **Exact rule:** streak badges read **`longestStreak`**, with thresholds `streak_3` at ≥ 3, `streak_7` at ≥ 7, `streak_30` at > 7 (not unlocked at 7). If someone switched the gate to `currentStreak`, or moved a threshold, this fails.

#### `@Test fun \`review and hour thresholds\`()`
- **Arranges:** `state(reviews = 120, minutes = 610)`, `sections = 0`, `exams = 0`.
- **Acts:** `unlocked(...)`.
- **Asserts:** `assertTrue("reviews_100" in ids)`; `assertFalse("reviews_500" in ids)`; `assertTrue("hours_10" in ids)`.
- **Guards:** **Exact rules:** `reviews_100` unlocks at `totalReviews >= 100` (120 qualifies) but `reviews_500` does not until `>= 500`; `hours_10` unlocks from `totalMinutes >= 600` (610 min = 10 h 10 min qualifies — the conversion is minutes → hours with a 60-minute hour and a ≥ 600-minute threshold).

#### `@Test fun \`exam badge needs a passed exam\`()`
- **Arranges:** Two states — `state(exams = 1)` with `exams = 1` param, and `state(exams = 0)` with `exams = 0` param. Both `sections = 0`.
- **Acts:** `unlocked(...)` on each.
- **Asserts:** `assertTrue("exam_passed" in passed)`; `assertFalse("exam_passed" in failed)`.
- **Guards:** Badge id `exam_passed` unlocks only when the exam pass count is ≥ 1 (both `examsPassed` state and the `exams` argument reflect the same value in the fixture); zero passes must not unlock it.

---

### `data/progress/StreakLogicTest.kt` — day-boundary streak rules, longest-streak monotonicity, and daily-goal comparison (6 tests)

**Fixtures/helpers:** `today = LocalDate.of(2026, 10, 9)` — a fixed date so all boundary math is deterministic. Date strings are ISO `yyyy-MM-dd`; timezone is whatever `LocalDate` the caller passes in (the logic itself is timezone-agnostic — it compares `LocalDate` values only). Today (`2026-10-09`) is a **Friday** in these fixtures.

#### `@Test fun \`first ever study starts the streak at 1\`()`
- **Arranges:** `currentStreak = 0`, `lastStudyDate` empty (`""`) or `null`, `today = 2026-10-09`.
- **Acts:** `StreakLogic.nextStreak(0, "", today)` and `StreakLogic.nextStreak(0, null, today)`.
- **Asserts:** `assertEquals(1, ...)` for both.
- **Guards:** **Rule:** no prior study date (empty string **or** null) starts (or restarts) the streak at exactly `1` — `""` and `null` must be treated identically.

#### `@Test fun \`same day study does not inflate the streak\`()`
- **Arranges:** `currentStreak = 5`, `lastStudyDate = "2026-10-09"` (= today), `today = 2026-10-09`.
- **Acts:** `StreakLogic.nextStreak(5, "2026-10-09", today)`.
- **Asserts:** `assertEquals(5, ...)` — unchanged.
- **Guards:** **Date boundary rule:** studying twice on the same calendar day does **not** increment the streak (idempotent per day).

#### `@Test fun \`yesterday continues the streak\`()`
- **Arranges:** `currentStreak = 5`, `lastStudyDate = "2026-10-08"` (exactly 1 day before today), `today = 2026-10-09`.
- **Acts:** `StreakLogic.nextStreak(5, "2026-10-08", today)`.
- **Asserts:** `assertEquals(6, ...)` — `5 + 1`.
- **Guards:** **Date boundary rule:** a gap of exactly one day (last study = yesterday) continues the streak with `currentStreak + 1`.

#### `@Test fun \`gap of two or more days resets to 1\`()`
- **Arranges:** `currentStreak = 5` with `lastStudyDate = "2026-10-07"` (2 days ago); and `currentStreak = 100` with `lastStudyDate = "2026-01-01"` (≈281 days ago). `today = 2026-10-09`.
- **Acts:** `StreakLogic.nextStreak(5, "2026-10-07", today)` and `StreakLogic.nextStreak(100, "2026-01-01", today)`.
- **Asserts:** `assertEquals(1, ...)` for both.
- **Guards:** **Date boundary rule:** any gap ≥ 2 days resets the streak to exactly `1`, regardless of how large the previous streak was (a 100-day streak resets too — no grace days).

#### `@Test fun \`longest streak is monotonic\`()`
- **Arranges:** Pairs `(longest=9, current=4)` and `(longest=3, current=9)`.
- **Acts:** `StreakLogic.nextLongest(9, 4)` and `StreakLogic.nextLongest(3, 9)`.
- **Asserts:** `assertEquals(9, ...)` for the first (current does **not** overwrite a larger longest); `assertEquals(9, ...)` for the second (a larger current replaces the longest).
- **Guards:** **Rule:** `nextLongest(longest, current) = max(longest, current)` — the recorded longest streak never decreases and never regresses to a smaller current value.

#### `@Test fun \`goal met at or above threshold, and a zero goal always counts\`()`
- **Arranges:** `(minutesStudied, goal)` pairs `(15, 15)`, `(20, 15)`, `(14, 15)`, `(0, 0)`.
- **Acts:** `StreakLogic.goalMet(...)` on each.
- **Asserts:** `assertTrue(StreakLogic.goalMet(15, 15))`; `assertTrue(StreakLogic.goalMet(20, 15))`; `assertFalse(StreakLogic.goalMet(14, 15))`; `assertTrue(StreakLogic.goalMet(0, 0))`.
- **Guards:** **Rule:** the goal is met when `studied >= goal` (inclusive at exactly the threshold, `14 < 15` fails), and a goal of `0` **always counts as met** (avoids a divide-by-zero / never-met state).

---

### `data/srs/Sm2Test.kt` — SM-2 scheduling contract: interval progression, ease bounds, lapse/reps/lapses behaviour, due-time computation (7 tests)

**Fixtures/helpers:** `fresh = SrsState()` — a new card's default state (effectively `ease = 2.5f`, `intervalDays = 0`, `reps = 0`, `lapses = 0`). Class KDoc: if these break, every user's review queue changes silently — release blockers.

> **Algorithm reconstructed from these tests:**
> - **Ease deltas:** `AGAIN` = `−0.2`, `HARD` = `−0.15`, `GOOD` = unchanged, `EASY` = `+0.15` (base `2.5f`), floored at `Sm2.MIN_EASE = 1.3f`.
> - **Interval:** rep 1 → `1d`; rep 2 → `6d`; thereafter `previous × ease`, **rounded** (`15 × 2.5 = 37.5 → 38`). `EASY` first graduation → `4d`. `HARD` growth factor `×1.2` with a **minimum of 7 days** (`6 × 1.2 = 7.2 → 7`, min 7 applies). `AGAIN` → `1d`.
> - **Reps/lapses:** `GOOD`/`EASY`/`HARD` increment `reps`; `AGAIN` resets `reps = 0` and increments `lapses`.
> - **Due time:** `dueAt(state, now) = now + intervalDays × Sm2.DAY_MS`.

#### `@Test fun \`new card graduated with GOOD goes 1 day\`()`
- **Arranges:** `fresh = SrsState()` (new card: ease 2.5, interval 0, reps 0, lapses 0).
- **Acts:** `Sm2.schedule(fresh, Rating.GOOD)`.
- **Asserts:** `intervalDays = 1`; `reps = 1`; `ease = 2.5f` (delta `0.001f`).
- **Guards:** **Full mapping (GOOD, new card):** input `(ease=2.5, interval=0, reps=0, lapses=0)` → output `(ease=2.5f, intervalDays=1, reps=1, lapses unchanged, dueAt = now + 1 day)`. First GOOD must graduate to 1 day, not 6, and GOOD must not perturb ease.

#### `@Test fun \`classic SM-2 progression 1 then 6 then times ease\`()`
- **Arranges:** `fresh`, then successively feed the previous result back in — four consecutive `Rating.GOOD` schedules.
- **Acts:** `Sm2.schedule` × 4 with `Rating.GOOD`.
- **Asserts:** after rep 1 → `intervalDays = 1`; after rep 2 → `intervalDays = 6`; after rep 3 → `intervalDays = 15` (`6 × 2.5`); after rep 4 → `intervalDays = 38` (`15 × 2.5 = 37.5`, rounded).
- **Guards:** **Full mapping (GOOD chain):** `(2.5, 0d, r0) → (2.5, 1d, r1) → (2.5, 6d, r2) → (2.5, 15d, r3) → (2.5, 38d, r4)`; ease stays `2.5f` throughout, lapses stay 0, `dueAt = now + intervalDays × DAY_MS` each time. Locks the exact `1 → 6 → ×ease` ladder and the **rounding** rule (37.5 → 38, not 37).

#### `@Test fun \`AGAIN lapses - ease drops, reps reset, card due tomorrow\`()`
- **Arranges:** Two `GOOD` schedules from `fresh` (state after 2 reps: interval 6d, reps 2, ease 2.5), then `Rating.AGAIN`.
- **Acts:** `Sm2.schedule(s, Rating.AGAIN)`.
- **Asserts:** `ease = 2.3f` (comment: `2.5 − 0.2`); `reps = 0`; `intervalDays = 1`; `lapses = 1`.
- **Guards:** **Full mapping (AGAIN from ease 2.5, interval 6, reps 2, lapses 0):** → `(ease=2.3f, intervalDays=1, reps=0, lapses=1, dueAt = now + 1 day)` — ease penalty `−0.2`, hard rep reset, counter increments, card due **tomorrow**.

#### `@Test fun \`ease never falls below the 1-3 floor\`()`
- **Arranges:** `SrsState(ease = 1.35f, intervalDays = 9, reps = 4)` (note: `lapses` default 0), then `repeat(10) { Sm2.schedule(s, Rating.AGAIN) }`.
- **Acts:** Ten consecutive `AGAIN` schedules.
- **Asserts:** `assertTrue("ease floored at 1.3, was ${s.ease}", s.ease >= Sm2.MIN_EASE)`; `assertEquals(1.3f, s.ease, 0.001f)` — ease lands exactly on the floor, never below.
- **Guards:** **Full mapping:** ease is clamped at `Sm2.MIN_EASE = 1.3f`; after 10 × `−0.2` from `1.35f` (which would arithmetically reach `−0.65f`), the value must be exactly `1.3f`. Reconstructs the floor constant.

#### `@Test fun \`EASY raises ease and graduates faster than GOOD\`()`
- **Arranges:** `fresh` for both `EASY` and `GOOD` branches.
- **Acts:** `Sm2.schedule(fresh, Rating.EASY)` and `Sm2.schedule(fresh, Rating.GOOD)`.
- **Asserts:** `assertEquals(4, easy.intervalDays)` (comment: fast first graduation); `assertEquals(2.65f, easy.ease, 0.001f)` (comment: `2.5 + 0.15`); `assertTrue(easy.intervalDays > good.intervalDays)` (i.e. `4 > 1`).
- **Guards:** **Full mapping (EASY, new card):** `(ease=2.5, interval=0, reps=0)` → `(ease=2.65f, intervalDays=4, reps=1, lapses 0, dueAt = now + 4 days)`; and EASY's first interval must strictly exceed GOOD's (`4 > 1`), with ease delta `+0.15`.

#### `@Test fun \`HARD grows slower than GOOD and trims ease slightly\`()`
- **Arranges:** One `GOOD` from `fresh` (1d), second `GOOD` (6d), then `Rating.HARD` from that state (ease 2.5, interval 6, reps 2).
- **Acts:** `Sm2.schedule(s, Rating.HARD)`.
- **Asserts:** `assertEquals(7, hard.intervalDays)` (comment: `6×1.2=7.2→7`, but min 7); `assertEquals(2.35f, hard.ease, 0.001f)` (comment: `2.5 − 0.15`).
- **Guards:** **Full mapping (HARD from ease 2.5, interval 6, reps 2, lapses 0):** → `(ease=2.35f, intervalDays=7, reps=3, lapses 0, dueAt = now + 7 days)` — HARD growth factor `×1.2` with result floored at a **minimum 7-day interval**, ease delta `−0.15`, and reps still incrementing (HARD is not a lapse).

#### `@Test fun \`dueAt adds interval days to now\`()`
- **Arranges:** `now = 1_700_000_000_000L`; `Sm2.schedule(fresh, Rating.GOOD)` → interval 1 day.
- **Acts:** `Sm2.dueAt(s, now)`.
- **Asserts:** `assertEquals(now + Sm2.DAY_MS, Sm2.dueAt(s, now))`.
- **Guards:** **Full mapping for `dueAt`:** `dueAt(state, now) = now + state.intervalDays × Sm2.DAY_MS` (here `+1 × DAY_MS`). The epoch-millisecond due time is derived purely from the state's interval plus the supplied `now` — no rounding, no timezone involved.
