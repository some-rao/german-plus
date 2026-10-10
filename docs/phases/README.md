# Phase Index

> Every phase, what it built, and what it cost. Use this as the map; open a phase file for
> the detail. Together they are the build order to recreate this app.

## Timeline

| Phase | Commit | Date | Files | +/- | Status |
|---|---|---|---:|---:|---|
| **P0** Rebuild — fresh skeleton | `72d42ef` | 2026-10-09 | 110 | +37,844 | ✅ |
| **P1** Design system — DESIGN.md as code | `1307a61` | 2026-10-09 | 14 | +1,059 / −26 | ✅ |
| **P2** Glass shell — render engine + 5-tab nav | `bd04600` | 2026-10-09 | 41 | +5,524 / −57 | ✅ |
| **P3** Content pipeline — split schema + sync | `8fe2832` | 2026-10-09 | 15 | +1,333 / −1 | ✅ |
| **P4** Progress & SRS — Room, SM-2, DataStore, DI | `88dd70c` | 2026-10-09 | 13 | +958 | ✅ |
| **P5** Firebase — auth, backup, telemetry | `0c717e3` | 2026-10-09 | 14 | +679 / −3 | ✅ |
| **P6** Screens — all real UI | `ceec007` | 2026-10-09 | 30 | +4,640 / −97 | ✅ |
| *fix* Navbar + RenderThread overflow | `429d714` | 2026-10-09 | 1 | +130 / −38 | ✅ |
| *fix* Home skeleton + insets | `82995c6` | 2026-10-09 | 3 | +178 / −14 | ✅ |
| *fix* Floating glass cards + atmosphere | `74cf5bb` | 2026-10-10 | 13 | +526 / −213 | ✅ |
| *fix* Theme-correct glass + legibility | `63e27fd` | 2026-10-10 | 8 | +388 / −148 | ✅ |
| **P7a** Identity — icon, splash, label | `fea6764` | 2026-10-10 | 17 | +800 / −4 | ✅ |
| **P7fix** One-tap backup | `8404f16` | 2026-10-10 | 2 | +30 / −17 | ✅ |
| **P7b** Error-state polish | — | — | — | — | ⬜ planned |
| **P7c** R8 + signing | — | — | — | — | ⬜ planned |
| **P7d** Docs + tag v0.1.0 | — | — | — | — | 🔄 in progress |

> `README.md`'s phase checkboxes are stale (only P0 checked). The truth is this table.

## The build order

Each phase was gated: the previous phase had to be demonstrated working before the next
started. Recreate them in this order — later phases assume earlier contracts exist.

```mermaid
flowchart LR
    P0["P0<br/>skeleton"] --> P1["P1<br/>design system"]
    P1 --> P2["P2<br/>glass shell"]
    P2 --> P3["P3<br/>content"]
    P3 --> P4["P4<br/>data/SRS"]
    P4 --> P5["P5<br/>Firebase"]
    P5 --> P6["P6<br/>screens"]
    P6 --> FIX["4 UI fixes"]
    FIX --> P7["P7a–d<br/>ship"]

    classDef done fill:#123a2e,stroke:#3ecf8e,color:#e2fff3
    classDef wip fill:#4a3a12,stroke:#ffb64d,color:#fff2dd
    class P0,P1,P2,P3,P4,P5,P6,FIX,P7a done
    class P7 wip
```

## What each phase owns

| Phase | Primary artifacts | Key contract established |
|---|---|---|
| [P0](P0-rebuild.md) | Gradle module, package `com.germanflow.app`, `AppResult`, `Logger`, manual DI | **Errors are values** (I1); no Hilt |
| [P1](P1-design-system.md) | `ui/tokens/*`, `ui/theme`, `ui/components/IOS*` | Token-driven look; DESIGN.md is the spec |
| [P2](P2-glass-shell.md) | `ui/glass/**` (35 files), `ui/navigation` | Glass engine is content-agnostic; 5 tabs |
| [P3](P3-content-pipeline.md) | split schema, `ContentRepository`, `ContentSyncManager`, `tools/curriculum` | **Content never in Firebase** (I2); cache-over-asset |
| [P4](P4-progress-srs.md) | Room (8 entities), SM-2, DataStore, `AppContainer` | Reactive `Flow` from Room → UI |
| [P5](P5-firebase.md) | `AuthRepository`, `ProgressSyncRepository`, `FirebaseGate` | **Optional Firebase** (I3); **explicit-direction backup** (I4) |
| [P6](P6-screens.md) | 6 screens + 6 ViewModels + `Widgets.kt` | **No hardcoded content in screens** (I5) |
| fixes | navbar/overflow, skeleton, glass cards, theme+legibility | production hardening |
| [P7](P7-ship.md) | icon/splash/label, error polish, R8, docs | release readiness |

## Bug archaeology — what went wrong and how it was found

Worth reading before you recreate: these are the traps.

| Bug | Symptom | Root cause | Found by | Fixed in |
|---|---|---|---|---|
| Nested-path write | **Crash on launch**, empty OTA cache | `writeText("chapter_01/index.json")` with no parent dir; threw *outside* `runCatching` | on-device sync test | `ContentSyncManager.download()` |
| Manifest never cached | Chapter 2 downloaded but **never appeared** | `sync()` fetched the manifest but never wrote it to cache, so reads always fell back to the bundled asset | on-device sync test | write manifest after files land |
| Backup needed 2 taps | "Not signed in" on restore | `backup()`/`prepareRestore()` called async `signIn()` and returned before it completed | device testing | `ProfileViewModel.withAuth()` |
| Tab label truncated | "exam s" / "exams" clipped | `StatTile` `maxLines = 2` + ellipsis on a long label | visual review | P7b (planned) |
| Content 404 | `HTTP 404` on sync | hardcoded `germanflow/curriculum-data` URL, repo owned by a different account | device testing | `DEFAULT_REMOTE_MANIFEST` |
| RenderThread overflow | **fatal crash** | stack overflow in navbar backdrop drawing | device testing | `429d714` |

## Test suite

31/31 unit tests (JUnit4), covering `AppResult`, curriculum schema, SM-2, streak logic,
badges, and progress snapshot round-trip.

```
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest --console=plain
```

Test files live in `app/src/test/java/com/germanflow/app/` — documented in
[`../api/08-tests.md`](../api/08-tests.md).

## Blocking items only the user can do

- Enable the **Google sign-in provider** in the Firebase console.
- Supply a **release keystore** + `keystore.properties` (P7c).
- **Crashlytics symbol upload** for readable stack traces (P7c).
- Enable **branch protection** on the content repo requiring the `validate` status check.
