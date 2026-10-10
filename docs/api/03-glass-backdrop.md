# API reference — liquid glass + backdrop engine (`ui/glass/`)

The engine under `ui/glass/backdrop/` is vendored from **Kyant0/backdrop v2.0.0** (`io.github.kyant0:backdrop`, Copyright 2025 Kyant0, Apache-2.0). It was inlined into the app's source set (binary AARs built against older Compose crashed at runtime), KMP `expect`/`actual` declarations were collapsed into one Android source set, the package was renamed to `com.germanflow.app.ui.glass.backdrop`, and a **backdrop resolution scale** was added so the `RenderEffect` chain processes ~9× fewer pixels. `ui/glass/LiquidGlass.kt` is GermanFlow's own integration layer over that engine; `ui/glass/IosOverscroll.kt` is adapted from Convx's `IosOverscroll.kt` (GPL-3.0).

Source root: `app/src/main/java/com/germanflow/app/`

## File inventory

| File | Lines | Role |
| --- | ---: | --- |
| `ui/glass/LiquidGlass.kt` | 198 | App glue: composition locals, API-31 gate, `liquidGlass` / `lightweightGlass` modifiers, theme-adaptive glass colours |
| `ui/glass/IosOverscroll.kt` | 190 | iOS-style rubber-band overscroll `OverscrollFactory` (drag stretch + critically-damped release) |
| `ui/glass/backdrop/Backdrop.kt` | 26 | Core `Backdrop` interface — "something that can paint the content behind a glass surface" |
| `ui/glass/backdrop/BackdropEffectScope.kt` | 86 | Receiver of the `effects { … }` DSL; owns size, padding, and the accumulated `RenderEffect` |
| `ui/glass/backdrop/DrawBackdropModifier.kt` | 444 | `drawBackdrop` / `drawPlainBackdrop` entry points and the recording node that renders everything |
| `ui/glass/backdrop/Platform.kt` | 19 | The two API-level gates (`isRenderEffectSupported`, `isRuntimeShaderSupported`) |
| `ui/glass/backdrop/RuntimeShader.kt` | 96 | Multiplatform-style `RuntimeShader` facade + `AndroidRuntimeShader` implementation |
| `ui/glass/backdrop/RuntimeShaderCache.kt` | 30 | Key → compiled `RuntimeShader` memo (compilation is expensive) |
| `ui/glass/backdrop/backdrops/Backdrop.kt` | 46 | `rememberBackdrop` — wraps any `Backdrop` in a drawing transform |
| `ui/glass/backdrop/backdrops/CanvasBackdrop.kt` | 44 | `rememberCanvasBackdrop` — a backdrop that is just a lambda, no coordinates |
| `ui/glass/backdrop/backdrops/CombinedBackdrop.kt` | 108 | 2-, 3- and n-ary sequential composition of backdrops |
| `ui/glass/backdrop/backdrops/EmptyBackdrop.kt` | 34 | `emptyBackdrop()` — the no-op backdrop |
| `ui/glass/backdrop/backdrops/LayerBackdrop.kt` | 83 | `LayerBackdrop` — samples a previously recorded `GraphicsLayer` (the app screen) |
| `ui/glass/backdrop/backdrops/LayerBackdropModifier.kt` | 99 | `Modifier.layerBackdrop` — records the page into that layer and blits it |
| `ui/glass/backdrop/effects/Blur.kt` | 38 | `BackdropEffectScope.blur` |
| `ui/glass/backdrop/effects/ColorFilter.kt` | 84 | `colorFilter` / `opacity` / `colorControls` / `vibrancy` (color-matrix effects) |
| `ui/glass/backdrop/effects/Lens.kt` | 121 | `BackdropEffectScope.lens` — rounded-rect refraction, optional chromatic dispersion |
| `ui/glass/backdrop/effects/RenderEffect.kt` | 43 | `effect` / `runtimeShaderEffect` — raw effect chaining |
| `ui/glass/backdrop/highlight/Highlight.kt` | 37 | `Highlight` value type (width / blur / alpha / style) + `Default`, `Ambient`, `Plain` |
| `ui/glass/backdrop/highlight/HighlightModifier.kt` | 175 | `HighlightElement` / `HighlightNode` — strokes the outline with a shader-lit paint |
| `ui/glass/backdrop/highlight/HighlightStyle.kt` | 147 | `HighlightStyle` interface + `Plain` / `Default` / `Ambient` styles and their shaders |
| `ui/glass/backdrop/internal/InverseLayerScope.kt` | 122 | `GraphicsLayerScope` used to *invert* a layer transform so sampling stays aligned |
| `ui/glass/backdrop/internal/LayerRecorder.kt` | 39 | `DrawScope.recordLayer` — records a `GraphicsLayer` with the node's density |
| `ui/glass/backdrop/internal/Outline.kt` | 27 | `Canvas.clipOutline` — clip helper shared by highlight / inner shadow |
| `ui/glass/backdrop/internal/Paint.kt` | 25 | `Paint.blur` (mask filter) and `Paint.setRuntimeShader` |
| `ui/glass/backdrop/internal/RenderEffect.kt` | 59 | `chain`, `RuntimeShaderEffect`, `ColorFilterEffect` Android RenderEffect factories |
| `ui/glass/backdrop/internal/Shaders.kt` | 213 | All AGSL strings: shared SDF helpers, refraction, refraction+dispersion, two highlight shaders |
| `ui/glass/backdrop/internal/ShapeProvider.kt` | 53 | Memoising `Shape`/`Outline` resolver for a `() -> Shape` block |
| `ui/glass/backdrop/shadow/InnerShadow.kt` | 50 | `InnerShadow` value type + `lerp` |
| `ui/glass/backdrop/shadow/InnerShadowModifier.kt` | 167 | `InnerShadowElement` / `InnerShadowNode` — blurred fill erased by an offset copy |
| `ui/glass/backdrop/shadow/Shadow.kt` | 36 | `Shadow` value type + `Shadow.Default` |
| `ui/glass/backdrop/shadow/ShadowModifier.kt` | 146 | `ShadowElement` / `ShadowNode` — drop shadow drawn under the surface |

> The `ui/glass/f/` subpackage (`FloatingTabBar`, `GlassSelectionPill`, `GlassSpring`) is documented separately and is out of scope here.

---

## `ui/glass/`

### `ui/glass/LiquidGlass.kt` — app-level integration layer over the vendored backdrop engine.

This file owns the four composition locals, the API-31 capability check, the fixed Apple-matched glass constants, and the two public `Modifier` extensions that the floating shell chrome (tab bar, selection pill) uses. It never touches `RenderEffect`/AGSL directly — it only builds an `effects { … }` lambda and hands it to `Modifier.drawBackdrop`. Everything is theme-aware through `IOS.colors.isDark` (the *in-app* theme, never the system one) so a forced-dark app under a light system still gets dark glass.

#### `val LocalLiquidGlassEnabled: Boolean`
- **Does:** `staticCompositionLocalOf { true }` — app-wide on/off for real glass chrome (a user setting).
- **Read by:** `liquidGlass` is not gated by this, but `lightweightGlass` is; toggling it re-composes the nested controls.

#### `val LocalReduceDynamicBlur: Boolean`
- **Does:** `staticCompositionLocalOf { false }` — "Reduce dynamic blur" accessibility switch.
- **Behaviour:** when `true`, `liquidGlass` degrades to a solid tint + hairline (no backdrop capture) and `lightweightGlass` uses `fallbackColor`.

#### `val LocalAppBackdrop: Backdrop`
- **Does:** `staticCompositionLocalOf<Backdrop> { error("LocalAppBackdrop not provided — wrap the app in a layerBackdrop root") }`.
- **Behaviour:** the surface every glass samples. Must be supplied by wrapping the app in a `layerBackdrop` root; reading it without a provider throws.

#### `internal val LocalGlassExport: LayerBackdrop?`
- **Does:** `compositionLocalOf<LayerBackdrop?> { null }` — set by the tab-bar surface so the travelling selection pill refracts the bar's own glass rather than the raw page behind it.
- **Feeds:** `drawBackdrop(exportedBackdrop = …)`.

#### `fun isGlassSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean`
- **Does:** returns `sdkInt >= Build.VERSION_CODES.S` (API 31). Backdrop blur needs `RenderEffect` on `RenderNode`.
- **`sdkInt`:** `Int` — injectable for tests; default `Build.VERSION.SDK_INT`.
- **Returns:** `Boolean`.

#### `Modifier.liquidGlass` — `@Composable`
```kotlin
@Composable
fun Modifier.liquidGlass(
    shape: CornerBasedShape,
    surfaceAlpha: Float = SURFACE_OPACITY,   // 0.4f
): Modifier
```
- **Does:** renders the surface as liquid glass sampling `LocalAppBackdrop`: vibrancy boost, blur, lens refraction (API 33+ only), theme-adaptive tint, then the signature rim highlight + shadow.
- **`shape`:** `CornerBasedShape` — the glass silhouette; also drives the lens corner radii and the clip for the tint.
- **`surfaceAlpha`:** `Float = SURFACE_OPACITY` (`0.4f`) — how opaque the tint lands. The default keeps nested controls airy; large chrome passes more so blurred page content stops bleeding through.
- **Returns:** `Modifier` — receiver chained with `drawBackdrop`.
- **Behaviour / gates:**
  - `if (!isGlassSupported()) return this` → **below API 31 the receiver is unchanged** (caller must have supplied a solid fallback).
  - `LocalReduceDynamicBlur == true` → returns `clip-less background(tint, shape).border(0.5.dp, glassEdgeColor(), shape)`; no backdrop capture at all.
  - Otherwise builds `drawBackdrop(backdrop = LocalAppBackdrop.current, shape = { shape }, …, exportedBackdrop = LocalGlassExport.current, backdropScale = 0.33f)` with `onDrawSurface = { drawRect(surfaceTint.copy(alpha = surfaceAlpha), size) }`.
  - **Effects lambda order** (later = outermost = applied after earlier): `colorControls(saturation = 1f + 0.5f * VIBRANCY)` → `blur(blurPx)` → `lens(...)` **only when `Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU` (API 33)**.
  - **Pixel-space values are pre-multiplied by `GLASS_RESOLUTION_SCALE` (0.33f)** because the backdrop is recorded at 1/3 resolution: `blurPx = 8.dp * 0.33`, `lensHeightPx = (0.5 * 48.dp) * 0.33`, `lensAmountPx = (0.5 * 48.dp) * 0.33`.
  - Lens args: `refractionHeight = lensHeightPx`, `refractionAmount = lensAmountPx`, `depthEffect = true`, `chromaticAberration = true`.

#### `Modifier.lightweightGlass` — `@Composable`
```kotlin
@Composable
fun Modifier.lightweightGlass(
    shape: CornerBasedShape,
    fallbackColor: Color,
): Modifier
```
- **Does:** visual-match glass for surfaces over a stable background — same tint, highlight and hairline as `liquidGlass`, but **no backdrop capture**, so it is cheap enough for nested controls.
- **`shape`:** `CornerBasedShape` — clip + background shape + highlight outline.
- **`fallbackColor`:** `Color` — used instead of the glass tint when glass is off (`useGlass == false`).
- **Returns:** `Modifier` — `clip(shape)` → `background(...)` → optional `HighlightElement` → `border(0.5.dp, glassEdgeColor(), shape)`.
- **Behaviour / gates:** `useGlass = LocalLiquidGlassEnabled.current && isGlassSupported() && !LocalReduceDynamicBlur.current`. When `useGlass`, the background is `glassTint.copy(alpha = 0.4f)` and a `HighlightElement(shapeProvider, { Highlight.Default })` is appended; otherwise a plain solid `fallbackColor` fill with no highlight. The 0.5 dp hairline border is always applied.

#### `@Composable internal fun glassEdgeColor(): Color`
- **Does:** hairline sealing every glass edge — `Color.Black.copy(alpha = 0.08f)` on a light canvas, `Color.White.copy(alpha = 0.12f)` on dark.

#### `@Composable fun glassContentColor(): Color`
- **Does:** icon/label colour on glass — pure `Black`/`White` off the canvas luminance.

#### `@Composable fun glassIndicatorColor(): Color`
- **Does:** selected-pill scrim colour — the inverse of `glassContentColor()`.

**Internal helpers (private)**
- `private const val VIBRANCY = 1f` — saturation is set to `1f + 0.5f * VIBRANCY`.
- `private const val BLUR_RADIUS_DP = 8f` — base blur before the resolution scale.
- `private const val LENS_HEIGHT = 0.5f` / `LENS_AMOUNT = 0.5f` / `LENS_MAX_DP = 48f` — lens geometry as a fraction of a 48 dp maximum.
- `private const val SURFACE_OPACITY = 0.4f` — default tint alpha.
- `private const val GLASS_RESOLUTION_SCALE = 0.33f` — low-res recording fraction; the blur hides the upscale, 9× fewer pixels.
- `internal val GLASS_EDGE_WIDTH = 0.5.dp` — hairline width shared by both modifiers.
- `private val LightGlassTint = Color(0xFFFAFAFA)` / `private val DarkGlassTint = Color(0xFF1C1F28)` — charcoal, not near-black, so the capsule separates from the `#121212` page.
- `@Composable private fun isLightCanvas(): Boolean` — `!IOS.colors.isDark`.

---

### `ui/glass/IosOverscroll.kt` — iOS-style rubber-band overscroll for Compose scroll containers.

Adapted from Convx's `IosOverscroll.kt` (GPL-3.0). It replaces Android's stretch/glow with a `UIScrollView`-like rubber band during a drag, then critically damps the content back to rest on release. The public surface is a single `@Composable` factory; the actual work happens in an `OverscrollEffect` whose `node` is a `LayoutModifierNode` that applies `translationX`/`translationY` to the measured child.

#### `@Composable fun rememberIosOverscrollFactory(): OverscrollFactory`
- **Does:** returns an `OverscrollFactory` that produces one `IosOverscrollEffect` per scroll container, remembered against `LocalDensity` and a `rememberCoroutineScope()`.
- **Returns:** `OverscrollFactory` — hand to Compose Foundation's overscroll slot (`LocalOverscrollConfiguration` / `OverscrollConfiguration(factories = listOf(...))`) so every descendant scroll container gets the effect.
- **Behaviour:** `remember(density, scope) { IosOverscrollFactory(density, scope) }` — the factory's `equals` compares `density` by value and `scope` by identity, `hashCode = 31 * density.hashCode() + scope.hashCode()`, so it only re-creates when density/scope change.
- **Not `suspend`.**

**Modifier chain / node**
- The effect's `node: DelegatableNode = IosOverscrollNode(offsetX, offsetY, onMeasured)`.
- `IosOverscrollNode.measure` measures the child, reports `(maxWidth or placeable.width, maxHeight or placeable.height)` back to the effect as the container size, then `placeable.placeWithLayer(0, 0) { translationX = offsetX(); translationY = offsetY() }` — the stretch is a pure layer translation, never a re-layout.

**Thresholds and constants**
- `rubberBandConstant = 0.55f`
- `fallbackContainerPx = 2_000f` — used when the container dimension is 0 / unbounded.
- `maxBounceVelocity = 10_000f` px/s — release velocity is `coerceIn(-10_000, 10_000)`.
- `highVelocityThreshold = 5_000f` px/s — above this, the settle spring uses the fast stiffness.
- `normalBounceStiffness = 247f` — default settle stiffness.
- `fastBounceStiffness = 130f` — settle stiffness for |velocity| > 5000.
- **Spring:** `spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = <130|247>)` with `initialVelocity = leftoverVelocity` clamped to ±10 000. Damping ratio is `DampingRatioNoBouncy` (critically damped → no overshoot).

**Rubber-band curve** — `private fun rubberBand(rawDistance: Float, containerPx: Float): Float`
```
dimension = containerPx.takeIf { it > 0f } ?: 2000f
distance  = abs(rawDistance)
banded    = (1 - 1 / (distance * 0.55 / dimension + 1)) * dimension / 0.55
return    = banded * sign(rawDistance)
```
Self-limiting: the band approaches `dimension / 0.55` asymptotically, so a long pull never exceeds ~1.8× the container.

**Internal helpers**
- `private class IosOverscrollEffect : OverscrollEffect` — holds `rawPullX/rawPullY` (`MutableFloatState`), the cached container size, and the node.
  - `override val isInProgress: Boolean` — `rawPullX != 0f || rawPullY != 0f`.
  - `override fun applyToScroll(delta: Offset, source: NestedScrollSource, performScroll: (Offset) -> Offset): Offset` — first **pays down** any existing opposite-sign stretch (`payDown`), gives the remainder to `performScroll`, and only converts *leftover* deltas into more stretch when `source == NestedScrollSource.UserInput`. Fling leftovers are returned unconsumed so Compose cancels its decay and routes that velocity to `applyToFling`. Returns `consumed + paid + stretched`.
  - `override suspend fun applyToFling(velocity: Velocity, performFling: suspend (Velocity) -> Velocity)` — runs `performFling`, then in `coroutineScope { launch { settle(rawPullX, leftover.x) }; launch { settle(rawPullY, leftover.y) } }` settles both axes **in parallel** on the caller's dispatcher. Early-returns when not in progress and leftover is `Velocity.Zero`.
  - `private fun payDown(pull: MutableFloatState, delta: Float): Float` — consumes stretch of the opposite sign first; clamps to exactly `0f` when the delta would cross zero, so motion stays continuous.
  - `private suspend fun settle(pull: MutableFloatState, leftoverVelocity: Float)` — `animate(initialValue = pull, targetValue = 0f, initialVelocity = v, spring(NoBouncy, 247|130)) { value, _ -> pull.floatValue = value }`.
- `private class IosOverscrollNode(offsetX: () -> Float, offsetY: () -> Float, onMeasured: (Float, Float) -> Unit) : Modifier.Node(), LayoutModifierNode`.
- `private class IosOverscrollFactory(density: Density, scope: CoroutineScope) : OverscrollFactory` — `createOverscrollEffect(): OverscrollEffect = IosOverscrollEffect()`.

---

## `backdrop/`

### `ui/glass/backdrop/Backdrop.kt` — the core abstraction: "a source of pixels behind a glass".

Two members only. Every other backdrop type implements this, and `drawBackdrop` consumes it. It is deliberately coordinate-agnostic: the implementation decides whether it needs the consumer's `LayoutCoordinates`.

#### `interface Backdrop`
- **`val isCoordinatesDependent: Boolean`** — if `true`, `DrawBackdropNode` keeps the consumer's `LayoutCoordinates` in a `mutableStateOf` and passes them to `drawBackdrop` on every draw; if `false` the reference is cleared to `null` (cheaper).
- **`fun DrawScope.drawBackdrop(density: Density, coordinates: LayoutCoordinates?, layerBlock: (GraphicsLayerScope.() -> Unit)? = null): Unit`**
  - **Does:** paints the backdrop content into the current `DrawScope` (which is the recorded backdrop layer, already clipped to the shape and scaled by `backdropScale`).
  - **`density`:** `Density` — actually the `BackdropEffectScope` (it *is* a `Density`), so shapes inside can resolve dp.
  - **`coordinates`:** `LayoutCoordinates?` — the *consumer's* coordinates; null when `isCoordinatesDependent == false`.
  - **`layerBlock`:** `(GraphicsLayerScope.() -> Unit)? = null` — the consumer's optional `graphicsLayer` transform, which the backdrop must invert so sampled content stays aligned.
  - **Returns:** `Unit`.

---

### `ui/glass/backdrop/BackdropEffectScope.kt` — the receiver of the `effects { … }` block.

It is a `sealed interface` (only `BackdropEffectScopeImpl` can implement it) and extends both `Density` and `RuntimeShaderCache`. Effect functions are extension functions on it, so inside `effects { }` you can call `blur`, `lens`, `colorControls`, etc., and read `size` / `shape` / `density`. The scope accumulates a single `renderEffect` chain plus a `padding` margin.

#### `sealed interface BackdropEffectScope : Density, RuntimeShaderCache`
- **`val size: Size`** — the size effects operate on. **Vendored change:** when the backdrop is recorded at `backdropScale != 1f`, this is `scope.size * contentScale`, so shader geometry (the lens `size` uniform) matches the layer's pixel grid.
- **`val layoutDirection: LayoutDirection`** — for corner-radius mirroring.
- **`val shape: Shape`** — the consumer's *inner* shape (`shapeProvider.innerShape`), used by `lens` to derive corner radii.
- **`var padding: Float`** — extra px the recorded layer must include around the surface so blur/refraction don't sample emptiness. Written by `blur`, *subtracted* by `lens`, and read by `DrawBackdropNode` to size/translate the layer.
- **`var renderEffect: RenderEffect?`** — the accumulated chain; `null` means "no effects yet".

**Internal helpers — `internal abstract class BackdropEffectScopeImpl : BackdropEffectScope, RuntimeShaderCache`**
- `override fun obtainRuntimeShader(key: String, string: String): RuntimeShader` — delegates to a private `RuntimeShaderCacheImpl`.
- `fun update(scope: DrawScope, contentScale: Float = 1f): Boolean` — refreshes density/fontScale/size/layoutDirection from the draw; returns `true` when anything changed (the caller then re-runs the effects).
- `fun apply(effects: BackdropEffectScope.() -> Unit)` — resets `padding = 0f`, `renderEffect = null`, then invokes the block.
- `fun reset()` — restores defaults (density 1f, fontScale 1f, `Size.Unspecified`, Ltr, padding 0, renderEffect null) **and clears the shader cache**; called from `DrawBackdropNode.onDetach`.
- Defaults: `density = 1f`, `fontScale = 1f`, `size = Size.Unspecified`, `layoutDirection = LayoutDirection.Ltr`, `padding = 0f`, `renderEffect = null`.

---

### `ui/glass/backdrop/DrawBackdropModifier.kt` — the entry point and the node that renders a glass surface.

This file owns the two public `Modifier` extensions plus `DrawBackdropElement` (`ModifierNodeElement`) and `DrawBackdropNode`, which is a `LayoutModifierNode + DrawModifierNode + GlobalPositionAwareModifierNode + ObserverModifierNode`. The node creates and owns a `GraphicsLayer` from `requireGraphicsContext()`, records the backdrop into it (optionally downscaled), sets the effect chain as the layer's `renderEffect`, and draws the surface in a fixed 5-step order. Everything else in the package (`HighlightElement`, `ShadowElement`, `InnerShadowElement`) is appended here.

#### `fun Modifier.drawBackdrop(backdrop: Backdrop, shape: () -> Shape, effects: BackdropEffectScope.() -> Unit, highlight: (() -> Highlight?)? = DefaultHighlight, shadow: (() -> Shadow?)? = DefaultShadow, innerShadow: (() -> InnerShadow?)? = null, layerBlock: (GraphicsLayerScope.() -> Unit)? = null, exportedBackdrop: LayerBackdrop? = null, onDrawBehind: (DrawScope.() -> Unit)? = null, onDrawBackdrop: DrawScope.(drawBackdrop: DrawScope.() -> Unit) -> Unit = DefaultOnDrawBackdrop, onDrawSurface: (DrawScope.() -> Unit)? = null, onDrawFront: (DrawScope.() -> Unit)? = null, backdropScale: Float = 1f): Modifier`
- **Does:** composes, in this order: optional `Modifier.graphicsLayer(layerBlock)`, optional `InnerShadowElement`, optional `ShadowElement`, optional `HighlightElement`, then `DrawBackdropElement`. Each optional element is only appended when its lambda is non-null.
- **`backdrop`:** `Backdrop` — what is painted into the recorded layer; becomes the surface the effects process.
- **`shape`:** `() -> Shape` — wrapped once in a `ShapeProvider`; used for the layout clip, the lens corner radii, and the highlight/inner-shadow outlines.
- **`effects`:** `BackdropEffectScope.() -> Unit` — the effect chain builder; re-run whenever observed reads change.
- **`highlight`:** `(() -> Highlight?)? = DefaultHighlight` where `private val DefaultHighlight = { Highlight.Default }`. Pass `null` explicitly to disable the rim highlight. Non-null default ⇒ **highlight is on by default**.
- **`shadow`:** `(() -> Shadow?)? = DefaultShadow` where `private val DefaultShadow = { Shadow.Default }`. Pass `null` to disable. **On by default.**
- **`innerShadow`:** `(() -> InnerShadow?)? = null` — **off by default**; when non-null an `InnerShadowElement` is prepended.
- **`layerBlock`:** `(GraphicsLayerScope.() -> Unit)? = null` — a `graphicsLayer` transform applied to the surface *and* handed to `backdrop.drawBackdrop` so a `LayerBackdrop` can invert it.
- **`exportedBackdrop`:** `LayerBackdrop? = null` — when set, the frame already drawn (behind + backdrop + surface + front) is re-recorded into this backdrop's `graphicsLayer` so a *different* glass (e.g. the travelling selection pill) can refract this surface's own output. **Vendored change:** it reuses the layer recorded this frame instead of re-running the whole capture/effect chain upstream would re-run.
- **`onDrawBehind`:** `(DrawScope.() -> Unit)? = null` — drawn first, under the backdrop.
- **`onDrawBackdrop`:** `DrawScope.(drawBackdrop: DrawScope.() -> Unit) -> Unit = DefaultOnDrawBackdrop` (`= { it() }`) — decorator around the backdrop capture; use it to clip/translate/scale what gets captured.
- **`onDrawSurface`:** `(DrawScope.() -> Unit)? = null` — drawn over the blurred backdrop but under the children; `liquidGlass` puts the tint rect here.
- **`onDrawFront`:** `(DrawScope.() -> Unit)? = null` — drawn last, above the children.
- **`backdropScale`:** `Float = 1f` — recorded-resolution fraction, **coerced to `0.05f..1f`**. Pixel-sized effect parameters (blur radius, lens refraction) must be pre-multiplied by the same factor by the caller; the blur hides the upscaling.
- **Returns:** `Modifier` — chained.
- **Behaviour / API gates:**
  - Draw order inside `ContentDrawScope.draw()` is exactly: `onDrawBehind` → `drawBackdropLayer()` → `onDrawSurface` → `drawContent()` → `onDrawFront` → (optional export record).
  - The backdrop layer is created in `onAttach` (`requireGraphicsContext().createGraphicsLayer()`), released in `onDetach`, and is drawn with `placeWithLayer(IntOffset.Zero, layerBlock = layoutLayerBlock)` where `layoutLayerBlock = { clip = true; shape = shapeProvider.shape; compositingStrategy = CompositingStrategy.Offscreen }`.
  - **`updateEffects()` starts with `if (!isRenderEffectSupported()) return`** → **below API 31 no `RenderEffect` is ever assigned**; the layer still records and draws, just unprocessed.
  - Effects are re-evaluated through `observeReads { updateEffects() }`; `onObservedReadsChanged()` → `invalidateDrawCache()`; `DrawBackdropElement.update()` always calls `node.invalidateDrawCache()`.
  - `onGloballyPositioned` stores coordinates only when `backdrop.isCoordinatesDependent`, and always publishes them to `exportedBackdrop.layerCoordinates`.
  - `measure` does not change constraints; it only attaches the offscreen clip layer.

#### `fun Modifier.drawPlainBackdrop(backdrop: Backdrop, shape: () -> Shape, effects: BackdropEffectScope.() -> Unit, layerBlock: (GraphicsLayerScope.() -> Unit)? = null, exportedBackdrop: LayerBackdrop? = null, onDrawBehind: (DrawScope.() -> Unit)? = null, onDrawBackdrop: DrawScope.(drawBackdrop: DrawScope.() -> Unit) -> Unit = DefaultOnDrawBackdrop, onDrawSurface: (DrawScope.() -> Unit)? = null, onDrawFront: (DrawScope.() -> Unit)? = null): Modifier`
- **Does:** the same as `drawBackdrop` but **without** highlight/shadow/inner-shadow and with `backdropScale` fixed to `1f` (full resolution). Note the parameter order differs: `layerBlock` comes third here.
- **Returns:** `Modifier` — chained.
- **Behaviour:** identical API-31 gate, identical draw order.

**Internal helpers**
- `private val DefaultHighlight: () -> Highlight? = { Highlight.Default }`
- `private val DefaultShadow: () -> Shadow? = { Shadow.Default }`
- `private val DefaultOnDrawBackdrop: DrawScope.(DrawScope.() -> Unit) -> Unit = { it() }`
- `private class DrawBackdropElement(...) : ModifierNodeElement<DrawBackdropNode>` — carries all 10 properties, `inspectableProperties` named `"drawBackdrop"`, field-wise `equals`/`hashCode`; `update()` clears the old `exportedBackdrop.layerCoordinates` when the reference changes.
- `private class DrawBackdropNode(...) : LayoutModifierNode, DrawModifierNode, GlobalPositionAwareModifierNode, ObserverModifierNode, Modifier.Node()` — see behaviour above.
- `DrawBackdropNode.recordBackdropBlock` — `canvas.translate(padding, padding)` → `canvas.scale(scale, scale)` → `onDrawBackdrop { with(backdrop) { drawBackdrop(effectScope, layoutCoordinates, layerBlock) } }` → inverse scale/translate. **Allocation-sensitive:** runs every frame; the scale and translate are skipped when they are identity.
- `DrawBackdropNode.drawBackdropLayer` — `recordLayer(node, layer, IntSize(w*scale + 2*padding, h*scale + 2*padding).coerceAtLeast(1))`, sets `layer.topLeft = IntOffset(-padding, -padding)`, then draws.
- `DrawBackdropNode.drawRecordedBackdrop` — when `backdropScale != 1f`, `scale(1f / scale, pivot = Offset.Zero) { drawLayer(layer) }` (stretches the low-res layer back to full size); otherwise `drawLayer(layer)` directly.
- `DrawBackdropNode.updateEffects()` — `if (!isRenderEffectSupported()) return; effectScope.apply(effects); graphicsLayer?.renderEffect = effectScope.renderEffect; padding = effectScope.padding`.

---

### `ui/glass/backdrop/Platform.kt` — the two capability checks everything gates on.

Two top-level functions, both annotated `@ChecksSdkIntAtLeast` so the compiler/Android Lint understands the following code is API-safe.

#### `fun isRenderEffectSupported(): Boolean`
- **Does:** `Build.VERSION.SDK_INT >= Build.VERSION_CODES.S` → **API 31 / Android 12**. Required for `RenderEffect` on a `RenderNode`.
- **Guarded call sites:** `DrawBackdropNode.updateEffects`, `blur`, `colorFilter`, `effect`, `InnerShadowNode.draw`.

#### `fun isRuntimeShaderSupported(): Boolean`
- **Does:** `Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU` → **API 33 / Android 13**. Required for AGSL `RuntimeShader`.
- **Guarded call sites:** `lens`, `runtimeShaderEffect`, `HighlightStyle.Default.createShader`, `HighlightStyle.Ambient.createShader`, `HighlightNode.configurePaint`, `liquidGlass`'s lens call.

---

### `ui/glass/backdrop/RuntimeShader.kt` — a thin facade over `android.graphics.RuntimeShader`.

Exists so the vendored KMP code could keep a common `RuntimeShader` type after the `expect`/`actual` declarations were merged. There is no caching here — that is `RuntimeShaderCache`'s job.

#### `fun RuntimeShader(shaderString: String): RuntimeShader` — factory function
- **Does:** `android.graphics.RuntimeShader(shaderString)` wrapped in `AndroidRuntimeShader`.
- **`shaderString`:** `String` — `@Language("AGSL")` source.
- **Returns:** `RuntimeShader`.
- **Behaviour:** annotated `@RequiresApi(Build.VERSION_CODES.TIRAMISU)` — calling below API 33 throws.

#### `fun RuntimeShader.asComposeShader(): Shader`
- **Returns:** `androidx.compose.ui.graphics.Shader` — the underlying framework shader for `Paint.shader`.

#### `fun RuntimeShader.asAndroidRuntimeShader(): android.graphics.RuntimeShader`
- **Returns:** the raw `android.graphics.RuntimeShader`; does an unchecked cast to `AndroidRuntimeShader`.

#### `interface RuntimeShader` — 11 uniform setters
```kotlin
fun setFloatUniform(name: String, value: Float)
fun setFloatUniform(name: String, value1: Float, value2: Float)
fun setFloatUniform(name: String, value1: Float, value2: Float, value3: Float)
fun setFloatUniform(name: String, value1: Float, value2: Float, value3: Float, value4: Float)
fun setFloatUniform(name: String, values: FloatArray)
fun setIntUniform(name: String, value: Int)
fun setIntUniform(name: String, value1: Int, value2: Int)
fun setIntUniform(name: String, value1: Int, value2: Int, value3: Int)
fun setIntUniform(name: String, value1: Int, value2: Int, value3: Int, value4: Int)
fun setIntUniform(name: String, values: IntArray)
fun setColorUniform(name: String, color: Color)
```
- All delegate straight through to the framework shader; `setColorUniform` converts with `color.toArgb()`.

**Internal helpers**
- `@RequiresApi(33) internal class AndroidRuntimeShader(val shader: android.graphics.RuntimeShader) : RuntimeShader` — 1:1 delegating implementations of all 11 methods.

---

### `ui/glass/backdrop/RuntimeShaderCache.kt` — memoises compiled AGSL programs.

Compiling an AGSL string is expensive; shaders are re-used across frames and across surfaces, but uniforms are re-set each time.

#### `sealed interface RuntimeShaderCache`
- **`fun obtainRuntimeShader(key: String, @Language("AGSL") string: String): RuntimeShader`** — returns the cached instance for `key`, creating it from `string` on first use.

**Internal helpers**
- `internal class RuntimeShaderCacheImpl : RuntimeShaderCache` — `private val runtimeShaders = mutableMapOf<String, RuntimeShader>()`; `getOrPut(key) { RuntimeShader(string) }`; `fun clear()` empties the map. **Cache:** one per `BackdropEffectScopeImpl` (cleared by `reset()`) and one per `HighlightNode` (cleared on detach). The `key` is what deduplicates: `"Refraction"`, `"RefractionWithDispersion"`, `"Default"`, `"Ambient"`.

---

## `backdrop/backdrops/`

These five types are the composition layer. All implement `Backdrop`; each `remember*` factory wraps its implementation in `remember(...)` so the instance is stable across recompositions.

### `ui/glass/backdrop/backdrops/Backdrop.kt` — decorator: wrap a backdrop in a drawing transform.

#### `@Composable fun rememberBackdrop(backdrop: Backdrop, onDraw: DrawScope.(drawBackdrop: DrawScope.() -> Unit) -> Unit): Backdrop`
- **Does:** returns a `Backdrop` whose `drawBackdrop` invokes `onDraw { with(backdrop) { drawBackdrop(...) } }` — i.e. `onDraw` gets a lambda that draws the delegate, and can clip, translate, scale or interleave extra painting around it.
- **`backdrop`:** `Backdrop` — the delegate.
- **`onDraw`:** `DrawScope.(drawBackdrop: DrawScope.() -> Unit) -> Unit` — the decorator; default invocation style is `onDraw { … }` where `this` is the outer `DrawScope`.
- **Returns:** `Backdrop` (remembered on `(backdrop, onDraw)`).
- **Behaviour:** `isCoordinatesDependent` is forwarded from the delegate.

**Internal helpers**
- `@Immutable private class Backdrop(val backdrop: Backdrop, val onDraw: …) : Backdrop` — note the class and interface share a name; the class is private.

---

### `ui/glass/backdrop/backdrops/CanvasBackdrop.kt` — a backdrop that is just a draw lambda.

#### `@Composable fun rememberCanvasBackdrop(onDraw: DrawScope.() -> Unit): Backdrop`
- **Does:** returns a `Backdrop` that simply invokes `onDraw()` when asked for pixels — no coordinates, no layer, no state.
- **`onDraw`:** `DrawScope.() -> Unit` — paints whatever should be blurred behind the glass (a gradient, a solid colour, a static bitmap draw).
- **Returns:** `Backdrop` (remembered on `onDraw`).
- **Behaviour:** `isCoordinatesDependent = false`, so `DrawBackdropNode` never stores `LayoutCoordinates`.

**Internal helpers**
- `@Immutable private class CanvasBackdrop(val onDraw: DrawScope.() -> Unit) : Backdrop`.

---

### `ui/glass/backdrop/backdrops/CombinedBackdrop.kt` — sequential composition of backdrops.

#### `@Composable fun rememberCombinedBackdrop(backdrop1: Backdrop, backdrop2: Backdrop): Backdrop`
#### `@Composable fun rememberCombinedBackdrop(backdrop1: Backdrop, backdrop2: Backdrop, backdrop3: Backdrop): Backdrop`
#### `@Composable fun rememberCombinedBackdrop(vararg backdrops: Backdrop): Backdrop`
- **Does:** draw the given backdrops **in order into the same layer**, so later ones paint over earlier ones (painter's algorithm).
- **Returns:** `Backdrop`, remembered on the backdrop references (the vararg overload uses `remember(*backdrops)`).
- **Behaviour:** `isCoordinatesDependent` is the logical OR of the parts (`backdrops.any { it.isCoordinatesDependent }`), so the consumer supplies coordinates if *any* part needs them. Each part receives the same `density`, `coordinates` and `layerBlock`.

**Internal helpers**
- `@Immutable private class Combined2Backdrops(backdrop1, backdrop2) : Backdrop`
- `@Immutable private class Combined3Backdrops(backdrop1, backdrop2, backdrop3) : Backdrop`
- `@Immutable private class CombinedBackdrops(vararg val backdrops: Backdrop) : Backdrop`

---

### `ui/glass/backdrop/backdrops/EmptyBackdrop.kt` — the no-op default.

#### `@Stable fun emptyBackdrop(): Backdrop`
- **Does:** returns the shared `EmptyBackdrop` singleton.
- **Returns:** `Backdrop` whose `drawBackdrop { }` body is empty and `isCoordinatesDependent = false`.
- **Behaviour:** useful as a neutral default / placeholder when nothing should be sampled; effects still run over transparent content.

**Internal helpers**
- `@Immutable private object EmptyBackdrop : Backdrop` — no allocation per call.

---

### `ui/glass/backdrop/backdrops/LayerBackdrop.kt` — samples a previously recorded `GraphicsLayer` (the app screen).

This is the type `LocalAppBackdrop` holds. It is coordinate-dependent: it must know where *it* lives on screen and where the *consumer* lives, so it can offset the sampled layer correctly.

#### `@Composable fun rememberLayerBackdrop(graphicsLayer: GraphicsLayer = rememberGraphicsLayer(), onDraw: ContentDrawScope.() -> Unit = DefaultOnDraw): LayerBackdrop`
- **Does:** creates a `LayerBackdrop` remembered on `(graphicsLayer, onDraw)`.
- **`graphicsLayer`:** `GraphicsLayer = rememberGraphicsLayer()` — the layer that will hold the recorded content (written to by `Modifier.layerBackdrop`).
- **`onDraw`:** `ContentDrawScope.() -> Unit = DefaultOnDraw` where `private val DefaultOnDraw: ContentDrawScope.() -> Unit = { drawContent() }` — what gets recorded into the layer when `layerBackdrop` is used as the recorder.
- **Returns:** `LayerBackdrop`.

#### `@Stable class LayerBackdrop internal constructor(val graphicsLayer: GraphicsLayer, internal val onDraw: ContentDrawScope.() -> Unit) : Backdrop`
- **`val isCoordinatesDependent = true`** — always.
- **`internal var layerCoordinates: LayoutCoordinates? by mutableStateOf(null)`** — published by `Modifier.layerBackdrop` (the recorder) and by `DrawBackdropNode` when it is used as an `exportedBackdrop`.
- **`DrawScope.drawBackdrop(density, coordinates, layerBlock)` behaviour:**
  1. Returns immediately if either `coordinates` (consumer) or `layerCoordinates` (owner) is `null` → **no-op fallback**.
  2. Inside `withTransform`:
     - if `layerBlock != null`, applies the **inverse** of the consumer's graphics-layer transform using a cached `InverseLayerScope.inverseTransform(density, layerBlock)`;
     - computes `offset = layerCoordinates.localPositionOf(coordinates)`, falling back to `coordinates.positionInWindow() - layerCoordinates.positionInWindow()` when `localPositionOf` throws (outer transformations — see the `TODO` in source);
     - `translate(-offset.x, -offset.y)`.
  3. `drawLayer(graphicsLayer)` under that transform.

**Internal helpers**
- `private fun obtainInverseLayerScope(): InverseLayerScope` — reuses a single instance, calling `reset()` on reuse (avoids per-frame allocation).

---

### `ui/glass/backdrop/backdrops/LayerBackdropModifier.kt` — the recorder half of `LayerBackdrop`.

#### `fun Modifier.layerBackdrop(backdrop: LayerBackdrop): Modifier`
- **Does:** wraps the receiver so its content is **recorded once into `backdrop.graphicsLayer` and then blitted to screen**, and publishes this node's `LayoutCoordinates` to `backdrop.layerCoordinates`.
- **`backdrop`:** `LayerBackdrop` — the destination.
- **Returns:** `Modifier` — chained via `LayerBackdropElement`.
- **Behaviour:** this modifier normally wraps the *app root*; every glass surface then samples that layer. Draw order inside the node:
  1. `if (size.width < 1f || size.height < 1f) { drawContent(); return }` — degenerate-size guard (a zero-size record would make the page vanish, since unlike upstream there is no direct draw left).
  2. `recordLayer(this@LayerBackdropNode, backdrop.graphicsLayer) { backdrop.onDraw(this@draw) }` — **vendored change:** record *first*, then composite. Upstream drew to screen and then re-drew into the layer, putting the entire app through the draw pass twice every frame; recording first and blitting the finished layer produces the same pixels in one pass.
  3. `drawLayer(backdrop.graphicsLayer)`.
  - **Known trade-off (documented in source):** the layer is the node's own size, so a child painting outside its bounds is clipped — a child growing a shadow past the edge would lose it (upstream would not).
  - `onGloballyPositioned` sets `backdrop.layerCoordinates = coordinates` when attached; `onDetach` clears it (and `update()` clears it when the backdrop reference changes).

**Internal helpers**
- `private class LayerBackdropElement(val backdrop: LayerBackdrop) : ModifierNodeElement<LayerBackdropNode>` — inspector name `"layerBackdrop"`.
- `private class LayerBackdropNode(var backdrop: LayerBackdrop) : DrawModifierNode, GlobalPositionAwareModifierNode, Modifier.Node()`.

---

## `backdrop/effects/`

Effect functions are **extension functions on `BackdropEffectScope`**, called inside `drawBackdrop(effects = { … })`. They all mutate two scope properties: `renderEffect` (chained) and `padding` (a margin the recording layer must include). Chaining rule — `RenderEffect?.chain(other)` makes `other` the **outer** effect, so **later calls process the output of earlier calls**: `colorControls` → `blur` → `lens` means the lens samples blurred, saturation-boosted content.

### `ui/glass/backdrop/effects/Blur.kt` — Gaussian blur of the backdrop.

#### `fun BackdropEffectScope.blur(radius: Float, edgeTreatment: TileMode = TileMode.Clamp)`
- **Does:** wraps the current chain in `BlurEffect(renderEffect, radius, radius, edgeTreatment)` (isotropic).
- **`radius`:** `Float` — px, `@FloatRange(from = 0.0)`. **Early-returns if `radius <= 0f`.**
- **`edgeTreatment`:** `TileMode = TileMode.Clamp` — what to sample outside the layer.
- **Returns:** `Unit`.
- **Behaviour / gates:** `if (!isRenderEffectSupported()) return` → **no-op below API 31**. **Padding rule:** `padding` is raised to `radius` only when `edgeTreatment != TileMode.Clamp || renderEffect != null` — i.e. a first, clamping blur needs no margin (clamp tiles it), but any subsequent effect does, because the layer edge would otherwise be visible.

---

### `ui/glass/backdrop/effects/ColorFilter.kt` — color-matrix effects.

#### `fun BackdropEffectScope.colorFilter(colorFilter: ColorFilter)`
- **Does:** `renderEffect = ColorFilterEffect(renderEffect, colorFilter)` — wraps the chain in a color-filter effect.
- **`colorFilter`:** `ColorFilter` — any Compose filter.
- **Returns:** `Unit`. **Gate:** `if (!isRenderEffectSupported()) return` → no-op below API 31.

#### `fun BackdropEffectScope.opacity(alpha: Float)`
- **Does:** multiplies alpha via a `ColorMatrix` whose last diagonal entry is `alpha` (`[1,0,0,0,0 / 0,1,0,0,0 / 0,0,1,0,0 / 0,0,0,alpha,0]`).
- **`alpha`:** `Float` — `@FloatRange(from = 0.0, to = 1.0)`.
- **Returns:** `Unit`.

#### `fun BackdropEffectScope.colorControls(brightness: Float = 0f, contrast: Float = 1f, saturation: Float = 1f)`
- **Does:** iOS-style color controls; builds a `ColorMatrixColorFilter` and applies it via `colorFilter`.
- **`brightness`:** `Float = 0f` — additive, folded into the translation column.
- **`contrast`:** `Float = 1f` — scales the luminance weights and re-centres on 0.5.
- **`saturation`:** `Float = 1f` — mixes the luminance-preserving matrix with identity using weights `0.213 / 0.715 / 0.072`.
- **Returns:** `Unit`.
- **Behaviour:** **early-returns (no-op) when `brightness == 0f && contrast == 1f && saturation == 1f`** — the identity case allocates nothing.
- **Matrix construction:** `invSat = 1 - saturation`; `r = 0.213*invSat`, `g = 0.715*invSat`, `b = 0.072*invSat`; `t = (0.5 - c*0.5 + brightness) * 255f`; then rows `cr+cs, cg, cb, 0, t` / `cr, cg+cs, cb, 0, t` / `cr, cg, cb+cs, 0, t` / `0,0,0,1,0` where `cr = c*r`, `cg = c*g`, `cb = c*b`, `cs = c*s`.

#### `fun BackdropEffectScope.vibrancy()`
- **Does:** applies the pre-built `private val VibrantColorFilter = colorControlsColorFilter(saturation = 1.5f)` — a 50 % saturation boost.
- **Returns:** `Unit`. (The app's `liquidGlass` instead calls `colorControls(saturation = 1f + 0.5f * VIBRANCY)` inline, which is the same value.)

**Internal helpers**
- `private fun colorControlsColorFilter(brightness: Float = 0f, contrast: Float = 1f, saturation: Float = 1f): ColorFilter` — builds the `ColorMatrixColorFilter` described above.

---

### `ui/glass/backdrop/effects/Lens.kt` — rounded-rect edge refraction (the "liquid" in liquid glass).

#### `fun BackdropEffectScope.lens(refractionHeight: Float, refractionAmount: Float, depthEffect: Boolean = false, chromaticAberration: Boolean = false)`
- **Does:** appends a `RuntimeShaderEffect` that displaces samples within a band of width `refractionHeight` inside the rounded-rect boundary, producing the magnified/compressed glass rim.
- **`refractionHeight`:** `Float` — px, `@FloatRange(from = 0.0)`; depth of the band measured inward from the edge.
- **`refractionAmount`:** `Float` — px, `@FloatRange(from = 0.0)`; **negated before upload** (`setFloatUniform("refractionAmount", -refractionAmount)`) because the SDF gradient points outward.
- **`depthEffect`:** `Boolean = false` — uploaded as `1f`/`0f`; blends the SDF normal with the radial direction from the centre so the whole surface subtly magnifies, not just the rim.
- **`chromaticAberration`:** `Boolean = false` — selects the dispersion shader and uploads `chromaticAberration = 1f`.
- **Returns:** `Unit`.
- **Behaviour / gates:**
  - `if (!isRuntimeShaderSupported()) return` → **complete no-op below API 33** (this is why `liquidGlass` guards the call with `SDK_INT >= TIRAMISU`).
  - `if (refractionHeight <= 0f || refractionAmount <= 0f) return`.
  - **Padding:** `if (padding > 0f) padding = (padding - refractionHeight).fastCoerceAtLeast(0f)` — the lens shrinks any margin the earlier `blur` contributed.
  - **Shader choice:** `chromaticAberration == false` → key `"Refraction"` / `RoundedRectRefractionShaderString`; `chromaticAberration == true` → key `"RefractionWithDispersion"` / `RoundedRectRefractionWithDispersionShaderString`. Both obtained through the scope's `RuntimeShaderCache`, so the program is compiled once.
  - **Uniforms set:** `size` (float2 = `size.width, size.height`), `offset` (float2 = `-padding, -padding`), `cornerRadii` (float4 from the `FloatArray` below), `refractionHeight`, `refractionAmount` (**negated**), `depthEffect` (1/0), and `chromaticAberration` (1) only when enabled.
  - `RuntimeShaderEffect(shader, "content")` binds the `uniform shader content` slot to the layer's contents.
  - **Throws `UnsupportedOperationException("Only RoundedRectangularShape or CornerBasedShape is supported in lens effects.")` when the shape is neither `AbsoluteRoundedCornerShape` nor `CornerBasedShape`.**

**Internal helpers**
- `private val BackdropEffectScope.cornerRadii: FloatArray?` — resolves `[topLeft, topRight, bottomRight, bottomLeft]` px, each `fastCoerceAtMost(size.minDimension / 2f)`. Handles `AbsoluteRoundedCornerShape` (direct) and `CornerBasedShape` (start/end swapped for RTL via `layoutDirection == LayoutDirection.Ltr`); returns `null` otherwise. Support for `io.github.kyant0:shapes`' `RoundedRectangularShape` was dropped during vendoring so the sources have no external dependency.
- `private fun throwUnsupportedSDFException(): Nothing`.

---

### `ui/glass/backdrop/effects/RenderEffect.kt` — raw effect chaining helpers.

#### `fun BackdropEffectScope.effect(effect: RenderEffect)`
- **Does:** `renderEffect = renderEffect.chain(effect)`.
- **`effect`:** `RenderEffect` — appended as the new **outer** effect.
- **Returns:** `Unit`. **Gate:** `if (!isRenderEffectSupported()) return` → no-op below API 31.

#### `fun BackdropEffectScope.runtimeShaderEffect(key: String, @Language("AGSL") shaderString: String, uniformShaderName: String, block: RuntimeShader.() -> Unit)`
- **Does:** obtains (or reuses from cache) the shader for `key`, runs `block` to set its uniforms, wraps it in `RuntimeShaderEffect(runtimeShader, uniformShaderName)`, and chains it.
- **`key`:** `String` — the cache key; **must be stable per shader variant**, since a different `shaderString` under the same key would be silently ignored.
- **`shaderString`:** `String` — `@Language("AGSL")` source.
- **`uniformShaderName`:** `String` — the name of the `uniform shader` slot to bind (e.g. `"content"`).
- **`block`:** `RuntimeShader.() -> Unit` — uniform upload; runs on every call (each frame the effects are rebuilt).
- **Returns:** `Unit`. **Gate:** `if (!isRuntimeShaderSupported()) return` → no-op below API 33.

---

## `backdrop/highlight/`

### `ui/glass/backdrop/highlight/Highlight.kt` — the rim-highlight value type.

#### `data class Highlight(val width: Dp = 0.5f.dp, val blurRadius: Dp = width / 2f, @param:FloatRange(from = 0.0, to = 1.0) val alpha: Float = 1f, val style: HighlightStyle = HighlightStyle.Default)`
- **Does:** describes the specular hairline that runs along the glass outline.
- **`width`:** `Dp = 0.5f.dp` — stroke width of the rim; `<= 0f` disables the highlight entirely.
- **`blurRadius`:** `Dp = width / 2f` — mask-filter blur applied to the stroke (default is fully soft).
- **`alpha`:** `Float = 1f`, range 0..1 — applied as `highlightLayer.alpha`.
- **`style`:** `HighlightStyle = HighlightStyle.Default` — supplies the paint colour, blend mode and (optionally) the AGSL shader.
- **Returns:** n/a (data class).
- **Companion:** `@Stable val Default: Highlight = Highlight()`, `@Stable val Ambient: Highlight = Highlight(style = HighlightStyle.Ambient)`, `@Stable val Plain: Highlight = Highlight(style = HighlightStyle.Plain)`.

---

### `ui/glass/backdrop/highlight/HighlightStyle.kt` — how the rim gets its light.

#### `interface HighlightStyle` (`@Immutable`)
- **`val color: Color`** — paint colour (alpha stripped before upload where a shader is used).
- **`val blendMode: BlendMode`** — applied to the recording layer, not the paint.
- **`fun DrawScope.createShader(shape: Shape, runtimeShaderCache: RuntimeShaderCache): RuntimeShader?`** — returns `null` when no shader is needed or the API is too low; otherwise returns a *cached* shader with fresh uniforms.

**Implementations**

#### `data class Plain(color: Color = Color.White.copy(alpha = 0.38f), blendMode: BlendMode = BlendMode.Plus) : HighlightStyle`
- **Does:** a flat hairline — `createShader` always returns `null`, so the stroked outline is painted with `color` unmodified.

#### `data class Default(color: Color = Color.White.copy(alpha = 0.5f), blendMode: BlendMode = BlendMode.Plus, angle: Float = 45f, falloff: Float = 1f) : HighlightStyle`
- **`color`:** `Color = Color.White.copy(alpha = 0.5f)` — uploaded as `color.copy(alpha = 1f)` (the layer supplies overall alpha).
- **`blendMode`:** `BlendMode = BlendMode.Plus` — additive, so it reads as light.
- **`angle`:** `Float = 45f` — degrees; converted with `angle * (PI / 180f).toFloat()` before upload.
- **`falloff`:** `Float = 1f`, `@FloatRange(from = 0.0)` — exponent of the edge falloff.
- **`createShader`:** returns `null` when `!isRuntimeShaderSupported()` (**below API 33**); otherwise obtains key `"Default"` / `DefaultHighlightShaderString` and sets `size`, `cornerRadii`, `color`, `angle`, `falloff`.

#### `data class Ambient(intensity: Float = 0.38f) : HighlightStyle`
- **`intensity`:** `Float = 0.38f`, range 0..1 — becomes `color = Color.White.copy(alpha = intensity)`.
- **`blendMode`:** `DrawScope.DefaultBlendMode` (overridden as a val, not a constructor param).
- **`createShader`:** `null` below API 33; otherwise key `"Ambient"` / `AmbientHighlightShaderString`, setting `size`, `cornerRadii`, `angle = 45f * (PI / 180f)`, `falloff = 1f`.

**Companion:** `@Stable val Default: Default = Default()`, `@Stable val Ambient: Ambient = Ambient()`, `@Stable val Plain: Plain = Plain()`.

**Internal helpers**
- `private fun DrawScope.getCornerRadii(shape: Shape): FloatArray` — `[topLeft, topRight, bottomRight, bottomLeft]`, each coerced to `size.minDimension / 2f`; **returns `FloatArray(4) { maxRadius }` for any non-`CornerBasedShape`** (a safe full-radius fallback rather than an exception, unlike `lens`).

---

### `ui/glass/backdrop/highlight/HighlightModifier.kt` — draws the highlight.

There is **no public `Modifier.highlight(...)` extension**; the highlight is installed by `drawBackdrop(highlight = { … })`, which appends the internal element below.

#### `internal class HighlightElement(val shapeProvider: ShapeProvider, val highlight: () -> Highlight?) : ModifierNodeElement<HighlightNode>`
- **Does:** inspector name `"highlight"`; `update()` reassigns both fields and calls `invalidateDraw()`.

#### `internal class HighlightNode(var shapeProvider: ShapeProvider, var highlight: () -> Highlight?) : DrawModifierNode, Modifier.Node()`
- **`override val shouldAutoInvalidate = false`** — explicit invalidation only.
- **Draw behaviour:**
  1. `val highlight = highlight()`; if `null` or `highlight.width.value <= 0f` → `return drawContent()` (no-op path).
  2. `drawContent()` first — the highlight is composited **on top** of the surface and children.
  3. Recording layer size `IntSize(ceil(size.width) + 2, ceil(size.height) + 2)` (the +2 pairs with the `translate(1, 1)` used inside so the blur/stroke can spill).
  4. `outline = shapeProvider.shape.createOutline(size, layoutDirection, density)`; a reusable `Path` is kept **only when the outline is `Outline.Rounded`** (`clipPath` field, allocated lazily, nulled on detach).
  5. `configurePaint(highlight)` then `highlightLayer.alpha = highlight.alpha`, `highlightLayer.blendMode = highlight.style.blendMode`.
  6. `highlightLayer.record(safeSize) { translate(1f, 1f) { canvas.save(); canvas.clipOutline(outline, clipPath); canvas.drawOutline(outline, paint); canvas.restore() } }` — a **stroked** outline (`PaintingStyle.Stroke`), clipped to itself.
  7. `translate(-1f, -1f) { drawLayer(highlightLayer) }`.
- **`configurePaint(highlight)`:**
  - `paint.color = highlight.style.color`
  - `paint.strokeWidth = ceil(highlight.width.toPx().fastCoerceAtMost(size.minDimension / 2f)) * 2f` — clamped to the half-min-dimension and doubled (stroke straddles the outline).
  - `paint.blur(highlight.blurRadius.toPx())` → `BlurMaskFilter` (null when radius ≤ 0).
  - `if (isRuntimeShaderSupported()) paint.setRuntimeShader(with(highlight.style) { createShader(shapeProvider.shape, runtimeShaderCache) })` — **below API 33 no shader is attached**, so a `Default`/`Ambient` style degrades to a flat stroked colour.
- **Lifecycle:** `onAttach` creates the `GraphicsLayer`; `onDetach` releases it, nulls `clipPath`, clears `runtimeShaderCache`, and nulls `prevStyle`.
- **Cache:** `private val runtimeShaderCache = RuntimeShaderCacheImpl()` — one per node, keyed `"Default"` / `"Ambient"`.

---

## `backdrop/internal/`

### `ui/glass/backdrop/internal/InverseLayerScope.kt` — inverts a consumer's `graphicsLayer` transform.

A hand-rolled `GraphicsLayerScope` implementation used by `LayerBackdrop.drawBackdrop` to undo the consumer's `layerBlock` before sampling, so a glass surface that is itself scaled/rotated/translated still reads the recorded app layer in the correct place. Only `rotationZ`, `scaleX` and `scaleY` are actually inverted — translations, alpha and render effects are captured but not compensated.

#### `internal class InverseLayerScope : GraphicsLayerScope`
- **Does:** holds a full set of `GraphicsLayerScope` properties with reset-friendly defaults (`alpha` starts `0f`, everything else mirrors the interface defaults), plus a lazily created `Matrix`.
- **Properties:** `size`, `density`, `fontScale`, `scaleX`, `scaleY`, `alpha`, `translationX`, `translationY`, `shadowElevation`, `ambientShadowColor`, `spotShadowColor`, `rotationX`, `rotationY`, `rotationZ`, `cameraDistance`, `transformOrigin`, `shape`, `clip`, `renderEffect`, `blendMode`, `colorFilter`, `compositingStrategy`.
- **`fun DrawTransform.inverseTransform(density: Density, layerBlock: GraphicsLayerScope.() -> Unit)`** — stores `size`/`density`/`fontScale` from the draw, runs `layerBlock()` to capture the requested transform, then calls `inverseTransformAtTopLeft(rotationZ, scaleX, scaleY)`.
- **`fun reset()`** — restores every property to its default and nulls the cached `Matrix`. Called by `LayerBackdrop.obtainInverseLayerScope()` on reuse, so **one instance serves every frame** (no per-draw allocation).
- **Behaviour:** because the consumer's `Modifier.graphicsLayer` is applied *outside* this draw, the recorded backdrop must be drawn with the inverse transform applied at the **top-left origin** (`Offset.Zero`), not the layer's `TransformOrigin.Center`.

**Internal helpers**
- `private fun DrawTransform.inverseTransformAtTopLeft(rotationZ: Float = 0f, scaleX: Float = 1f, scaleY: Float = 1f)` — when `rotationZ == 0f` it just `scale(1f / scaleX, 1f / scaleY, Offset.Zero)` (skipped if either scale is 0). With rotation it builds the 2×2 matrix `[[rcz*scaleX, rsz*scaleY], [-rsz*scaleX, rcz*scaleY]]` in degrees (`rotationZ * PI / 180`), takes the inverse via `det = a00*a11 - a01*a10` (bails out when `det == 0`), and applies it with `transform(matrix)`. Returns without touching anything when `matrix.values.size < 16`.

### `ui/glass/backdrop/internal/Shaders.kt` — all AGSL sources.

Four shader strings plus one shared helper snippet. The helper is `private const val RoundedRectSDF` and is spliced into every shader with `$RoundedRectSDF`.

**Shared snippet `RoundedRectSDF`** (functions, not a shader):
- `float radiusAt(float2 coord, float4 radii)` — picks the corner radius for the pixel's quadrant: `coord.x >= 0` → right side, `coord.y <= 0` → top. Combined with the caller's corner order this maps to `[topLeft, topRight, bottomRight, bottomLeft]`.
- `float sdRoundedRect(float2 coord, float2 halfSize, float radius)` — the standard rounded-box signed distance (negative inside).
- `float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius)` — analytic normal of that SDF: normalized outward vector on the corner arcs/edges, axis-aligned step vector on the flat interior.

#### `internal const val RoundedRectRefractionShaderString`
- **Uniforms (exact):**
  ```
  uniform shader content;
  uniform float2 size;
  uniform float2 offset;
  uniform float4 cornerRadii;
  uniform float refractionHeight;
  uniform float refractionAmount;
  uniform float depthEffect;
  ```
- **What it does, plainly:** for each pixel it centres the coordinate (`(coord + offset) - halfSize`), picks the local corner radius, and evaluates the rounded-rect SDF. If the pixel is deeper inside than `refractionHeight` (`-sd >= refractionHeight`) it returns `content.eval(coord)` unchanged. Inside the rim band it computes `d = circleMap(1 - (-sd)/refractionHeight) * refractionAmount`, where `circleMap(x) = 1 - sqrt(1 - x*x)` is a quarter-circle profile — displacement ramps up smoothly from zero at the very edge and saturates inward — then takes the direction `grad = normalize(gradSdRoundedRect(...) + depthEffect * normalize(centeredCoord))` (the shape normal, optionally blended with the radial direction from the centre for the `depthEffect` "bulge"), and finally **samples `content` at `coord + d * grad`**. The visual result is the compressed/magnified rim of a glass lens: content near the edge is pulled inward and stretched along the boundary.
- **Helper also declared here:** `float circleMap(float x)`.

#### `internal val RoundedRectRefractionWithDispersionShaderString`
- **Uniforms (exact):**
  ```
  uniform shader content;
  uniform float2 size;
  uniform float2 offset;
  uniform float4 cornerRadii;
  uniform float refractionHeight;
  uniform float refractionAmount;
  uniform float depthEffect;
  uniform float chromaticAberration;
  ```
  (identical to the plain shader plus `chromaticAberration`)
- **What it does, plainly:** computes the same refraction displacement `d * grad` as above, then adds chromatic dispersion. It derives `dispersionIntensity = chromaticAberration * ((centeredCoord.x * centeredCoord.y) / (halfSize.x * halfSize.y))` — i.e. **zero along the centre axes and strongest in the four corners** — and `dispersedCoord = d * grad * dispersionIntensity`. It then makes **seven `content.eval` taps** at `refractedCoord + dispersedCoord * {1, 2/3, 1/3, 0, -1/3, -2/3, -1}` (labelled red, orange, yellow, green, cyan, blue, purple) and accumulates channels with these weights:
  - red: `r += red.r / 3.5`, `a += red.a / 7.0`
  - orange: `r += orange.r / 3.5`, `g += orange.g / 7.0`, `a += orange.a / 7.0`
  - yellow: `r += yellow.r / 3.5`, `g += yellow.g / 3.5`, `a += yellow.a / 7.0`
  - green: `g += green.g / 3.5`, `a += green.a / 7.0`
  - cyan: `g += cyan.g / 3.5`, `b += cyan.b / 3.0`, `a += cyan.a / 7.0`
  - blue: `b += blue.b / 3.0`, `a += blue.a / 7.0`
  - purple: `r += purple.r / 7.0`, `b += purple.b / 3.0`, `a += purple.a / 7.0`

  The result is rainbow fringing along the refracted rim, strongest where the dispersion axis meets the corners.

#### `internal const val DefaultHighlightShaderString`
- **Uniforms (exact):**
  ```
  uniform float2 size;
  uniform float4 cornerRadii;
  layout(color) uniform half4 color;
  uniform float angle;
  uniform float falloff;
  ```
- **What it does, plainly:** computes the shape normal at the pixel (`gradSdRoundedRect` with `gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y))`), forms the light vector `normal = float2(cos(angle), sin(angle))`, and returns `color * pow(abs(dot(grad, normal)), falloff)`. Because the paint is a **stroked outline clipped to the outline**, this lights only the rim: brightness peaks where the outline faces `angle` (default 45°) and falls to zero around the perimeter at `falloff` exponent. It has **no `content` sampler** — it is a pure gradient shader used as `Paint.shader`.

#### `internal const val AmbientHighlightShaderString`
- **Uniforms (exact):**
  ```
  uniform float2 size;
  uniform float4 cornerRadii;
  uniform float angle;
  uniform float falloff;
  ```
  (no `color` uniform — the colour comes from the paint)
- **What it does, plainly:** same normal·light dot product and `pow(abs(d), falloff)` intensity, but then `float t = step(0.0, d)` and returns `half4(t, t, t, 1.0) * intensity`. The step masks the shader to **only the light-facing half of the perimeter** (`d >= 0`), so the highlight appears on the top-left-ish rim and vanishes on the opposite side — a soft ambient glow rather than a directional specular line.

---

### `ui/glass/backdrop/internal/RenderEffect.kt` — Android `RenderEffect` factories.

#### `@RequiresApi(31) internal fun RenderEffect?.chain(other: RenderEffect): RenderEffect`
- **Does:** when `this != null`, `android.graphics.RenderEffect.createChainEffect(other.asAndroidRenderEffect(), this.asAndroidRenderEffect()).asComposeRenderEffect()` — **`other` becomes the outer effect**, so it processes the output of the existing chain. Returns `other` when the receiver is `null`.
- **Gate:** `@RequiresApi(Build.VERSION_CODES.S)` — callers check `isRenderEffectSupported()` first.

#### `@RequiresApi(33) internal fun RuntimeShaderEffect(runtimeShader: RuntimeShader, uniformShaderName: String): RenderEffect`
- **Does:** `RenderEffect.createRuntimeShaderEffect(shader, uniformShaderName)` — binds the named `uniform shader` slot to the layer contents.
- **Gate:** `@RequiresApi(Build.VERSION_CODES.TIRAMISU)`.

#### `@RequiresApi(31) internal fun ColorFilterEffect(renderEffect: RenderEffect?, colorFilter: ColorFilter): RenderEffect`
- **Does:** `createColorFilterEffect(colorFilter, existing)` when a chain exists, otherwise `createColorFilterEffect(colorFilter)`.

---

### `ui/glass/backdrop/internal/LayerRecorder.kt` — records a `GraphicsLayer` with the right density.

#### `internal fun DrawScope.recordLayer(node: DelegatableNode, layer: GraphicsLayer, size: IntSize = this.size.toIntSize(), block: DrawScope.() -> Unit)`
- **Does:** `layer.record(size) { … }` while temporarily swapping `drawContext.density` to `node.requireDensity()` (restored in a `finally`).
- **`node`:** `DelegatableNode` — **vendored change:** upstream used an experimental Kotlin context parameter (`context(node: DelegatableNode)`), which would have required `-Xcontext-parameters` app-wide; the node is an explicit parameter instead.
- **`size`:** `IntSize = this.size.toIntSize()` — pass an explicit size to record at reduced resolution (`DrawBackdropNode` passes `size * backdropScale + 2 * padding`, floored at 1).
- **Allocation-sensitive path:** called every frame by `DrawBackdropNode`, `LayerBackdropNode` and the export record; it allocates only the recording itself (no per-frame wrapper objects).

---

### `ui/glass/backdrop/internal/Outline.kt` — clip helper.

#### `internal fun Canvas.clipOutline(outline: Outline, path: Path?)`
- **Does:** `Outline.Rectangle` → `clipRect(rect)`; `Outline.Rounded` → `path!!.rewind()`, `addRoundRect`, `clipPath(path)` (reuses the caller's path — **`path` must be non-null for `Outline.Rounded`**, which is why `HighlightNode`/`InnerShadowNode` lazily allocate one); `Outline.Generic` → `clipPath(outline.path)`.

---

### `ui/glass/backdrop/internal/Paint.kt` — framework-paint helpers.

#### `internal fun Paint.blur(radius: Float)`
- **Does:** `asFrameworkPaint().maskFilter = if (radius > 0f) BlurMaskFilter(radius, BlurMaskFilter.NORMAL) else null`.

#### `internal fun Paint.setRuntimeShader(runtimeShader: RuntimeShader?)`
- **Does:** `asFrameworkPaint().shader = runtimeShader?.asAndroidRuntimeShader()` — passing `null` clears the shader (this is how a style degrades below API 33).

---

### `ui/glass/backdrop/internal/ShapeProvider.kt` — memoised shape/outline resolution.

#### `internal class ShapeProvider(val shapeBlock: () -> Shape)` (`@Immutable`)
- **`val innerShape: Shape`** — `shapeBlock()` every read; handed to `BackdropEffectScope.shape` (so `lens` sees the raw, un-wrapped shape).
- **`val shape: Shape`** — an anonymous `Shape` whose `createOutline(size, layoutDirection, density)` **caches the last `Outline`**: it invalidates when the shape instance changes, and recomputes only when `size`, `layoutDirection` or `density` also changed. Prevents per-frame outline allocation for static shapes.
- **Why it exists:** one instance is shared by the layout clip, the lens radii, the highlight stroke and the inner shadow, so the outline is computed once per geometry change instead of four times per frame.

---

## `backdrop/shadow/`

### `ui/glass/backdrop/shadow/Shadow.kt` — the drop-shadow value type.

#### `data class Shadow(radius: Dp = 24f.dp, offset: DpOffset = DpOffset(0f.dp, radius / 6f), color: Color = Color.Black.copy(alpha = 0.1f), @param:FloatRange(from = 0.0, to = 1.0) val alpha: Float = 1f, val blendMode: BlendMode = DrawScope.DefaultBlendMode)`
- **`radius`:** `Dp = 24f.dp` — blur radius; drives both the `BlurMaskFilter` and the recording layer's size.
- **`offset`:** `DpOffset = DpOffset(0f.dp, radius / 6f)` — default is a slight downward push (4 dp at the default radius).
- **`color`:** `Color = Color.Black.copy(alpha = 0.1f)` — very soft.
- **`alpha`:** `Float = 1f`, range 0..1 — applied as `shadowLayer.alpha`.
- **`blendMode`:** `BlendMode = DrawScope.DefaultBlendMode` — applied as `shadowLayer.blendMode`.
- **Companion:** `@Stable val Default: Shadow = Shadow()`.

---

### `ui/glass/backdrop/shadow/ShadowModifier.kt` — draws the drop shadow under the surface.

No public `Modifier.shadow(...)` extension exists; it is installed by `drawBackdrop(shadow = { … })`.

#### `internal class ShadowElement(val shapeProvider: ShapeProvider, val shadow: () -> Shadow?) : ModifierNodeElement<ShadowNode>`
- **Does:** inspector name `"shadow"`; `update()` reassigns and `invalidateDraw()`s.

#### `internal class ShadowNode(var shapeProvider: ShapeProvider, var shadow: () -> Shadow?) : DrawModifierNode, Modifier.Node()`
- **`override val shouldAutoInvalidate = false`**.
- **Draw behaviour:**
  1. `val shadow = shadow() ?: return drawContent()` — null ⇒ nothing but content.
  2. Recording layer size: `IntSize(ceil(size.width + radius * 4f + offsetX), ceil(size.height + radius * 4f + offsetY))` — the `4 × radius` margin makes room for the blur spill.
  3. `shadowLayer.alpha` / `shadowLayer.blendMode` from the value type; the layer is created in `onAttach` with `compositingStrategy = CompositingStrategy.Offscreen`.
  4. `shadowLayer.record(shadowSize) { translate(radius*2 + offsetX, radius*2 + offsetY) { canvas.drawOutline(outline, paint); canvas.translate(-offsetX, -offsetY); canvas.drawOutline(outline, ShadowMaskPaint); canvas.translate(offsetX, offsetY) } }` — first a blurred, offset filled outline (the `paint` carries `color` + `BlurMaskFilter(radius)`), then the *same* outline shifted back by `(-offsetX, -offsetY)` drawn with `BlendMode.Clear`. **What survives is only the shadow outside the shape** — the classic "draw shadow, punch the shape out of it" trick.
  5. `translate(-radius * 2f, -radius * 2f) { drawLayer(shadowLayer) }` — puts the recording back in surface coordinates.
  6. `drawContent()` last — so the shadow sits **under** the backdrop/tint/children.
  7. Unlike `InnerShadowNode`, this node does **not** clip the blitted layer to the outline (it must not be, since the shadow lives outside it).
- **`configurePaint(shadow)`:** `paint.color = shadow.color`; `paint.blur(shadow.radius.toPx())`.
- **Lifecycle:** `onAttach` creates the offscreen layer, `onDetach` releases it. No cache beyond the retained layer and paint.

**Internal helpers**
- `private val ShadowMaskPaint = Paint().apply { blendMode = BlendMode.Clear }` — file-level singleton shared by both recording passes.

---

### `ui/glass/backdrop/shadow/InnerShadow.kt` — the inner-shadow value type.

#### `data class InnerShadow(radius: Dp = 24f.dp, offset: DpOffset = DpOffset(0f.dp, radius), color: Color = Color.Black.copy(alpha = 0.15f), @param:FloatRange(from = 0.0, to = 1.0) val alpha: Float = 1f, val blendMode: BlendMode = DrawScope.DefaultBlendMode)`
- **`radius`:** `Dp = 24f.dp` — blur radius, applied as the layer's `BlurEffect` (not a mask filter).
- **`offset`:** `DpOffset = DpOffset(0f.dp, radius)` — default pushes the erase-copy down by the full radius, so the shadow pools at the top edge.
- **`color`:** `Color = Color.Black.copy(alpha = 0.15f)`.
- **`alpha` / `blendMode`:** as `Shadow`; applied to the recording layer.
- **Companion:** `@Stable val Default: InnerShadow = InnerShadow()`.

#### `@Stable fun lerp(start: InnerShadow, stop: InnerShadow, fraction: Float): InnerShadow`
- **Does:** interpolates `radius`, `offset`, `color` and `alpha` with the matching `lerp` overloads; `blendMode` switches discretely (`if (fraction < 0.5f) start.blendMode else stop.blendMode`).
- **Returns:** `InnerShadow`.

---

### `ui/glass/backdrop/shadow/InnerShadowModifier.kt` — draws the inner shadow on top of the surface.

No public `Modifier.innerShadow(...)` extension exists; it is installed by `drawBackdrop(innerShadow = { … })` (which defaults to `null`, i.e. **off**).

#### `internal class InnerShadowElement(val shapeProvider: ShapeProvider, val shadow: () -> InnerShadow?) : ModifierNodeElement<InnerShadowNode>`
- **Does:** inspector name `"innerShadow"`; `update()` reassigns and `invalidateDraw()`s.

#### `internal class InnerShadowNode(var shapeProvider: ShapeProvider, var shadow: () -> InnerShadow?) : DrawModifierNode, Modifier.Node()`
- **`override val shouldAutoInvalidate = false`**.
- **Draw behaviour:**
  1. `drawContent()` **first** — the inner shadow is composited **on top** of the surface and children.
  2. `if (!isRenderEffectSupported()) return` → **no inner shadow below API 31** (it is implemented with a layer `RenderEffect`).
  3. `val shadow = shadow() ?: return` — null ⇒ nothing further.
  4. `shadowLayer.alpha` / `shadowLayer.blendMode` from the value type; layer created in `onAttach` with `CompositingStrategy.Offscreen`.
  5. **Blur caching:** `if (prevRadius != radius) { shadowLayer.renderEffect = if (radius > 0f) BlurEffect(radius, radius, TileMode.Decal) else null; prevRadius = radius }` — `prevRadius` is a `Float` field initialised to `Float.NaN`, so a new `RenderEffect` is only allocated when the radius actually changes (`TileMode.Decal` fades the blur out rather than clamping).
  6. `shadowLayer.record { canvas.save(); canvas.clipOutline(outline, clipPath); canvas.drawOutline(outline, paint); canvas.translate(offsetX, offsetY); canvas.drawOutline(outline, ShadowMaskPaint); canvas.translate(-offsetX, -offsetY); canvas.restore() }` — a filled outline in the shadow colour, then the same outline shifted by `(+offsetX, +offsetY)` erased with `BlendMode.Clear`. What remains is a soft band inside the shape on the side *away* from the offset → an inset shadow.
  7. The layer is blitted **clipped to the outline**: `canvas.save(); canvas.clipOutline(outline, clipPath); drawLayer(shadowLayer); canvas.restore()`.
- **`configurePaint(shadow)`:** `paint.color = shadow.color` only — **no `BlurMaskFilter`**; the blur is entirely the layer's `RenderEffect`.
- **Path caching:** `clipPath` is lazily allocated only for `Outline.Rounded` and dropped on detach.

**Internal helpers**
- `private val ShadowMaskPaint = Paint().apply { blendMode = BlendMode.Clear }` — file-level singleton (distinct from the one in `ShadowModifier.kt`).

---

## Cross-cutting notes for re-implementation

1. **API gates.** Two booleans control everything: `isRenderEffectSupported()` (API 31) and `isRuntimeShaderSupported()` (API 33). Below 31, `DrawBackdropNode.updateEffects`, `blur`, `colorFilter`, `effect` and `InnerShadowNode` are all no-ops; below 33, `lens`, `runtimeShaderEffect` and the `Default`/`Ambient` highlight shaders are no-ops. The app additionally gates the whole feature at API 31 via `isGlassSupported()`, and `liquidGlass` guards its `lens { }` call with `Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU`.
2. **Caches.** `RuntimeShaderCacheImpl` (one per effect scope, one per `HighlightNode`) memoises compiled AGSL by key; `ShapeProvider` memoises `Outline` per `(shape, size, layoutDirection, density)`; `HighlightNode.clipPath` and `InnerShadowNode.clipPath` are lazily reused for rounded outlines; `InverseLayerScope` reuses its `Matrix` and the scope instance itself; `InnerShadowNode.prevRadius` avoids rebuilding `BlurEffect`.
3. **Allocation-sensitive paths.** `DrawBackdropNode.recordBackdropBlock` / `drawBackdropLayer` and `LayerBackdropNode.draw` run every frame; `BackdropEffectScope.apply(effects)` re-runs the whole effects lambda each time observed reads change, rebuilding the `RenderEffect` chain; `LayerRecorder.recordLayer` is the single funnel for all three recording sites.
4. **Effect ordering.** `chain(other)` makes `other` outermost, so effects are applied **in call order**. `liquidGlass` order: color controls → blur → lens.
5. **Resolution scale.** `backdropScale` (0.33 in `liquidGlass`, coerced to `0.05f..1f`) records the backdrop small and stretches it back with `scale(1/scale, pivot = Offset.Zero)`; every pixel-sized parameter must be multiplied by the same factor by the caller.
