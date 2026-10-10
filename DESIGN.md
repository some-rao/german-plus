# German+ Design System (HIG for Jetpack Compose)

> **Architectural Specification & Living Design System**
> *Target Paradigm: Apple Human Interface Guidelines (HIG) translated natively into modern Jetpack Compose.*
> **Code is authority** — when this spec and `app/src/main/java/com/germanflow/app/ui/` disagree, the code wins.
> Complete token/component signatures: [`docs/api/05-components-tokens.md`](docs/api/05-components-tokens.md).
> *Inspirations: Apple Music, Apple Fitness, Apple Wallet, Apple Settings, Things 3, Linear Mobile, Notion Mobile, Airbnb.*

---

## 1. Executive Summary & Core Philosophy

This design system deliberately departs from Google Material Design 3 guidelines. Rather than prioritizing prominent surfaces, drop-shadow elevations, Floating Action Buttons with high elevation, or colorful tonal ripples, this system delivers an **editorial, tactile, and quiet luxury aesthetic**.

```
┌────────────────────────────────────────────────────────────────────────┐
│                        CORE PHILOSOPHY PILLARS                         │
├──────────────────┬──────────────────┬──────────────────┬───────────────┤
│  CONTENT FIRST   │  EXTREME CALM    │  TACTILE MOTION  │ GENEROSITY    │
│  Minimal chrome, │  Neutral canvas, │  Physics springs,│ Negative space│
│  typography as   │  subtle 0.5dp    │  press scale     │ as structure, │
│  visual hero     │  frosted borders │  (0.97f), haptics│ 44dp+ targets │
└──────────────────┴──────────────────┴──────────────────┴───────────────┘
```

### The 12 Foundational Commandments

1. **Content First**: UI chrome (headers, tab bars, borders) recedes into the background. Content, typography, and purposeful data visualization command 90% of user attention.
2. **Extreme Simplicity**: Eliminate visual noise—no multiple nested card borders, redundant divider lines, or distracting saturated chips.
3. **Visual Calmness**: Palettes rely on monolithic neutral backdrops (Pure White / Deep OLED Pitch Black) paired with one single semantic accent tint.
4. **Large Touch Targets**: Strict minimum interaction bounds of **44dp × 44dp** (Apple standard), regardless of visible icon or text size.
5. **Clear Typographic Hierarchy**: Editorial sizing scale inspired by Apple SF Pro (from 34sp Display titles down to 11sp Caption tags).
6. **Generous White Space**: Margins are expansive (20dp standard screen gutter, 24dp–32dp section gaps). Empty space is an intentional design element.
7. **Minimal Borders**: Shun 1dp solid borders. Use hairline borders (`0.5dp` or `1dp`) with 6%–12% opacity to catch subtle light.
8. **Soft Elevation & Ambient Glow**: Replace Material drop shadows with multi-layered, ultra-soft ambient blurs (0dp–4dp Y-offset, 12dp–24dp blur radius, 3%–8% alpha).
9. **Delightful Motion**: All interactive elements respond with **iOS-characteristic physical spring curves** (Stiffness `MediumBouncy`, Damping Ratio `0.75f`).
10. **Smooth State Changes**: Tactile feedback on touchdown: buttons and cards compress to `0.97f` scale with subtle opacity attenuation (`0.85f`), rebounding upon release.
11. **Premium Glassmorphism**: Floating overlays (pill navigation bars, modal headers, action sheets) feature frosted translucency and backdrop blurs.
12. **Native-like Tactility**: Coordinate tactile state changes with Android system haptic ticks (`HapticFeedbackType.TextHandleMove` or key clicks).

---

## 2. Color System & Glassmorphism

### 2.1 Palette Tokens

```
LIGHT MODE                               DARK MODE (OLED FOCUSED)
Canvas:       #FFFFFF (Pure White)       Canvas:       #000000 (OLED Pitch Black)
Card Group:   #F2F2F7 (Apple Grouped)    Card Group:   #1C1C1E (Apple Dark Surface)
Card Elevated:#FFFFFF                    Card Elevated:#2C2C2E (Tertiary Dark)
Hairline:     #000000 (Alpha 6%)         Hairline:     #FFFFFF (Alpha 10%)
Text Primary: #000000                    Text Primary: #FFFFFF
Text Secondary#5B6070 (opaque, ≥4.9:1)   Text Secondary#A7ACC2 (opaque, ≥6.0:1)
Text Tertiary:#7C8195 (opaque, ≥3.2:1)   Text Tertiary:#858B9E (opaque, ≥4.0:1)
```

### 2.2 Semantic & Accent Tokens

| Token | Light Value | Dark Value | Purpose & Psychological Effect |
| :--- | :--- | :--- | :--- |
| **Accent Primary (Emerald)** | `#007A5A` | `#30D158` | Success, focus, active roadmaps, streak flame |
| **Accent Blue (System)** | `#007AFF` | `#0A84FF` | Primary actions, link taps, search focus |
| **Accent Indigo (Linear)** | `#5856D6` | `#5E5CE6` | Deep grammar labs, conceptual badges |
| **Accent Amber (Warmth)** | `#B25207` | `#FF9F0A` | Streak warning, milestone achievements |
| **Accent Coral / Destructive** | `#FF3B30` | `#FF453A` | Errors, deletions, reset alerts |
| **Fill Tertiary** | `rgba(0,0,0, 0.05)` | `rgba(255,255,255, 0.08)` | Search bars, chip containers, tag pills |

### 2.3 Contrast & Accessibility Rules
- **WCAG 2.1 AAA Compliance**: Primary text on background guarantees a contrast ratio $\ge 7:1$.
- **Surface-Measured Secondary Text**: `Text Secondary` / `Text Tertiary` are **opaque, never alpha-blended**. Every screen paints the pearl/obsidian atmosphere (`pearlAtmosphere`) behind translucent glass cards, so an alpha gray composited to ≈ 1.9:1 (light) / ≈ 2.3:1 (dark) against those surfaces and the copy disappeared. Tokens are solid values measured against the *lightest* surface they can rest on: light `#5B6070` / `#7C8195`, dark `#A7ACC2` / `#858B9E`.
- **Amber On Light Surfaces**: `#FF9500` measures 2.1:1 on a white card — invisible as a foreground. Light-mode Amber is therefore `#B25207` (≥ 4.5:1 on glass) and carries every amber *foreground* (streak number, due count, score, reminder icons); the vivid `#FF9F0A` family stays correct on dark surfaces and as a low-alpha fill in either theme.
- **Dark Mode Strategy**: Pure pitch `#000000` is preserved for outer screens to maximize OLED power savings and contrast, while grouped cards utilize `#1C1C1E` (Apple System Gray 6 Dark).
- **Glassmorphism Spec**: Floating chrome (tab bar, sheets, controls) is *liquid glass* — the recorded page blurred behind a themed tint — not a flat overlay. Tint `#FAFAFA` (light) / `#1C1F28` (dark, a charcoal lifted off the pure-black canvas so the capsule separates from the page); the floating bar lands it at `alpha 0.66` (nested controls at `0.40`) so scrolling copy stops bleeding through the surface. Edge: `0.5dp` hairline that switches with the theme — `Black@0.08` on pearl, `White@0.12` on obsidian, since a white rim is invisible on a white page. Depth: one `12dp` drop shadow laid down *outside* the clip (the glass engine's own shadow is clipped to the shape and never escapes it).
- **Chrome Follows The In-App Theme**: glass tint, hairline, content colour and system-bar icons are chosen from the `IOS` token set (the user's Appearance setting), never from `isSystemInDarkTheme()` — a forced-dark app under a light system must not render a light bar over a dark page.

---

## 3. Typography System (SF Pro Equivalent)

The typographic hierarchy replicates Apple's font metrics with tight line heights, dynamic tracking (letter spacing), and distinct weights.

```
┌─────────────────┬──────────┬──────────┬────────────┬─────────────────────────────┐
│ TEXT STYLE      │ SIZE     │ LINE HT  │ TRACKING   │ FONT WEIGHT & USAGE         │
├─────────────────┼──────────┼──────────┼────────────┼─────────────────────────────┤
│ Display Large   │ 34sp     │ 41sp     │ -0.4sp     │ Bold / Heavy (Page Headers) │
│ Display Medium  │ 28sp     │ 34sp     │ -0.3sp     │ Bold (Modal Sheet Headers)  │
│ Headline        │ 20sp     │ 25sp     │ -0.2sp     │ SemiBold (Card Titles)      │
│ Title           │ 17sp     │ 22sp     │ -0.1sp     │ SemiBold (Section Headers)  │
│ Body            │ 17sp     │ 22sp     │  0.0sp     │ Normal / Regular (Reading)  │
│ Callout         │ 15sp     │ 20sp     │ -0.1sp     │ Medium (Action Prompts)     │
│ Subheadline     │ 15sp     │ 20sp     │  0.0sp     │ Regular (Secondary Labels)  │
│ Footnote        │ 13sp     │ 18sp     │  0.0sp     │ Medium (Timestamps, Keys)   │
│ Caption         │ 12sp     │ 16sp     │ +0.1sp     │ Regular (Helper hints)      │
│ Tiny Label      │ 11sp     │ 13sp     │ +0.2sp     │ Bold / All-Caps (Tag Pills) │
└─────────────────┴──────────┴──────────┴────────────┴─────────────────────────────┘
```

---

## 4. Spacing System & Grid Scale

An 8-point spatial rhythm is strictly enforced with 4-point micro-adjustments:

```
┌──────┬───────┬────────────────────────────────────────────────────────┐
│ TOKEN│ VALUE │ USAGE CONTEXT                                          │
├──────┼───────┼────────────────────────────────────────────────────────┤
│ 2xs  │  4dp  │ Icon-to-badge gaps, internal chip padding              │
│ xs   │  8dp  │ Vertical stack within list items, pill horizontal gap  │
│ sm   │ 12dp  │ Card content internal row spacing, search bar vertical │
│ md   │ 16dp  │ Chips, nested list items (cards & rows pad at 20dp)   │
│ lg   │ 20dp  │ **Screen outer gutters (Apple standard screen margin)**│
│ xl   │ 24dp  │ Spacing between separate grouped card sections         │
│ 2xl  │ 32dp  │ Header to content gap, bottom sheet top spacing       │
│ 3xl  │ 48dp  │ Major section divide, hero element spacing            │
│ 4xl  │ 64dp  │ Generous bottom buffer for floating tab bar clearance  │
└──────┴───────┴────────────────────────────────────────────────────────┘
```

---

## 5. Component Library Specifications

### 5.1 Buttons (`IOSButton`)

```
   PRIMARY (Pill / Solid)             SECONDARY (Grouped Tint)
┌─────────────────────────────┐     ┌─────────────────────────────┐
│        Continue Task        │     │         Review Card         │
└─────────────────────────────┘     └─────────────────────────────┘
Height: 52dp | Radius: 16dp / 26dp  Height: 50dp | Radius: 14dp
Background: Accent (Solid)          Background: Accent (12% Alpha)
Label: White, 17sp SemiBold         Label: Accent, 17sp SemiBold
```

- **States & Press Physics**: On touch down, button compresses to `scaleX: 0.96f, scaleY: 0.96f` via spring physics (`stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioMediumBouncy`). Opacity drops to `0.85f`.
- **Haptic Trigger**: Invoked on release (`HapticFeedbackType.TextHandleMove`).
- **Variants**:
  1. `Primary`: Solid fill accent for primary screen actions.
  2. `Secondary`: 12% translucent background tint for contextual secondary tasks.
  3. `Ghost`: Completely transparent surface with accent text, for auxiliary actions.
  4. `Pill`: 56dp height with `CircleShape` radius, standard in Apple Fitness.

### 5.2 Cards (`IOSCard`)

- **Radii Standards**:
  - Top-level grouped cards: `20dp` or `24dp` (Squircle-approximated `RoundedCornerShape`).
  - Nested elements: `12dp` to `14dp`.
- **Elevation**:
  - No drop shadow lines. Light mode uses soft multi-radius ambient tint (`elevation = 0.dp`, background `#FFFFFF` on `#F2F2F7` grouped canvas).
  - Dark mode uses layered surface luminances (`#1C1C1E` on `#000000`).
- **Surface (translucent glass)**: the card has no fill colour of its own — base is translucent (`0.74` alpha light / `0.66` dark, easing to `0.46` / `0.44` at the bottom) so the page shows through and the card reads as the same material as the app behind it. **No circles, no blooms, no interior wash**: the only decoration is a very soft radial light along the inside of the border — four concentric strokes with alpha falling `1 → 0.55 → 0.26 → 0.10`, brightest at the top where light lands — that dissolves into the translucent base, plus the 1dp edge light sealing the silhouette.
- **Variants**:
  1. `GroupedCard`: Inset rounded container containing multiple preference/settings rows separated by hairline insets.
  2. `MetricCard`: Large display number (32sp Bold), small label (12sp Footnote), subtle trend badge.
  3. `InteractiveCard`: Scales down to `0.98f` when pressed, triggering ripple-less visual highlight.

### 5.3 Inputs (`IOSTextField`, `IOSSearchBar`)

```
             IOS SEARCH BAR (Apple Music Style)
┌────────────────────────────────────────────────────────┐
│  🔍  Search vocabulary, lessons, grammar...       ⓧ   │
└────────────────────────────────────────────────────────┘
Height: 44dp | CornerRadius: 12dp
Background: FillTertiary (Gray 6 alpha)
Indicator: No Material Underline
Cancel Action: Slides in smoothly when active
```

- **Visual Architecture**: Soft `#E5E5EA` (Light) or `#1C1C1E` (Dark) background pill. Zero underline indicator.
- **Search Behavior**: Left magnifying glass icon with muted grey tint; right tap-to-clear circle `(x)` icon when non-empty.
- **Focus Transition**: Smooth `150ms` spring animation; placeholder text subtly shifts.

### 5.4 Floating Navigation Bar (`IOSBottomBar`)

```
             FLOATING DOCKED PILL (Apple Music / Things 3)
         ┌──────────────────────────────────────────────┐
         │   🏠 Home   📖 Learn   🎴 Vocab   ⚙️ Settings │
         └──────────────────────────────────────────────┘
Height: 64dp | Floating Margin: 20dp horizontal, 16dp bottom
Background: Frosted Surface with 85% alpha + 1dp hairline border
Active Indicator: Animated sliding pill background
```

- **Structure**: Floating island detached from the screen edges (not a full-bleed block).
- **Haptic Spring Interaction**: Tab change triggers instant subtle haptic bump. Icon scales up to `1.15f` and settles back to `1.0f` on selection.

### 5.5 Lists & Grouped Settings (Apple Settings Pattern)

- **Layout Structure**: Inset grouped layout (`horizontalPadding = 20.dp`).
- **Row Anatomy**:
  - Leading: Optional colored squircle icon container (`30dp × 30dp`, `RoundedCornerShape(12.dp)` — curvature matched to the 28dp cards).
  - Center: Label (17sp Regular) and optional secondary value (17sp Secondary).
  - Trailing: Subtle disclosure chevron (`Icons.Default.ChevronRight`, muted alpha) or iOS-style Toggle Switch.
- **Separators**: Hairline divider begins indented past the leading icon (`insetStart = 62.dp` = 20 gutter + 30 icon + 12 gap).

---

## 6. Motion Design & Transition Physics

Motion in this system is driven by **Hooke's Law of Springs** rather than duration-based ease-in-out curves.

```kotlin
// Canonical iOS Spring Specification
val IOSSpringSpec = spring<Float>(
    dampingRatio = Spring.DampingRatioMediumBouncy, // 0.75f - lively response
    stiffness = Spring.StiffnessMediumLow           // 400f - natural organic weight
)

// Snappy Sheet / Transition Spring
val IOSSheetSpringSpec = spring<IntOffset>(
    dampingRatio = 0.85f,
    stiffness = Spring.StiffnessMedium
)
```

### Motion Types
1. **Interactive Touch Compress**: Pressdown transforms `scale(0.97f)` in ~100ms; release rebounds with `MediumBouncy` spring.
2. **Sheet Presentation**: Slides from bottom with simultaneous slight scale down of presenting screen (`scale = 0.96f`, `cornerRadius = 24.dp`), mimicking iOS 16 page-sheet modals.
3. **Tab Switch**: Tab content fades crosswise (`fadeIn(150ms)` with `slideInHorizontally(200ms)`).

---

## 7. Component Packaging Architecture

To guarantee modularity, maintainability, and clean separation of concerns, the UI layer is organized as follows:

```
ui/
 ├── tokens/                  # Single source of truth for raw design values
 │    ├── Color.kt            # Light/Dark tokens, palette definitions, semantic tints
 │    ├── Spacing.kt          # 8pt scale values, standard paddings, radii constants
 │    └── Typography.kt       # TextStyle definitions, font weight mappings, line heights
 │
 ├── theme/                   # Compose theme integration
 │    ├── IOSTheme.kt         # CompositionLocal providers for Colors, Spacing, Typography
 │    └── ThemeExtensions.kt  # Helper modifiers (pressClickEffect, frostedBlur)
 │
 ├── components/              # Atomic & Molecule iOS components
 │    ├── IOSButton.kt        # Primary, secondary, ghost, and pill buttons
 │    ├── IOSCard.kt          # Standard, grouped, and metric card surfaces
 │    ├── IOSBottomBar.kt     # Floating frosted tab navigation island
 │    ├── IOSSearchBar.kt     # Apple-style search input with animated cancel
 │    ├── IOSTextField.kt     # Clean iOS text input with clear button
 │    └── IOSGroupedList.kt   # Apple Settings-style grouped preference rows
 │
 ├── navigation/              # Screen navigation, backstack orchestration, transitions
 │    └── DeutschFlowNav.kt   # Host, graph declarations, custom animated composables
 │
 └── screens/                 # Template & feature-level screen assemblies
      ├── HomeScreen.kt       # Dashboard assembling IOSCards, metrics, and progress
      ├── LessonsScreen.kt    # Inset grouped lists of syllabus units
      ├── VocabScreen.kt      # Flashcard queue and search integration
      └── SettingsScreen.kt   # Inset grouped settings sections
```

### Folder Responsibilities
- **`tokens/`**: Contains raw immutable data classes and values. Zero dependencies on feature screens.
- **`theme/`**: Exposes `LocalIOSColors`, `LocalIOSSpacing`, and `LocalIOSTypography`. Controls theme resolution (System/Light/Dark).
- **`components/`**: Reusable standalone widgets. Every component must feature `@Preview` for Light and Dark modes.
- **`navigation/`**: Manages routes and screen transitions.
- **`screens/`**: Feature modules consuming components.

---

## 8. UX Constraints & Accessibility Rules

| Constraint | Rule | Rationale |
| :--- | :--- | :--- |
| **Minimum Touch Target** | **44dp × 44dp** | Avoid touch target misses; complies with Apple HIG & WCAG. |
| **Maximum Nesting Depth** | **2 Levels** | Avoid cards inside cards inside cards. Use white space to group. |
| **Primary Card Radius** | **20dp / 24dp** | Gives modern, soft, friendly, non-aggressive visual edges. |
| **Press Scale Compression**| **0.96f – 0.98f** | Provides instant physical reassurance that a click registered. |
| **Screen Edge Gutter** | **20dp** | Generous breathing room; prevents visual claustrophobia. |
| **Motion Duration Cap** | **350ms max** | Animations must feel instant, snappy, and never sluggish. |
| **Zero Pure Shadows** | **No harsh drops** | Rely on contrasting grouped background surfaces or subtle alpha. |

---

## 9. Implementation Roadmap

**Status: ✅ done (P1, shipped 2026-10-09).** The items below were the plan; what actually
shipped differs slightly, so the table underneath is the source of truth.

| Planned | Shipped as |
|---|---|
| `tokens/Color.kt`, `Spacing.kt`, `Typography.kt` | ✅ same paths |
| `components/IOSButton.kt` | ✅ |
| `components/IOSCard.kt` | ✅ |
| `components/IOSBottomBar.kt` | → became `ui/glass/f/FloatingTabBar.kt` + `ui/navigation/GlassTabBar.kt` (P2) |
| `components/IOSSearchBar.kt` | ✅ |
| — | ➕ additionally shipped: `IOSSwitch`, `IOSGroupedList`, `IOSAlert`, `Atmosphere`, `Motion`, `QueueActionNotice` |

Phase-by-phase history → [`docs/phases/`](docs/phases/README.md).

### Original plan

1. **Tokens Definition**:
   - `tokens/Color.kt` (iOS semantic neutral and accent tokens)
   - `tokens/Spacing.kt` (8-point scale, corner radii, elevation)
   - `tokens/Typography.kt` (SF Pro-styled text scales)
2. **Core Components**:
   - `components/IOSButton.kt` (Scale bounce, haptic feedback)
   - `components/IOSCard.kt` (Grouped and metric card containers)
   - `components/IOSBottomBar.kt` (Floating frosted bottom island)
   - `components/IOSSearchBar.kt` (Apple Music-style instant search)
