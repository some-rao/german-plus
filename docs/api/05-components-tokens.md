# 05 — Components & Design Tokens

API reference for the iOS/HIG-inspired Jetpack Compose component kit and the design-token layer that drives it. Source root: `app/src/main/java/com/germanflow/app/`.

| File | Lines | Role |
|---|---|---|
| `ui/components/Atmosphere.kt` | 103 | Full-screen pearl/obsidian gradient background painted in one `drawBehind` pass. |
| `ui/components/IOSAlert.kt` | 211 | iOS `UIAlertController` geometry kit: scrim, 270dp card, stacked 44dp actions. |
| `ui/components/IOSButton.kt` | 111 | Canonical action button in five variants with press compression and haptics. |
| `ui/components/IOSCard.kt` | 240 | Translucent "floating glass" card surface, card composable, section headers. |
| `ui/components/IOSGroupedList.kt` | 182 | Apple Settings-style grouped list: group container, surface, rows, dividers. |
| `ui/components/IOSSearchBar.kt` | 172 | Apple Music-style search field with clear button and animated Cancel action. |
| `ui/components/IOSSwitch.kt` | 76 | iOS-style 51×31 toggle with spring thumb travel. |
| `ui/components/Motion.kt` | 60 | Shared press-physics spring, press-scale modifier, haptic tick helpers. |
| `ui/components/QueueActionNotice.kt` | 69 | Transient toast-style notice data class + host above the tab bar. |
| `ui/theme/Theme.kt` | 95 | `GermanFlowTheme`: CompositionLocal token provisioning, Material3 bridge, system-bar icons. |
| `ui/tokens/Color.kt` | 100 | `IOSColors` data class + light/dark instances + `LocalIOSColors`. |
| `ui/tokens/Spacing.kt` | 44 | `IOSSpacing` 8-point scale, corner radii, interaction and border tokens. |
| `ui/tokens/Typography.kt` | 111 | Inter-based editorial type scale (`IOSTypography`) + `LocalIOSTypography`. |

All components read their tokens through the `IOS` accessor object (`IOS.colors`, `IOS.spacing`, `IOS.typography`), so every component is theme-reactive via `LocalIOSColors` / `LocalIOSSpacing` / `LocalIOSTypography`.

## ui/components

### `ui/components/Atmosphere.kt` — full-screen atmospheric background
Paints the app's page background: a pearl-white (light) / obsidian-navy (dark) vertical gradient with soft blue and lavender radial glows plus a diagonal depth layer, replacing the old flat canvas fill. It exists so the liquid-glass chrome (tab bar, cards) has light, colour and shape to refract. Applied both at the shell (filling the system-bar inset strips the NavHost's `safeDrawing` padding leaves bare) and by each screen root; only the screens' copy sits inside the recorded backdrop layer that glass samples. It is a single `drawBehind` pass — no composition, no extra layers, redrawn only on theme change.

#### `@Composable fun Modifier.pearlAtmosphere(): Modifier`
- **Renders:** a five-layer painted background inside the modified node's bounds — base gradient, diagonal depth wash, light-only top bloom, top-right blue glow, bottom-left lavender glow.
- **Behaviour (draw order, literal values):**
  1. Base vertical gradient `baseTop → baseBottom`. Dark: `#0C0F1A → #05060B`. Light: `#FDFDFF → #F1F3FC`.
  2. Diagonal `linearGradient` from `baseTop.copy(alpha = 0.45f)` at `Offset.Zero` to `fade(baseBottom)` at `Offset(w, h)`.
  3. Light mode only: radial bloom circle, centre `(w * 0.5f, -h * 0.05f)`, radius `w * 0.7f`, `Color.White.copy(alpha = 0.65f)` → transparent. Dark mode: `Color.Transparent` (skipped).
  4. Blue ambient glow: radial circle at `(w * 0.92f, h * 0.06f)`, radius `maxOf(w, h) * 0.75f`, `colors.accentBlue` at alpha `0.26f` (dark) / `0.14f` (light) → transparent.
  5. Lavender/indigo glow: radial circle at `(w * 0.06f, h * 0.94f)`, radius `maxOf(w, h) * 0.7f`, `colors.accentIndigo` at alpha `0.24f` (dark) / `0.13f` (light) → transparent.
- **State changes:** recomputes the palette only from `IOS.colors.isDark`, `accentBlue` and `accentIndigo`; the draw itself re-runs only when the node redraws (theme change).
- **Internal helpers:** `fun fade(c: Color) = c.copy(alpha = 0f)` — local, transparent copy of a colour for gradient end stops.

---

### `ui/components/IOSAlert.kt` — iOS system-alert kit
A shared `UIAlertController`-geometry kit: a 270dp card with 14dp corners over a 28% black scrim, stacked full-width 44dp actions separated by 0.5dp hairlines. Every dialog family in the app is built on exactly these primitives so alerts stay consistent. It exposes one constants object plus three composables (`AlertRule`, `AlertAction`, `IOSAlertDialog`) that screens compose together.

#### `object IOSAlertKit`
- **Members (constants):**
  | Val | Value |
  |---|---|
  | `Width` | `270.dp` |
  | `Corner` | `14.dp` |
  | `ActionHeight` | `44.dp` |
  | `ScrimColor` | `Color.Black.copy(alpha = 0.28f)` |

#### `@Composable fun AlertRule(modifier: Modifier = Modifier)`
- **Renders:** a full-width 0.5dp horizontal hairline filled with `IOS.colors.hairline` — 1dp reads too heavy at alert scale.
- **`modifier`:** `Modifier` — layout/positioning; default `Modifier`.
- **Behaviour:** `fillMaxWidth().height(0.5.dp).background(IOS.colors.hairline)`.

#### `@Composable fun AlertAction(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, emphasised: Boolean = false, destructive: Boolean = false, enabled: Boolean = true)`
- **Renders:** a full-width, 44dp-tall centred text row — an iOS alert button. `emphasised` renders `FontWeight.SemiBold`; `destructive` renders `IOS.colors.accentDestructive` text (never a filled red button, per iOS).
- **`label`:** `String` — button caption, centred (`TextAlign.Center`), `IOS.typography.body` style.
- **`onClick`:** `() -> Unit` — invoked on tap after the haptic `tick()`.
- **`modifier`:** `Modifier` — default `Modifier`.
- **`emphasised`:** `Boolean = false` — bold + `accentBlue` colour when not destructive.
- **`destructive`:** `Boolean = false` — red text; press wash also uses `accentDestructive`.
- **`enabled`:** `Boolean = true` — when `false` the row is `alpha(0.4f)`, colour `textSecondary`, and `clickable` is disabled.
- **Behaviour:** no ripple (`indication = null`); press shows an animated background wash — `animateFloatAsState` to `0.08f` while pressed, `0f` otherwise, spec `spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)`, label `"alertActionWash"`. Text colour precedence: `!enabled → textSecondary`, `destructive → accentDestructive`, `emphasised → accentBlue`, else `textPrimary`. Clip is `RoundedCornerShape(0.dp)` (square, since rows are separated by hairlines). Note: `pressed` is set to `true` on click and never reset in this file, so the wash latches for the lifetime of the composable.

#### `@Composable fun IOSAlertDialog(onDismiss: () -> Unit, modifier: Modifier = Modifier, title: String? = null, message: String? = null, actions: @Composable () -> Unit = {})`
- **Renders:** a full-screen 28% black scrim with a centred alert card — optional `title` (`IOS.typography.headline`, `textPrimary`, centred), optional `message` (`IOS.typography.subheadline`, `textSecondary`, centred), then an `AlertRule()` and the `actions` slot.
- **`onDismiss`:** `() -> Unit` — fired only by tapping the scrim.
- **`modifier`:** `Modifier` — default `Modifier`; applied to the root `Box` (which is `fillMaxSize()`).
- **`title` / `message`:** `String? = null` — rendered only when non-null; body padded `spacing.md` horizontally and vertically with `Arrangement.spacedBy(spacing.xxs)` between them.
- **`actions`:** `@Composable () -> Unit = {}` — the stacked action column (typically `AlertAction`s).
- **Behaviour:** card is `widthIn(max = IOSAlertKit.Width)` (270dp), clipped to `RoundedCornerShape(IOSAlertKit.Corner)` (14dp), background `Color(0xFF2C2C2E).copy(alpha = 0.97f)` in dark or `Color.White.copy(alpha = 0.97f)` in light. Entering scale via `animateFloatAsState(targetValue = 1f, animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow), label = "alertEnter")` applied as `graphicsLayer { scaleX = scaleY = scale }` — documented intent is the iOS 1.1 → 1.0 alert zoom. Scrim tap dismisses (`clickable` with `indication = null`); a second `clickable(indication = null) { }` on the card **swallows** taps so content never closes the alert accidentally.

---

### `ui/components/IOSButton.kt` — canonical action button
The app's single button primitive (`DESIGN.md §5.1`): a tinted body with press compression, opacity attenuation and a haptic tick, deliberately free of ripples and drop shadows. It owns the variant → colour/shape mapping that every screen's CTAs rely on. Screens use it for all primary/secondary/destructive actions.

#### `enum class IOSButtonVariant { PRIMARY, SECONDARY, GHOST, PILL, DESTRUCTIVE }`

#### `@Composable fun IOSButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, variant: IOSButtonVariant = IOSButtonVariant.PRIMARY, enabled: Boolean = true, tint: Color? = null, height: Dp = IOS.spacing.buttonHeight, leadingIcon: @Composable (RowScope.() -> Unit)? = null)`
- **Renders:** a horizontally centred, vertically centred `Row` of `text` (`IOS.typography.title`, `TextAlign.Center`) with an optional leading icon plus an `spacing.xs` (8dp) spacer.
- **`text`:** `String` — the label.
- **`onClick`:** `() -> Unit` — invoked after `tick()` (haptic); skipped when `enabled = false`.
- **`modifier`:** `Modifier` — default `Modifier`.
- **`variant`:** `IOSButtonVariant = IOSButtonVariant.PRIMARY` — background/content mapping:
  | Variant | Background | Content |
  |---|---|---|
  | `PRIMARY` | `accent` (`tint ?: colors.accentBlue`) | `colors.onAccent` |
  | `PILL` | `accent` | `colors.onAccent` |
  | `SECONDARY` | `accent.copy(alpha = 0.12f)` | `accent` |
  | `GHOST` | `Color.Transparent` | `accent` |
  | `DESTRUCTIVE` | `colors.accentDestructive` | `colors.onAccent` |
- **`enabled`:** `Boolean = true` — `false` forces `alpha 0.40f` and disables the click.
- **`tint`:** `Color? = null` — overrides the accent used for background/content; `null` → `colors.accentBlue` (except `DESTRUCTIVE`, which always uses `accentDestructive`).
- **`height`:** `Dp = IOS.spacing.buttonHeight` (52dp token) — body height.
- **`leadingIcon`:** `@Composable (RowScope.() -> Unit)? = null` — optional slot before the label.
- **Behaviour:** shape is `RoundedCornerShape(spacing.pill)` (999dp) for `PILL`, else `RoundedCornerShape(spacing.radiusMd)` (16dp). `GHOST` additionally gets `Modifier.border(spacing.hairline /* 0.5dp */, colors.hairline, shape)`. Modifier chain: `height → alpha → clip → background → border(ghost) → iosPressScale(scaleDown = 0.96f) → clickable(indication = null) → padding(horizontal = spacing.lg /* 24dp */)`. Opacity: `!enabled → 0.40f`, `pressed → 0.85f`, else `1.0f`. Press compression animates on `IOSSpringSpec`; no ripple, no shadow — pure tint + motion.

---

### `ui/components/IOSCard.kt` — floating glass card surface
Defines the app's grouped-card material: a translucent panel whose only decoration is light hugging its own border (`DESIGN.md §5.2`), plus the `IOSCard` container and `IOSSectionHeader`. It exists because cards must share the page's material rather than carry their own background — sampling the recorded backdrop layer from inside it previously SIGSEGV'd the app, so the surface is deliberately translucency-only (no blur, no bloom, no circles). `IOSGroupedSurface` and essentially every screen's grouped sections build on `floatingGlassCard`.

#### `private val CardRimLayers: List<Triple<Float, Float, Float>>`
- Rim-light stroke table — `Triple(inset dp, stroke dp, alpha scale)`: `(0f, 2f, 1.00f)`, `(1.5f, 3f, 0.55f)`, `(4f, 4f, 0.26f)`, `(7f, 5f, 0.10f)` — four concentric strokes faked as one inward-falling gradient rim.

#### `@Composable fun Modifier.floatingGlassCard(shape: Shape): Modifier`
- **Renders:** the layered glass surface on whatever node it's applied to (see layer stack below). The only light source is a soft radial rim along the inside of the border, brightest at the top.
- **`shape`:** `Shape` — the clip/outlines shape; rounded shapes are required for the rim strokes (falls back to base + edge only for non-rounded shapes).
- **Behaviour (outer → inner):**
  1. `shadow(elevation = 22.dp, shape, clip = false, ambientColor = spotColor = ambientShadow)` — large diffuse ambient float.
  2. `shadow(elevation = 4.dp, shape, clip = false, ambientColor = spotColor = contactShadow)` — tight contact lift.
  3. `clip(shape)`.
  4. `drawBehind` base: vertical gradient `surfaceTop → surfaceBottom` (no fill colour of its own — the page shows through).
  5. `drawBehind` rim: for each `CardRimLayers` entry, a `drawRoundRect` stroke inset from the edge, brush `rimTop.copy(alpha * scale) → rimBottom.copy(alpha * scale)`, corner radius shrunk by the inset (`coerceAtLeast(0f)`), skipped when the inner width/height is ≤ 0.
  6. `border(width = 1.dp, brush = verticalGradient(edgeTop → edgeBottom), shape)` — low-contrast sealing edge.
- **Palette (literal):**
  | Layer | Dark | Light |
  |---|---|---|
  | `surfaceTop` | `#171B29` @ 0.66f | `#FFFFFF` @ 0.74f |
  | `surfaceBottom` | `#0A0D16` @ 0.44f | `#EAF0FF` @ 0.46f |
  | `rimTop` | `#FFFFFF` @ 0.26f | `#FFFFFF` @ 0.90f |
  | `rimBottom` | `#FFFFFF` @ 0.07f | `#FFFFFF` @ 0.30f |
  | `edgeTop` | `#FFFFFF` @ 0.18f | `#FFFFFF` @ 0.88f |
  | `edgeBottom` | `accentIndigo` @ 0.20f | `accentBlue` @ 0.18f |
  | `ambientShadow` | `accentIndigo` @ 0.45f | `#2E4BD8` @ 0.30f |
  | `contactShadow` | `#000000` @ 0.70f | `#1C2650` @ 0.32f |

#### `@Composable fun IOSCard(modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(IOS.spacing.radiusCard), interactive: Boolean = false, onClick: (() -> Unit)? = null, contentPadding: Modifier = Modifier.padding(IOS.spacing.gutter), content: @Composable ColumnScope.() -> Unit)`
- **Renders:** a `Column` on the floating-glass surface containing only the caller's content; screens compose content and never the surface.
- **`modifier`:** `Modifier = Modifier` — outer layout; the press-scale (if any) is applied outermost so the shadows squash with the card.
- **`shape`:** `Shape = RoundedCornerShape(IOS.spacing.radiusCard)` — 28dp ultra-rounded squircle.
- **`interactive`:** `Boolean = false` — must be `true` **and** `onClick` non-null for press/click to attach; when interactive a `MutableInteractionSource` is remembered.
- **`onClick`:** `(() -> Unit)? = null` — invoked after `tick()`; `clickable` uses `indication = null` (no ripple).
- **`contentPadding`:** `Modifier = Modifier.padding(IOS.spacing.gutter)` — applied to the `Column` after the surface modifiers; the default pads content by the 20dp gutter.
- **`content`:** `@Composable ColumnScope.() -> Unit` — required card body.
- **Behaviour:** modifier order is `modifier → iosPressScale(interactionSource, scaleDown = 0.98f)` (interactive only) `→ floatingGlassCard(shape) → clickable(indication = null, { tick(); onClick() })` (interactive + non-null `onClick` only) `→ contentPadding`.

#### `@Composable fun IOSSectionHeader(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null)`
- **Renders:** an uppercase editorial group label — `text.uppercase()` in `IOS.typography.tinyLabel` (11sp Bold, 0.2sp tracking) coloured `textSecondary`, with an optional 14dp leading `Icon` tinted `textSecondary`, `contentDescription = null`.
- **`text`:** `String` — uppercased before display.
- **`modifier`:** `Modifier = Modifier` — applied to the `Row`, which pads `horizontal = IOS.spacing.gutter`, `vertical = IOS.spacing.xs`.
- **`icon`:** `ImageVector? = null` — glyphs are muted to the same secondary tone; gap between icon and text is `Arrangement.spacedBy(IOS.spacing.xxs)` (4dp).
- **Behaviour:** purely static — no press, no animation.

---

### `ui/components/IOSGroupedList.kt` — Apple Settings-style grouped list
Implements the `DESIGN.md §5.5` grouped-list pattern: inset group with 20dp gutters, rows with optional coloured squircle icon, label + trailing value/chevron, hairlines indented past the leading icon; nesting depth caps at 2 (cards never contain cards). It is the workhorse container for settings, profile, and any label/value screen.

#### `@Composable fun IOSGroupedList(modifier: Modifier = Modifier, header: String? = null, footer: String? = null, content: @Composable () -> Unit)`
- **Renders:** optional `IOSSectionHeader(header, modifier)` above, the `content` inside a `Column` padded `horizontal = IOS.spacing.gutter`, optional `footer` `Text` below (`IOS.typography.footnote`, `textSecondary`, padding `horizontal = gutter`, `vertical = xs`).
- **`modifier`:** `Modifier = Modifier` — passed to `IOSSectionHeader` **and** applied to the content `Column`.
- **`header` / `footer`:** `String? = null` — rendered only when non-null.
- **`content`:** `@Composable () -> Unit` — typically an `IOSGroupedSurface` with `IOSRow`s.

#### `@Composable fun IOSGroupedSurface(modifier: Modifier = Modifier, content: @Composable () -> Unit)`
- **Renders:** the group plate itself — a full-width `Column` on `floatingGlassCard(RoundedCornerShape(IOS.spacing.radiusCard))`, so rows share the card material and are corner-clipped by the 28dp shape.
- **`modifier`:** `Modifier = Modifier` — default `Modifier`, applied with `fillMaxWidth()`.
- **`content`:** `@Composable () -> Unit` — the rows; separators are supplied with `IOSRowDivider`.

#### `@Composable fun IOSRow(label: String, modifier: Modifier = Modifier, value: String? = null, icon: ImageVector? = null, iconTint: Color? = null, showChevron: Boolean = true, onClick: (() -> Unit)? = null)`
- **Renders:** one preference row — optional 30dp squircle icon tile, a weighted `label` (`IOS.typography.body`, `textPrimary`, `maxLines = 2`, ellipsised), optional trailing `value` (`IOS.typography.body`, `textSecondary`, single line), and an 18dp `Icons.Rounded.ChevronRight` in `textTertiary`.
- **`label`:** `String` — primary text, `Modifier.weight(1f)`.
- **`modifier`:** `Modifier = Modifier` — default `Modifier`.
- **`value`:** `String? = null` — trailing secondary text when present.
- **`icon`:** `ImageVector? = null` — when present, drawn at 17dp inside a 30dp box clipped to `RoundedCornerShape(spacing.radiusSm)` (12dp) with background `(iconTint ?: colors.accentBlue).copy(alpha = 0.15f)`; followed by `Spacer(Modifier.width(spacing.sm))` (12dp).
- **`iconTint`:** `Color? = null` — tints both tile background and glyph; defaults to `colors.accentBlue`.
- **`showChevron`:** `Boolean = true` — chevron only renders when `showChevron && onClick != null`.
- **`onClick`:** `(() -> Unit)? = null` — when non-null the row becomes `clickable(indication = null)` firing `tick()` then `onClick`.
- **Behaviour:** the row is `fillMaxWidth().heightIn(min = spacing.minTouchTarget /* 44dp */)` with `padding(horizontal = spacing.gutter /* 20dp */)`, centred vertically — no ripple, no press scale, no animation.

#### `@Composable fun IOSRowDivider(modifier: Modifier = Modifier, insetStart: Dp = IOS.spacing.gutter + 42.dp)`
- **Renders:** a 0.5dp `IOS.colors.hairline` separator indented past the leading icon (gutter 20 + icon 30 + gap 12 = 62dp default).
- **`modifier`:** `Modifier = Modifier` — default `Modifier`.
- **`insetStart`:** `Dp = IOS.spacing.gutter + 42.dp` — start padding of the hairline.
- **Behaviour:** `fillMaxWidth().padding(start = insetStart).height(0.5.dp).background(IOS.colors.hairline)`.

---

### `ui/components/IOSSearchBar.kt` — Apple Music-style search field
A 44dp search bar with magnifier leading icon, circular clear button when non-empty, and an animated Cancel action that slides in when the field becomes active (`DESIGN.md §5.3`). No underline and no Material decoration box. Used by every searchable screen (deck browsing, vocabulary search).

#### `@Composable fun IOSSearchBar(query: String, onQueryChange: (String) -> Unit, modifier: Modifier = Modifier, placeholder: String = "Search", onCancel: (() -> Unit)? = null, trailing: @Composable RowScope.() -> Unit = {})`
- **Renders:** a horizontally padded `Row` containing the field, the `trailing` slot, and the conditional Cancel action. Inside the field: a 20dp `Icons.Rounded.Search` icon tinted `textSecondary`, the `BasicTextField`, then a 22dp circular clear button (`Icons.Rounded.Close`, 13dp, `contentDescription = "Clear search"`, tint `colors.canvas`, background `colors.textTertiary.copy(alpha = 0.35f)`) shown only when `query.isNotEmpty()`.
- **`query`:** `String` — controlled text value; emptiness drives placeholder and clear-button visibility.
- **`onQueryChange`:** `(String) -> Unit` — text changes and the clear button's `onQueryChange("")`.
- **`modifier`:** `Modifier = Modifier` — applied to the root `Row`, which is `fillMaxWidth().padding(horizontal = spacing.gutter)`.
- **`placeholder`:** `String = "Search"` — drawn as overlay `Text` (`IOS.typography.body`, `textTertiary`) while `query` is empty.
- **`onCancel`:** `(() -> Unit)? = null` — enables the Cancel action; Cancel clears focus, sets `focused = false`, calls `onQueryChange("")` then `onCancel?.invoke()`.
- **`trailing`:** `@Composable RowScope.() -> Unit = {}` — slot between field and Cancel.
- **Behaviour:** the field row is `weight(1f).height(spacing.searchBarHeight /* 44dp */)`, clipped to `RoundedCornerShape(spacing.radiusSm)` (12dp), filled `colors.fillTertiary`, padded `horizontal = spacing.sm`. Text: `singleLine`, `IOS.typography.body.copy(color = colors.textPrimary)`, cursor `SolidColor(colors.accentBlue)`, `KeyboardOptions(imeAction = ImeAction.Search)` with `KeyboardActions(onSearch = { focusManager.clearFocus() })`, inner clip `RoundedCornerShape(spacing.radiusXs)` (8dp). Local `focused: Boolean` is set by a `clickable(indication = null)` on the text field. Animations (all `tween`): clear button `fadeIn(tween(120))` / `fadeOut(tween(120))`; Cancel `fadeIn(tween(150)) + slideInHorizontally(tween(200)) { it }` enter, `fadeOut(tween(150)) + slideOutHorizontally(tween(200)) { it }` exit, visible when `focused && onCancel != null`. Cancel is `Text("Cancel", IOS.typography.body, colors.accentBlue, TextAlign.End)` with `padding(start = spacing.sm)`, clipped to `RoundedCornerShape(spacing.radiusXs)`, `indication = null`.

---

### `ui/components/IOSSwitch.kt` — iOS-style toggle
A faithful iOS switch: 51×31dp track, 27dp thumb, spring travel, tint-driven on/off colour. Used wherever boolean settings appear (grouped list rows, practice options).

#### `@Composable fun IOSSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true)`
- **Renders:** a `51.dp × 31.dp` rounded track (`RoundedCornerShape(trackHeight / 2)`) holding a `27.dp` circular thumb aligned `CenterStart`. Track background: `colors.accentPrimary` when checked, `colors.fillTertiary` when off. Thumb background: `colors.cardElevated`.
- **`checked`:** `Boolean` — current state; drives track colour and thumb target.
- **`onCheckedChange`:** `(Boolean) -> Unit` — called with `!checked` after `tick()` on tap.
- **`modifier`:** `Modifier = Modifier` — default `Modifier`.
- **`enabled`:** `Boolean = true` — when `false`, `graphicsLayer { alpha = 0.4f }` and the `clickable(indication = null)` is disabled (otherwise alpha `1f`).
- **Behaviour:** thumb offset animates via `animateDpAsState(targetValue = if (checked) trackWidth - thumbSize - 2.dp else 2.dp /* 22.dp ↔ 2.dp */, animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium), label = "switchThumb")`. No ripple, no haptic of its own beyond the shared `tick()`.

---

### `ui/components/Motion.kt` — shared press physics and haptics
The canonical iOS motion/haptics module (`DESIGN.md §6`): one spring spec for all press compression, one modifier that applies it, and two remembered haptic callbacks. Every interactive component in the kit (`IOSButton`, `IOSCard`, `IOSRow`, `AlertAction`, `IOSSwitch`) depends on it.

#### `val IOSSpringSpec: SpringSpec<Float> = spring<Float>(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)`
- **Use:** rebound spec for all press scales — touch down compresses, release rebounds lively (~350ms cap, never sluggish).

#### `@Composable fun rememberTick(): () -> Unit`
- **Returns:** a callback firing `LocalHapticFeedback.current.performHapticFeedback(HapticFeedbackType.TextHandleMove)` — a light tick for ordinary taps. Remembered outside composition because haptics APIs are main-thread-only and not composable-reentrant; invoke inside click handlers.

#### `@Composable fun Modifier.iosPressScale(interactionSource: InteractionSource, scaleDown: Float = 0.97f): Modifier`
- **Renders:** `graphicsLayer { scaleX = scale; scaleY = scale }` where scale animates `1f ↔ scaleDown` with `IOSSpringSpec` (`animateFloatAsState`, label `"iosPressScale"`), driven by `interactionSource.collectIsPressedAsState()`.
- **`interactionSource`:** `InteractionSource` — press state source (usually a remembered `MutableInteractionSource` shared with the `clickable`).
- **`scaleDown`:** `Float = 0.97f` — compression amount; `IOSButton` passes `0.96f`, `IOSCard` passes `0.98f`.
- **Marked:** `@Composable` Modifier extension (non-suspend).

#### `@Composable fun rememberImpact(): () -> Unit`
- **Returns:** a callback firing `performHapticFeedback(HapticFeedbackType.LongPress)` — one-shot heavier haptic for milestones (exam passed, badge earned).

---

### `ui/components/QueueActionNotice.kt` — transient queue-action toast
A data class + host for the short-lived confirmations that appear above the tab bar ("Added to deck", "+10 XP", "Streak saved"). The unique `id` lets a repeated action restart the animation (`AnimatedContent` keys on it), and the notice doubles as an accessibility announcement.

#### `data class QueueActionNotice(val id: Int, val message: String)`
- **`id`:** `Int` — identity used as the `AnimatedContent` `contentKey`; increment per occurrence to re-trigger the transition.
- **`message`:** `String` — the toast copy.

#### `@Composable fun QueueActionNoticeHost(notice: QueueActionNotice?, modifier: Modifier = Modifier)`
- **Renders:** a compact Spotify-style near-black plate — `Text(current.message, color = Color(0xFFECECEC), fontSize = 14.sp)` on `background(Color(0xFF282828))`, clipped to `RoundedCornerShape(5.dp)`, `shadow(4.dp, RoundedCornerShape(5.dp))`, padded `horizontal = 48.dp` (outer) / `horizontal = 16.dp, vertical = 12.dp` (inner).
- **`notice`:** `QueueActionNotice?` — `null` renders nothing (exit transition plays).
- **`modifier`:** `Modifier = Modifier` — applied to the `AnimatedContent`.
- **Behaviour:** `AnimatedContent(targetState = notice, label = "queueActionNotice", contentKey = { it?.id })` with `transitionSpec = (slideInVertically { it / 2 } + fadeIn()).togetherWith(slideOutVertically { -it / 2 } + fadeOut())` — slides+fades up into place.
- **Accessibility semantics:** `semantics { liveRegion = LiveRegionMode.Polite }` — announced once without interrupting current speech.

## ui/theme

### `ui/theme/Theme.kt` — token provisioning and theme root
Owns the app's theme entry point: it exposes the DESIGN.md tokens through `staticCompositionLocalOf`s, builds a minimal Material3 colour scheme as a bridge for framework widgets, and syncs system-bar icon contrast with the in-app theme. Every component in `ui/components` reads tokens via the `IOS` object defined here.

#### `object IOS`
- **`val colors: IOSColors` with `@Composable get() = LocalIOSColors.current`**
- **`val spacing: IOSSpacing` with `@Composable get() = LocalIOSSpacing.current`**
- **`val typography: IOSTypography` with `@Composable get() = LocalIOSTypography.current`**
- Composable getters — the sanctioned read path; brand styling must never come from `MaterialTheme.colorScheme`.

#### `@Composable fun GermanFlowTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit)`
- **`darkTheme`:** `Boolean = isSystemInDarkTheme()` — selects `DarkIOSColors` vs `LightIOSColors`.
- **`content`:** `@Composable () -> Unit` — the app tree.
- **Colour-scheme construction:** `val colors = if (darkTheme) DarkIOSColors else LightIOSColors`. A minimal Material3 bridge (`darkColorScheme(...)` / `lightColorScheme(...)` with identical field mapping) is built **only** for framework widgets that read `MaterialTheme` directly (tooltips etc.): `background = colors.canvas`, `onBackground = colors.textPrimary`, `surface = colors.cardGrouped`, `onSurface = colors.textPrimary`, `primary = colors.accentBlue`, `onPrimary = colors.onAccent`, `error = colors.accentDestructive`.
- **Wiring:** `CompositionLocalProvider(LocalIOSColors provides colors, LocalIOSTypography provides IOSTypography(), LocalIOSSpacing provides IOSSpacing()) { SystemBarIcons(dark = darkTheme); MaterialTheme(colorScheme = materialScheme, content = content) }` — typography and spacing are fresh default instances each time (they have no dark variant); dark/light switching is purely the `colors` swap.

#### `@Composable private fun SystemBarIcons(dark: Boolean)` *(internal helper)*
- **Side effect:** in a `SideEffect` (skipped when `view.isInEditMode`), resolves `(view.context as? Activity)?.window` and sets `WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !dark` and `isAppearanceLightNavigationBars = !dark` — status/nav bar icon contrast follows the **in-app** theme, not the system setting (an OLED-black app under a light system theme still shows white bar icons).

## ui/tokens

### `ui/tokens/Color.kt` — colour tokens
Declares the monolithic `IOSColors` data class (one neutral canvas + one semantic accent set — no tonal palettes, no Material primary/secondary clutter) and its light/dark instances. Text tokens are deliberately **opaque, not alpha-blended**, measured against the lightest surface each can rest on (card glass ≈ `#EEF1FA`, canvas ≈ `#FDFDFF`), because alpha grays composited over the tinted glass fell to ~1.9:1 (light) and ~2.3:1 (dark).

#### `data class IOSColors(canvas, cardGrouped, cardElevated, hairline, fillTertiary, textPrimary, textSecondary, textTertiary, accentPrimary, accentBlue, accentIndigo, accentAmber, accentDestructive, onAccent, isDark)` — all `Color` except `isDark: Boolean`.

| Token | Light | Dark | Role |
|---|---|---|---|
| `canvas` | `#FFFFFFFF` | `#FF000000` | Page base (pure white / OLED black) |
| `cardGrouped` | `#FFF2F2F7` | `#FF1C1C1E` | Grouped/inset list plate |
| `cardElevated` | `#FFFFFFFF` | `#FF2C2C2E` | Elevated surface (switch thumb, raised cards) |
| `hairline` | `#0F000000` (`Color.Black.copy(alpha = 0.06f)`) | `#1AFFFFFF` (`Color.White.copy(alpha = 0.10f)`) | 0.5dp separators and borders |
| `fillTertiary` | `#0D000000` (`Color.Black.copy(alpha = 0.05f)`) | `#14FFFFFF` (`Color.White.copy(alpha = 0.08f)`) | Control fills (search field, switch off-track) |
| `textPrimary` | `#FF000000` | `#FFFFFFFF` | Body/labels — ≈19:1 light, 18:1 dark (AAA) |
| `textSecondary` | `#FF5B6070` | `#FFA7ACC2` | Secondary copy — ≈5.6:1 / ≈6.0:1 (AA body) |
| `textTertiary` | `#FF7C8195` | `#FF858B9E` | Captions/placeholders — ≈3.4:1 / ≈4.0:1 |
| `accentPrimary` | `#FF007A5A` | `#FF30D158` | Success, streak, active roadmap |
| `accentBlue` | `#FF007AFF` | `#FF0A84FF` | Primary actions, links, focus |
| `accentIndigo` | `#FF5856D6` | `#FF5E5CE6` | Grammar / conceptual badges |
| `accentAmber` | `#FFB25207` | `#FFFF9F0A` | Milestones, streak warnings (light value is burnt amber for AA on white; `#FF9500` was 2.1:1) |
| `accentDestructive` | `#FFFF3B30` | `#FFFF453A` | Errors, deletion |
| `onAccent` | `#FFFFFFFF` | `#FFFFFFFF` | Content drawn on an accent fill |
| `isDark` | `false` | `true` | Theme discriminator used by surfaces/atmosphere |

- **`val LightIOSColors = IOSColors(...)`** — light instance (pearl atmosphere + frosted glass cards).
- **`val DarkIOSColors = IOSColors(...)`** — dark instance (obsidian atmosphere + charcoal glass cards).
- **`val LocalIOSColors = staticCompositionLocalOf { LightIOSColors }`** — `@Composable` access point; default is the light set.

### `ui/tokens/Spacing.kt` — spacing, radii and interaction tokens
`DESIGN.md §4` 8-point spatial rhythm with 4dp micro-adjustments; generous white space is an intentional design element. All values are constructor defaults on `data class IOSSpacing`, so `IOSSpacing()` yields the table below.

| Token | Dp |
|---|---|
| `xxs` | `4.dp` |
| `xs` | `8.dp` |
| `sm` | `12.dp` |
| `md` | `16.dp` |
| `gutter` | `20.dp` |
| `lg` | `24.dp` |
| `xl` | `32.dp` |
| `xxl` | `48.dp` |
| `hero` | `64.dp` |
| `radiusXs` | `8.dp` |
| `radiusSm` | `12.dp` |
| `radiusMd` | `16.dp` |
| `radiusLg` | `20.dp` |
| `radiusXl` | `24.dp` |
| `radiusCard` | `28.dp` |
| `pill` | `999.dp` |
| `minTouchTarget` | `44.dp` |
| `buttonHeight` | `52.dp` |
| `searchBarHeight` | `44.dp` |
| `hairline` | `0.5.dp` |
| `borderThin` | `1.dp` |

Roles: `gutter` = screen outer margin (Apple standard); `radiusCard` = floating glass cards (24–36px ultra-round); `minTouchTarget`/`buttonHeight`/`searchBarHeight` = Apple HIG interaction sizes; `hairline`/`borderThin` = borders — hairlines, never 1dp solid lines.

- **`val DefaultIOSSpacing = IOSSpacing()`**
- **`val LocalIOSSpacing = staticCompositionLocalOf { DefaultIOSSpacing }`**

### `ui/tokens/Typography.kt` — editorial type scale
`DESIGN.md §3`: an SF-Pro-equivalent scale rendered with Inter (SIL OFL), the standard free SF substitute, loaded as a single variable font (`R.font.inter_variable`) with weights synthesized at the exact `FontVariation` axis value so 400/500/600/700/800 are true weights. Tight line heights and dynamic tracking (negative letter spacing at large sizes) make headlines read as one calm unit. Every style uses `fontFamily = InterFontFamily`.

| Style | FontSize | FontWeight | LineHeight |
|---|---|---|---|
| `displayLarge` | `34.sp` | `FontWeight.Bold` (700) | `41.sp` |
| `displayMedium` | `28.sp` | `FontWeight.Bold` (700) | `34.sp` |
| `headline` | `20.sp` | `FontWeight.SemiBold` (600) | `25.sp` |
| `title` | `17.sp` | `FontWeight.SemiBold` (600) | `22.sp` |
| `body` | `17.sp` | `FontWeight.Normal` (400) | `22.sp` |
| `callout` | `15.sp` | `FontWeight.Medium` (500) | `20.sp` |
| `subheadline` | `15.sp` | `FontWeight.Normal` (400) | `20.sp` |
| `footnote` | `13.sp` | `FontWeight.Medium` (500) | `18.sp` |
| `caption` | `12.sp` | `FontWeight.Normal` (400) | `16.sp` |
| `tinyLabel` | `11.sp` | `FontWeight.Bold` (700) | `13.sp` |

Letter spacing (exact, applied per style): `displayLarge = (-0.4).sp`, `displayMedium = (-0.3).sp`, `headline = (-0.2).sp`, `title = (-0.1).sp`, `body` unset, `callout = (-0.1).sp`, `subheadline` unset, `footnote` unset, `caption = 0.1.sp`, `tinyLabel = 0.2.sp`.

- **`data class IOSTypography(...)`** — all eleven styles are constructor defaults (values above), so `IOSTypography()` yields the full scale.
- **`val DefaultIOSTypography = IOSTypography()`**
- **`val LocalIOSTypography = staticCompositionLocalOf { DefaultIOSTypography }`**
- **Internal helpers:** `@OptIn(ExperimentalTextApi::class) private fun interWeight(weight: Int) = Font(R.font.inter_variable, weight = FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))` — builds one variable-font `Font` at the given weight.
- **`val InterFontFamily = FontFamily(interWeight(400), interWeight(500), interWeight(600), interWeight(700), interWeight(800))`** — shared family for every style.
