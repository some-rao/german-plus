# P2 — Glass Shell: render engine port + 5-tab navigation

**Commit:** `bd04600` · 2026-10-09 · 41 files, +5,524 / −57

## Goal

Port the "liquid glass" rendering engine from the reference project (`bitchord_reference/`,
present in the repo as the source material) and put it behind a floating 5-tab navigation
shell.

This is the largest single phase by code volume — and the reason the app looks the way it does.

## What was done

### 1. `ui/glass/**` — the render engine (35 files, 4,546 lines)

Self-contained: it depends on the Android graphics SDK, **never** on app content.

| Subpackage | Files | Role |
|---|---:|---|
| `glass/` | 2 | `LiquidGlass` composable, `IosOverscroll` modifier |
| `glass/backdrop/` | 6 | `DrawBackdropModifier` (the pipeline), `BackdropEffectScope`, `Platform`, `RuntimeShader`(+cache) |
| `glass/backdrop/backdrops/` | 6 | `LayerBackdrop`, `CanvasBackdrop`, `CombinedBackdrop`, `EmptyBackdrop` + modifier glue |
| `glass/backdrop/effects/` | 4 | `Blur`, `Lens`, `ColorFilter`, `RenderEffect` |
| `glass/backdrop/highlight/` | 3 | `Highlight`, `HighlightModifier`, `HighlightStyle` (specular) |
| `glass/backdrop/shadow/` | 4 | `Shadow`, `InnerShadow` + modifiers |
| `glass/backdrop/internal/` | 7 | `Shaders` (AGSL), `LayerRecorder`, `InverseLayerScope`, `RuntimeShaderCache`, `Outline`, `Paint`, `ShapeProvider` |
| `glass/f/` | 3 | `FloatingTabBar` (1,261 lines), `GlassSelectionPill` (546), `GlassSpring` |

**How it works, in one paragraph:** a `Backdrop` records what's painted behind a surface
(a graphics layer or canvas), `drawBackdrop` feeds it through AGSL `RuntimeShader`s that do
refraction at the edges plus a blur, then `Highlight`/`Shadow`/`InnerShadow` are composited on
top to produce the lens-glass look. `RuntimeShaderCache` and `LayerRecorder` keep per-frame
allocations down.

### 2. `ui/navigation/**` — the shell

| File | Role |
|---|---|
| `Routes.kt` | `Tab` enum + route constants + `baseRoutes` visibility set |
| `GermanFlowApp.kt` | `NavHost`, 7 destinations, backdrop, tab-bar overlay, insets |
| `GlassTabBar.kt` | tab bar wired to the selected index |
| `NavSignals.kt` | cross-component navigation signals |

**Visibility rule:** the floating tab bar shows only when `currentRoute ∈ baseRoutes` =
`{home, learn, vocab, exam, profile}`. Pushed routes (`section/…`, `examSession/…`) are
full-screen with the bar hidden.

### 3. Backdrop plumbing

`LayerBackdrop` is created once at the shell level and passed down (`appBackdrop`), so every
glass surface in the tree samples the *same* recorded backdrop rather than each recording its
own — one recording pass, many consumers.

## Contracts this phase established

- **The engine is portable and content-blind.** It imports nothing from `data/` or
  `ui/screens/`. That's what let it be ported wholesale and what keeps it independently
  testable.
- **One backdrop, many surfaces** — composition rather than per-widget capture.

## Verification

- 5 tabs switch correctly; pushed routes hide the bar.
- Glass renders in light and dark without hardcoded tints.
- Scroll/stretch overscroll behaves iOS-like.

## Known production bugs found later in this phase's area

| Bug | Fix commit |
|---|---|
| **Fatal `RenderThread` stack overflow** in navbar backdrop drawing | `429d714` (navbar reworked BitChord-style, +130/−38) |
| Window insets handled at shell level, Home skeleton pulsing | `82995c6` |
| Floating glass cards + pearl atmospheric canvas | `74cf5bb` |
| Theme-correct glass chrome, profile legibility | `63e27fd` |

The stack overflow was a genuine release blocker found only on-device — a reminder that
rendering code needs hardware testing, not just unit tests.

## Where it shows up later

- P6 screens are laid out *inside* this shell.
- Full signatures → [`../api/03-glass-backdrop.md`](../api/03-glass-backdrop.md) and
  [`../api/04-navigation-glass-ui.md`](../api/04-navigation-glass-ui.md)
