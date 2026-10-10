# P0 — Rebuild: fresh project skeleton

**Commit:** `72d42ef` · 2026-10-09 · 110 files, +37,844

## Goal

Throw away the previous (DeutschFlow) implementation and start a clean Android project with
the architectural contracts decided up front — before any feature code existed.

## What was done

### 1. Fresh single-module Gradle project

- New Android project, package `com.germanflow.app` (kept deliberately: renaming the
  *package* later would touch every import for no runtime benefit — the **display label**
  is what changes, see P7a).
- Kotlin + Jetpack Compose, `libs.versions.toml` version catalog.
- Unit test setup: **JUnit4** with `org.junit.Assert.*` (explicitly *not* `kotlin.test`).

### 2. The five architectural decisions

These were fixed in P0 and never revisited — every later phase depends on them.

| Decision | Implementation | Why |
|---|---|---|
| **Errors are values** | `core/AppResult.kt` — `sealed interface AppResult<out T>` + `sealed class AppError` | Every fallible call site is *forced* to handle failure. No silent `catch`, no surprise crash. |
| **Manual DI** | `di/AppContainer.kt` — 7 properties, ~30 lines | No Hilt/Koin: zero codegen, trivially fakeable with an in-memory Room DB. |
| **Application-scoped container** | `GermanFlowApplication.container` | One object graph per process; Compose reaches it via `LocalAppContainer`. |
| **Typed error taxonomy** | `Network`, `Parse`, `Storage`, `Unavailable`, `Unknown` | Debugging starts at a category, not a stack trace. |
| **Structured logging** | `core/Logger.kt` — tag `GermanFlow/<tag>` | Grep-able on device: `adb logcat -s "GermanFlow/*:V"`. |

### 3. Core primitives created in this phase

| File | Purpose |
|---|---|
| `core/AppResult.kt` | `Success`/`Failure` + `map`, `fold`, `getOrNull`, `errorOrNull`, `isSuccess`; `AppError` hierarchy |
| `core/Logger.kt` | thin logging facade, `GermanFlow/<tag>` |
| `core/Crash.kt` | crash reporting hooks |
| `core/Analytics.kt` | event abstraction (no-op if backend absent) |
| `core/FirebaseGate.kt` | probes whether Firebase is configured — **foundation of invariant I3** |
| `core/Tasks.kt` | background task helpers |
| `core/ReminderScheduler.kt` | `AlarmManager` daily reminder + notification channel |
| `GermanFlowApplication.kt` | builds `AppContainer`, creates channel, re-arms reminder |
| `MainActivity.kt` | single activity, `setContent` |

### 4. Skeleton UI

- `ui/navigation/Routes.kt` — `Tab` enum (HOME/LEARN/VOCAB/EXAM/PROFILE) + route constants
  including parameterised `section/{chapterId}/{sectionId}` and `examSession/{chapterId}`.
- Placeholder screens + a NavHost so navigation could be verified before content existed.

### 5. Repo hygiene

- `.gitignore` set up; **`app/google-services.json` explicitly gitignored** — never committed.
- Remote: `github.com/some-rao/german-plus`.

## Contracts this phase established

> **I1 — errors are values.** `AppResult<T>` is the return type of every operation that can
> fail: sync, parsing, storage, network, auth. `AppError` gives five typed causes.

Also fixed: the composition root (`AppContainer`) exists before any ViewModel, so there is
exactly one place that decides how objects are wired.

## Verification

- Project builds: `.\gradlew.bat :app:assembleDebug`
- Skeleton navigates between the 5 tabs.
- Test harness runs (baseline; suite grows in P3/P4).

## Notable omissions (deliberate)

No content, no persistence, no Firebase wiring, no design system yet. P0 exists purely to
lock the contracts that later phases build against.
