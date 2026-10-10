# P7 — Ship: Identity, Polish, Hardening, Release

**Plan:** `docs/P7_SHIP_PLAN.md` · Commits `fea6764`, `8404f16` · 2026-10-10
**Status:** P7a ✅ · P7fix ✅ · content-repo ✅ · P7b ⬜ · P7c ⬜ · P7d 🔄

## Goal

Take the app from "works on my device" to releasable: identity, error polish, R8 + signing,
docs, version tag.

Build/device verification is handled by the user; this doc records what was *done* and what
still *needs verifying*.

---

## P7a — Brand identity ✅ `fea6764`

17 files, +800 / −4. The app became **German+**.

| Change | Files |
|---|---|
| Launcher icon | `drawable/ic_launcher_background.xml` (white → `#EAF0FF` gradient), `ic_launcher_foreground.xml`, `ic_launcher_monochrome.xml`, `mipmap-anydpi-v26/ic_launcher.xml` + `ic_launcher_round.xml` |
| Display label | `strings.xml` → `German+` (**package stays `com.germanflow.app`**) |
| Splash screen | `themes.xml` pearl `#F4F7FF` `windowBackground` + `Theme.GermanFlow.Splash`; `core-splashscreen:1.0.1`; `installSplashScreen()` in `MainActivity` |
| Manifest | icon/roundIcon/splash theme |

**Icon design decisions:**
- Flat tricolor bands — the source SVG's `bandShadow` gradients were **dropped** because they
  are invisible at 66dp and risky in VectorDrawable.
- 512-space paths reused via `scaleX 0.223` / `translateX -3.08`.
- Clip-path is the **union of two rounded rects** (same winding → nonzero union) so the mask
  doesn't clip the plus arms.
- Pearl background instead of white: avoids a white flash at cold start.

**Verified on device:** splash renders the mark on pearl, no white flash; icon upright with
tilted tricolor, wave edges, unclipped arms; label `German+`; no crashes.

---

## P7fix — One-tap backup/restore ✅ `8404f16`

2 files, +30 / −17. Also committed `app/google-services.json` handling (gitignored, never
committed).

**Bug:** `backup()` called async `signIn()` then returned → needed **two taps**.
`prepareRestore()` never signed in at all → "Not signed in".

**Fix:** both now route through a new `ProfileViewModel.withAuth(onError, block)`; `signIn()`
became `= withAuth({...}) { }`.

**Verified on device:** 1 tap → anonymous sign-in + `Last backup: 02:29`; restore downloads
the snapshot, shows a confirm dialog with the correct timestamp, and applies →
`CloudSync: Restored snapshot v1 (1791579540012)`. No crashes.

---

## Content repo + OTA sync ✅

Created the public **`some-rao/curriculum-data`** repo and published content:

| Item | Detail |
|---|---|
| Layout | flat — `manifest.json`, `chapter_01/`, `chapter_02/`, `tools/validate.py`, `.github/workflows/validate.yml`, `README.md` |
| Chapter 2 authored | `Im Alltag` — `s1_zeit`, `s2_essen`, `s3_zahlen` + `vocab.json` (14 words) + `exam.json` (5 questions) — covers every schema feature: dialogue, grammar module, patterns, writing module, practice |
| Validator | `0 errors, 0 warning(s)` |
| URL fix | `ContentSyncManager.DEFAULT_REMOTE_MANIFEST` and manifest `remoteBaseUrl` pointed at `germanflow/curriculum-data` — **changed to `some-rao/curriculum-data`** |
| CI workflow fix | `paths` filter was `curriculum/**` but the layout is flat → corrected to `chapter_*/**` |

**Two real OTA bugs found by on-device testing:**

| Bug | Cause | Fix |
|---|---|---|
| **Crash on launch**, empty cache | `File(dir, "chapter_01/index.json").writeText(...)` — parent dir never created; threw **outside** `runCatching` (which only wrapped the HTTP fetch) | `File(dir, key).apply { parentFile?.mkdirs() }.writeText(r.data)` inside `runCatching` |
| Chapter 2 downloaded but **never appeared** | `sync()` fetched the manifest but **never wrote it to cache**, so reads always fell back to the bundled manifest (chapter 1 only) | write `manifest.json` to cache **last**, after every chapter file landed |

**Verified on device:** 12/12 files cached, bookkeeping written, manifest cached, zero
crashes, reviews jumped 10 → 24 (chapter 2's 14 words entered the SRS deck), chapter 2
appears in the Learn roadmap after relaunch.

---

## P7b — Error-state polish ⬜ planned

Scope from `P7_SHIP_PLAN.md`:

1. **Content-load failures are silent.** `HomeViewModel` and `VocabViewModel` only
   `Logger.w` on failure — no error UI. Wire `ErrorStateCard` (in `Widgets.kt`) into
   Home/Vocab so a failure is visible and retryable.
2. **`StatTile` label wrapping.** `"exams passed"` renders as `"exam s"` / clipped —
   `maxLines = 2` + ellipsis. Fix targets: `Widgets.kt` (~line 222), `HomeScreen.kt:155`
   (3-tile row), `ProfileScreen.kt:194`. Planned change: `"exams passed"` → `"passed"`.
3. **Broader a11y/empty-state pass** — fix what's found, don't invent.

**Verify:** force a content failure (bad URL) → visible error + retry; all stat tiles render
labels un-clipped.

---

## P7c — Release hardening (R8 + signing) ⬜ planned

1. **Signing** — release keystore + `keystore.properties` (user supplies the keystore).
2. **R8** — `app/build.gradle.kts` currently has `isMinifyEnabled = false` and an empty
   `release {}`; `proguard-rules.pro` is comment-only. Enable minify, add rules, verify.
3. **Crashlytics symbol upload** for readable stack traces.

**Verify:** release build installs, launches, passes a smoke test.

---

## P7d — Docs, versioning, release 🔄 in progress

1. **`README.md` rewrite** — currently stale: title `GermanFlow`, phase checkboxes show only
   P0 done (P1–P6 are all done).
2. **`DESIGN.md`** — still titled "DeutschFlow iOS Design System", unchecked roadmap.
3. **Version + tag `v0.1.0`**.

*This documentation set is part of P7d.*

---

## Reminders — blocking items only the user can do

- Enable the **Google sign-in provider** in the Firebase console.
- Supply a **release keystore** (P7c).
- **Crashlytics symbol upload** (P7c).
- Enable **branch protection** on `curriculum-data` requiring the `validate` check.

## Phase order & gates

```
P7a ✅ → P7fix ✅ → content repo ✅ → P7b ⬜ → P7c ⬜ → P7d 🔄 → tag v0.1.0
```
