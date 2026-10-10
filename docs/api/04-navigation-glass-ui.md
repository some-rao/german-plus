# 04 — Navigation & Glass UI

| File | Lines | Role |
|---|---|---|
| `ui/glass/f/GlassSpring.kt` | 15 | Shared spring constant for the floating-bar chrome (pill/icon selection motion) |
| `ui/glass/f/GlassSelectionPill.kt` | 602 | Selection-pill physics engine (`GlassPillMotion`) + the lifted glass-lens and flat-pill renderers |
| `ui/glass/f/FloatingTabBar.kt` | 1330 | Vendored+modified floating tab bar (inline/expanded states, shared transitions, pill placement, drag) |
| `ui/navigation/Routes.kt` | 31 | Route constants, nav-argument names, tab↔route mapping |
| `ui/navigation/NavSignals.kt` | 10 | One-shot boolean signal for tab-to-tab intent (Home → Vocab review session) |
| `ui/navigation/GermanFlowApp.kt` | 207 | App root: DI/backdrop/overscroll providers, NavHost with all destinations, tab-bar overlay |
| `ui/navigation/GlassTabBar.kt` | 230 | The app's actual floating glass bottom bar (5 circular icon tabs, selected one expands to a labelled capsule) |

## ui/glass/f

Source root: `app/src/main/java/com/germanflow/app/ui/glass/f/`. `FloatingTabBar.kt` + `GlassSelectionPill.kt` are a vendored/modified port of *FloatingTabBar v1.0.1 by Elyes Mansour* (Apache-2.0, https://github.com/elyesmansour/compose-floating-tab-bar) with the selection-pill motion ported from *liquid_glass_easy* 4.3.4 (Ahmed Gamil, MIT). The package is currently unused by the navigation shell (`ui/navigation/GlassTabBar.kt` is the bar the app actually mounts); it is the full-featured glass bar kept for the expanded/lens treatment.

### `ui/glass/f/GlassSpring.kt` — one shared spring for the floating-bar chrome
A single file holding one spring constant used for the "chrome" motion of the floating bars (selection/indicator movement). The doc comment explains it is deliberately slightly under-damped (one soft overshoot, settles in ~⅓ s) so the selection pill feels liquid rather than like a sliding rectangle.

#### `internal val GlassSpring: Spring<Float>` — the shared chrome spring
Created as `spring<Float>(dampingRatio = 0.72f, stiffness = 320f)`.

| Property | Value |
|---|---|
| `dampingRatio` | `0.72f` (under-damped → one overshoot) |
| `stiffness` | `320f` |

- **Consumed by:** `FloatingTabBar.kt` → `ExpandedTabs` uses it as `selectionSpec` for the selected-tab icon scale (`animateFloatAsState(target = if (isSelected) 1.08f else 1f, animationSpec = GlassSpring, label = "glassTabScale")`). It is swapped for `snap()` when `reduceAnimation` is true (currently hard-coded `false`). Nothing else in the app references it.

### `ui/glass/f/GlassSelectionPill.kt` — selection pill: motion model + renderers
Owns the physics of the expanded bar's selection pill and the two draw paths it can take. `GlassPillMotion` is a frame-driven custom spring simulation (not Compose `AnimationSpec`) that publishes `position`/`liftX`/`liftY`/`material`/`deviation`/`glassPresence` state; the bar positions a `FlatSelectionPill` (plain fill) or a `GlassSelectionPill` (refracting lens) from that state each frame. Only `ui/glass/f` (i.e. `FloatingTabBar.kt`'s `ExpandedTabs`) depends on it.

#### `internal val PILL_GROW_HEIGHT = 9.dp` — how much taller than the bar the pill stands while lifted
| Member | Type | Value | Notes |
|---|---|---|---|
| `PILL_GROW_HEIGHT` | `Dp` | `9.dp` | Added on top of the tab row + content padding when computing the pill's lifted size. |

#### `@Stable internal class GlassPillMotion(scope: CoroutineScope, initialIndex: Int)` — the pill's physics
Positions are in **tab steps** (`0` = first tab, `1` = second). The constructor's `scope` is the bar's `rememberCoroutineScope()`; `initialIndex` seeds `position`/`index`. A tap lifts the pill at once (two under-damped springs, one per axis, so it overshoots the raised size), it stays lifted for the whole journey, and the lift is released only once `travelProgress() >= HANDOVER_START` (0.92), so it deflates where it lands. Glass material is a third, much faster spring so the pill reads as glass immediately and sheds it from the landing while the size is still settling.

| Member | Type | Notes |
|---|---|---|
| `position: Float` | `mutableFloatStateOf`, private set | Where the pill is drawn, in tab steps (drag-chased or spring-travelled). |
| `liftX: Float` | private set | Width lift: `0` at rest, `1` at raised size; overshoots both. |
| `liftY: Float` | private set | Height lift; same semantics as `liftX`. |
| `material: Float` | private set | How much of the glass material is on, `0`..`1` (coerced). |
| `deviation: Float` | private set | Acceleration squash: width scales by `1 + deviation`, height by `1 - deviation`. |
| `glassPresence: Float` | private set | How much still reads as glass, `1` lifted → `0` flat (`1 - handover`, coerced). |
| `isFlat: Boolean` | private set | True when nothing remains but a flat fill at rest size — the cue for the bar to swap the lens for `FlatSelectionPill`. Initialised `true`. |
| `index: Int` | private set | The tab the pill is headed for. |
| `stepDp: Float` | var, public | One tab step in dp; the squash model samples travel in dp via `position * stepDp`. Set by the bar. |
| `reduceMotion: Boolean` | var, public | "Reduce animation": every move lands at once, with no lift. Initialised `false`. |

**Methods**

| Method | Signature | Behaviour |
|---|---|---|
| `animateTo` | `fun animateTo(next: Int)` | A tab was chosen: retarget the travel spring from wherever the pill currently is (velocity kept), lift it, set `isFlat = false`. Re-choosing the current tab is a no-op; under `reduceMotion` it calls `snapTo(next)`. |
| `snapTo` | `fun snapTo(target: Int)` | Place the pill at rest on `target`: zeroes travel/lift/drag/handover/squash, stops the squash model, publishes, and sets `isFlat = true`. |
| `startDrag` | `fun startDrag()` | A finger picks the pill up where it stands: enters dragging, lifts (unless `reduceMotion`), zeroes travel velocity and travel-sign (the hand owns the deformation). |
| `dragTo` | `fun dragTo(position: Float)` | Sets `dragTarget` (tab steps) while dragging; no effect otherwise. |
| `release` | `fun release(next: Int)` | Finger let go: settles onto `next` via a travel spring from the current drag-follow position, staying lifted through the snap and deflating on landing. No-op if not dragging; `reduceMotion` → `snapTo`. |
| `liveSize` | `fun liveSize(rest: Size, lifted: Size): Size` | The size the pill is drawn at this frame: `w = rest.w + (lifted.w - rest.w) * liftX`, `h = rest.h + (lifted.h - rest.h) * liftY`, then `Size(w * (1 + deviation), h * (1 - deviation))`. |

**Animation drivers (companion constants + loop)** — all `private companion object`:

| Constant / fn | Value | Meaning |
|---|---|---|
| `TRAVEL_STIFFNESS` | `280.0` | Horizontal travel spring stiffness (tab-step units). |
| `TRAVEL_DAMPING` | `31.4` | Travel damping. |
| `LIFT_STIFFNESS` | `250.0` | Lift spring stiffness (both axes). |
| `LIFT_DAMPING_X` | `19.0` | Width-lift damping → damping ratio ≈ 0.6 (overshoots a shade further). |
| `LIFT_DAMPING_Y` | `22.1` | Height-lift damping → damping ratio ≈ 0.7. |
| `MATERIAL_STIFFNESS` | `1000.0` | Glass-material spring: 4× stiffer than lift. |
| `MATERIAL_DAMPING` | `63.3` | Critically damped — glass is on long before the size settles. |
| `HANDOVER_START` | `0.92` | Fraction of travel completed before the lift is released. |
| `HANDOVER_TAU` | `0.09` | Exponential time-constant (s) for the glass→flat hand-off *toward* flat. |
| `GLASS_RETURN_TAU` | `0.05` | Time-constant (s) when hand-off reverses (lifted again). |
| `FOLLOW_TAU` | `0.05` | Exponential chase time-constant (s) under a finger: `dragFollow += (dragTarget - dragFollow) * (1 - exp(-dt / FOLLOW_TAU))` (instant when `reduceMotion`). |
| `SIGN_TAU` | `0.25` | Eases the travel-direction sign so a trip keeps one deformation sense: `travelSignEased += (travelSign - travelSignEased) * (1 - exp(-dt / SIGN_TAU))`, snapping within 0.01. |
| `springStep(x, vel, target, dt, stiffness, damping): Pair<Double, Double>` | — | Semi-implicit Euler integrated in `1/240 s` substeps so a long frame cannot blow it up: `accel = -stiffness * (px - target) - damping * pv`. |
| `stepLift(...)` | — | `springStep` plus snap-to-target once `|x - target| < 0.0008 && |vel| < 0.01`. |

**Frame loop (`private fun start()` / `private fun tick(dt, now): Boolean`):** launched on the provided `CoroutineScope` (`scope.launch`), stepping once per `withFrameNanos` with `dt` in seconds; exits when everything has settled. Per frame: (1) travel spring, settled when `|pos - target| < 0.003 && |vel| < 0.05`; (2) drag chase; (3) three lift springs (`liftX`, `liftY`, material) toward `1` while lifted, `0` otherwise, lift released when travel settles or progress ≥ `HANDOVER_START`; (4) travel only deactivates after lift has fully settled (deflation outlives the travel spring); (5) squash sampled from drawn position (`dragFollow` while dragging) via `PillSquashModel.track(frac * stepDp, now, dt)`, with sign keyed to eased travel direction: `squash = squash * (1 - |key|) - key * |squash|`; (6) glass hand-off eased with `HANDOVER_TAU`/`GLASS_RETURN_TAU`, snapped within 0.002. Settled requires `!travelActive && !dragging && liftSettled && |squash| < 0.0005 && handover >= 1.0`; then `publish()` sets `isFlat = true` and the loop ends.

#### `internal fun Modifier.pillPlacement(center: () -> Offset, size: () -> Size): Modifier` — motion-driven layout
- **`center` / `size`:** non-composable lambdas read during **layout/placement**, not composition, so a frame of motion is a relayout and nothing more.
- **Does:** custom `layout {}` that measures the child at the fixed size (`Constraints.fixed(w, h)`, coerced ≥ 1 px), reports `layout(constraints.minWidth, constraints.minHeight)` (i.e. fills its parent), and `placeable.place()`s the child centred on `center()`. This lets the pill move and grow past the parent bar's edges without changing the bar's measured size.

#### `@Composable internal fun FlatSelectionPill(color: Color, modifier: Modifier)` — the at-rest pill
- **Renders:** a `Box` with `background(color, RoundedCornerShape(percent = 50))` (shape remembered). A fill and nothing else — the exact picture the lens ends on, so the hand-off needs no cross-fade.

#### `@Composable internal fun GlassSelectionPill(motion: GlassPillMotion, fillColor: Color, barGlass: LayerBackdrop, tabRow: LayerBackdrop, modifier: Modifier)` — the lifted glass lens
- **Does:** draws the pill as a lens over the tab bar that refracts the bar's own exported glass and its recorded tab row, drawn above both and free to stand past the bar's edges. Clear while lifted (the selection fill fades out as `material` comes on and back in as it goes) with a rim and contact shadow shed first on landing, refraction easing out behind them.
- **`motion`:** the live physics object (reads `material`, `glassPresence`). **`fillColor`:** selection indicator colour; effective fill alpha is `fillColor.alpha * (1f - motion.material)`. **`barGlass` / `tabRow`:** the two `LayerBackdrop`s recorded by the bar; **`page`:** taken from `LocalAppBackdrop.current`.
- **Drawing:** `modifier.drawBackdrop(...)` with `shape = { RoundedCornerShape(percent = 50) }` (remembered), effects `lens(refractionHeight = LENS_HEIGHT.toPx() * motion.glassPresence, refractionAmount = LENS_AMOUNT.toPx() * motion.material, chromaticAberration = true)` — **only on API 33+ (`Build.VERSION_CODES.TIRAMISU`)**, otherwise no effect; `highlight = Highlight.Default.copy(alpha = material * rimOf(glassPresence))` or `null`; `shadow = PILL_SHADOW.copy(alpha = material * rimOf(glassPresence))` or `null`. Backdrop layering is done by `SelectionPillBackdrop` (below).

**Internal helpers** (all private to the file):
- `private class PillSquashModel` — acceleration→deformation: samples position (dp) over a 0.3 s window, differentiates twice, averages, scales by `SENSITIVITY`, clamps to `±MAX_DEFORMATION`, eases by `dt / RESPONSE_TIME` so one noisy frame cannot flick the pill. Constants: `SAMPLE_WINDOW = 0.3`, `SENSITIVITY = 0.00007`, `MAX_DEFORMATION = 0.12` (±12 % — more would climb out of the bar), `RESPONSE_TIME = 0.18`. Methods: `start()`, `stop()`, `track(x, now, dt): Double`, `isTracking: Boolean` (private set); `averageAcceleration()` is the two-pass double differentiation.
- `private fun rimOf(presence: Float): Float` — rim/shadow alpha: `((presence - 0.45f) / 0.55f).coerceIn(0f, 1f)`; gone by the time the hand-off is 55 % through.
- `private val LENS_HEIGHT = 12.dp` — max refraction height fed to `lens()`.
- `private val LENS_AMOUNT = 14.dp` — max refraction amount fed to `lens()`.
- `private val PILL_SHADOW: Shadow` — `Shadow(radius = 12.dp, offset = DpOffset(0.dp, 2.dp), color = Color.Black.copy(alpha = 0.3f))`.
- `private class SelectionPillBackdrop(page, bar, tabs, fill) : Backdrop` — composes what the lens refracts, bottom to top: page backdrop, bar glass, the selection fill (drawn as a rect at `Offset(-w, -h)` sized `3w × 3h` so it covers the lens's recorded padding), then the tab row. `isCoordinatesDependent = true`; `drawBackdrop(density, coordinates, layerBlock)` delegates to each layer.

### `ui/glass/f/FloatingTabBar.kt` — floating inline/expanded glass tab bar with selection-pill lens
The generic floating tab bar: in **inline** state it shows the selected tab (icon + title) as a pill plus an optional accessory and a circular standalone tab; in **expanded** state it shows the full-width pill containing every tab (icon + title each) with the selection pill travelling underneath, plus optional full-width accessory on top and the standalone tab beside. Both states morph inside a `SharedTransitionLayout` + `AnimatedContent` (`fadeIn() togetherWith fadeOut()`, `contentAlignment = Alignment.BottomCenter`) with shared elements keyed `"tabGroup"`, `"tab#${key}-icon"`, `"standaloneTab"`, `"accessory"` (all `zIndexInOverlay = 1f`). Local modifications over v1.0.1: package rename; Row/Column instead of ConstraintLayout with the pill + standalone cluster **centred** (iOS 26 style) rather than edge-pinned; centre-aligned `AnimatedContent` so the collapse morphs around the centre; `tabBarContentModifier` changed to a `@Composable () -> Modifier` factory (default `private val DefaultTabBarContentModifier: @Composable () -> Modifier = { Modifier }`) so each of the three surfaces gets its own liquid-glass modifier instance (a shared one invalidates the shape-outline cache keyed on size); and the expanded pill replaced with the `GlassSelectionPill` lens.

#### `@Composable fun FloatingTabBar(isInline: Boolean, selectedTabKey: Any?, modifier: Modifier = Modifier, tabBarContentModifier: @Composable () -> Modifier = DefaultTabBarContentModifier, inlineAccessory: (@Composable SharedTransitionScope.(Modifier, AnimatedVisibilityScope) -> Unit)? = null, expandedAccessory: (@Composable SharedTransitionScope.(Modifier, AnimatedVisibilityScope) -> Unit)? = null, colors: FloatingTabBarColors = FloatingTabBarDefaults.colors(), shapes: FloatingTabBarShapes = FloatingTabBarDefaults.shapes(), sizes: FloatingTabBarSizes = FloatingTabBarDefaults.sizes(), elevations: FloatingTabBarElevations = FloatingTabBarDefaults.elevations(), contentKey: Any? = null, content: FloatingTabBarScope.() -> Unit)` — caller-driven state
- **Does:** renders the bar with inline/expanded state owned by the caller. Creates an internal `FloatingTabBarScrollConnection` with `inlineBehavior = FloatingTabBarInlineBehavior.Never`, then a `LaunchedEffect(isInline)` calls `scrollConnection.inline()` or `scrollConnection.expand()` to mirror the parameter, and delegates to the scroll-connection overload.
- **`isInline`:** true = inline state. **`selectedTabKey`:** key of the currently selected tab. **`tabBarContentModifier`:** modifier factory applied to the tab-group pill, the standalone circle and (indirectly) the accessory after default styling (background, shadow, clip) but before content padding. **`inlineAccessory` / `expandedAccessory`:** optional composables rendered in each state, given a styled `Modifier` and the `AnimatedVisibilityScope`; when **both** are non-null the accessory is a shared element, otherwise it fades via `animateEnterExitAccessory`. **`contentKey`:** changing it re-runs the `content` lambda (`remember(contentKey)`). **`content`:** DSL on `FloatingTabBarScope` declaring the tabs.
- **Behaviour:** see the scroll-connection overload below for structure; state change between the two bars is an `AnimatedContent` cross-fade with shared-element morphs.

#### `@Composable fun FloatingTabBar(selectedTabKey: Any?, scrollConnection: FloatingTabBarScrollConnection, modifier: Modifier = Modifier, tabBarContentModifier: @Composable () -> Modifier = DefaultTabBarContentModifier, inlineAccessory: (@Composable SharedTransitionScope.(Modifier, AnimatedVisibilityScope) -> Unit)? = null, expandedAccessory: (@Composable SharedTransitionScope.(Modifier, AnimatedVisibilityScope) -> Unit)? = null, colors: FloatingTabBarColors = FloatingTabBarDefaults.colors(), shapes: FloatingTabBarShapes = FloatingTabBarDefaults.shapes(), sizes: FloatingTabBarSizes = FloatingTabBarDefaults.sizes(), elevations: FloatingTabBarElevations = FloatingTabBarDefaults.elevations(), contentKey: Any? = null, content: FloatingTabBarScope.() -> Unit)` — core composable
- **Does:** builds the tab list once per `contentKey` via `remember(contentKey) { FloatingTabBarScopeImpl().apply { content() } }`, wraps everything in `SharedTransitionLayout`, and switches `InlineBar`/`ExpandedBar` on `scrollConnection.isInline` with `AnimatedContent` (`fadeIn() togetherWith fadeOut()`, bottom-centre). Clicking the inline pill calls `scrollConnection.expand()` then the tab's `onClick`.
- **Behaviour — expanded state (`ExpandedTabs`, the animated heart):**
  - *Selection icon scale:* `animateFloatAsState(target = if (isSelected) 1.08f else 1f, animationSpec = GlassSpring, label = "glassTabScale")` applied via `graphicsLayer { scaleX = scaleY = iconScale }`. (`reduceAnimation` is hard-coded `false`, so the spec is always `GlassSpring` rather than `snap()`.) Tabs use `Modifier.weight(1f)` so each gets an equal share of the pill, then `skipToLookaheadSize()`, `clip(shapes.tabShape)`, `clickable`, `padding(sizes.tabExpandedContentPadding)`.
  - *Pill geometry:* measured row size (`onSizeChanged` → `rowSize`). `tabWidthPx = (rowSize.width - tabSpacingPx * (tabCount - 1)) / tabCount`; `tabStepPx = (rowSize.width + tabSpacingPx) / tabCount`; `pill.stepDp = tabStepPx / density.density`. `restSize = Size(tabWidthPx, rowHeightPx)`; `liftedHeightPx = rowHeightPx + padTop + padBottom + PILL_GROW_HEIGHT.toPx()`; `liftedSize` keeps the cell's proportions: `Size(liftedHeightPx * tabWidthPx / rowHeightPx, liftedHeightPx)` (falls back to `restSize` at zero height). `pillCenterInRow(position) = Offset(position * tabStepPx + tabWidthPx / 2f, rowHeightPx / 2f)`, mirrored in RTL (`rowSize.width - x`). `showPill = selectedTabIndex >= 0 && tabWidthPx > 0f`.
  - *Selection animation:* a `LaunchedEffect(selectedTabIndex)` calls `pill.snapTo(selectedTabIndex)` when the previous index was `< 0` (back from the standalone tab — no tab to travel from), otherwise `pill.animateTo(...)`. `GlassPillMotion` (see above) is created with `rememberCoroutineScope()`.
  - *Flat vs lens pill:* the bar's glass is exported for the lens via `CompositionLocalProvider(LocalGlassExport provides barGlass)`; the tab `Row` is recorded with `.layerBackdrop(tabRow)`. `glassPill = isGlassSupported() && !reduceDynamicBlur`. `FlatSelectionPill` draws under the tabs when `(!glassPill || pill.isFlat)`; `GlassSelectionPill` draws above the bar (outside its clip, so the lifted pill can stand past the edges) when `(glassPill && showPill && !pill.isFlat)`. Both are positioned with `.pillPlacement(center = ..., size = { pill.liveSize(restSize, liftedSize) })`; the glass pill's centre adds the bar's content padding offset `Offset(padLeftPx, padTopPx)`.
  - *Drag handling:* `pointerInput(tabCount, tabStepPx, currentSelectedTabIndex, isRtl)` with `detectHorizontalDragGestures`. Drag delta is multiplied by `direction` (`-1f` in RTL, `1f` otherwise) into `totalDrag`. `onDragStart` → `pill.startDrag()`; `onDragCancel` → `pill.release(currentSelectedTabIndex)`. While dragging, drag past the **first/last** tab is resisted at `totalDrag * 0.25f`; the pill follows at `pill.dragTo(currentSelectedTabIndex + dragOffset / tabStepPx)`, and a haptic `tick()` (`rememberTick()`) fires whenever the rounded approximate tab changes (`lastHapticTab`). On release: `ratio = totalDrag / tabStepPx`; shift is `maxOf(1, ratio.roundToInt())` when `ratio > 0.35f`, `minOf(-1, ratio.roundToInt())` when `ratio < -0.35f`, else `0` — i.e. a **35 % of a tab-step** threshold, rounded to whole steps with at least one; `newIndex = (currentSelectedTabIndex + shift).coerceIn(0, scope.tabs.lastIndex)`; `pill.release(newIndex)` and, if the index changed, `scope.tabs[newIndex].onClick()`.
  - *Bar chrome:* bar Box = `shadow(shapes.tabBarShape, elevations.expandedElevation)` → `background(colors.backgroundColor)` → `clip` → `tabBarContentModifier()` → `padding(sizes.tabBarContentPadding)` → `animateContentSize()`.

#### `class FloatingTabBarScrollConnection(initialIsInline: Boolean = false, scrollThresholdPx: Float, inlineBehavior: FloatingTabBarInlineBehavior = FloatingTabBarInlineBehavior.OnScrollDown) : NestedScrollConnection` — scroll-driven inline/expand
- **`isInline: Boolean`** (private set) — current state. **`expand()` / `inline()`** — force a state and reset `accumulatedScroll`.
- **Behaviour:** `onPreScroll` never consumes (`return Offset.Zero`). With `Never` it is inert. Otherwise it accumulates `available.y`, resetting the accumulator whenever the scroll direction flips. `OnScrollDown`: accumulate ≤ `−scrollThresholdPx` while expanded → inline; ≥ `+scrollThresholdPx` while inline → expanded. `OnScrollUp`: mirrored (up collapses, down expands). Each transition resets the accumulator.

#### `@Composable fun rememberFloatingTabBarScrollConnection(initialIsInline: Boolean = false, scrollThreshold: Dp = 50.dp, inlineBehavior: FloatingTabBarInlineBehavior = FloatingTabBarInlineBehavior.OnScrollDown): FloatingTabBarScrollConnection`
- Converts `scrollThreshold` to px with `LocalDensity.current` and remembers the connection keyed on `(scrollThresholdPx, inlineBehavior, initialIsInline)`.

#### `enum class FloatingTabBarInlineBehavior` — when the bar collapses
| Entry | Meaning |
|---|---|
| `Never` | Never transition to inline — stays expanded (used by the `isInline`-parameter overload). |
| `OnScrollDown` | Transition to inline when scrolling down. |
| `OnScrollUp` | Transition to inline when scrolling up. |

#### `interface FloatingTabBarScope` — the `content {}` DSL
| Member | Signature | Notes |
|---|---|---|
| `tab` | `fun tab(key: Any, title: @Composable () -> Unit, icon: @Composable () -> Unit, onClick: () -> Unit, indication: (@Composable () -> Indication)? = { LocalIndication.current })` | Adds a regular tab; `key` matches `selectedTabKey`. |
| `standaloneTab` | `fun standaloneTab(key: Any, icon: @Composable () -> Unit, onClick: () -> Unit, indication: (@Composable () -> Indication)? = { LocalIndication.current })` | Adds the standalone circular tab; calling again overrides the previous one (its `title` is stored as `{}`). |

#### `@Immutable data class FloatingTabBarColors(backgroundColor: Color, accessoryBackgroundColor: Color, indicatorColor: Color)` — colours
`indicatorColor` is the selection pill's fill (`FlatSelectionPill` colour and the lens's fading fill).

#### `@Immutable data class FloatingTabBarShapes(tabBarShape: Shape, tabShape: Shape, standaloneTabShape: Shape, accessoryShape: Shape)` — shapes

#### `@Immutable data class FloatingTabBarElevations(inlineElevation: Dp, expandedElevation: Dp)` — elevations

#### `@Immutable data class FloatingTabBarSizes(tabBarContentPadding: PaddingValues, tabInlineContentPadding: PaddingValues, tabExpandedContentPadding: PaddingValues, componentSpacing: Dp, tabSpacing: Dp)` — sizes/spacing

#### `object FloatingTabBarDefaults` — default factories (all `@Composable`)
| Factory | Defaults (verbatim) |
|---|---|
| `colors(backgroundColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh, accessoryBackgroundColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh, indicatorColor: Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))` | → `FloatingTabBarColors` |
| `shapes(tabBarShape: Shape = RoundedCornerShape(100), tabShape: Shape = RoundedCornerShape(100), standaloneTabShape: Shape = CircleShape, accessoryShape: Shape = RoundedCornerShape(100))` | → `FloatingTabBarShapes` |
| `sizes(tabBarContentPadding: PaddingValues = PaddingValues(vertical = 4.dp, horizontal = 4.dp), tabInlineContentPadding: PaddingValues = PaddingValues(10.dp), tabExpandedContentPadding: PaddingValues = PaddingValues(vertical = 6.dp, horizontal = 20.dp), componentSpacing: Dp = 8.dp, tabSpacing: Dp = 0.dp)` | → `FloatingTabBarSizes` |
| `elevations(inlineElevation: Dp = 6.dp, expandedElevation: Dp = 12.dp)` | → `FloatingTabBarElevations` |

**Internal helpers** (all private unless noted):
- `private val DefaultTabBarContentModifier: @Composable () -> Modifier` — hoisted `{ Modifier }` default for `tabBarContentModifier`.
- `@Composable private fun SharedTransitionScope.InlineBar(scope, selectedTabKey, accessory, isAccessoryShared, onInlineTabClick, colors, shapes, sizes, elevations, tabBarContentModifier, animatedVisibilityScope)` — inline layout: `Row` (`fillMaxWidth`, packed/centred when no accessory, `IntrinsicSize.Max`) holding `InlineTab`, weighted `InlineAccessory`, aspect-1 `InlineStandaloneTab`, spaced by `sizes.componentSpacing`.
- `@Composable private fun SharedTransitionScope.InlineTab(inlineTab, onInlineTabClick, shapes, sizes, colors, elevations, animatedVisibilityScope, modifier, tabBarContentModifier)` — the inline pill: shared element `"tabGroup"`, shadow/background/clip on `shapes.tabBarShape`, clickable (expands + fires tab click), `padding(sizes.tabInlineContentPadding)`, icon wrapped in shared element `"tab#${key}-icon"`, title beside it (`Tab(isInline = true)`).
- `@Composable private fun SharedTransitionScope.InlineStandaloneTab(standaloneTab, shapes, colors, elevations, animatedVisibilityScope, modifier, tabBarContentModifier)` — circular standalone `Tab` in inline state, shared element `"standaloneTab"`.
- `@Composable private fun SharedTransitionScope.InlineAccessory(accessory, isAccessoryShared, colors, shapes, elevations, animatedVisibilityScope, modifier)` — accessory in inline state; shared element `"accessory"` when both accessories exist, else `animateEnterExitAccessory`.
- `@Composable private fun SharedTransitionScope.ExpandedBar(scope, selectedTabKey, accessory, isAccessoryShared, colors, shapes, sizes, elevations, tabBarContentModifier, animatedVisibilityScope)` — expanded layout: centred `Column` with full-width `ExpandedAccessory` on top, then a full-width `Row` where `ExpandedTabs` takes `weight(1f)` and the standalone tab is aspect-1 beside it.
- `@Composable private fun SharedTransitionScope.ExpandedAccessory(accessory, isAccessoryShared, colors, shapes, elevations, animatedVisibilityScope, modifier)` — expanded-state accessory (elevation `expandedElevation`), same shared/enter-exit choice as inline.
- `@Composable private fun SharedTransitionScope.ExpandedTabs(scope, selectedTabKey, shapes, sizes, colors, elevations, animatedVisibilityScope, modifier, tabBarContentModifier)` — the animated tab pill: owns `GlassPillMotion`, the two `LayerBackdrop`s, drag gesture, pill placement and the flat/lens pill swap (detailed above).
- `@Composable private fun SharedTransitionScope.ExpandedStandaloneTab(standaloneTab, shapes, colors, elevations, animatedVisibilityScope, modifier, tabBarContentModifier)` — standalone circle in expanded state, shared element `"standaloneTab"`.
- `@Composable private fun Tab(icon: @Composable () -> Unit, title: @Composable () -> Unit, isInline: Boolean, modifier: Modifier = Modifier, isStandalone: Boolean = false)` — `Column` (centred) with the icon and, only when expanded and not standalone, the title.
- `@Composable private fun Modifier.animateEnterExitAccessory(sharedTransitionScope, animatedVisibilityScope): Modifier` — fade without clipping: `renderInSharedTransitionScopeOverlay()` + `graphicsLayer(compositingStrategy = ModulateAlpha, alpha = transition.animateFloat { 1f visible / 0f otherwise })`.
- `@Composable private fun Modifier.animateEnterExitTab(sharedTransitionScope, animatedVisibilityScope): Modifier` — enter/exit fade + blur, `durationMs = 150`, keyframes at fractions `0.5f`/`0.8f` with `FastOutSlowInEasing`: alpha `0f → 1f`; blur `blurRadius → 0f` where `blurRadius = 12.dp.toPx()` (reduced from the library's 50 dp), exit runs the reverse; `renderEffect = if (animatedBlur > 0f) BlurEffect(animatedBlur, animatedBlur) else null` — **null at rest**, because any RenderEffect forces a permanent offscreen buffer.
- `private class FloatingTabBarScopeImpl : FloatingTabBarScope` — holds `tabs: MutableList<FloatingTabBarTab>` (snapshot `mutableStateListOf`) and `standaloneTab` (snapshot state); `getInlineTab(selectedTabKey): FloatingTabBarTab?` returns the selected tab, falling back to the last-shown inline tab or the first tab (and never the standalone tab).
- `private data class FloatingTabBarTab(key: Any, title: @Composable () -> Unit, icon: @Composable () -> Unit, onClick: () -> Unit, indication: (@Composable () -> Indication)?)` — internal tab record.

## ui/navigation

Source root: `app/src/main/java/com/germanflow/app/ui/navigation/`.

### `ui/navigation/Routes.kt` — the app's navigation map
Defines the five top-level tab destinations (as both a `Tab` enum and route-string constants) plus the two pushed detail routes, their argument names, string-builder helpers, and the set of routes on which the floating tab bar stays visible. Everything that navigates (`GermanFlowApp.kt`, screens' callbacks) resolves routes through it.

#### `enum class Tab(val key: String, val label: String)` — one entry per glass tab
| Member | `key` | `label` | Icon (in `GlassTabBar.kt`) |
|---|---|---|---|
| `HOME` | `"home"` | `"Home"` | `Icons.Rounded.Home` |
| `LEARN` | `"learn"` | `"Learn"` | `Icons.AutoMirrored.Rounded.MenuBook` |
| `VOCAB` | `"vocab"` | `"Vocab"` | `Icons.Rounded.Style` |
| `EXAM` | `"exam"` | `"Exam"` | `Icons.Rounded.Quiz` |
| `PROFILE` | `"profile"` | `"Profile"` | `Icons.Rounded.Person` |

#### `object Routes` — route patterns, argument names, builders
| Member | Type / value | Route pattern | Screen opened |
|---|---|---|---|
| `HOME` | `const val String = "home"` | `home` | `HomeScreen` (start destination) |
| `LEARN` | `const val String = "learn"` | `learn` | `LearnScreen` |
| `VOCAB` | `const val String = "vocab"` | `vocab` | `VocabScreen` |
| `EXAM` | `const val String = "exam"` | `exam` | `ExamScreen` |
| `PROFILE` | `const val String = "profile"` | `profile` | `ProfileScreen` |
| `SECTION` | `const val String = "section/{chapterId}/{sectionId}"` | `section/{chapterId}/{sectionId}` | `SectionScreen` — pushed detail, full-screen, tab bar hidden |
| `EXAM_SESSION` | `const val String = "examSession/{chapterId}"` | `examSession/{chapterId}` | `ExamSessionScreen` — pushed detail, full-screen, tab bar hidden |
| `ARG_CHAPTER` | `const val String = "chapterId"` | — | Nav argument name for `chapterId` |
| `ARG_SECTION` | `const val String = "sectionId"` | — | Nav argument name for `sectionId` |
| `section(chapterId: String, sectionId: String)` | `fun` → `String` | builds `section/$chapterId/$sectionId` | Route builder for `SECTION` |
| `examSession(chapterId: String)` | `fun` → `String` | builds `examSession/$chapterId` | Route builder for `EXAM_SESSION` |
| `baseRoutes` | `val Set<String>` | — | `{HOME, LEARN, VOCAB, EXAM, PROFILE}` — routes where the floating tab bar stays visible |

### `ui/navigation/NavSignals.kt` — one-shot cross-tab signal
A single mutable signal used to carry tab-to-tab intent without a shared ViewModel across nav entries (the shell owns tab-to-tab navigation). Deliberately trivial: a plain global boolean, set by the shell's callback and cleared by the consumer on read.

#### `object NavSignals` — signal holder
| Member | Type | Notes |
|---|---|---|
| `startReview: Boolean` | `var`, default `false` | Home "Start reviews" → Vocab tab opens straight into a session. **Producer:** `GermanFlowApp.kt` — the `HomeScreen(onStartReviews = ...)` callback sets it `true` before navigating to `Routes.VOCAB`. **Consumer:** `ui/screens/VocabScreen.kt` — checks it on composition, acts on it and resets it to `false`. |

### `ui/navigation/GermanFlowApp.kt` — app root: providers + NavHost + tab-bar overlay
The P2 root composable: records the page into a `LayerBackdrop` (what the glass samples), installs the iOS overscroll behaviour, provides the DI container, and hosts the 5-tab glass shell with real screens and pushed detail routes (P6). There is **no splash/bootstrap logic and no ViewModel created by the shell** — every screen composable owns its own state; the shell only wires navigation callbacks. Depends on `Routes`, `Tab`, `NavSignals`, `GlassTabBar`, the glass package's locals/`isGlassSupported`/`layerBackdrop`, and `ui/screens/*`.

#### `@Composable fun GermanFlowApp()` — root
- **Does:** creates `rememberNavController()` and `rememberLayerBackdrop()`, resolves the DI `container` from `GermanFlowApplication.container` (via `LocalContext.current.applicationContext`, `remember`ed on context), and wraps `ShellContent(navController, appBackdrop)` in a `CompositionLocalProvider`.
- **Provided locals:** `LocalOverscrollFactory provides rememberIosOverscrollFactory()`, `LocalLiquidGlassEnabled provides true`, `LocalAppBackdrop provides appBackdrop`, `LocalAppContainer provides container`.

**NavHost structure (inside `private fun ShellContent(navController: NavHostController, appBackdrop: LayerBackdrop)`):** start destination `Routes.HOME`. The `NavHost` sits in a `Box` wrapped with `Modifier.layerBackdrop(appBackdrop)` (only when `glass`), itself inside a full-size `Box` with `.pearlAtmosphere()`; the NavHost applies `windowInsetsPadding(WindowInsets.safeDrawing)` (Android 15 edge-to-edge — one padding at the shell lifts every page; the tab bar handles its own insets). **The tab bar must live OUTSIDE the backdrop-recording Box** — placing it inside would record the bar into the very layer its own glass draws, making libhwui recurse forever and crash the RenderThread (the SIGSEGV noted in the comments).

| Destination | Route | Arguments | Screen | Wiring |
|---|---|---|---|---|
| Home | `Routes.HOME` | none | `HomeScreen` | `onOpenSection(chapterId, sectionId)` → `navigate(Routes.section(...))`; `onStartReviews` → sets `NavSignals.startReview = true`, then `navigate(Routes.VOCAB) { popUpTo(Routes.HOME) { saveState = true }; launchSingleTop = true; restoreState = true }` |
| Learn | `Routes.LEARN` | none | `LearnScreen` | `onOpenSection(chapterId, sectionId)` → `navigate(Routes.section(...))` |
| Vocab | `Routes.VOCAB` | none | `VocabScreen` | no callbacks |
| Exam | `Routes.EXAM` | none | `ExamScreen` | `onOpenExam(chapterId)` → `navigate(Routes.examSession(chapterId))` |
| Profile | `Routes.PROFILE` | none | `ProfileScreen` | no callbacks |
| Section | `Routes.SECTION` | `navArgument(Routes.ARG_CHAPTER) { type = NavType.StringType }`, `navArgument(Routes.ARG_SECTION) { type = NavType.StringType }` | `SectionScreen` | reads `chapterId`/`sectionId` from `entry.arguments` (`?.getString(...).orEmpty()`); `onBack` and `onFinished` → `navController.popBackStack()` |
| Exam session | `Routes.EXAM_SESSION` | `navArgument(Routes.ARG_CHAPTER) { type = NavType.StringType }` | `ExamSessionScreen` | reads `chapterId`; `onBack` → `popBackStack()` |

- **Glass toggle:** `reduceBlur = LocalReduceDynamicBlur.current`; `glass = LocalLiquidGlassEnabled.current && isGlassSupported() && !reduceBlur`. The page is only recorded into the backdrop layer when `glass` (recording with no reader is the cost "reduce dynamic blur" exists to remove).
- **Tab-bar overlay:** `showTabBar = currentRoute in Routes.baseRoutes` (from `navController.currentBackStackEntryAsState()`); when true, `GlassTabBar(selectedTab = currentTab, onTabSelected = ..., glass = glass, modifier = Modifier.align(Alignment.BottomCenter))` is added as a sibling of the backdrop Box in the root Box. `currentTab` is shell-local `remember { mutableStateOf(Tab.HOME) }` (not derived from the route). `onTabSelected` sets it and navigates with `popUpTo(Routes.HOME) { saveState = true }; launchSingleTop = true; restoreState = true`.
- **`private fun tabRoute(tab: Tab): String`** — maps `Tab.HOME → Routes.HOME`, `LEARN → LEARN`, `VOCAB → VOCAB`, `EXAM → EXAM`, `PROFILE → PROFILE`.

**Internal helpers:**
- `@Composable private fun ShellContent(navController: NavHostController, appBackdrop: LayerBackdrop)` — the NavHost + tab-bar composition described above.
- `private fun tabRoute(tab: Tab): String` — `Tab` → route string (see above).

### `ui/navigation/GlassTabBar.kt` — the app's floating glass bottom bar (DESIGN.md §5)
The bar actually mounted by `GermanFlowApp`. Every item is a circular icon button floating on one liquid-glass capsule detached from the screen edges; the selected item alone expands into a wider capsule showing icon + label (the width morph is the interaction: the old capsule fades its label and springs back to a circle while the new one springs open in the same frame). Uses `ui/glass` surfaces (`liquidGlass` / `lightweightGlass` / `glassContentColor`), the IOS theme, `iosPressScale` and `rememberTick` haptics. It does **not** use `ui/glass/f`.

**File-private constants:** `PillShape = RoundedCornerShape(percent = 50)`; `BarElevation = 12.dp` (applied via `shadow` *outside* the clip so the capsule casts a real drop shadow); `BarGutter = 16.dp` (horizontal); `BarBottomInset = 8.dp`; `BarContentPadding = 6.dp`; `BarGlassAlpha = 0.66f` (higher than the nested-control default 0.40 because the bar sits over live scrolling content); `TabHeight = 52.dp`; `TabHorizontalPadding = 14.dp` (rest width 14+24+14 = 52 = `TabHeight`, so an unselected item is a perfect circle and the label pushes it into a capsule); `TabSpacing = 4.dp`; `IconSize = 24.dp`; `LabelGap = 8.dp`; `chipAlpha(isDark) = 0.10f` dark / `0.07f` light (resting item fill); `restingAlpha(isDark) = 0.72f` dark / `0.62f` light (resting icon/label opacity); `WidthSpring = spring<IntSize>(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)` (slightly bouncy content-size morph that doesn't overshoot the text); `IconSpring = spring<Float>(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)`; `Tab.icon` extension mapping each `Tab` to its `ImageVector` (see the `Tab` table in `Routes.kt`).

#### `@Composable fun GlassTabBar(selectedTab: Tab, onTabSelected: (Tab) -> Unit, glass: Boolean, modifier: Modifier = Modifier)` — the 5-tab bar
- **Does:** renders a horizontal capsule with one `GlassTabItem` per `Tab.entries` entry (Home, Learn, Vocab, Exam, Profile), spaced by `TabSpacing`, centred.
- **`selectedTab`:** which tab is active (drives expansion, tint and pill surface). **`onTabSelected`:** receives the tapped `Tab`; fires only through item clicks (an already-selected tab still calls back, but no haptic tick is played — `tick()` runs only when `tab != selectedTab`). **`glass`:** true when liquid-glass chrome is active (API 31+, glass on, reduce-blur off) — selects glass surfaces over the solid fallback palette. **`modifier`:** the shell passes `Modifier.align(Alignment.BottomCenter)`.
- **Behaviour:** `Row` chain = `navigationBarsPadding()` → `padding(horizontal = 16.dp)` → `padding(bottom = 8.dp)` → `shadow(12.dp, PillShape)` → glass ? nothing : `background(IOS.colors.cardElevated, PillShape)` → `clip(PillShape)` → glass ? `liquidGlass(PillShape, surfaceAlpha = 0.66f)` : `border(1.dp, IOS.colors.hairline, PillShape)` → `padding(6.dp)`. Content colour is `glassContentColor()` when glass else `IOS.colors.textPrimary`.

**Internal helpers:**
- `@Composable private fun GlassTabItem(tab: Tab, selected: Boolean, contentColor: Color, onClick: () -> Unit)` — one capsule item: `Row` (centred, `LabelGap` spacing) of height `52.dp`, clipped to `PillShape`; selected → `lightweightGlass(PillShape, fallbackColor = IOS.colors.fillTertiary)`, else `background(contentColor.copy(alpha = chipAlpha(isDark)), PillShape)`. Tint = full `contentColor` when selected else `copy(alpha = restingAlpha(isDark))`. Press feedback via `iosPressScale(interactionSource)` + `clickable(interactionSource, LocalIndication.current, onClick)`. **Animation drivers:** width via `animateContentSize(WidthSpring)` (the label's appearance widens the circle into a capsule); icon scale via `animateFloatAsState(target = if (selected) 1.06f else 1f, animationSpec = IconSpring, label = "glassTabIconScale")` applied in `graphicsLayer { scaleX = scaleY = iconScale }`; label via `AnimatedVisibility(visible = selected, enter = fadeIn(tween(140)), exit = fadeOut(tween(110)))` rendering `Text(tab.label, style = IOS.typography.tinyLabel, color = tint, fontWeight = FontWeight.SemiBold, maxLines = 1)`. A11y: `contentDescription = if (selected) null else tab.label` (the visible label is already announced when selected).
