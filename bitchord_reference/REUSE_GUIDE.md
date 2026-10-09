# BitChord UI Components — Reference & Reuse Guide

Source: https://github.com/kushagrasinghx/BitChord (GPL-3.0)
Location: `bitchord_reference/ui/` (mirror of `app/src/main/java/com/music/bitchord/ui`)

**This folder is reference-only — it is NOT part of the compiled app.**
Copy individual files/components into `app/src/main/java/com/deutschflow/app/...` only when needed.

## What BitChord is

An Apple-Music/iOS-26-style Jetpack Compose music app. Design signature:
- **Liquid glass**: real backdrop refraction via AGSL shaders (not fake blur)
- Floating pill tab bar with a springy, stretching glass selection lens
- iOS rubber-band overscroll
- Held-card long-press context menus (item lifts, page blurs)
- iOS system-alert dialogs
- Canvas-rendered 1080×1920 share posters (mesh-gradient backgrounds)

Stack: minSdk 26, Compose BOM 2024.12.01, foundation 1.10.0, Haze 1.3.1, Coil 3, ZXing.
DeutschFlow matches: minSdk 26. Note compileSdk: BitChord uses 37, ours is 35 — bump if needed.

## API degradation ladder (all tiers already handled in code)

| API | What works |
|-----|-----------|
| 26 | Solid surfaces, all animations, QR, posters, dialogs, alerts |
| 31 (S) | Real blur / glass capture (`RenderEffect`), inner shadows |
| 33 (T) | Lens refraction + AGSL highlight shaders (`RuntimeShader`) |

Guards: `isGlassSupported()` (31), `isRenderEffectSupported()` (31), `isRuntimeShaderSupported()` (33), `isGlassSupported()`.

---

## ⭐ Tier A — Highly reusable, near-verbatim

| File | Use in DeutschFlow |
|------|--------------------|
| `ui/components/QueueActionNotice.kt` | Toasts: "Word added to deck", "+10 XP", "Streak +1". Most copy-paste-ready file; fully generic |
| `ui/components/AppLanguageDialog.kt` | UI-language picker (iOS-style single-select alert) |
| `ui/components/TranslationLanguageDialog.kt` | **Searchable course picker** (German A1/B2…): search field, localized names, empty state, pinned Done |
| `ui/components/ReorderPlaylistSheet.kt` | Reorder decks / lesson lists — generic hand-rolled drag-reorder with edge auto-scroll, no external lib |
| `ui/components/QrCode.kt` | Study-group invite/pairing codes — fully generic, ZXing, rounded themeable modules |
| iOS alert kit: `ALERT_WIDTH`, `ALERT_CORNER`, `ACTION_HEIGHT`, `SCRIM_COLOR`, `AlertRule()`, `AlertAction()` in `ui/components/UpdateAvailableDialog.kt` | Whole app-wide iOS alert system (emphasised/destructive/enabled action rows) |
| `ui/components/BottomFadeScrim.kt` | Fade under the floating tab bar + `FloatingBarsTapGuard` |
| `ui/performance/DisplayRefreshRates.kt` | Perf-settings utility, zero coupling |
| `ui/theme/Theme.kt` | Structure of a Material3 theme (rename; do NOT copy SF Pro fonts — Apple license) |

## 🟡 Tier B — Reusable after swapping domain types

| File | Adaptation for DeutschFlow |
|------|----------------------------|
| `ui/components/floatingtabbar/FloatingTabBar.kt` | Main nav (Learn/Decks/Progress/Profile) — tabs are arbitrary keys. Apache-2.0 (compose-floating-tab-bar) |
| `ui/components/floatingtabbar/GlassSelectionPill.kt` | The springy stretching glass selection lens (motion constants MIT / liquid_glass_easy) |
| `ui/components/FloatingBottomBar.kt` | Fallback bar for API < 31 — droplet-stretch indicator |
| `ui/components/FrostedTopBar.kt` | Lesson-screen chrome: floating back btn, action pill, scroll-in title, pull-to-refresh puck |
| `ui/components/HeldContextMenu.kt` | Long-press word/deck → card lifts, background blurs, menu springs from corner |
| `ui/components/SongActionsSheet.kt` | Pattern source: generic `ActionRow`, `TintedSheet`, `GroupSeparator`, dual Sheet/Menu presentation |
| `ui/components/PlaylistPickerSheet.kt` | "Add word to deck(s)": two-panel sheet with inline "New deck" form |
| `ui/components/ArtworkBackdrop.kt` | Blurred deck-cover wash on sheets |
| `ui/components/AudioPopupCard.kt` | Generic frosted modal ("Today's goal" popup) |
| `ui/player/PlayerSheetMotion.kt` | Drag-from-mini-bar-into-full-sheet motion state machine |

## 🎯 Highest value: progress share cards

| File | Use |
|------|-----|
| `ui/replay/ReplayPoster.kt` | **"DeutschFlow Wrapped"** — canvas-rendered 1080×1920 progress/streak poster: `paletteOf`+`drawBackdrop` mesh gradient, `drawRuns` multi-weight word-wrap, `ellipsised`, `Fonts` factory, `loadBitmap` prefetch. Swap `ReplaySummary` → your stats model |
| `ui/replay/ReplayShareSheet.kt` | Complete generate→preview→save-to-gallery(MediaStore Q-branch)→share(FileProvider) pipeline. Reusable `ShareAction`, `cacheForSharing`, `saveToGallery`, `sendIntent` |
| `ui/replay/ReplayStories.kt`, `ReplayModel.kt`, `ReplayScreen.kt` | Story-style recap pager — pattern reference for lesson recaps |

## 🔬 Tier C — The glass engine

- `ui/components/backdrop/` (28 files, **Apache-2.0**, vendored from Kyant0/backdrop v2.0.0) — backdrop capture, blur/lens/colorFilter effects, AGSL shaders (`internal/Shaders.kt`), highlights, inner/outer shadows. Domain-free and clean.
- `ui/components/LiquidGlass.kt` — glue modifier on top (GPL glue — rewrite in own style; ~200 lines)
- `ui/utils/IosOverscroll.kt` — iOS rubber-band overscroll; needs compose foundation ≥ 1.8 (OverscrollFactory). GPL-derived (Convx) — reimplement
- `ui/components/TopFadeBlur.kt` — progressive header blur strip (Haze-based)

## ❌ Skip (music-specific)

`MiniPlayer.kt`, `GlassNavBar.kt` (as-is), `player/*` (hosts, artwork canvas, lyrics share),
all `ui/screens/*`, `MainViewModel.kt`, `AndroidAppUiHost.kt`, `RemoteArtwork.kt`,
`ui/components/` dialogs: LyricsSources, AudioPipeline, Cast, SpotifyImport, Account*,
DownloadManager, Browse/Song actions (as domain types), QueueActionNotice's host side.

## Dependencies if porting (add to `app/build.gradle.kts` as needed)

- `dev.chrisbanes.haze:haze` + `haze-materials:1.3.1` — frosted-glass fallback surfaces
- `io.coil-kt.coil3:coil-compose:3.0.4` (+ `coil-network-okhttp`) — image loading (if not using existing lib)
- `com.google.zxing:core:3.5.3` — QR codes
- `androidx.compose.foundation:foundation:1.8+` — required only for `IosOverscroll` (OverscrollFactory)
- `com.halilibo.compose-richtext:0.20.0` — markdown in dialogs (probably unnecessary)

## BitChord-specific glue to replace when porting

- `AppSettings.reduceDynamicBlur` / `reduceAnimation` — replace with your own settings flags
- `ui/haptics/*` — replace with your haptic helper (or drop)
- `sharedUi` module helpers: `optimizedHazeEffect`, `HeldItem` + `longPressMenuClickable` (LongPressOrigin.kt), `thumbnailBorder`, `ArtworkPalette`
- `R.string`/`R.font`/`R.drawable` references — map to your resources (SF Pro fonts NOT copyable — Apple license; use Inter or similar)
- CompositionLocals provided by MainActivity: `LocalAppBackdrop`, `LocalLiquidGlassEnabled` — must be provided in your root composable before glass works
