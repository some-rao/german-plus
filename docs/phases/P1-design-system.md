# P1 — Design System: DESIGN.md as code

**Commit:** `1307a61` · 2026-10-09 · 14 files, +1,059 / −26

## Goal

Turn the written design spec (`DESIGN.md`) into a real, token-driven Compose design system —
so every later screen inherits the look instead of re-deciding colors and spacing.

## What was done

### 1. Design tokens (`ui/tokens/`)

Three token files, the single source of visual truth:

| File | Contents |
|---|---|
| `ui/tokens/Color.kt` | palette + semantic/accent colors, light & dark |
| `ui/tokens/Spacing.kt` | spacing scale in `Dp` |
| `ui/tokens/Typography.kt` | type scale — size, weight, line height |

Tokens are plain Kotlin constants/objects, not theme-dependent lookups — so they're readable
from non-composable code too (e.g. canvas drawing in the glass engine).

### 2. Theme (`ui/theme/Theme.kt`)

- `GermanFlowTheme(darkTheme: Boolean)` composable.
- Builds a Compose `ColorScheme` from the tokens and applies the typography scale.
- Wired in `MainActivity`: `settings.themeMode` → `darkTheme` (SYSTEM/LIGHT/DARK/OLED).
  `isSystemInDarkTheme()` resolves the SYSTEM case.

### 3. Component kit (`ui/components/IOS*`)

iOS/HIG-flavored Compose components built on the tokens:

| Component | Role |
|---|---|
| `IOSButton` | primary/secondary/ghost variants |
| `IOSCard` | surface container with glass treatment |
| `IOSSearchBar` | rounded search input |
| `IOSSwitch` | iOS-style toggle |
| `IOSGroupedList` | Apple Settings-style grouped list rows |
| `IOSAlert` | alert / action-sheet dialog |
| `Atmosphere` | background canvas atmosphere |
| `Motion` | shared animation specs (springs/tweens) |
| `QueueActionNotice` | transient queue feedback |

### 4. Spec realignment

`DESIGN.md` was corrected to match what was actually built (it still carried an older title
and an unchecked roadmap). The file remains the human-readable spec; the code is authority
when they disagree.

## Contracts this phase established

- **Token-first:** no screen hardcodes a hex value or `Dp` literal — it imports from
  `ui/tokens`. This is what makes the glass-engine work in both light and dark.
- **Motion is centralized** in `Motion.kt` so press/expand animations feel identical across
  components.

## Verification

- Components render in both light and dark.
- Spacing/type rhythm consistent across screens (checked again in P6 and the P7a-era
  legibility pass `63e27fd`).

## Where it shows up later

- P2's glass shell consumes tokens for highlight/shadow tints.
- P6 screens are assembled almost entirely from these components + `Widgets.kt`.
- Full signatures → [`../api/05-components-tokens.md`](../api/05-components-tokens.md)
