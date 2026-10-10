# 02 — Data layer API reference

Source root: `app/src/main/java/com/germanflow/app/`

All paths below are relative to that root. Kotlin default visibility is `public`, so every declaration shown without an explicit modifier is public API unless marked **Internal helpers**.

| File | Lines | Role |
|---|---|---|
| `data/auth/AuthRepository.kt` | 86 | Anonymous-first Firebase auth with Google upgrade, degraded to `AppResult` |
| `data/cloud/ProgressSnapshot.kt` | 65 | Versioned JSON backup envelope for all progress tables |
| `data/cloud/ProgressSyncRepository.kt` | 131 | Explicit-direction Firestore upload/download/restore of progress |
| `data/content/ContentRepository.kt` | 81 | Tiered curriculum reader (OTA cache → bundled assets) |
| `data/content/models/Curriculum.kt` | 208 | `@Serializable` schema for every curriculum JSON file |
| `data/db/AppDatabase.kt` | 46 | Room database definition and DAO accessors |
| `data/db/Daos.kt` | 191 | All 8 Room DAOs (SQL only, no rules) |
| `data/db/Entities.kt` | 128 | All 8 Room entities (user state only; content stays JSON) |
| `data/progress/Badges.kt` | 31 | Pure-function badge/achievement computation |
| `data/progress/ProgressRepository.kt` | 215 | Roadmap status, streaks, daily goal, concepts, exam attempts |
| `data/progress/StreakLogic.kt` | 33 | Pure `LocalDate` streak and daily-goal rules |
| `data/settings/SettingsRepository.kt` | 71 | DataStore-backed app settings |
| `data/srs/Sm2.kt` | 74 | SM-2 spaced-repetition algorithm (pure, no Android imports) |
| `data/srs/SrsRepository.kt` | 94 | SRS card lifecycle: sync, due queue, answer, log |
| `data/sync/ContentSyncManager.kt` | 195 | OTA changed-files-only content sync with schema guard |

---

## data/auth

### `data/auth/AuthRepository.kt` — anonymous-first Firebase authentication degraded to `AppResult`

Owns all Firebase Auth interaction behind a platform-neutral `AuthUser` so UI code never touches Firebase types. Every call is wrapped by `FirebaseGate.guard`, so a missing `google-services.json` (which makes `FirebaseAuth` throw `IllegalStateException`) surfaces as `AppError.Unavailable` and the app keeps working fully offline — guest mode is the default product. The UI layer depends on it for sign-in state and for triggering the Google upgrade (the UI obtains the `idToken` itself via Credential Manager / Google Sign-In). Sign-out never touches local progress.

#### `data class AuthUser` — platform-independent user view
| Member | Type | Notes |
|---|---|---|
| `uid` | `String` | Firebase user id |
| `isAnonymous` | `Boolean` | `true` until upgraded to Google |
| `providers` | `List<String>` | Default `emptyList()`; own `providerId` plus `providerData` ids, de-duplicated |

#### `class AuthRepository` — wraps `Firebase.auth` with degradation
| Member | Type | Notes |
|---|---|---|
| `currentUser()` | `fun (): AuthUser?` | `null` when Firebase is uninitialised or nobody is signed in |
| `isSignedIn()` | `fun (): Boolean` | `currentUser() != null` |
| `observeAuthState()` | `fun (): Flow<AuthUser?>` | Emits on every sign-in/out; never completes |
| `signInAnonymously()` | `suspend fun (): AppResult<AuthUser>` | `Dispatchers.IO` |
| `upgradeToGoogle(idToken: String)` | `suspend fun (String): AppResult<AuthUser>` | `Dispatchers.IO` |
| `signOut()` | `fun ()` | Guarded; no-op if Firebase unavailable |

#### `fun currentUser(): AuthUser?`
- **Does:** Returns the currently signed-in user mapped to `AuthUser`, or `null`.
- **Returns:** `AuthUser?` — `null` both when nobody is signed in and when Firebase is not initialised (`runCatching` swallows the throw).
- **Threading:** Plain synchronous call; safe from any thread.
- **Side effects:** Reads `Firebase.auth.currentUser` only.

#### `fun isSignedIn(): Boolean`
- **Does:** Convenience truth test over `currentUser()`.
- **Returns:** `Boolean`.

#### `fun observeAuthState(): Flow<AuthUser?>`
- **Does:** Wraps `FirebaseAuth.AuthStateListener` in a `callbackFlow`; emits the mapped user on every auth-state change.
- **Returns:** `Flow<AuthUser?>` — cold until collected; emits once immediately on collection (via the listener) and again on each change. If `Firebase.auth` throws, emits `null` then closes the channel. Otherwise never completes (auth state lives as long as the app).
- **Threading:** Listener callbacks arrive on the main thread; `trySend` is non-suspending.
- **Side effects:** Registers/removes an `AuthStateListener`; the listener is removed in `awaitClose`.

#### `suspend fun signInAnonymously(): AppResult<AuthUser>`
- **Does:** First-launch sign-in. Idempotent — if a user already exists it is returned as-is, so uid is stable across launches.
- **Returns:** `AppResult<AuthUser>` — Success carries the mapped user; Failure carries `AppError.Unavailable` when Firebase is not configured.
- **Threading:** `suspend`, wraps the body in `withContext(Dispatchers.IO)`.
- **Side effects:** Creates an anonymous Firebase account; no local DB writes.

#### `suspend fun upgradeToGoogle(idToken: String): AppResult<AuthUser>`
- **Does:** Links the current anonymous session to Google with `GoogleAuthProvider.getCredential(idToken, null)` — *link, never replace*, so local progress tied to the anonymous uid survives.
- **`idToken`:** `String` — Google ID token obtained by the UI layer (Credential Manager / Google Sign-In); passed with a `null` idToken to the provider.
- **Returns:** `AppResult<AuthUser>` — Success carries the upgraded user; Failure when signed out (`error("Not signed in — call signInAnonymously first")`) or Firebase unconfigured.
- **Threading:** `suspend`, `Dispatchers.IO`.
- **Side effects:** Mutates the Firebase account (adds the Google provider). No local writes.

#### `fun signOut()`
- **Does:** Signs out of Firebase. Cloud backup only — never deletes local progress.
- **Side effects:** Firebase session cleared; guarded so an unconfigured Firebase project is a no-op.

**Internal helpers**
- `private fun auth()` — returns `Firebase.auth`; throws if Firebase is not initialised (callers wrap it).
- `private inline fun guard(what: String, block: () -> T): AppResult<T>` — delegates to `FirebaseGate.guard`.
- `private fun FirebaseUser.toAuthUser(): AuthUser` — maps `uid`, `isAnonymous`, `(providerId + providerData).distinct()`.

---

## data/cloud

### `data/cloud/ProgressSnapshot.kt` — versioned JSON envelope of every progress table

Defines the single backup blob stored as one string field at Firestore `users/{uid}/progress`. It exists so the app owns its own codec (`encodeDefaults` + `ignoreUnknownKeys`) instead of Firestore's reflection mapper — our schema, our rules, no POJO/constructor surprises. It is also the version gate: a snapshot from a future app version fails cleanly with `AppError.Parse` instead of crashing a restore. `review_log` is deliberately excluded (bulk history, low value) while `srs_cards` are included — without them a restore loses the review schedule.

#### `@Serializable data class ProgressSnapshot` — the backup payload
Schema file: none (cloud only); serialised with `codec` into the Firestore `progress` string field.

| Field | Type | Default | Required | Notes |
|---|---|---|---|---|
| `version` | `Int` | `SNAPSHOT_VERSION` (= `1`) | No | Format guard; must be `<= 1` to decode |
| `uid` | `String` | `""` | No | Firebase uid at save time (`""` if signed out) |
| `savedAt` | `Long` | `0L` | No | Epoch millis of snapshot creation |
| `userState` | `UserStateEntity?` | `null` | No | Single-row counters/streaks |
| `chapters` | `List<ChapterProgressEntity>` | `emptyList()` | No | |
| `sections` | `List<SectionProgressEntity>` | `emptyList()` | No | |
| `srsCards` | `List<SrsCardEntity>` | `emptyList()` | No | Scheduling state; ids re-generated on restore |
| `studyDays` | `List<StudyDayEntity>` | `emptyList()` | No | |
| `concepts` | `List<SavedConceptEntity>` | `emptyList()` | No | |
| `examAttempts` | `List<ExamAttemptEntity>` | `emptyList()` | No | ids re-generated on restore |

#### `fun encode(): String`
- **Does:** Serialises this snapshot with `codec` (`encodeToString(serializer(), this)`).
- **Returns:** `String` — the exact JSON written to the `progress` Firestore field.
- **Side effects:** None.

#### `object ProgressSnapshot.Companion` — codec + version guard
| Member | Type | Notes |
|---|---|---|
| `SNAPSHOT_VERSION` | `const val Int` | `1` |
| `codec` | `val Json` | `encodeDefaults = true`, `ignoreUnknownKeys = true`, `isLenient = true` |
| `decode(raw: String)` | `fun (String): AppResult<ProgressSnapshot>` | Version-guarded decode |

#### `fun decode(raw: String): AppResult<ProgressSnapshot>`
- **Does:** Decodes the JSON and rejects snapshots whose `version > SNAPSHOT_VERSION`, so a future format never crashes a restore.
- **`raw`:** `String` — the JSON string read from Firestore.
- **Returns:** `AppResult<ProgressSnapshot>` — Success with the snapshot; Failure `AppError.Parse("Snapshot vN > supported 1")` or `AppError.Parse("Snapshot unparseable: …")`.
- **Threading:** Synchronous (callers wrap in a dispatcher).
- **Side effects:** None.

---

### `data/cloud/ProgressSyncRepository.kt` — explicit-direction cloud backup/restore of local progress

Owns the Firestore document `users/{uid}/progress` and the three operations over it: build a snapshot from Room, upload it, download it, restore it. Its defining policy is **explicit direction, never automatic**: upload happens on an explicit "Back up now" action plus study milestones; download only ever happens on an explicit "Restore" button — it is never automatic and never silently overwrites local progress. All cloud calls degrade through `FirebaseGate` (no config → `AppError.Unavailable`, offline → `AppError.Network`), and auth is obtained **lazily** per call from `Firebase.auth.currentUser` rather than injected, so constructing the repository requires no Firebase setup. Depends on `AppDatabase` (constructor-injected) and `ProgressSnapshot`.

#### `class ProgressSyncRepository(private val db: AppDatabase)` — cloud sync gateway
| Member | Type | Notes |
|---|---|---|
| `buildSnapshot()` | `suspend fun (): AppResult<ProgressSnapshot>` | Reads every table |
| `upload()` | `suspend fun (): AppResult<Long>` | Returns `savedAt` on success |
| `download()` | `suspend fun (): AppResult<ProgressSnapshot?>` | `Success(null)` = never backed up |
| `restore(snapshot)` | `suspend fun (ProgressSnapshot): AppResult<Unit>` | Single transaction |

#### `suspend fun buildSnapshot(): AppResult<ProgressSnapshot>`
- **Does:** Collects every table into one `ProgressSnapshot`, stamping `uid` (or `""`) and `savedAt = System.currentTimeMillis()`.
- **Returns:** `AppResult<ProgressSnapshot>` — Success with the snapshot; Failure `AppError.Storage("Snapshot build failed: …")` if any table read throws.
- **Threading:** `suspend` but **not** dispatcher-wrapped — the Room calls suspend on Room's own executor.
- **Side effects:** Read-only queries against 7 tables.

#### `suspend fun upload(): AppResult<Long>`
- **Does:** Lazily resolves the uid, builds a snapshot, then `set()`s a map `{progress: <json>, savedAt: <long>, version: SNAPSHOT_VERSION}` on `users/{uid}` (overwrites the whole document).
- **Returns:** `AppResult<Long>` — Success carries `snapshot.savedAt`; Failure `AppError.Unavailable("Not signed in — cloud backup off")` when no user, otherwise whatever `FirebaseGate.guard("upload")` returns.
- **Threading:** `suspend`, `withContext(Dispatchers.IO)`.
- **Side effects:** Firestore write (network) — the only mutating cloud operation besides `restore`.

#### `suspend fun download(): AppResult<ProgressSnapshot?>`
- **Does:** Reads `users/{uid}` and returns the `progress` string field, then runs `ProgressSnapshot.decode`.
- **Returns:** `AppResult<ProgressSnapshot?>` — Success with the snapshot; **`Success(null)` when the field is absent** (never backed up); Failure when signed out or the fetch/parse fails.
- **Threading:** `suspend`, `Dispatchers.IO`.
- **Side effects:** One Firestore read. Never touches local state — download alone never overwrites anything.

#### `suspend fun restore(snapshot: ProgressSnapshot): AppResult<Unit>`
- **Does:** Replaces local state with the snapshot: deletes all rows of 7 tables, then re-inserts snapshot contents — all inside **one** `db.withTransaction`, so a failed restore leaves the previous state intact.
- **`snapshot`:** `ProgressSnapshot` — typically from `download()`.
- **Returns:** `AppResult<Unit>` — Success; Failure `AppError.Storage("Restore failed: …")`.
- **Threading:** `suspend` (Room transaction); logs to `Logger` under tag `CloudSync`.
- **Side effects:** Destructive local writes. `srs_cards` and `exam_attempts` rows are re-inserted with `id = 0L` (device-local row ids are re-generated); chapters/sections/study days/concepts are `@Upsert`ed by their natural keys; `userState` is upserted only when non-null.

**Internal helpers**
- `private fun uid(): AppResult<String>` — lazily reads `Firebase.auth.currentUser`, else `Failure(AppError.Unavailable("Not signed in"))`.
- `private companion object` constants — `TAG = "CloudSync"`, `USERS = "users"`, `FIELD_JSON = "progress"`, `FIELD_SAVED_AT = "savedAt"`, `FIELD_VERSION = "version"`.

---

## data/content

### `data/content/ContentRepository.kt` — tiered curriculum reader (OTA cache → bundled assets)

An `object` singleton that owns all reads of the curriculum JSON tree and the shared lenient `Json` codec. It exists so no caller ever has to know where content physically lives, and so a malformed file becomes a typed `AppError.Parse` instead of a crash. **Fallback/precedence policy (2 tiers):** every path is first looked up at `filesDir/curriculum/<relativePath>` (the OTA cache written by `ContentSyncManager`); if that file is absent — or exists but cannot be read — it falls back to the bundled APK asset `assets/curriculum/<relativePath>`, which guarantees offline operation out of the box. Only when both tiers fail does the load return `AppError.Storage`. Consumers: `ProgressRepository`/`SrsRepository` indirectly (via content-driven seeding), the feature ViewModels, and `ContentSyncManager` (which reuses `json` and `loadIndex`).

#### `object ContentRepository` — content access + parse layer
| Member | Type | Notes |
|---|---|---|
| `json` | `val Json` | `ignoreUnknownKeys = true`, `isLenient = true`, `prettyPrint = false` |
| `loadManifest(context)` | `suspend fun (Context): AppResult<Manifest>` | `manifest.json` |
| `loadIndex(context, chapterId)` | `suspend fun (Context, String): AppResult<ChapterIndex>` | `<chapterId>/index.json` |
| `loadSection(context, chapterId, file)` | `suspend fun (Context, String, String): AppResult<Section>` | `<chapterId>/<file>` |
| `loadVocab(context, chapterId, file)` | `suspend fun (Context, String, String): AppResult<VocabBank>` | `file` default `"vocab.json"` |
| `loadExam(context, chapterId, file)` | `suspend fun (Context, String, String): AppResult<ExamPaper>` | `file` default `"exam.json"` |

#### `suspend fun loadManifest(context: Context): AppResult<Manifest>`
- **Does:** Reads and parses `manifest.json` through the two-tier policy (OTA cache first, bundled asset second).
- **`context`:** `Context` — used for both `context.filesDir/curriculum/manifest.json` and `context.assets.open("curriculum/manifest.json")`.
- **Returns:** `AppResult<Manifest>` — Success carries the parsed manifest; Failure carries an `AppError` (`Storage` if the file is missing in both tiers, `Parse` if malformed).
- **Threading:** `suspend`, dispatches to `Dispatchers.IO`.
- **Side effects:** Reads `filesDir/curriculum/manifest.json`, else bundled asset.

#### `suspend fun loadIndex(context: Context, chapterId: String): AppResult<ChapterIndex>`
- **Does:** Same tiered read for `<chapterId>/index.json`.
- **`chapterId`:** `String` — e.g. `chapter_01`; becomes the first path segment.
- **Returns:** `AppResult<ChapterIndex>` — Success with the section list and vocab/exam file refs; Failure `Storage`/`Parse`.
- **Threading:** `suspend`, `Dispatchers.IO`.
- **Side effects:** Reads cache then asset at `curriculum/<chapterId>/index.json`.

#### `suspend fun loadSection(context: Context, chapterId: String, file: String): AppResult<Section>`
- **Does:** Loads one section bundle file.
- **`file`:** `String` — file name inside the chapter dir (e.g. `s1_*.json`).
- **Returns:** `AppResult<Section>` — Success with core pages, grammar, patterns, writing and practice; Failure `Storage`/`Parse`.
- **Threading:** `suspend`, `Dispatchers.IO`.
- **Side effects:** Reads `curriculum/<chapterId>/<file>` from cache, else asset.

#### `suspend fun loadVocab(context: Context, chapterId: String, file: String = "vocab.json"): AppResult<VocabBank>`
- **Does:** Loads the chapter word bank.
- **`file`:** `String` — default `"vocab.json"` (verbatim).
- **Returns:** `AppResult<VocabBank>`.
- **Threading:** `suspend`, `Dispatchers.IO`.
- **Side effects:** Reads `curriculum/<chapterId>/vocab.json` from cache, else asset.

#### `suspend fun loadExam(context: Context, chapterId: String, file: String = "exam.json"): AppResult<ExamPaper>`
- **Does:** Loads the Goethe-style exam paper.
- **`file`:** `String` — default `"exam.json"` (verbatim).
- **Returns:** `AppResult<ExamPaper>`.
- **Threading:** `suspend`, `Dispatchers.IO`.
- **Side effects:** Reads `curriculum/<chapterId>/exam.json` from cache, else asset.

**Internal helpers**
- `private fun readTiered(context: Context, relativePath: String): AppResult<String>` — cache file first (falling back on read failure), else asset; both failures → `AppError.Storage("No content at $relativePath")`.
- `private inline fun <reified T> parse(context: Context, relativePath: String): AppResult<T>` — tiered read + `json.decodeFromString<T>`; decode errors → `AppError.Parse("Bad content file …")`.
- `private const val TAG = "Content"`, `CACHE_DIR = "curriculum"`, `ASSET_BASE = "curriculum"`.

---

### `data/content/models/Curriculum.kt` — the split curriculum `@Serializable` schema (v1)

One file declaring every JSON shape the app can parse, mapping 1:1 to the five on-disk schema files: `manifest.json`, `chapter_NN/index.json`, `chapter_NN/sN_*.json`, `chapter_NN/vocab.json`, `chapter_NN/exam.json`. It exists as the single contract between the content pipeline and the app; the field tables below are exactly what a recreating developer must produce. Every file root carries `schemaVersion` so a future format bump degrades gracefully (the app skips the file) instead of crashing old clients. `SUPPORTED_SCHEMA_VERSION` is the ceiling this build understands, and `ContentSyncManager` checks remote manifests against it.

#### `const val SUPPORTED_SCHEMA_VERSION: Int = 1`
Top-level constant — highest schema version this build understands.

#### `@Serializable data class Manifest` — root of `manifest.json`
| Field | Type | Default | Required | Notes |
|---|---|---|---|---|
| `schemaVersion` | `Int` | `SUPPORTED_SCHEMA_VERSION` (1) | No | Guard against future formats |
| `contentVersion` | `Int` | — | **Yes** | Monotonic content version; drives bookkeeping |
| `lastUpdated` | `String` | `""` | No | Human-readable timestamp string |
| `remoteBaseUrl` | `String` | `""` | No | Prefix for all OTA file URLs |
| `chapters` | `List<ChapterRef>` | `emptyList()` | No | Index file + version per chapter |

#### `@Serializable data class ChapterRef` — one entry of `Manifest.chapters`
| Field | Type | Default | Required | Notes |
|---|---|---|---|---|
| `id` | `String` | — | **Yes** | e.g. `chapter_01` (directory name) |
| `number` | `Int` | — | **Yes** | Roadmap ordering |
| `title` | `String` | `""` | No | Display title |
| `level` | `String` | `"A1"` | No | CEFR level |
| `indexFile` | `String` | — | **Yes** | Remote-relative path of the index file |
| `version` | `Int` | `1` | No | Compared against local bookkeeping |

#### `@Serializable data class ChapterIndex` — root of `chapter_NN/index.json`
| Field | Type | Default | Required | Notes |
|---|---|---|---|---|
| `schemaVersion` | `Int` | 1 | No | |
| `chapterId` | `String` | — | **Yes** | Owning chapter |
| `number` | `Int` | — | **Yes** | |
| `level` | `String` | `"A1"` | No | |
| `titleGerman` | `String` | — | **Yes** | |
| `titleEnglish` | `String` | — | **Yes** | |
| `descriptionEnglish` | `String` | `""` | No | |
| `sections` | `List<SectionRef>` | `emptyList()` | No | Ordered section list |
| `vocabFile` | `String` | `"vocab.json"` | No | Relative file name |
| `examFile` | `String` | `"exam.json"` | No | Relative file name |

#### `@Serializable data class SectionRef` — entry of `ChapterIndex.sections`
| Field | Type | Default | Required | Notes |
|---|---|---|---|---|
| `id` | `String` | — | **Yes** | Section id |
| `title` | `String` | — | **Yes** | |
| `file` | `String` | — | **Yes** | File name inside chapter dir (`sN_*.json`) |
| `version` | `Int` | `1` | No | Diffed by sync |
| `estimatedMin` | `Int` | `8` | No | Reading-time estimate |

#### `@Serializable data class Section` — root of `chapter_NN/sN_*.json`
| Field | Type | Default | Required | Notes |
|---|---|---|---|---|
| `schemaVersion` | `Int` | 2 | No | |
| `id` | `String` | — | **Yes** | |
| `title` | `String` | — | **Yes** | |
| `blocks` | `List<Block>` | `emptyList()` | No | Ordered content blocks — the array order *is* the screen order |

> **v2.** The v1 fixed slots (`corePages`, `grammar`, `patterns`, `writing`, `practice`) are gone. A section is one ordered array of typed blocks, so a lesson may repeat a family (two `NOTE`s = two pages) and may order its blocks freely (a match exercise before a fill-blank, or the reverse). The validator rejects a file that still carries a v1 slot.

### The block system

`Block` is a sealed interface dispatched on the `type` field, with one renderer per family. `variant` is a free-form string that only *styles* the family — that is what makes adding a flavour a JSON edit rather than a release.

| Family | Variants | Renderer |
|---|---|---|
| `NOTE` | `TIP` `USAGE` `CULTURE` `MISTAKE` | One callout, tinted by variant |
| `LESSON_PAGE` | `DIALOGUE` `GRAMMAR` `VOCAB` `PRONUNCIATION` `READING` `ROLEPLAY` | A reading page; `turns` renders turn-by-turn |
| `EXAMPLES` | `PHRASE_LIST` `EXAMPLE_BOX` | List of German/English pairs |
| `GRAMMAR` | `RULE` | Rule + optional sentence builder |
| `PATTERN` | `FORMULA` | Formula + substitution examples |
| `BREAKDOWN` | `WORD_BY_WORD` | Sentence + per-token gloss |
| `VOCAB` | `CARD_SET` | Pulls `vocab.json` cards by id |
| `EXERCISE` | `MULTIPLE_CHOICE` `FILL_BLANK` `MATCH` `REORDER` | Graded; reads `points` |
| `WRITING` | `WORD_POOL` | Build from a word pool |
| `SUMMARY` | `RECAP` | Recap cap |

An unrecognised `type` decodes to `UnknownBlock` and renders nothing — one forward-looking field cannot blank a whole lesson. An unrecognised `variant` still deserialises as its family and falls back to default styling.

#### `@Serializable(with = BlockSerializer::class) sealed interface Block`
| Field | Type | Notes |
|---|---|---|
| `id` | `String` | Unique within the file; also keys per-block answer state |
| `type` | `String` | Family discriminator as written in JSON |
| `variant` | `String` | Flavour within the family |

#### `@Serializable data class UnknownBlock` — a family this build cannot render
| Field | Type | Default | Notes |
|---|---|---|---|
| `id` | `String` | `""` | |
| `type` | `String` | `"?"` | The family that was not understood |
| `variant` | `String` | `""` | |
| `reason` | `String` | `""` | Why it degraded — logged, never shown |

#### `@Serializable data class NoteBlock` — `type: "NOTE"`
| Field | Type | Default | Required | Notes |
|---|---|---|---|---|
| `id` | `String` | `""` | No | Validator enforces |
| `variant` | `String` | `"TIP"` | No | `TIP` `USAGE` `CULTURE` `MISTAKE` |
| `title` | `String` | `""` | No | |
| `bodyEnglish` | `String` | `""` | No | |
| `bodyGerman` | `String` | `""` | No | Rendered as a tinted card |

#### `@Serializable data class LessonPageBlock` — `type: "LESSON_PAGE"`
| Field | Type | Default | Required | Notes |
|---|---|---|---|---|
| `id` | `String` | `""` | No | |
| `variant` | `String` | `"READING"` | No | See the family table |
| `headline` | `String` | `""` | No | |
| `bodyGerman` | `String` | `""` | No | |
| `bodyEnglish` | `String` | `""` | No | |
| `vocabHighlight` | `List<VocabPair>` | `emptyList()` | No | Inline highlights |
| `turns` | `List<Turn>` | `emptyList()` | No | Non-empty → turn-by-turn render |

#### `@Serializable data class Turn` — one speaker line in `LessonPageBlock.turns`
| Field | Type | Default | Notes |
|---|---|---|---|
| `speaker` | `String` | `""` | |
| `german` | `String` | — | **Yes** |
| `english` | `String` | `""` | |

#### `@Serializable data class ExamplesBlock` — `type: "EXAMPLES"`
| Field | Type | Default | Notes |
|---|---|---|---|
| `id` | `String` | `""` | |
| `variant` | `String` | `"EXAMPLE_BOX"` | `PHRASE_LIST` `EXAMPLE_BOX` |
| `title` | `String` | `""` | |
| `items` | `List<VocabPair>` | `emptyList()` | **Yes** — the pairs |

#### `@Serializable data class GrammarBlock` — `type: "GRAMMAR"`
| Field | Type | Default | Notes |
|---|---|---|---|
| `id` | `String` | `""` | |
| `variant` | `String` | `"RULE"` | |
| `ruleHeadline` | `String` | `""` | **Yes** |
| `explanationEnglish` | `String` | `""` | **Yes** |
| `englishBridge` | `String` | `""` | |
| `targetSentenceGerman` | `String` | `""` | |
| `targetSentenceEnglish` | `String` | `""` | |
| `builder` | `SentenceBuilder?` | `null` | |

> v1's `commonMistake` field is gone — a mistake is now its own `NOTE`/`MISTAKE` block, so it can appear without a grammar module and more than once.

#### `@Serializable data class SentenceBuilder` — tap-to-arrange word builder
| Field | Type | Default | Required | Notes |
|---|---|---|---|---|
| `fixedPrefix` | `String` | `""` | No | Non-editable leading text |
| `solutionWords` | `List<String>` | — | **Yes** | Ordered correct answer |
| `wordPool` | `List<String>` | — | **Yes** | Shuffleable distractors + answer |

#### `@Serializable data class PatternBlock` — `type: "PATTERN"`
| Field | Type | Default | Notes |
|---|---|---|---|
| `id` | `String` | `""` | |
| `variant` | `String` | `"FORMULA"` | |
| `title` | `String` | `""` | **Yes** |
| `formula` | `String` | `""` | **Yes** |
| `explanationEnglish` | `String` | `""` | |
| `examples` | `List<VocabPair>` | `emptyList()` | Substitution examples |

#### `@Serializable data class BreakdownBlock` — `type: "BREAKDOWN"`
| Field | Type | Default | Notes |
|---|---|---|---|
| `id` | `String` | `""` | |
| `variant` | `String` | `"WORD_BY_WORD"` | |
| `sentenceGerman` | `String` | `""` | **Yes** |
| `sentenceEnglish` | `String` | `""` | |
| `tokens` | `List<GlossToken>` | `emptyList()` | **Yes** |

#### `@Serializable data class GlossToken` — one word in a `BreakdownBlock`
| Field | Type | Notes |
|---|---|---|
| `token` | `String` | **Yes** — must appear in `sentenceGerman` (validator) |
| `english` | `String` | **Yes** — the gloss |

#### `@Serializable data class VocabBlock` — `type: "VOCAB"`
| Field | Type | Default | Notes |
|---|---|---|---|
| `id` | `String` | `""` | |
| `variant` | `String` | `"CARD_SET"` | |
| `title` | `String` | `""` | |
| `wordIds` | `List<String>` | `emptyList()` | Resolved against `vocab.json` |
| `words` | `List<VocabPair>` | `emptyList()` | Inline fallback |

#### `@Serializable data class ExerciseBlock` — `type: "EXERCISE"`
| Field | Type | Default | Notes |
|---|---|---|---|
| `id` | `String` | `""` | |
| `variant` | `String` | `"MULTIPLE_CHOICE"` | Decides the payload below |
| `points` | `Int` | `1` | **Yes** — positive; the scoring unit |
| `prompt` | `String` | `""` | **Yes** |
| `topic` | `String` | `""` | Shown as a chip in the exam |
| `passage` | `String` | `""` | Optional reading card |
| `explanationEnglish` | `String` | `""` | Shown after answering |
| `options` | `List<String>` | `emptyList()` | `MULTIPLE_CHOICE` |
| `correctIndex` | `Int` | `-1` | `MULTIPLE_CHOICE` — index into `options` |
| `items` | `List<FillItem>` | `emptyList()` | `FILL_BLANK` |
| `pairs` | `List<VocabPair>` | `emptyList()` | `MATCH` |
| `builder` | `SentenceBuilder?` | `null` | `REORDER` |
| `concept` | `SavedConcept?` | `null` | Saveable on **any** variant |

#### `@Serializable data class FillItem` — one gap in a `FILL_BLANK` exercise
| Field | Type | Default | Notes |
|---|---|---|---|
| `sentence` | `String` | `""` | **Yes** — must contain a `___` gap |
| `answers` | `List<String>` | `emptyList()` | **Yes** — accepted, compared case-insensitively |
| `hint` | `String` | `""` | Shown before answering |

#### `@Serializable data class WritingBlock` — `type: "WRITING"`
| Field | Type | Default | Notes |
|---|---|---|---|
| `id` | `String` | `""` | |
| `variant` | `String` | `"WORD_POOL"` | |
| `promptEnglish` | `String` | `""` | **Yes** |
| `solutionWords` | `List<String>` | `emptyList()` | **Yes** — must be a subset of `wordPool` |
| `wordPool` | `List<String>` | `emptyList()` | **Yes** |

#### `@Serializable data class SummaryBlock` — `type: "SUMMARY"`
| Field | Type | Default | Notes |
|---|---|---|---|
| `id` | `String` | `""` | |
| `variant` | `String` | `"RECAP"` | |
| `title` | `String` | `"Lesson summary"` | |
| `bullets` | `List<String>` | `emptyList()` | **Yes** |

#### `@Serializable data class VocabPair` — inline german/english pair
| Field | Type | Default | Required | Notes |
|---|---|---|---|---|
| `german` | `String` | — | **Yes** | |
| `english` | `String` | — | **Yes** | |

#### `@Serializable data class VocabBank` — root of `chapter_NN/vocab.json`
| Field | Type | Default | Required | Notes |
|---|---|---|---|---|
| `schemaVersion` | `Int` | 1 | No | |
| `chapterId` | `String` | — | **Yes** | Matches directory name |
| `words` | `List<VocabCard>` | `emptyList()` | No | |

#### `@Serializable data class VocabCard` — one Stimmung-style word card (`vocab.json`)
| Field | Type | Default | Required | Notes |
|---|---|---|---|---|
| `id` | `String` | — | **Yes** | Unique per chapter (SRS composite key) |
| `word` | `String` | — | **Yes** | |
| `partOfSpeech` | `PartOfSpeech` | — | **Yes** | Enum below |
| `level` | `String` | `"A1"` | No | |
| `article` | `String?` | `null` | No | `der`/`die`/`das` for nouns |
| `gender` | `Gender?` | `null` | No | Enum below |
| `regular` | `Boolean?` | `null` | No | Verb regularity |
| `plural` | `String?` | `null` | No | |
| `ipa` | `String` | `""` | No | |
| `meaningsEnglish` | `List<String>` | `emptyList()` | No | |
| `domainTags` | `List<String>` | `emptyList()` | No | |
| `definitionGerman` | `String` | `""` | No | |
| `exampleGerman` | `String` | `""` | No | |
| `exampleEnglish` | `String` | `""` | No | |
| `sectionIds` | `List<String>` | `emptyList()` | No | Source sections in this chapter |

#### `@Serializable enum class PartOfSpeech` — `NOUN, VERB, ADJECTIVE, PHRASE, OTHER`
#### `@Serializable enum class Gender` — `MASCULINE, FEMININE, NEUTER`

#### `@Serializable data class ExamPaper` — root of `chapter_NN/exam.json`
| Field | Type | Default | Required | Notes |
|---|---|---|---|---|
| `schemaVersion` | `Int` | 2 | No | |
| `chapterId` | `String` | — | **Yes** | |
| `title` | `String` | `""` | No | |
| `timeLimitMin` | `Int` | `15` | No | Exam timer |
| `passPercent` | `Int` | `70` | No | Pass threshold |
| `blocks` | `List<Block>` | `emptyList()` | No | Same block array as a section |

`val ExamPaper.exercises: List<ExerciseBlock>` (computed) — the scored blocks only.

> **v2.** `questions: List<ExamQuestion>` is gone; an exam is the same ordered block array as a section, so a reading passage can be a `LESSON_PAGE` block in its own right. Only `EXERCISE` blocks are scored, and they may mix variants — chapter 1 pairs multiple choice with a `REORDER`, chapter 2 with a `FILL_BLANK`.

#### `@Serializable data class SavedConcept` — "save concept" payload (`exam.json`)
| Field | Type | Default | Required | Notes |
|---|---|---|---|---|
| `title` | `String` | — | **Yes** | |
| `rule` | `String` | — | **Yes** | |
| `exampleGerman` | `String` | `""` | No | |
| `exampleEnglish` | `String` | `""` | No | |

### `data/progress/ExerciseGrader.kt` — points-per-exercise scoring

Schema v2 replaced "one question = one point" with an explicit `points` on every exercise, so a ten-item match outweighs a single check. Both the section's `practiceBestPercent` and the exam's `scorePercent` derive from the same function, and neither Room column changed — they were already percentages.

#### `sealed interface ExerciseAnswer` — per-block answer state, keyed by block id
| Variant | Type | Carries |
|---|---|---|
| `MULTIPLE_CHOICE` | `data class Choice(val index: Int = -1)` | Index into `options`; −1 unanswered |
| `FILL_BLANK` | `data class Typed(val values: List<String> = emptyList())` | One raw string per `FillItem` |
| `MATCH` | `data class Matching(val assigned: List<Int> = emptyList())` | For each German term, the chosen English index |
| `REORDER` | `data object Solved` | The builder reported a correct arrangement |

#### `object ExerciseGrader`
| Member | Signature | Behaviour |
|---|---|---|
| `total` | `fun total(block: ExerciseBlock): Int` | `block.points.coerceAtLeast(0)` |
| `earned` | `fun earned(block: ExerciseBlock, answer: ExerciseAnswer?): Int` | All-or-nothing for `MULTIPLE_CHOICE` and `REORDER`; `points * correct / items` for `FILL_BLANK`, and `points * correct / pairs` for `MATCH`. Unanswered or unreadable answer → 0 |
| `isAnswered` | `fun isAnswered(block: ExerciseBlock, answer: ExerciseAnswer?): Boolean` | Whether a committed attempt exists |
| `percent` | `fun percent(earned: Int, total: Int): Int` | `earned * 100 / total`, clamped 0–100; 0 when `total <= 0` |

FILL_BLANK answers are compared `trim().lowercase()` against every accepted answer, so capitalisation and stray spaces cannot cost a point.

> Required = the constructor has **no default**, so the JSON key must be present (the codec is lenient about unknown keys, never about missing required ones).

---

## data/db

### `data/db/AppDatabase.kt` — Room database definition (v1, user progress only)

Single Room database holding *only* user-generated state — curriculum content deliberately stays as JSON files so content updates never require a DB migration. It exposes 8 abstract DAO accessors and a `build` factory. Consumers: `ProgressRepository`, `SrsRepository`, `ProgressSyncRepository`, all constructed with the singleton `AppDatabase`. `exportSchema = false` for now; schema files are planned for Phase 5+ so migrations get checked against the previous release.

#### `@Database abstract class AppDatabase : RoomDatabase()` — DB container
- **Entities:** `ChapterProgressEntity`, `SectionProgressEntity`, `SrsCardEntity`, `ReviewLogEntity`, `StudyDayEntity`, `SavedConceptEntity`, `ExamAttemptEntity`, `UserStateEntity`
- **`version = 1`**, **`exportSchema = false`**

| Member | Type | Notes |
|---|---|---|
| `chapterDao()` | `abstract fun (): ChapterDao` | |
| `sectionDao()` | `abstract fun (): SectionDao` | |
| `srsDao()` | `abstract fun (): SrsDao` | |
| `reviewLogDao()` | `abstract fun (): ReviewLogDao` | |
| `studyDayDao()` | `abstract fun (): StudyDayDao` | |
| `conceptDao()` | `abstract fun (): ConceptDao` | |
| `examAttemptDao()` | `abstract fun (): ExamAttemptDao` | |
| `userStateDao()` | `abstract fun (): UserStateDao` | |

#### `object AppDatabase.Companion` — factory
| Member | Type | Notes |
|---|---|---|
| `DB_NAME` | `private const val String` | `"germanflow.db"` |
| `build(context: Context)` | `fun (Context): AppDatabase` | `Room.databaseBuilder(context.applicationContext, …).build()` — no migrations yet |

---

### `data/db/Daos.kt` — all Room DAOs: SQL only, no rules

Eight `@Dao` interfaces following one convention: **`Flow<…>` returns are cold** (Room re-emits on table invalidation; collected only while observed — never completes), and **`suspend` returns are one-shot queries/mutations**. Repositories own every rule; DAOs own only SQL. Notes on `Flow` behaviour below say *cold* for every `Flow` member.

#### `@Dao interface ChapterDao` — roadmap chapter rows
| Member | Signature | SQL effect / return |
|---|---|---|
| `observeAll` | `fun observeAll(): Flow<List<ChapterProgressEntity>>` | `SELECT * FROM chapters ORDER BY number` — cold Flow |
| `get` | `suspend fun get(id: String): ChapterProgressEntity?` | `SELECT * FROM chapters WHERE chapterId = :id` — nullable one-shot |
| `upsert` | `suspend fun upsert(entity: ChapterProgressEntity)` | `@Upsert` — insert or update by `chapterId`; `Unit` |
| `upsertAll` | `suspend fun upsertAll(entities: List<ChapterProgressEntity>)` | `@Upsert` batch; `Unit` |
| `deleteAll` | `suspend fun deleteAll()` | `DELETE FROM chapters` — `Unit` |
| `getAll` | `suspend fun getAll(): List<ChapterProgressEntity>` | `SELECT * FROM chapters` — snapshot list |

#### `@Dao interface SectionDao` — section progress rows
| Member | Signature | SQL effect / return |
|---|---|---|
| `observeForChapter` | `fun observeForChapter(chapterId: String): Flow<List<SectionProgressEntity>>` | `SELECT * FROM sections WHERE chapterId = :chapterId ORDER BY orderInChapter` — cold Flow |
| `getForChapter` | `suspend fun getForChapter(chapterId: String): List<SectionProgressEntity>` | Same select, one-shot |
| `all` | `suspend fun all(): List<SectionProgressEntity>` | `SELECT * FROM sections` |
| `get` | `suspend fun get(chapterId: String, sectionId: String): SectionProgressEntity?` | Composite-key lookup, nullable |
| `upsert` | `suspend fun upsert(entity: SectionProgressEntity)` | `@Upsert` on composite PK; `Unit` |
| `upsertAll` | `suspend fun upsertAll(entities: List<SectionProgressEntity>)` | `@Upsert` batch; `Unit` |
| `deleteAll` | `suspend fun deleteAll()` | `DELETE FROM sections` |

#### `@Dao interface SrsDao` — SM-2 card table
| Member | Signature | SQL effect / return |
|---|---|---|
| `dueCards` | `suspend fun dueCards(now: Long, limit: Int = 50): List<SrsCardEntity>` | `SELECT * FROM srs_cards WHERE dueAt <= :now AND suspended = 0 ORDER BY dueAt LIMIT :limit` — `limit` default `50` |
| `observeDueCount` | `fun observeDueCount(now: Long): Flow<Int>` | `SELECT COUNT(*) … WHERE dueAt <= :now AND suspended = 0` — cold Flow |
| `forChapter` | `suspend fun forChapter(chapterId: String): List<SrsCardEntity>` | `SELECT * FROM srs_cards WHERE chapterId = :chapterId` |
| `allCards` | `suspend fun allCards(): List<SrsCardEntity>` | `SELECT * FROM srs_cards` |
| `observeLearnedCount` | `fun observeLearnedCount(chapterId: String): Flow<Int>` | `SELECT COUNT(*) FROM srs_cards WHERE chapterId = :chapterId` — cold Flow |
| `insertIgnore` | `suspend fun insertIgnore(entities: List<SrsCardEntity>)` | `@Insert(onConflict = OnConflictStrategy.IGNORE)` — skips duplicate `(chapterId, wordId)`; idempotent |
| `insertAll` | `suspend fun insertAll(entities: List<SrsCardEntity>)` | `@Insert` (ABORT on conflict); `Unit` |
| `deleteAll` | `suspend fun deleteAll()` | `DELETE FROM srs_cards` |
| `update` | `suspend fun update(card: SrsCardEntity)` | `@Update` by PK; `Unit` |

#### `@Dao interface ReviewLogDao` — append-only history
| Member | Signature | SQL effect / return |
|---|---|---|
| `insert` | `suspend fun insert(entity: ReviewLogEntity)` | `@Insert` append; `Unit` |
| `observeTotalReviews` | `fun observeTotalReviews(): Flow<Int>` | `SELECT COUNT(*) FROM review_log` — cold Flow |
| `since` | `suspend fun since(since: Long): List<ReviewLogEntity>` | `SELECT * … WHERE reviewedAt >= :since ORDER BY reviewedAt DESC` |

#### `@Dao interface StudyDayDao` — per-day totals keyed by ISO date
| Member | Signature | SQL effect / return |
|---|---|---|
| `observe` | `fun observe(date: String): Flow<StudyDayEntity?>` | `SELECT * FROM study_days WHERE date = :date` — cold nullable Flow |
| `get` | `suspend fun get(date: String): StudyDayEntity?` | Same, one-shot |
| `observeRecent` | `fun observeRecent(days: Int): Flow<List<StudyDayEntity>>` | `ORDER BY date DESC LIMIT :days` — cold Flow |
| `all` | `suspend fun all(): List<StudyDayEntity>` | Full table |
| `upsert` | `suspend fun upsert(entity: StudyDayEntity)` | `@Upsert` by `date` PK |
| `upsertAll` | `suspend fun upsertAll(entities: List<StudyDayEntity>)` | `@Upsert` batch |
| `deleteAll` | `suspend fun deleteAll()` | `DELETE FROM study_days` |

#### `@Dao interface ConceptDao` — concept book
| Member | Signature | SQL effect / return |
|---|---|---|
| `upsert` | `suspend fun upsert(entity: SavedConceptEntity)` | `@Insert(onConflict = REPLACE)` (not `@Upsert`) |
| `upsertAll` | `suspend fun upsertAll(entities: List<SavedConceptEntity>)` | `@Insert(onConflict = REPLACE)` batch |
| `observeCount` | `fun observeCount(): Flow<Int>` | `SELECT COUNT(*) FROM saved_concepts` — cold Flow |
| `deleteAll` | `suspend fun deleteAll()` | `DELETE FROM saved_concepts` |
| `delete` | `suspend fun delete(key: String)` | `DELETE FROM saved_concepts WHERE conceptKey = :key` |
| `get` | `suspend fun get(key: String): SavedConceptEntity?` | Lookup by `conceptKey` |
| `observeAll` | `fun observeAll(): Flow<List<SavedConceptEntity>>` | `ORDER BY savedAt DESC` — cold Flow |
| `all` | `suspend fun all(): List<SavedConceptEntity>` | Full table snapshot |

#### `@Dao interface ExamAttemptDao` — exam history
| Member | Signature | SQL effect / return |
|---|---|---|
| `insert` | `suspend fun insert(entity: ExamAttemptEntity): Long` | `@Insert` — returns generated `rowId: Long` |
| `insertAll` | `suspend fun insertAll(entities: List<ExamAttemptEntity>)` | `@Insert` batch; `Unit` |
| `deleteAll` | `suspend fun deleteAll()` | `DELETE FROM exam_attempts` |
| `observeForChapter` | `fun observeForChapter(chapterId: String): Flow<List<ExamAttemptEntity>>` | `ORDER BY takenAt DESC` — cold Flow |
| `observeLatestPassTimestamp` | `fun observeLatestPassTimestamp(): Flow<Long?>` | `SELECT MAX(takenAt) … WHERE passed = 1` — cold nullable Flow |
| `all` | `suspend fun all(): List<ExamAttemptEntity>` | Full table |
| `observeAll` | `fun observeAll(): Flow<List<ExamAttemptEntity>>` | `ORDER BY takenAt DESC` — cold Flow |

#### `@Dao interface UserStateDao` — single-row counters
| Member | Signature | SQL effect / return |
|---|---|---|
| `observe` | `fun observe(): Flow<UserStateEntity?>` | `SELECT * FROM user_state WHERE id = 1` — cold nullable Flow |
| `get` | `suspend fun get(): UserStateEntity?` | Same, one-shot |
| `upsert` | `suspend fun upsert(entity: UserStateEntity)` | `@Upsert` on `id = 1` |
| `deleteAll` | `suspend fun deleteAll()` | `DELETE FROM user_state` |

---

### `data/db/Entities.kt` — the 8 Room entities (columns, keys, indices)

Content is intentionally *not* in Room; every entity here is user-generated state. Enums are stored as **strings** so migrations stay readable. Entities marked `@Serializable` double as cloud-backup payload types (one source of truth, no parallel DTOs) — `ReviewLogEntity` is the only non-serialised entity, i.e. it never travels in the snapshot.

#### `@Entity(tableName = "chapters")` — `data class ChapterProgressEntity`
- **Primary key:** `chapterId: String` (`@PrimaryKey`)
- **Indices:** none

| Column | Type | Default | Notes |
|---|---|---|---|
| `chapterId` | `String` (PK) | — | |
| `number` | `Int` | — | Roadmap order |
| `status` | `String` | `"LOCKED"` | `LOCKED \| ACTIVE \| DONE` |
| `lastOpenedAt` | `Long` | `0L` | Epoch millis |

#### `@Entity(tableName = "sections", primaryKeys = ["chapterId", "sectionId"])` — `data class SectionProgressEntity`
- **Primary key:** composite `(chapterId, sectionId)`
- **Indices:** none declared

| Column | Type | Default | Notes |
|---|---|---|---|
| `chapterId` | `String` (PK) | — | |
| `sectionId` | `String` (PK) | — | |
| `orderInChapter` | `Int` | — | Insertion index |
| `status` | `String` | `"LOCKED"` | `LOCKED \| ACTIVE \| DONE` |
| `pagesRead` | `Int` | `0` | Core-pager position (resume) |
| `practiceBestPercent` | `Int` | `0` | Highest practice score |
| `completedAt` | `Long` | `0L` | Epoch millis |

#### `@Entity(tableName = "srs_cards", indices = [Index(value = ["chapterId","wordId"], unique = true), Index("dueAt")])` — `data class SrsCardEntity`
- **Primary key:** `id: Long` (`@PrimaryKey(autoGenerate = true)`, default `0L`)
- **Indices:** **unique** `(chapterId, wordId)`; non-unique `(dueAt)`

| Column | Type | Default | Notes |
|---|---|---|---|
| `id` | `Long` (PK) | `0L` | Auto-generated; device-local |
| `chapterId` | `String` | — | Part of unique index |
| `wordId` | `String` | — | Unique per chapter |
| `ease` | `Float` | `2.5f` | SM-2 ease factor |
| `intervalDays` | `Int` | `0` | Current interval in days |
| `reps` | `Int` | `0` | Consecutive successful reps |
| `lapses` | `Int` | `0` | Count of `AGAIN` ratings |
| `dueAt` | `Long` | `0L` | `0` = due now (new card) |
| `suspended` | `Boolean` | `false` | Excluded from due queue |
| `createdAt` | `Long` | `0L` | Epoch millis |

#### `@Entity(tableName = "review_log")` — `data class ReviewLogEntity`
- **Primary key:** `id: Long` (`autoGenerate = true`, default `0L`)
- **Indices:** none
- **Not `@Serializable`** — excluded from the cloud snapshot.

| Column | Type | Default | Notes |
|---|---|---|---|
| `id` | `Long` (PK) | `0L` | |
| `chapterId` | `String` | — | |
| `wordId` | `String` | — | |
| `rating` | `String` | — | `AGAIN \| HARD \| GOOD \| EASY` |
| `intervalDays` | `Int` | — | Interval after the review |
| `reviewedAt` | `Long` | — | Epoch millis |

#### `@Entity(tableName = "study_days")` — `data class StudyDayEntity`
- **Primary key:** `date: String` — ISO-8601 `yyyy-MM-dd` local calendar day
- **Indices:** none

| Column | Type | Default | Notes |
|---|---|---|---|
| `date` | `String` (PK) | — | `yyyy-MM-dd` (local) |
| `minutes` | `Int` | `0` | Accumulated study minutes |
| `reviews` | `Int` | `0` | Accumulated reviews |
| `goalMet` | `Boolean` | `false` | Daily goal reached |

#### `@Entity(tableName = "saved_concepts")` — `data class SavedConceptEntity`
- **Primary key:** `conceptKey: String` = `"$chapterId:$questionId"`
- **Indices:** none

| Column | Type | Default | Notes |
|---|---|---|---|
| `conceptKey` | `String` (PK) | — | `"$chapterId:$questionId"` |
| `chapterId` | `String` | — | |
| `questionId` | `String` | — | |
| `topic` | `String` | — | |
| `title` | `String` | — | |
| `rule` | `String` | — | |
| `exampleGerman` | `String` | `""` | |
| `exampleEnglish` | `String` | `""` | |
| `savedAt` | `Long` | `0L` | Epoch millis |

#### `@Entity(tableName = "exam_attempts")` — `data class ExamAttemptEntity`
- **Primary key:** `id: Long` (`autoGenerate = true`, default `0L`)
- **Indices:** none

| Column | Type | Default | Notes |
|---|---|---|---|
| `id` | `Long` (PK) | `0L` | Re-generated on restore |
| `chapterId` | `String` | — | |
| `scorePercent` | `Int` | — | |
| `passed` | `Boolean` | — | `scorePercent >= passPercent` |
| `questionsTotal` | `Int` | — | |
| `questionsCorrect` | `Int` | — | |
| `takenAt` | `Long` | `0L` | Epoch millis |

#### `@Entity(tableName = "user_state")` — `data class UserStateEntity`
- **Primary key:** `id: Int` (always `1`, default `1`) — singleton row
- **Indices:** none

| Column | Type | Default | Notes |
|---|---|---|---|
| `id` | `Int` (PK) | `1` | |
| `currentStreak` | `Int` | `0` | Days |
| `longestStreak` | `Int` | `0` | Monotonic max |
| `lastStudyDate` | `String` | `""` | ISO `yyyy-MM-dd`; `""` = never |
| `totalMinutes` | `Int` | `0` | |
| `totalReviews` | `Int` | `0` | |
| `conceptsSaved` | `Int` | `0` | Increments only on save (not decremented on un-save) |
| `examsPassed` | `Int` | `0` | |

---

## data/progress

### `data/progress/Badges.kt` — pure badge computation over progress state

Computes the Profile/Home achievement showcase as a **pure function of Room data**, so it is never persisted, never stale, and fully JVM-testable. Exists to keep unlock rules in one place, decoupled from any screen. Depends only on `UserStateEntity` plus two integers the caller derives (sections completed, exams passed).

#### `data class Badge` — one showcase item
| Member | Type | Notes |
|---|---|---|
| `id` | `String` | Stable id (below) |
| `title` | `String` | Display label |
| `icon` | `BadgeIcon` | |
| `unlocked` | `Boolean` | Computed, not stored |

#### `enum class BadgeIcon` — `FLAME, BOOK, TROPHY, STAR, CHECK`

#### `object Badges` — badge rule table
| Member | Signature | Notes |
|---|---|---|
| `compute` | `fun compute(state: UserStateEntity, sectionsDone: Int, examsPassed: Int): List<Badge>` | Always returns all 8 badges in fixed order; `unlocked` flags differ |

**Exact unlock conditions (always returned, order fixed):**

| id | Title | Icon | Unlocks when |
|---|---|---|---|
| `first_lesson` | First steps | `CHECK` | `sectionsDone >= 1` |
| `streak_3` | 3-day streak | `FLAME` | `state.longestStreak >= 3` |
| `streak_7` | Week streak | `FLAME` | `state.longestStreak >= 7` |
| `streak_30` | Monthly streak | `FLAME` | `state.longestStreak >= 30` |
| `reviews_100` | 100 reviews | `STAR` | `state.totalReviews >= 100` |
| `reviews_500` | 500 reviews | `STAR` | `state.totalReviews >= 500` |
| `hours_10` | 10 hours studied | `BOOK` | `state.totalMinutes >= 600` |
| `exam_passed` | Exam passed | `TROPHY` | `examsPassed >= 1` |

Notes: streak badges key off **longest** streak (so they stay unlocked forever); `hours_10` is `600` minutes = 10 hours; nothing is persisted.

---

### `data/progress/StreakLogic.kt` — streak and daily-goal rules (pure `LocalDate` math)

The whole streak contract as a JVM-testable object, deliberately free of Android imports and of timezone logic: **all dates are the device's local calendar day**, stringified with `LocalDate.toString()` (`yyyy-MM-dd`), and the caller (`ProgressRepository.recordStudy`) passes `today: LocalDate = LocalDate.now()` so tests can inject dates. Contract: studying twice in one day never inflates the streak; a gap of ≥2 days resets to 1 on the day you study; consecutive days increment by exactly 1; longest streak is monotonic (max of history).

#### `object StreakLogic` — pure date/streak rules
| Member | Signature | Notes |
|---|---|---|
| `nextStreak` | `fun nextStreak(currentStreak: Int, lastStudyDate: String?, today: LocalDate): Int` | Three-branch rule below |
| `nextLongest` | `fun nextLongest(currentStreak: Int, longest: Int): Int` | `maxOf` |
| `goalMet` | `fun goalMet(minutesToday: Int, dailyGoalMinutes: Int): Boolean` | `dailyGoalMinutes <= 0 \|\| minutesToday >= dailyGoalMinutes` |
| `isoDate` | `fun isoDate(date: LocalDate): String` | `date.toString()` → local `yyyy-MM-dd` |

#### `fun nextStreak(currentStreak: Int, lastStudyDate: String?, today: LocalDate): Int`
- **Does:** Applies the three-branch streak rule (comparison done on ISO strings):
  1. `lastStudyDate == today.toString()` → **unchanged** `currentStreak` (same-day repeat; the streak never increments twice in a day).
  2. `lastStudyDate == today.minusDays(1).toString()` → `currentStreak + 1` (consecutive day).
  3. `else` → `1` (first ever study day, `lastStudyDate == null`/`""`, or any gap ≥ 2 days — a gap of exactly 2+ days both resets and counts the studying day as 1).
- **Returns:** `Int` — the new `currentStreak`.
- **Timezone/date handling:** purely local-calendar-day string comparison; no zone math, no epoch days.
- **Side effects:** None.

#### `fun nextLongest(currentStreak: Int, longest: Int): Int`
- **Does:** `maxOf(currentStreak, longest)` — longest streak is monotonic and can never decrease.
- **Returns:** `Int`.

#### `fun goalMet(minutesToday: Int, dailyGoalMinutes: Int): Boolean`
- **Does:** True when the goal is `<= 0` (goal disabled ⇒ always met) or today's minutes reach the goal.
- **Returns:** `Boolean`.

#### `fun isoDate(date: LocalDate): String`
- **Does:** `date.toString()` — the canonical `yyyy-MM-dd` key used for `study_days.date` and `user_state.lastStudyDate`.
- **Returns:** `String`.

---

### `data/progress/ProgressRepository.kt` — roadmap, streaks, daily goal, concepts, exams

The rules engine over `AppDatabase`: roadmap status transitions (`LOCKED → ACTIVE → DONE`), daily study recording with streak advance, the concept book, and exam attempts. It exists so ViewModels never write SQL and never re-implement unlock rules. Every multi-row mutation runs in **one Room transaction**, so a crash mid-write can never leave section N+1 unlocked while N is unfinished; failures return `AppResult.Failure(AppError.Storage)`. Depends on `AppDatabase`, `StreakLogic`, and the entity types.

#### `class ProgressRepository(private val db: AppDatabase)` — progress rules owner
| Member | Type | Notes |
|---|---|---|
| `observeChapters()` | `fun (): Flow<List<ChapterProgressEntity>>` | Cold |
| `observeSections(chapterId)` | `fun (String): Flow<List<SectionProgressEntity>>` | Cold |
| `observeUserState()` | `fun (): Flow<UserStateEntity?>` | Cold, nullable |
| `observeStudyDay(date)` | `fun (String): Flow<StudyDayEntity?>` | Cold, nullable |
| `studyDay(date)` | `suspend fun (String): StudyDayEntity?` | One-shot |
| `seedRoadmap(...)` | `suspend fun (String, Int, List<String>): AppResult<Unit>` | |
| `updatePagesRead(...)` | `suspend fun (String, String, Int): AppResult<Unit>` | |
| `completeSection(...)` | `suspend fun (String, String, Int): AppResult<Unit>` | |
| `recordStudy(...)` | `suspend fun (Int, Int, Int, LocalDate): AppResult<UserStateEntity>` | `today` default `LocalDate.now()` |
| `toggleConcept(entity)` | `suspend fun (SavedConceptEntity): AppResult<Boolean>` | |
| `observeConcepts()` | `fun (): Flow<List<SavedConceptEntity>>` | Cold |
| `observeExamAttempts(chapterId)` | `fun (String): Flow<List<ExamAttemptEntity>>` | Cold |
| `observeAllExamAttempts()` | `fun (): Flow<List<ExamAttemptEntity>>` | Cold |
| `observeConceptCount()` | `fun (): Flow<Int>` | Cold |
| `saveExamAttempt(...)` | `suspend fun (String, Int, Int, Int, Int, Long): AppResult<Boolean>` | `takenAt` default `System.currentTimeMillis()` |

#### `fun observeChapters(): Flow<List<ChapterProgressEntity>>`
- **Does:** Exposes the whole roadmap ordered by `number`.
- **Returns:** Cold `Flow` — re-emits whenever the `chapters` table changes.
- **Side effects:** None until collected.

#### `fun observeSections(chapterId: String): Flow<List<SectionProgressEntity>>`
- **`chapterId`:** `String` — chapter whose sections are observed, ordered by `orderInChapter`.
- **Returns:** Cold `Flow`.

#### `fun observeUserState(): Flow<UserStateEntity?>`
- **Returns:** Cold nullable `Flow` of the singleton counter row (emits `null` before first write).

#### `fun observeStudyDay(date: String): Flow<StudyDayEntity?>`
- **`date`:** `String` — `yyyy-MM-dd` (use `StreakLogic.isoDate`).
- **Returns:** Cold nullable `Flow`.

#### `suspend fun studyDay(date: String): StudyDayEntity?`
- **Returns:** One-shot snapshot of the day row, `null` if absent. Not dispatcher-wrapped (Room suspends).

#### `suspend fun seedRoadmap(chapterId: String, chapterNumber: Int, sectionIds: List<String>): AppResult<Unit>`
- **Does:** First-launch seeding inside a transaction: only if the chapter row is absent, inserts `ChapterProgressEntity(status = "ACTIVE", lastOpenedAt = now)` and section rows with `orderInChapter = index`, section index `0` → `ACTIVE`, the rest → `LOCKED`. Idempotent — a second call is a no-op.
- **Returns:** `AppResult<Unit>` — Failure `AppError.Storage("seedRoadmap failed: …")`.
- **Threading:** `suspend`, Room transaction.
- **Side effects:** Inserts 1 chapter row + `sectionIds.size` section rows.

#### `suspend fun updatePagesRead(chapterId: String, sectionId: String, pagesRead: Int): AppResult<Unit>`
- **Does:** Persists the core-pager position so Learn resumes where the user left; no-op if the section does not exist.
- **Threading:** `suspend` (not transactional — single row).
- **Side effects:** One upsert.

#### `suspend fun completeSection(chapterId: String, sectionId: String, practiceBestPercent: Int): AppResult<Unit>`
- **Does:** In one transaction: marks the section `DONE` (keeping the **max** of previous and new `practiceBestPercent`, stamping `completedAt = now`), then flips the **next** section (by `orderInChapter` order) to `ACTIVE`. If the completed section was the last (or not found), the chapter row is set to `DONE`.
- **Returns:** `AppResult<Unit>` — Failure `AppError.Storage("completeSection failed: …")`.
- **Side effects:** Re-upserts every section row of the chapter; possibly one chapter row.

#### `suspend fun recordStudy(minutes: Int, reviews: Int, dailyGoalMinutes: Int, today: LocalDate = LocalDate.now()): AppResult<UserStateEntity>`
- **Does:** In one transaction: (1) upserts today's `StudyDayEntity` with **accumulated** `minutes`/`reviews` and recomputed `goalMet = StreakLogic.goalMet(updated.minutes, dailyGoalMinutes)`; (2) advances the streak via `StreakLogic.nextStreak` and `nextLongest`, stamps `lastStudyDate`, and accumulates `totalMinutes`/`totalReviews` on the user-state row (created if absent).
- **Returns:** `AppResult<UserStateEntity>` — Success carries the updated state; Failure `AppError.Storage("recordStudy failed: …")`.
- **Threading:** `suspend`, Room transaction; **not** dispatcher-wrapped.
- **Side effects:** Two upserts. Idempotent within a calendar day for the streak (minutes/reviews still accumulate).
- **Default param:** `today: LocalDate = LocalDate.now()` (verbatim).

#### `suspend fun toggleConcept(entity: SavedConceptEntity): AppResult<Boolean>`
- **Does:** If `entity.conceptKey` already exists it is deleted and the result is `false`; otherwise it is inserted and `user_state.conceptsSaved` is incremented, result `true`. **Note:** the counter is not decremented on removal.
- **Returns:** `AppResult<Boolean>` — `true` if the concept is now saved.
- **Side effects:** One delete-or-insert plus a conditional counter upsert (not transactional).

#### `fun observeConcepts(): Flow<List<SavedConceptEntity>>`
- **Returns:** Cold `Flow` ordered `savedAt DESC`.

#### `fun observeExamAttempts(chapterId: String): Flow<List<ExamAttemptEntity>>`
- **Returns:** Cold `Flow` of the chapter's attempts, `takenAt DESC`.

#### `fun observeAllExamAttempts(): Flow<List<ExamAttemptEntity>>`
- **Returns:** Cold `Flow` of every attempt, `takenAt DESC`.

#### `fun observeConceptCount(): Flow<Int>`
- **Returns:** Cold `Flow<Int>` count of saved concepts.

#### `suspend fun saveExamAttempt(chapterId: String, scorePercent: Int, passPercent: Int, questionsTotal: Int, questionsCorrect: Int, takenAt: Long = System.currentTimeMillis()): AppResult<Boolean>`
- **Does:** Computes `passed = scorePercent >= passPercent`, inserts the attempt, and — only when passed — increments `user_state.examsPassed`; both writes are in one transaction.
- **Returns:** `AppResult<Boolean>` — Success carries `passed`; Failure `AppError.Storage("saveExamAttempt failed: …")`.
- **Side effects:** One insert + possible counter upsert.
- **Default param:** `takenAt: Long = System.currentTimeMillis()` (verbatim).

**Internal helpers**
- `private inline fun <T> Result<T>.toAppResult(message: String): AppResult<T>` — file-level fold; logs under tag `Progress` and wraps as `AppError.Storage("$message: ${it.message}")`.

---

## data/settings

### `data/settings/SettingsRepository.kt` — DataStore-backed app settings

Wraps a single `preferencesDataStore(name = "settings")` instance (declared as a **top-level private extension property on `Context`**, so exactly one store file exists per process) and exposes every preference as one mapped `Flow<AppSettings>`. It exists to give the UI a single immutable snapshot to collect and to clamp invalid input at the write boundary. Setters are `suspend` and dispatch internally on DataStore's own executor; there is no explicit `withContext`. Consumers: the settings/Profile ViewModels and the reminder scheduler.

#### `data class AppSettings` — immutable settings snapshot
| Member | Type | Default | Notes |
|---|---|---|---|
| `themeMode` | `ThemeMode` | `ThemeMode.SYSTEM` | |
| `reduceDynamicBlur` | `Boolean` | `false` | |
| `dailyGoalMinutes` | `Int` | `15` | Clamped on write to `5..240` |
| `reminderEnabled` | `Boolean` | `false` | |
| `reminderHour` | `Int` | `19` | Clamped on write to `0..23` |
| `reminderMinute` | `Int` | `0` | Clamped on write to `0..59` |

#### `class SettingsRepository` — reads/writes the `settings` preferences file
| Member | Type | Notes |
|---|---|---|
| `settings` | `val Flow<AppSettings>` | Cold; one emission per preference change |
| `setThemeMode(mode)` | `suspend fun (ThemeMode)` | Stores `mode.name` |
| `setReduceDynamicBlur(reduce)` | `suspend fun (Boolean)` | |
| `setDailyGoalMinutes(minutes)` | `suspend fun (Int)` | `coerceIn(5, 240)` |
| `setReminder(enabled, hour, minute)` | `suspend fun (Boolean, Int, Int)` | `hour.coerceIn(0, 23)`, `minute.coerceIn(0, 59)` |

#### `val settings: Flow<AppSettings>`
- **Does:** Maps raw preferences to `AppSettings`, applying defaults per key: `ThemeMode.SYSTEM`, `false`, `15`, `false`, `19`, `0`. An unparsable theme string falls back to `SYSTEM` (`runCatching { ThemeMode.valueOf(it) }.getOrNull()`).
- **Returns:** Cold `Flow<AppSettings>` — DataStore emits the current value on collection and re-emits on every `edit`.
- **Side effects:** Opens/reads `files/datastore/settings.preferences_pb`.

#### `suspend fun setThemeMode(mode: ThemeMode)`
- **Does:** `edit { it[Keys.THEME] = mode.name }`.
- **Side effects:** Atomic preferences write.

#### `suspend fun setReduceDynamicBlur(reduce: Boolean)`
- **Does:** Writes the boolean key.

#### `suspend fun setDailyGoalMinutes(minutes: Int)`
- **Does:** Writes `minutes.coerceIn(5, 240)` — out-of-range values are clamped, not rejected.

#### `suspend fun setReminder(enabled: Boolean, hour: Int, minute: Int)`
- **Does:** Writes all three keys in one `edit`, clamping `hour` to `0..23` and `minute` to `0..59`.

**Internal helpers**
- `private val Context.settingsStore by preferencesDataStore(name = "settings")` — top-level file property; the single store instance.
- `private object Keys` — preference keys with their stored names: `THEME` = `stringPreferencesKey("theme_mode")`, `REDUCE_BLUR` = `booleanPreferencesKey("reduce_dynamic_blur")`, `GOAL` = `intPreferencesKey("daily_goal_minutes")`, `REMINDER_ON` = `booleanPreferencesKey("reminder_enabled")`, `REMINDER_H` = `intPreferencesKey("reminder_hour")`, `REMINDER_M` = `intPreferencesKey("reminder_minute")`.

---

## data/srs

### `data/srs/Sm2.kt` — SM-2 spaced-repetition algorithm (pure JVM)

The exact scheduling maths, with zero Android imports so it is unit-testable. It converts a rating into the next `(ease, intervalDays, reps, lapses)` triple and into a due timestamp; persistence is `SrsRepository`'s job. Intervals are **whole days** — the caller adds them to `now` to get `dueAt`.

#### `enum class Rating` — user answer grades
`AGAIN, HARD, GOOD, EASY` → SuperMemo quality `q = 1, 3, 4, 5` respectively (scale range **1..5**; `q = 2` is unused, classic SM-2's "hard pass" slot is folded into `HARD`).

#### `data class SrsState` — mutable scheduling state (mirrors `SrsCardEntity`)
| Member | Type | Default | Notes |
|---|---|---|---|
| `ease` | `Float` | `2.5f` | Ease factor (EF) |
| `intervalDays` | `Int` | `0` | Current interval, whole days |
| `reps` | `Int` | `0` | Consecutive successful reps |
| `lapses` | `Int` | `0` | Cumulative `AGAIN` count |

#### `object Sm2` — scheduler
| Member | Type | Notes |
|---|---|---|
| `MIN_EASE` | `const val Float` | `1.3f` — ease floor |
| `DEFAULT_EASE` | `const val Float` | `2.5f` |
| `DAY_MS` | `const val Long` | `24L * 60 * 60 * 1000` |
| `schedule(state, rating)` | `fun (SrsState, Rating): SrsState` | One review step |
| `dueAt(state, now)` | `fun (SrsState, Long): Long` | `now + intervalDays * DAY_MS` |

#### `fun schedule(state: SrsState, rating: Rating): SrsState`
Computes the next state per rating. Let `I = state.intervalDays`, `EF = state.ease`, `R = state.reps` (reps **after** the increment where noted):

**AGAIN (q = 1) — lapse**
- `EF' = max(1.3, EF − 0.20)`
- `I' = 1`
- `reps' = 0` (graduation reset)
- `lapses' = lapses + 1`

**HARD (q = 3)**
- `EF' = max(1.3, EF − 0.15)`
- `reps' = R + 1`
- `I' = 1` if `R == 0` (first review), else `max(I + 1, round(I × 1.2))` — the interval grows by at least 1 day and at most ~20 %.

**GOOD (q = 4) — classic graduation, EF unchanged**
- `reps' = R + 1`
- `I' =` by `reps'`:
  - `reps' = 1` → `1` day
  - `reps' = 2` → `6` days
  - `reps' ≥ 3` → `max(1, round(I × EF))`

**EASY (q = 5)**
- `EF' = EF + 0.15` (no upper clamp)
- `reps' = R + 1`
- `I' = 4` when `reps' = 1`, otherwise `max(1, round(I × EF × 1.3))` — note the multiplier uses the **old** `EF` (the `+0.15` is applied to the copied state only).

**Worked examples** (defaults `ease = 2.5, interval = 0, reps = 0`):
- `GOOD` ×3 → `I = 1 → 6 → round(6 × 2.5) = 15 → round(15 × 2.5) = 38 → …`; `EF` stays `2.5`.
- `EASY` first → `I = 4`, `EF = 2.65`; next `EASY` → `round(4 × 2.5 × 1.3) = 13` (old EF), then `round(13 × 2.65 × 1.3) = 45`.
- `HARD` on `I = 6` → `max(7, round(7.2)) = 7`, `EF = 2.35`.
- `AGAIN` on `EF = 2.5` → `EF = 2.3`, `I = 1`, `reps = 0`, `lapses + 1`; repeat until `EF` floors at `1.3`.
- **Returns:** a **new** `SrsState` (immutable `copy`); no mutation of the input.
- **Side effects:** None.
- **Threading:** Pure synchronous function.

#### `fun dueAt(state: SrsState, now: Long): Long`
- **Does:** `now + state.intervalDays * DAY_MS`.
- **Returns:** `Long` — epoch millis; with `intervalDays = 0` the card is due immediately.
- **`now`:** `Long` — epoch millis supplied by the caller (tests inject a fixed value).

---

### `data/srs/SrsRepository.kt` — SRS card lifecycle over Room

Owns the three-step card lifecycle: materialise cards from a chapter's vocab, hand out the due queue, and apply a rating atomically (schedule + review log). It exists so the review UI never touches `Sm2` or SQL directly, and so card creation can never clobber existing scheduling. DB failures surface as `AppResult.Failure(AppError.Storage)` — the caller decides (Home shows a notice; offline study continues from cache). Depends on `AppDatabase`, `Sm2`/`SrsState`/`Rating`, and `VocabBank`.

#### `class SrsRepository(private val db: AppDatabase)` — card lifecycle owner
| Member | Type | Notes |
|---|---|---|
| `syncFromVocab(bank, now)` | `suspend fun (VocabBank, Long): AppResult<Int>` | `now` default `System.currentTimeMillis()` |
| `dueCards(now, limit)` | `suspend fun (Long, Int): AppResult<List<SrsCardEntity>>` | defaults `System.currentTimeMillis()`, `50` |
| `observeDueCount(now)` | `fun (Long): Flow<Int>` | default `System.currentTimeMillis()` |
| `observeLearnedCount(chapterId)` | `fun (String): Flow<Int>` | Cold |
| `answer(card, rating, now)` | `suspend fun (SrsCardEntity, Rating, Long): AppResult<SrsCardEntity>` | `now` default `System.currentTimeMillis()` |

#### `suspend fun syncFromVocab(bank: VocabBank, now: Long = System.currentTimeMillis()): AppResult<Int>`
- **Does:** Reads the chapter's existing `wordId`s, filters `bank.words` down to the missing ones, and inserts them as fresh cards with `dueAt = 0L` (due immediately) and `createdAt = now`, using `@Insert(IGNORE)`.
- **Returns:** `AppResult<Int>` — Success carries **the number of newly added cards**; Failure `AppError.Storage("SRS sync failed: …")`.
- **Threading:** `suspend`, not dispatcher-wrapped.
- **Side effects:** Insert-ignore only — existing scheduling is **never reset**; idempotent.
- **Default param:** `now: Long = System.currentTimeMillis()` (verbatim).

#### `suspend fun dueCards(now: Long = System.currentTimeMillis(), limit: Int = 50): AppResult<List<SrsCardEntity>>`
- **Does:** Fetches non-suspended cards with `dueAt <= now`, ordered by `dueAt`, capped at `limit`.
- **Returns:** `AppResult<List<SrsCardEntity>>` — Success list (possibly empty); Failure `AppError.Storage("dueCards failed: …")`.
- **Defaults (verbatim):** `now: Long = System.currentTimeMillis()`, `limit: Int = 50`.

#### `fun observeDueCount(now: Long = System.currentTimeMillis()): Flow<Int>`
- **Returns:** Cold `Flow<Int>` — live count of due, non-suspended cards as of `now`.
- **Caveat:** `now` is fixed at collection start.

#### `fun observeLearnedCount(chapterId: String): Flow<Int>`
- **Returns:** Cold `Flow<Int>` — total cards materialised for the chapter.

#### `suspend fun answer(card: SrsCardEntity, rating: Rating, now: Long = System.currentTimeMillis()): AppResult<SrsCardEntity>`
- **Does:** Maps the card row into `SrsState(card.ease, card.intervalDays, card.reps, card.lapses)`, runs `Sm2.schedule`, writes back `ease/intervalDays/reps/lapses/dueAt = Sm2.dueAt(next, now)`, then appends a `ReviewLogEntity(chapterId, wordId, rating.name, intervalDays, reviewedAt = now)`.
- **Returns:** `AppResult<SrsCardEntity>` — Success carries the **updated** card; Failure `AppError.Storage("SRS answer failed: …")`.
- **Threading:** `suspend`, not dispatcher-wrapped; **not** wrapped in a Room transaction (card update then log insert are sequential statements).
- **Side effects:** One `@Update` on `srs_cards` + one append to `review_log`.
- **Default param:** `now: Long = System.currentTimeMillis()` (verbatim).

---

## data/sync

### `data/sync/ContentSyncManager.kt` — OTA changed-files-only content sync

An `object` that downloads curriculum updates into `filesDir/curriculum/` using **per-file version diffing** against a local bookkeeping file, so the only constant cost per sync is a ~2 KB manifest fetch. It is the writer half of `ContentRepository`'s cache tier and the owner of the schema guard: a manifest from a future app version is skipped whole so it can never corrupt a working install. **Failure/degradation contract:** every network, parse and write failure degrades to a skip or to `AppResult.Failure` — it must never crash the calling coroutine, and after any failure the app keeps running on cache/assets. Networking is plain `HttpURLConnection` (no Firebase, no WorkManager), timeouts 4000 ms connect / 5000 ms read.

#### `@Serializable data class SyncBookkeeping` — local version ledger
Schema file: `filesDir/curriculum_sync.json`.

| Field | Type | Default | Required | Notes |
|---|---|---|---|---|
| `manifestVersion` | `Int` | `0` | No | `manifest.contentVersion` at last sync |
| `files` | `Map<String, Int>` | `emptyMap()` | No | Key = relative path (e.g. `"chapter_01/index.json"`), value = file version |

#### `sealed class SyncOutcome` — result of a successful sync
| Variant | Fields | Meaning |
|---|---|---|
| `Updated(version: Int, downloaded: Int)` | `version: Int`, `downloaded: Int` | ≥1 file downloaded; `version` = `manifest.contentVersion` |
| `UpToDate` | *(object, no fields)* | Nothing changed, **or** the schema guard skipped the sync, or no download succeeded |

#### `object ContentSyncManager` — sync engine
| Member | Type | Notes |
|---|---|---|
| `DEFAULT_REMOTE_MANIFEST` | `const val String` | `https://raw.githubusercontent.com/some-rao/curriculum-data/main/manifest.json` |
| `readBookkeeping(context)` | `fun (Context): SyncBookkeeping` | Never throws |
| `sync(context, remoteManifestUrl)` | `suspend fun (Context, String): AppResult<SyncOutcome>` | `Dispatchers.IO`; url default `DEFAULT_REMOTE_MANIFEST` |

#### `suspend fun sync(context: Context, remoteManifestUrl: String = DEFAULT_REMOTE_MANIFEST): AppResult<SyncOutcome>`
**Storage locations:** content → `filesDir/curriculum/<relativePath>` (parent dirs auto-created); bookkeeping → `filesDir/curriculum_sync.json`; cached manifest → `filesDir/curriculum/manifest.json`.

Step-by-step algorithm (executed entirely inside `withContext(Dispatchers.IO)`):

1. **Read bookkeeping** — `readBookkeeping(context)`; a missing or unreadable file yields a fresh `SyncBookkeeping()` (logs a warning, never throws).
2. **Fetch manifest** — `GET remoteManifestUrl` (4000/5000 ms timeouts). Non-200 → `Failure(AppError.Network("HTTP <code> for <url>"))`; connection/IO error → `Failure(AppError.Network("Fetch failed: …"))`. Early return on failure.
3. **Parse manifest** — `ContentRepository.json.decodeFromString<Manifest>`; exception → `Failure(AppError.Parse("Remote manifest unparseable"))`. Early return.
4. **Schema guard** — if `manifest.schemaVersion > SUPPORTED_SCHEMA_VERSION` (1): log, and return **`Success(SyncOutcome.UpToDate)`** without touching anything — a future-format manifest must never corrupt a working install.
5. **Set up** — `downloaded = 0`, `newFiles = bookkeeping.files.toMutableMap()`, `dir = filesDir/curriculum` (with `mkdirs()`).
6. **Per-chapter index diff** — for each `chapter`: key `"<chapter.id>/index.json"`; changed iff `(bookkeeping.files[key] ?: 0) < chapter.version` **or** the local file is missing. If changed, download from `baseUrl + chapter.indexFile`; on success bump `newFiles[key] = chapter.version`, on failure `continue` to the next chapter (keep the old index — nothing else can be compared without it). Note the local file's mere existence also forces a download.
7. **Parse the LOCAL index** via `ContentRepository.loadIndex(context, chapter.id)` (cache tier first, bundled asset second) to learn section versions; if that fails → `continue` this chapter.
8. **Per-file diff inside the chapter** — helper `syncFile(key, version, remoteRelPath)`: changed iff `(bookkeeping.files[key] ?: 0) < version || !File(dir, key).exists()`; if changed and the download succeeds, bump `newFiles[key] = version`.
   - for each `index.sections[]` → `syncFile("<id>/<section.file>", section.version, "<id>/<section.file>")`
   - `syncFile("<id>/<index.vocabFile>", chapter.version, …)` — vocab and exam are versioned at **chapter** level.
   - `syncFile("<id>/<index.examFile>", chapter.version, …)`
9. **Download + write helper** — `download(key, url)`: `fetch(url)`; on success `File(dir, key).apply { parentFile?.mkdirs() }.writeText(body)` — write is itself fallible and wrapped in `runCatching` (nested keys like `chapter_01/index.json` may need new parent dirs); a failed write logs a warning and counts as *skip*, never a crash. Success → `downloaded++` and `newFiles[key]` bump (performed by callers). Failure → logs `Skipped <key>`, returns `false`.
10. **Prune stale** — `stale = bookkeeping.files.keys - newFiles.keys`; for each stale key, `File(dir, key).delete()` (log `Pruning stale entries: …`), and stale keys are dropped from bookkeeping since only `newFiles` is persisted. Files not tracked in bookkeeping are never touched.
11. **Write cached manifest (last, after all chapter files landed)** — `File(dir, "manifest.json").writeText(manifestRaw)` in `runCatching` (warn on failure). Written *after* the files so a partial sync can't advertise a chapter whose files are missing; it is what makes `ContentRepository.loadManifest` return OTA content instead of the bundled asset.
12. **Write bookkeeping** — `writeBookkeeping(context, SyncBookkeeping(manifest.contentVersion, newFiles))`; write failure is logged, not thrown.
13. **Outcome** — `downloaded > 0` → `Success(Updated(manifest.contentVersion, downloaded))`; else `Success(UpToDate)`.

- **Returns:** `AppResult<SyncOutcome>` — every failure path is a typed `AppResult.Failure` (`Network`/`Parse`); the function never throws.
- **Threading:** `suspend`, `Dispatchers.IO`.
- **Side effects:** HTTP GETs; writes/deletes under `filesDir/curriculum/` and `filesDir/curriculum_sync.json`.
- **Default param (verbatim):** `remoteManifestUrl: String = DEFAULT_REMOTE_MANIFEST`.

#### `fun readBookkeeping(context: Context): SyncBookkeeping`
- **Does:** Reads and decodes `filesDir/curriculum_sync.json`; missing file → `SyncBookkeeping()`; decode exception → logs `"Bookkeeping unreadable, starting fresh"` and returns `SyncBookkeeping()`.
- **Returns:** `SyncBookkeeping` — never throws.
- **Side effects:** One file read.

**Internal helpers**
- `private fun curriculumDir(context: Context): File` — `filesDir/curriculum`, `mkdirs()` on access.
- `private fun bookkeepingFile(context: Context): File` — `filesDir/curriculum_sync.json`.
- `private fun writeBookkeeping(context: Context, state: SyncBookkeeping)` — encodes with `ContentRepository.json`; failures logged as warnings only.
- `private fun fetch(url: String): AppResult<String>` — `HttpURLConnection` GET with `CONNECT_TIMEOUT_MS = 4000`, `READ_TIMEOUT_MS = 5000`; non-200 → `AppError.Network("HTTP <code> for <url>")`; IO errors → `AppError.Network("Fetch failed: …")`.
- `private const val TAG = "Sync"`, `BOOKKEEPING_FILE = "curriculum_sync.json"`, `CONNECT_TIMEOUT_MS = 4000`, `READ_TIMEOUT_MS = 5000`.
- Local function inside `sync`: `fun download(key: String, url: String): Boolean` — fetch + fallible write with parent-dir creation; `false` = skip.
- Local function inside `sync`: `fun syncFile(key: String, version: Int, remoteRelPath: String)` — version/missing-file diff then download.
