# P5 — Firebase: auth, cloud backup, telemetry, graceful degradation

**Commit:** `0c717e3` · 2026-10-09 · 14 files, +679 / −3

## Goal

Add an **optional** cloud layer — anonymous-first auth, explicit-direction progress backup,
crash/analytics — that degrades cleanly to guest mode when Firebase isn't configured.

This phase establishes **invariants I3 and I4**.

## What was done

### 1. `core/FirebaseGate.kt` — the switch

Probes whether Firebase is actually configured. Every Firebase-touching call site asks this
first.

- Configured → proceed.
- Not configured → return `AppResult.Failure(AppError.Unavailable)`.

This is the mechanism behind "the app must run fully without Firebase."

### 2. `data/auth/AuthRepository.kt` — anonymous-first

| Method | Behaviour |
|---|---|
| `ensureSignIn()` | returns existing uid, or signs in anonymously if needed |
| `signInAnonymously()` | first-launch path, no user friction |
| `upgradeWithGoogle(...)` | optional account linking (provider must be enabled in console) |
| `signOut()` | clears session |

**Anonymous-first** means a user gets a uid — and therefore a backup identity — without ever
seeing a login screen.

### 3. `data/cloud/` — explicit-direction backup

| File | Role |
|---|---|
| `ProgressSnapshot.kt` | versioned serializable snapshot of all progress tables |
| `ProgressSyncRepository.kt` | `backup()`, `prepareRestore()`, `applyRestore()` |

**The two-phase restore is the whole point:**

```
backup()           → local Room → Firestore          (user-initiated)
prepareRestore()   → Firestore meta only → SnapshotMeta (for a confirm dialog)
applyRestore(snapshot) → Firestore → replace local    (only after confirm)
```

There is **no automatic remote→local write**. A restore always shows the snapshot timestamp
before touching local data. That's invariant **I4** — never silently destroy local progress.

Snapshot carries a `version`/`schemaVersion` so future schema changes degrade gracefully.

### 4. Telemetry & crash

- `core/Crash.kt` → Crashlytics (no-op if absent)
- `core/Analytics.kt` → event abstraction (no-op if absent)

Both are *fire-and-forget with `runCatching`* — telemetry can never break a feature.

### 5. Firestore rules

Applied per `docs/FIREBASE_SETUP.md` §3 (documented for the user; console-side, not code).

## Contracts this phase established

> **I3 — Firebase is optional.** Guest mode is a first-class state: no `google-services.json`,
> no auth, no backup — and everything else (lessons, SRS, exams) works exactly the same.

> **I4 — backup never auto-overwrites.** Backup and restore are two explicit user
> directions; restore previews first.

**Design rule:** no state in the auth machine is fatal (see
[`../behavior/state-machines.md`](../behavior/state-machines.md) §5).

## Verification

- App runs with Firebase absent → no crash, features work.
- With `google-services.json` present → `processDebugGoogleServices` task exists.

## Bug found here (fixed in `8404f16`, P7-era)

Backup needed **two taps** and restore said "Not signed in": both called async `signIn()`
and *returned before it completed*. Fixed by routing both through
`ProfileViewModel.withAuth(onError, block)`, which performs sign-in lazily **inside the same
user gesture** and then runs the block. Verified on-device: one tap → anonymous sign-in →
`Last backup: 02:29`; restore shows a confirm dialog with the right timestamp.

> The bug lived in the *ViewModel layer*, not here — but the cause was this phase's async
> sign-in contract being called without awaiting it.

## Where it shows up later

- P6 `ProfileViewModel` wraps these calls in `withAuth`.
- Full signatures → [`../api/02-data.md`](../api/02-data.md)
