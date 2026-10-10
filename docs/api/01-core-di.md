# Core & Dependency Injection — API Reference

Source root: `app/src/main/java/com/germanflow/app/`

| File | Lines | Role |
|---|---|---|
| `GermanFlowApplication.kt` | 55 | `Application` subclass — builds the process-wide `AppContainer`, creates the reminder notification channel, re-arms the daily reminder after reboot |
| `MainActivity.kt` | 45 | Single activity — splash screen, edge-to-edge, theme resolution from settings, hosts the Compose tree |
| `core/Analytics.kt` | 45 | Firebase Analytics façade — canonical event-name constants plus a never-throwing `log` |
| `core/AppResult.kt` | 56 | `AppResult<T>` value-type result and the `AppError` failure taxonomy |
| `core/Crash.kt` | 37 | Firebase Crashlytics façade — non-fatal records, breadcrumbs, user/custom keys |
| `core/FirebaseGate.kt` | 35 | Single choke point that converts any Firebase access failure into a typed `AppResult` |
| `core/Logger.kt` | 21 | App-wide Logcat façade with a grep-able `GermanFlow/<tag>` strategy |
| `core/ReminderScheduler.kt` | 83 | Daily study reminder — `AlarmManager` schedule/cancel, the `BroadcastReceiver`, and channel creation |
| `core/Tasks.kt` | 18 | One-function bridge from Play Services `Task<T>` to suspending `await()` |
| `di/AppContainer.kt` | 38 | Manual (no-Hilt) dependency container — one instance per process |
| `di/LocalAppContainer.kt` | 24 | Compose `CompositionLocal` for the container plus the `rememberVM` factory helper |

---

### `GermanFlowApplication.kt` — process entry point that owns the DI graph and cold-start side effects

This file declares the `Application` subclass. It constructs exactly one `AppContainer` per process in `onCreate`, exposes it via the `container` property (read by `MainActivity` and, transitively, all ViewModels), creates the notification channel used by reminders, and re-arms the daily reminder alarm (alarms do not survive reboot). Tests construct their own container against an in-memory Room database instead of using this class. `onTerminate` closes the container; note `onTerminate` is only ever invoked on emulators, never on real devices.

#### `class GermanFlowApplication : Application()`
- **Supertypes / annotations:** extends `android.app.Application`.

| Field / member | Type | Default | Notes |
|---|---|---|---|
| `container` | `AppContainer` (`lateinit var`, getter public, setter private) | — | Assigned in `onCreate`; the single process-wide DI graph. |

#### `fun onCreate()`
- **Does:** Calls `super.onCreate`, builds `container = AppContainer(this)`, calls `createReminderChannel(this)`, launches `rearmReminder()`, and logs `"GermanFlow initialized"` via `Logger.i("App", ...)`. Override of `Application.onCreate`.
- **Returns:** `Unit`.
- **Side effects:** Constructs every repository/database in the container eagerly; registers the notification channel; starts a fire-and-forget coroutine (see internal helper).

#### `fun onTerminate()`
- **Does:** Calls `container.close()` then `super.onTerminate()`. Override of `Application.onTerminate`; effectively dead code on production devices.
- **Returns:** `Unit`.
- **Side effects:** Closes the Room database.

**Internal helpers**
- `private fun rearmReminder()` — launches on a fresh `CoroutineScope(SupervisorJob() + Dispatchers.IO)`, reads `container.settings.settings.first()`, and calls `ReminderScheduler.schedule(this@GermanFlowApplication, settings.reminderHour, settings.reminderMinute)` when `settings.reminderEnabled`; the whole body is wrapped in `runCatching` and failures only log `Logger.w("App", "reminder re-arm failed: ...")`. Fire-and-forget — nothing awaits its completion.

---

### `MainActivity.kt` — the only Activity; boots Compose with theme and settings wiring

Owns the single-Activity shell. On create it installs the splash screen, enables edge-to-edge rendering, grabs the `AppContainer` from `GermanFlowApplication`, and calls `setContent` with a composable lambda that: collects `AppSettings` from `container.settings.settings` as state (initial value `AppSettings()`), maps `settings.themeMode` to a `darkTheme` boolean (`ThemeMode.SYSTEM` → `isSystemInDarkTheme()`, `ThemeMode.LIGHT` → `false`, `ThemeMode.DARK` and `ThemeMode.OLED` → `true`), wraps everything in `GermanFlowTheme(darkTheme = darkTheme)`, provides `LocalReduceDynamicBlur provides settings.reduceDynamicBlur` via a `CompositionLocalProvider` (user preference controls the glass engine's dynamic blur), and finally renders the root composable `GermanFlowApp()`. This file declares no named `@Composable` functions — the composable rendering happens inside the `setContent` lambda described above.

#### `class MainActivity : ComponentActivity()`
- **Supertypes / annotations:** extends `androidx.activity.ComponentActivity`.

#### `fun onCreate(savedInstanceState: Bundle?)`
- **Does:** `installSplashScreen()` runs *before* `super.onCreate(savedInstanceState)` (SplashScreen compat requirement), then `enableEdgeToEdge()`, container lookup via `(application as GermanFlowApplication).container`, and `setContent { ... }` as described above. Override of `ComponentActivity.onCreate`.
- **Returns:** `Unit`.
- **Side effects:** Installs the splash screen, applies edge-to-edge window insets, sets the Compose content view.

---

### `core/Analytics.kt` — Firebase Analytics façade with greppable event names

An `object` exposing the canonical analytics event names as `const val` strings (kept in sync with the Firebase console dashboards) plus a single `log` function. It holds **no mutable state** — only constants and a computed availability check. UI and repositories call `Analytics.log(...)` so event names stay centralized. Like every Firebase touchpoint in this app, it is gated: if Firebase is not configured (`google-services.json` missing), every call silently no-ops; it never throws and never suspends (it does work on the caller's thread).

#### `object Analytics`

| Field / member | Type | Default | Notes |
|---|---|---|---|
| `LESSON_SECTION_COMPLETED` | `String` (`const val`) | `"section_completed"` | Canonical event name. |
| `REVIEW_ANSWERED` | `String` (`const val`) | `"review_answered"` | Canonical event name. |
| `DAILY_GOAL_MET` | `String` (`const val`) | `"daily_goal_met"` | Canonical event name. |
| `STREAK_EXTENDED` | `String` (`const val`) | `"streak_extended"` | Canonical event name. |
| `EXAM_TAKEN` | `String` (`const val`) | `"exam_taken"` | Canonical event name. |
| `CONCEPT_SAVED` | `String` (`const val`) | `"concept_saved"` | Canonical event name. |
| `CONTENT_SYNCED` | `String` (`const val`) | `"content_synced"` | Canonical event name. |
| `SIGN_IN` | `String` (`const val`) | `"sign_in"` | Canonical event name. |

#### `fun log(name: String, vararg params: Pair<String, Any>)`
- **Does:** If Firebase Analytics is unavailable, returns immediately (silent no-op). Otherwise calls `Firebase.analytics.logEvent(name) { ... }`, converting each `Pair<String, Any>` param by runtime type: `String` → `param(key, value)`, `Int` → `param(key, value.toLong())`, `Long` → `param(key, value)`, `Double` → `param(key, value)`, `Boolean` → `param(key, if (value) 1L else 0L)`, anything else → `param(key, value.toString())`.
- **Returns:** `Unit`.
- **Side effects:** Emits an Analytics event when available; on failure logs `Logger.w("Analytics", "log($name) failed: ...")`. Never throws.

**Internal helpers**
- `private val available: Boolean` — computed getter, `runCatching { Firebase.analytics }.isSuccess`; the Firebase-optional gate.

---

### `core/AppResult.kt` — error-as-value result type and typed error taxonomy

Defines the two core types every fallible operation in the app returns: the covariant sealed interface `AppResult<out T>` and the sealed class `AppError`. Errors are values, not exceptions, so every call site is forced to decide what happens on failure — mirroring the `Result<T>` pattern from TypeScript. Every repository, sync path, and `FirebaseGate` consumer depends on these types; `AppError.Unavailable` specifically exists to represent "optional backend not configured (e.g. Firebase before setup) or signed out", encoding Firebase optionality into the type system. None of the functions here have side effects.

#### `sealed interface AppResult<out T>` — result of a fallible operation; covariance lets `AppResult<Nothing>` (i.e. `Failure`) stand in for any `AppResult<R>`

| Field / member | Type | Default | Notes |
|---|---|---|---|
| `Success(data: T)` | `data class Success<T> : AppResult<T>` | — | Holds the successful value in `val data: T`. |
| `Failure(error: AppError)` | `data class Failure : AppResult<Nothing>` | — | Holds the typed cause in `val error: AppError`. |
| `isSuccess` | `Boolean` (val, computed) | — | `get() = this is Success`. |

#### `fun getOrNull(): T?`
- **Does:** Returns `data` when `this is Success`, `null` when `this is Failure`.
- **Returns:** `T?` — the payload or null.
- **Side effects:** None.

#### `fun errorOrNull(): AppError?`
- **Does:** Returns `error` when `this is Failure`, `null` when `this is Success`.
- **Returns:** `AppError?` — the typed error or null.
- **Side effects:** None.

#### `fun <R> map(transform: (T) -> R): AppResult<R>`
- **Does:** Applies `transform` to the payload and wraps the output in a new `Success(transform(data))`; a `Failure` is returned unchanged (it is already an `AppResult<R>` via covariance).
- **`transform`:** `(T) -> R` — invoked only on `Success`. It is *not* wrapped in `runCatching`; any exception it throws propagates to the caller.
- **Returns:** `AppResult<R>`.
- **Side effects:** None (beyond whatever `transform` itself does).

#### `fun <R> fold(onSuccess: (T) -> R, onFailure: (AppError) -> R): R`
- **Does:** Exhaustively collapses the result: invokes `onSuccess` on a `Success`, `onFailure` on a `Failure`, returning whichever value the invoked lambda produces.
- **`onSuccess`:** `(T) -> R` — receives the success payload `data`.
- **`onFailure`:** `(AppError) -> R` — receives the typed error.
- **Returns:** `R` — the merged result of the chosen branch.
- **Side effects:** None (beyond the lambdas themselves).

#### `sealed class AppError(message: String, cause: Throwable? = null)` — typed failure causes; the debugging trail starts here
- **Supertypes / annotations:** none (plain `sealed class`).

| Field / member | Type | Default | Notes |
|---|---|---|---|
| `message` | `String` (val) | — | Constructor parameter, stored publicly. |
| `cause` | `Throwable?` (val) | `null` | Optional original exception. |
| `Network(message: String, cause: Throwable? = null)` | nested `class Network : AppError` | `cause = null` | Remote fetch failed (offline, timeout, HTTP error). |
| `Parse(message: String, cause: Throwable? = null)` | nested `class Parse : AppError` | `cause = null` | JSON/schema violated — malformed content file or future schema. |
| `Storage(message: String, cause: Throwable? = null)` | nested `class Storage : AppError` | `cause = null` | Local persistence failed (Room/DataStore/file writes). |
| `Unavailable(message: String, cause: Throwable? = null)` | nested `class Unavailable : AppError` | `cause = null` | Optional backend not configured (e.g. Firebase before setup) or signed out — the Firebase-optional case. |
| `Unknown(message: String, cause: Throwable? = null)` | nested `class Unknown : AppError` | `cause = null` | Anything unclassified — always logged with its stack trace. |

---

### `core/Crash.kt` — Crashlytics façade that no-ops until Firebase exists

An `object` wrapping Firebase Crashlytics so release builds get non-fatal crash reports while debug/unconfigured builds stay silent. It holds **no mutable state** — only a computed availability check. The documented convention: pair `Logger.e` in release builds with `Crash.record` so non-fatals surface in the console. Every function checks availability first and wraps its call in `runCatching`, so **nothing here ever throws**; it is a core part of the Firebase-optional design.

#### `object Crash`

#### `fun record(t: Throwable)`
- **Does:** If Crashlytics is unavailable, returns silently; otherwise calls `Firebase.crashlytics.recordException(t)` to report a non-fatal error.
- **Returns:** `Unit`.
- **Side effects:** Reports a non-fatal to Crashlytics; on failure logs `Logger.w("Crash", "record failed: ...")`.

#### `fun log(message: String)`
- **Does:** If unavailable, returns silently; otherwise calls `Firebase.crashlytics.log(message)` to add a breadcrumb.
- **Returns:** `Unit`.
- **Side effects:** Adds a Crashlytics breadcrumb; failures are swallowed silently (`runCatching` with no handler).

#### `fun setUserId(uid: String?)`
- **Does:** If unavailable, returns silently; otherwise calls `Firebase.crashlytics.setUserId(uid ?: "signed_out")` — a null uid is normalized to the literal `"signed_out"`.
- **Returns:** `Unit`.
- **Side effects:** Sets the Crashlytics user identifier; failures swallowed silently.

#### `fun setCustom(key: String, value: String)`
- **Does:** If unavailable, returns silently; otherwise calls `Firebase.crashlytics.setCustomKey(key, value)`.
- **Returns:** `Unit`.
- **Side effects:** Sets a Crashlytics custom key; failures swallowed silently.

**Internal helpers**
- `private val available: Boolean` — computed getter, `runCatching { Firebase.crashlytics }.isSuccess`; the Firebase-optional gate.

---

### `core/FirebaseGate.kt` — turns Firebase misconfiguration into typed errors instead of crashes

An `object` that is the single choke point for every Firebase call in the app. Before `google-services.json` exists, Firebase throws `IllegalStateException` on first access; `guard()` converts that (and every other failure) into a typed `AppResult.Failure` instead of a crash. This encodes the core design property that the product is fully usable without Firebase — cloud is an enhancement, never a requirement. Holds **no state**.

#### `object FirebaseGate`

#### `val isConfigured: Boolean`
- **Type:** `Boolean` (val, computed getter).
- **Does:** `runCatching { FirebaseApp.getInstance() }.isSuccess` — true only when a `FirebaseApp` instance can be created/looked up.
- **Side effects:** None.

#### `inline fun <T> guard(what: String, block: () -> T): AppResult<T>`
- **Does:** Runs `block()` inside `runCatching` and folds the outcome: success → `AppResult.Success(it)`; failure → logs `Logger.w("Firebase", "$what failed: ${e.message}")` and maps the exception to a typed error — `IllegalStateException` or `ClassNotFoundException` → `AppError.Unavailable("$what: Firebase not configured", e)`, `IOException` → `AppError.Network("$what failed: ${e.message}", e)`, anything else → `AppError.Unknown("$what failed: ${e.message}", e)` — returned as `AppResult.Failure(error)`.
- **`block`:** `() -> T` — the raw Firebase call being protected; inlined at call sites (the function is `inline`, so it cannot be `private`).
- **Returns:** `AppResult<T>` — never throws; failures are values.
- **Side effects:** Logs a warning on every failure.

---

### `core/Logger.kt` — the only sanctioned way to write Logcat output

An `object` that is the single logging façade for the whole app: one import, one grep-able tag strategy. Every call goes to Logcat now; the KDoc notes that in a later phase errors additionally flow to Crashlytics. Feature code must never call `android.util.Log` directly. Holds **no mutable state** — only the private tag constant. Never throws in any meaningful way (it delegates straight to `android.util.Log`).

#### `object Logger`

#### `fun d(tag: String, message: String)`
- **Does:** `Log.d("$GLOBAL_TAG/$tag", message)` — debug level.
- **Returns:** `Int` — whatever `Log.d` returns (logcat priority marker), in practice ignored.
- **Side effects:** Writes a Logcat line tagged `GermanFlow/<tag>`.

#### `fun i(tag: String, message: String)`
- **Does:** `Log.i("$GLOBAL_TAG/$tag", message)` — info level.
- **Returns:** `Int` — `Log.i` return value, ignored.
- **Side effects:** Writes a Logcat line tagged `GermanFlow/<tag>`.

#### `fun w(tag: String, message: String, throwable: Throwable? = null)`
- **Does:** `Log.w("$GLOBAL_TAG/$tag", message, throwable)` — warn level, optionally with a throwable stack trace.
- **Returns:** `Int` — `Log.w` return value, ignored.
- **Side effects:** Writes a (possibly stack-traced) Logcat warning.

#### `fun e(tag: String, message: String, throwable: Throwable? = null)`
- **Does:** `Log.e("$GLOBAL_TAG/$tag", message, throwable)` — error level, optionally with a throwable stack trace.
- **Returns:** `Int` — `Log.e` return value, ignored.
- **Side effects:** Writes a (possibly stack-traced) Logcat error.

**Internal helpers**
- `private const val GLOBAL_TAG = "GermanFlow"` — prefix combined with each per-call tag as `GermanFlow/<tag>`.

---

### `core/ReminderScheduler.kt` — daily study reminder via an inexact repeating alarm

Contains three declarations: the `ReminderScheduler` object (schedule/cancel), the `ReminderReceiver` `BroadcastReceiver` that posts the notification when the alarm fires, and the top-level `createReminderChannel` function. It uses an *inexact* repeating alarm (`setRepeating`), so no `SCHEDULE_EXACT_ALARM` permission is needed and it is battery-kind. Alarms are cleared on reboot — the next app open re-arms them (`GermanFlowApplication.rearmReminder`, and the Home/Profile ViewModels call `schedule` when the preference is on). The scheduler object holds **no mutable state**, only constants.

#### `object ReminderScheduler`

| Field / member | Type | Default | Notes |
|---|---|---|---|
| `CHANNEL_ID` | `String` (`const val`) | `"reminders"` | Notification channel id, public so `ReminderReceiver` and channel creation can use it. |
| `REQUEST_CODE` | `Int` (`const val`, private) | `4711` | PendingIntent request code — see internal helpers. |

#### `fun schedule(context: Context, hour: Int, minute: Int)`
- **Does:** Obtains `AlarmManager` via `context.getSystemService(AlarmManager::class.java)` (returns silently if null), computes the first fire time with a `Calendar` set to `HOUR_OF_DAY = hour`, `MINUTE = minute`, seconds and millis zeroed, adding one day if that instant is already in the past, then calls `alarmManager.setRepeating(AlarmManager.RTC_WAKEUP, first.timeInMillis, AlarmManager.INTERVAL_DAY, pendingIntent(context))`.
- **Returns:** `Unit`.
- **Side effects:** Registers (or, thanks to `FLAG_UPDATE_CURRENT` on the same request code, updates) a daily RTC_WAKEUP repeating alarm. Idempotent — safe to call repeatedly with the same time.

#### `fun cancel(context: Context)`
- **Does:** Cancels the alarm via `context.getSystemService(AlarmManager::class.java)?.cancel(pendingIntent(context))` — the same request code/PendingIntent identifies it; silently does nothing if `AlarmManager` is unavailable.
- **Returns:** `Unit`.
- **Side effects:** Removes the pending reminder alarm.

#### `class ReminderReceiver : BroadcastReceiver()` — fires daily and posts the study nudge
- **Supertypes / annotations:** extends `android.content.BroadcastReceiver`.

##### `fun onReceive(context: Context, intent: Intent)`
- **Does:** Builds a notification with `NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_ID)`, small icon `R.drawable.ic_stat_flame`, title `"Zeit für Deutsch!"`, text `"Deine täglichen Reviews warten auf dich."`, `setAutoCancel(true)`, `PRIORITY_DEFAULT`, then posts it with `NotificationManagerCompat.from(context).notify(1001, notification)` (fixed notification id `1001`). Override of `BroadcastReceiver.onReceive`.
- **Returns:** `Unit`.
- **Side effects:** Posts a notification. The entire body is wrapped in `runCatching`; failures (e.g. a `SecurityException` when the runtime `POST_NOTIFICATIONS` permission has not been granted — this code performs no permission check) only log `Logger.w("Reminder", "notify failed: ...")`.

#### `fun createReminderChannel(context: Context)`
- **Does:** Top-level function. On API 26+ (`Build.VERSION.SDK_INT >= Build.VERSION_CODES.O`, which equals this app's minSdk) creates an `android.app.NotificationChannel(ReminderScheduler.CHANNEL_ID, "Daily reminders", NotificationManager.IMPORTANCE_DEFAULT)` with description `"Daily study reminder"` and registers it via `NotificationManager.createNotificationChannel`. Below 26 it does nothing.
- **Returns:** `Unit`.
- **Side effects:** Registers the notification channel with the system (idempotent).

**Internal helpers**
- `private fun pendingIntent(context: Context): PendingIntent` — `PendingIntent.getBroadcast(context, REQUEST_CODE, Intent(context, ReminderReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)`; the stable identity used by both `schedule` and `cancel`.

---

### `core/Tasks.kt` — suspending bridge for Play Services `Task<T>`

A single top-level extension function, deliberately hand-rolled to avoid the `kotlinx-coroutines-play-services` dependency for one function — fewer moving parts. It is used wherever a Play Services `Task` (e.g. FirebaseAuth results) must be awaited from a coroutine.

#### `fun <T> Task<T>.await(): T` — `suspend`
- **Does:** Suspends via `suspendCancellableCoroutine`, registering `addOnSuccessListener { result -> cont.resume(result) }` and `addOnFailureListener { error -> cont.resumeWithException(error) }`. Does **not** hop dispatchers (no `withContext`); it suspends on the caller's context and resumes from the Play Services task callback thread.
- **Returns:** `T` — the task's result value.
- **Fails how:** Throws — on task failure the original exception is rethrown into the coroutine via `cont.resumeWithException(error)`.
- **Side effects:** Attaches two listeners to the receiver `Task`. On coroutine cancellation the continuation resumes with `CancellationException`; the Task listener then no-ops on the already-resumed continuation.

---

### `di/AppContainer.kt` — manual dependency container, one per process

A plain class (no Hilt, by design) whose `val` properties are the app's singletons: built once in `GermanFlowApplication.onCreate`, reachable from Compose through `LocalAppContainer`, and replaced in tests by constructing a fake around `Room.inMemoryDatabaseBuilder`. It holds state in the form of these eagerly constructed, long-lived repository/database references — every property is initialized at construction time, so building a container opens the database.

#### `class AppContainer(context: Context)`

| Field / member | Type | Default | Notes |
|---|---|---|---|
| `appContext` | `android.content.Context` | `context.applicationContext` | Application context for pieces that need it (sync, reminders). |
| `database` | `AppDatabase` | `AppDatabase.build(context)` | Room database; the shared dependency of `progress`, `srs`, and `cloudSync`. |
| `settings` | `SettingsRepository` | `SettingsRepository(context)` | Constructed with the raw `Context` (DataStore-backed). |
| `progress` | `ProgressRepository` | `ProgressRepository(database)` | Depends on `database` only. |
| `srs` | `SrsRepository` | `SrsRepository(database)` | Depends on `database` only. |
| `auth` | `AuthRepository` | `AuthRepository()` | No constructor args; the Firebase-backed auth source (Firebase-optional by the `core/` gating rules). |
| `cloudSync` | `ProgressSyncRepository` | `ProgressSyncRepository(database)` | The Firebase-backed sync source (Firebase-optional by the `core/` gating rules). |

#### `fun close()`
- **Does:** `runCatching { database.close() }` — releases the Room database; exceptions are swallowed.
- **Returns:** `Unit`.
- **Side effects:** Closes the database (errors ignored to keep teardown safe; debug leaks would otherwise accumulate cursors).

---

### `di/LocalAppContainer.kt` — Compose plumbing for the manual DI container

Two top-level declarations that connect `AppContainer` to Compose: the `CompositionLocal` through which the (single) container is provided once at the app root (`GermanFlowApp`), and a `rememberVM` helper that gives manually constructed ViewModels proper `ViewModelStoreOwner` scoping so they survive configuration changes (plain `remember { HomeViewModel(container) }` would not).

#### `val LocalAppContainer: ProvidableCompositionLocal<AppContainer>`
- **Type:** `staticCompositionLocalOf<AppContainer>`.
- **Does:** Composition-local handle screens use (`LocalAppContainer.current`) to read the container for VM factories. Provided once at the root by `GermanFlowApp`.
- **Default value:** `error("LocalAppContainer not provided — wrap the tree in GermanFlowApp()")` — reading it outside the provider tree throws an `IllegalStateException` with that exact message.

#### `@Composable inline fun <reified VM : ViewModel> rememberVM(noinline create: () -> VM): VM`
- **`@Composable`** — renders nothing; it *returns* a ViewModel instance remembered against the current `ViewModelStoreOwner` (the current `NavBackStackEntry`), so the VM survives configuration changes and is cleared when the entry leaves the back stack.
- **Does:** Calls `viewModel(factory = object : ViewModelProvider.Factory { override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T })` — an unchecked cast of the caller's `create()` result to the requested model class. Marked `inline` with `reified VM` and a `noinline create` lambda so callers write `rememberVM { HomeViewModel(container) }`.
- **`create`:** `() -> VM` (`noinline`) — the VM constructor lambda, invoked by the factory when the owner has no existing instance.
- **Returns:** `VM` — the existing or newly created ViewModel.
- **Side effects:** Registers/looks up a VM in the current `ViewModelStoreOwner`; the cast inside the factory throws `ClassCastException` only if `create()` returns a type other than `VM`.
