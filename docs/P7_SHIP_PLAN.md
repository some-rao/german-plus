# P7 — Ship: Identity, Polish, Hardening, Release

Handoff plan for an implementing agent. Repo root: `D:\learn german`.
Everything below is written against the current tree; file paths are exact.

---

## 0 · Ground rules

**Build, install, and device checks are handled by the user** — just make the
changes and state what needs verifying.

**Git:** commit after each phase. Use `-c core.safecrlf=false`.

**Step 0 — clean the tree first.** The working tree currently has uncommitted
card/background refinements (8 modified files + untracked `logos/`). Commit them
before starting P7a so each phase lands as its own reviewable commit:

```
DESIGN.md, IOSCard.kt, IOSGroupedList.kt, LiquidGlass.kt, GlassTabBar.kt,
ProfileScreen.kt, Widgets.kt, Color.kt   +   logos/ (new)
```

Suggested message: `feat: German+ logo set (SVG) + card/atmosphere refinements`

**Non-goals for P7:** no new features, no Speaking Lab, no AI tutor, no B1/B2
content. Content stays in the external `curriculum-data` repo — never in Firebase.

---

## P7a — Brand identity: launcher icon, splash, label

App is renamed **German+**. Package stays `com.germanflow.app` — only the display
label and assets change.

Master artwork: `logos/german-plus-concept-b-tricolor-plus.svg` (approved).
Geometry, all in a 512×512 viewBox:

| Element | Spec |
|---|---|
| Plus silhouette | Union of `rect(198,108,116,296,rx44)` + `rect(108,198,296,116,rx44)`, symmetric about (256,256) |
| Flag bands | black `#000000` / red `#DD0000` / gold `#FFCE00`, tilted **−30°** inside the upright plus |
| Band edges | smooth quadratic waves, control ±26, half-wavelength 96 |
| Overlap shadows | soft black gradient where an upper band's edge lands on the band below |
| Container (SVG only) | frosted pearl glass rounded square, blue `#2E4BD8` ambient glow |

The launcher icon drops the frosted-glass container (the icon background layer
provides it) and keeps only the mark.

### A1 · Resources to create

**`app/src/main/res/values/colors.xml`** (new file):

```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <color name="launcher_bg_start">#FFFFFF</color>
    <color name="launcher_bg_end">#EAF0FF</color>
    <color name="splash_bg">#F4F7FF</color>
</resources>
```

**`app/src/main/res/drawable/ic_launcher_background.xml`** (new):

```xml
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android"
    android:shape="rectangle">
    <gradient
        android:angle="270"
        android:startColor="@color/launcher_bg_start"
        android:endColor="@color/launcher_bg_end" />
</shape>
```

**`app/src/main/res/drawable/ic_launcher_foreground.xml`** (new) — the tricolor
plus. Use a 108×108 viewport (adaptive-icon canvas) with a group transform that
reuses the original 512-space coordinates so the artwork is byte-faithful.
Scale: plus span 296 → 66 dp of the 108 canvas ⇒ `0.223`; translate so 256 → 54.

```xml
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">

    <!-- 512-space artwork scaled to the adaptive-icon safe zone -->
    <group
        android:scaleX="0.223"
        android:scaleY="0.223"
        android:translateX="-3.08"
        android:translateY="-3.08">

        <!-- Upright plus silhouette = union of two rounded rects (same winding) -->
        <clip-path
            android:pathData="M242,108 L270,108 A44,44 0 0 1 314,152 L314,360 A44,44 0 0 1 270,404 L242,404 A44,44 0 0 1 198,360 L198,152 A44,44 0 0 1 242,108 Z
                              M152,198 L360,198 A44,44 0 0 1 404,242 L404,270 A44,44 0 0 1 360,314 L152,314 A44,44 0 0 1 108,270 L108,242 A44,44 0 0 1 152,198 Z" />

        <!-- Flag bands, tilted 30° left, clipped to the plus -->
        <group
            android:pivotX="256"
            android:pivotY="256"
            android:rotation="-30">
            <path
                android:fillColor="#FFCE00"
                android:pathData="M-48,285 q48,-26 96,0 q48,26 96,0 q48,-26 96,0 q48,26 96,0 q48,-26 96,0 q48,26 96,0 L528,620 L-48,620 Z" />
            <path
                android:fillColor="#DD0000"
                android:pathData="M-48,195 q48,-26 96,0 q48,26 96,0 q48,-26 96,0 q48,26 96,0 q48,-26 96,0 q48,26 96,0 L528,319 q-48,26 -96,0 q-48,-26 -96,0 q-48,26 -96,0 q-48,-26 -96,0 q-48,26 -96,0 q-48,-26 -96,0 Z" />
            <path
                android:fillColor="#000000"
                android:pathData="M-48,-100 L528,-100 L528,239 q-48,26 -96,0 q-48,-26 -96,0 q-48,26 -96,0 q-48,-26 -96,0 q-48,26 -96,0 q-48,-26 -96,0 Z" />
        </group>
    </group>
</vector>
```

Notes for the implementer:
- Drop the SVG's `bandShadow` gradients here — at 66 dp they are invisible and
  VectorDrawable gradient fills add avoidable risk. Flat bands, waves preserved.
- The clip-path relies on **nonzero winding**; both subpaths are written in the
  same direction, so they union. Do not reverse one.
- Verify visually: if bands escape the plus outline, the clip-path failed — fix
  the winding, don't hand-clip the paths.

**`app/src/main/res/drawable/ic_launcher_monochrome.xml`** (new) — Android 13+
themed icons. Same transform + same clip-path, single white fill, no rotation:

```xml
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <group
        android:scaleX="0.223"
        android:scaleY="0.223"
        android:translateX="-3.08"
        android:translateY="-3.08">
        <path
            android:fillColor="#FFFFFFFF"
            android:pathData="M242,108 L270,108 A44,44 0 0 1 314,152 L314,360 A44,44 0 0 1 270,404 L242,404 A44,44 0 0 1 198,360 L198,152 A44,44 0 0 1 242,108 Z
                              M152,198 L360,198 A44,44 0 0 1 404,242 L404,270 A44,44 0 0 1 360,314 L152,314 A44,44 0 0 1 108,270 L108,242 A44,44 0 0 1 152,198 Z" />
    </group>
</vector>
```

**`app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`** (new):

```xml
<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_launcher_background" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />
</adaptive-icon>
```

**`app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml`** (new) — identical
content to the file above.

`minSdk = 26`, and adaptive icons are API 26+, so `mipmap-anydpi-v26` covers
100% of the install base; no PNG fallbacks are required. If aapt warns or an
OEM launcher misbehaves, generate legacy PNGs with Android Studio's
*Image Asset Studio* into `mipmap-{m,h,x,xx}hdpi` — optional, not expected.

### A2 · Files to edit

**`app/src/main/res/values/strings.xml`**

```xml
<string name="app_name">German+</string>
```

**`app/src/main/AndroidManifest.xml`** — three changes:

```xml
<application
    android:name=".GermanFlowApplication"
    android:allowBackup="true"
    android:icon="@mipmap/ic_launcher"
    android:label="@string/app_name"
    android:roundIcon="@mipmap/ic_launcher_round"
    android:supportsRtl="true"
    android:theme="@style/Theme.GermanFlow">
```

and the activity's theme becomes the splash theme:

```xml
<activity
    android:name=".MainActivity"
    android:exported="true"
    android:theme="@style/Theme.GermanFlow.Splash"
    android:windowSoftInputMode="adjustResize">
```

**`app/src/main/res/values/themes.xml`** — kill the white launch flash and add
the splash theme. Replace the whole file:

```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <!-- Base platform theme; Compose owns all in-app styling.
         Transparent bars because MainActivity uses enableEdgeToEdge().
         windowBackground is pearl, not white — no flash on cold start. -->
    <style name="Theme.GermanFlow" parent="android:Theme.Material.Light.NoActionBar">
        <item name="android:statusBarColor">@android:color/transparent</item>
        <item name="android:navigationBarColor">@android:color/transparent</item>
        <item name="android:windowBackground">@color/splash_bg</item>
    </style>

    <!-- Android 12+ splash; core-splashscreen backports it to API 23+. -->
    <style name="Theme.GermanFlow.Splash" parent="Theme.SplashScreen">
        <item name="windowSplashScreenBackground">@color/splash_bg</item>
        <item name="windowSplashScreenAnimatedIcon">@mipmap/ic_launcher</item>
        <item name="postSplashScreenTheme">@style/Theme.GermanFlow</item>
    </style>
</resources>
```

**`gradle/libs.versions.toml`** — add under `[versions]`:
`coreSplashscreen = "1.0.1"`, and under `[libraries]`:

```toml
androidx-core-splashscreen = { group = "androidx.core", name = "core-splashscreen", version.ref = "coreSplashscreen" }
```

**`app/build.gradle.kts`** — add to `dependencies {}`:

```kotlin
implementation(libs.androidx.core.splashscreen)
```

**`app/src/main/java/com/germanflow/app/MainActivity.kt`** — install the splash
before `super.onCreate` (required; the API swaps the theme itself):

```kotlin
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen

override fun onCreate(savedInstanceState: Bundle?) {
    installSplashScreen()
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    // …unchanged…
}
```

### A3 · P7a verification checklist

1. Build green, 31/31 tests pass.
2. Install, `pm clear`, cold start → pearl splash with the tricolor plus, no
   white flash, no double-splash flicker.
3. Home screen, press home → launcher shows the icon: plus centered, arms not
   clipped by the mask, flag bands tilted, wave edges visible at large size.
4. Enable a themed/monochrome icon (Android 13+ wallpaper & style) → single-tone
   plus silhouette renders.
5. Rotate through launcher grid sizes / app drawer small-icon view → legible at
   ~24 dp (waves may blur out; that's fine, silhouette must still read).
6. App label reads **German+** everywhere (launcher, app info, recents).
7. `adb logcat -d -b crash` empty.
8. Commit: `feat(P7a): German+ launcher icon, splash screen, rename label`

---

## P7b — Error-state polish

### B1 · Content-load failures are silent today

`HomeViewModel` and `VocabViewModel` both do this on failure:

```kotlin
is AppResult.Failure -> Logger.w(TAG, "manifest load failed: ${manifest.error.message}")
```

Consequence: if the bundled manifest is missing/corrupt, Home sits on a pulsing
skeleton **forever** and Vocab shows an empty deck — no message, no retry.

`SectionViewModel`/`ExamViewModel` already model this correctly
(`SectionUi.Error`, `ExamSessionUi.Error` rendered in their screens). Follow
that precedent.

Required changes:

1. **`HomeViewModel.kt`** — add `val error: String? = null` to `HomeUiState`.
   On `AppResult.Failure` set it instead of only logging. Also set it if the
   manifest succeeds but zero chapters load (indistinguishable to the user).
2. **`VocabViewModel.kt`** — add a `val error: StateFlow<String?>` (or
   `mutableStateOf`) with the same treatment.
3. **New shared composable** in `app/src/main/java/com/germanflow/app/ui/screens/Widgets.kt`:

```kotlin
/** Full-width inline error: icon, message, retry. Matches the glass card language. */
@Composable
fun ErrorStateCard(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "Something went wrong"
)
```

Style it with `IOSCard` + `IOSText`/`IOS.colors` tokens only — no new colors,
no new spacing values. Include a `Button`/`TextButton` labelled "Try again".
4. **`HomeScreen.kt`** — render `ErrorStateCard` when `state.error != null`,
   *before* the `if (state.loading) HomeSkeleton()` branch, with `onRetry`
   re-triggering the load (expose a `retry()` on the ViewModel; make
   `bootstrap()` idempotent — it already is, just call it again).
5. **`VocabScreen.kt`** — same, with retry.

### B2 · `StatTile` label wrapping ("exam s")

`Widgets.kt:222` `StatTile` uses `maxLines = 2` + ellipsis. In
`ProfileScreen.kt:192` the label `"exams passed"` wraps mid-word to `"exam s"`.
Fix at the call site, not the component:

- `ProfileScreen.kt` — change `label = "exams passed"` to `label = "passed"`
  (the tile row already reads as exam stats; value is the count).
- Audit the other three Profile tiles (lines 179/186/198) and the Home row
  (`HomeScreen.kt:149–155`) for any label > ~9 chars; shorten all offenders.
- Optional belt-and-braces in `StatTile`: keep `maxLines = 2` but add
  `softWrap = true` and ensure `textAlign = TextAlign.Center` stays (already
  present). Do **not** shrink font size — the tiles are deliberately airy.

### B3 · Broader polish pass (fix what you find, don't invent)

Walk each screen and check:

- Every interactive element has a `contentDescription` or is marked decorative.
- Detail routes (`section/…`, `examSession/…`) hide the tab bar (already done —
  just don't regress it).
- Empty states: Vocab search with no matches, roadmap with no chapters,
  Profile with zero stats. Each needs a one-line friendly message, not blank space.
- Reminder toggle in Profile requests `POST_NOTIFICATIONS` on API 33+
  (`ProfileScreen.kt:420` already does). If the user denies, the toggle should
  snap back off — verify.
- Backup/restore in Profile: confirm failure paths surface a message
  (`BackupState` in `ProfileViewModel.kt`) and never silently overwrite.

### B4 · P7b verification

Build + 31/31 tests. Force a failure to see the new UI: temporarily rename
`assets/` content manifest path, install, confirm the error card appears and
retry works, then revert. Add a unit test for any new ViewModel error mapping.
Commit: `fix(P7b): visible content error states + StatTile label wrap`

---

## P7c — Release hardening (R8 + signing)

### C1 · Signing

`app/build.gradle.kts` `release {}` has no signing config. Add, reading from
`keystore.properties` (already gitignored):

```kotlin
import java.util.Properties

val keystoreProps = rootProject.file("keystore.properties").let { f ->
    if (f.exists()) Properties().apply { f.inputStream().use { load(it) } } else null
}

android {
    signingConfigs {
        if (keystoreProps != null) {
            create("release") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = keystoreProps?.let { signingConfigs.getByName("release") }
        }
    }
}
```

Document `keystore.properties` keys in `docs/FIREBASE_SETUP.md` or a new
`docs/SIGNING.md`: `storeFile`, `storePassword`, `keyAlias`, `keyPassword`.
If the file is absent, release builds unsigned (CI-safe) — the build must not
fail. Generate the keystore on the user's machine with `keytool`; never commit it.

### C2 · R8 rules

`app/proguard-rules.pro` is currently a one-line comment. With minify on, verify
each of these survives a release build + smoke run:

- **kotlinx.serialization** — the plugin emits serializers, usually fine, but
  confirm `@Serializable` content DTOs parse from a release APK (proguard rules
  for `kotlinx.serialization` are auto-added by the plugin; add explicit rules
  only if the release build throws).
- **Room** — auto-processed via KSP.
- **Firebase** — add `-keep class com.google.firebase.** { *; }` only if the
  release build crashes; prefer the documented `-dontwarn` entries.
- **Compose** — needs no manual rules on current tooling.

Test method: build `assembleRelease`, install the APK, then exercise **content
load, SRS review session, exam session, backup restore, reminder fire**. Any
`ClassNotFoundException`/`MissingSerializationConstructorException` shows up
immediately. This is the single most important P7c step.

### C3 · Verification

```
.\gradlew.bat :app:assembleRelease :app:testDebugUnitTest --console=plain
```

Install release APK (sign with a debug key temporarily if no keystore yet —
`signingConfig = signingConfigs.getByName("debug")` behind a property — or ask
the user to generate one). Run the full smoke list above. Confirm
`adb logcat -d -b crash` is empty. Commit: `build(P7c): R8 minification + release signing`

---

## P7d — Docs, versioning, release

### D1 · README rewrite (`README.md`)

Current state is stale — title says `GermanFlow`, phase checkboxes P1–P6 are all
unchecked despite those phases being done. Rewrite:

- Title → `# German+`, one-line description of the A1/A2 German self-study app.
- App map: keep the 5-tab description, add the German+ wordmark note.
- Architecture: keep as-is (manual DI via `AppContainer`, Room as source of
  truth, split-JSON content pipeline, Firebase optional/guest mode).
- Phase status: mark P0–P6 `[x]`, P7 `[x]` when done. Add the phase breakdown:
  P7a identity · P7b polish · P7c hardening · P7d release.
- References section: update `bitchord_reference/` note (GPL-3.0) — it's
  vendored reference only, `GlassTabBar` is the shipped custom implementation.
  Keep the `_legacy_deutschflow/` archived-code note.

### D2 · DESIGN.md

Add a short "Brand identity" section: the German+ mark, flag palette
(`#000000` / `#DD0000` / `#FFCE00`), pearl background, and the rule that the
mark never sits on a busy surface without its glass container. Point to
`logos/` for source SVGs and `logos/preview.html` for the size ladder.

### D3 · Version + tag

- `app/build.gradle.kts` already has `versionCode = 1`, `versionName = "0.1.0"`.
- Commit everything, then tag: `git tag -a v0.1.0 -m "German+ 0.1.0 — first release candidate"`
- Do not push tags until the user confirms.

### D4 · Verification

README and DESIGN.md render correctly, no dead links, no `GermanFlow` display
references left (package paths `com.germanflow.app` stay — that's correct).
Commit: `docs(P7d): German+ rename, phase status, brand section, v0.1.0 tag`

---

## Reminders for the user (blocking items, not agent work)

1. **Firebase project** — create it and drop `app/google-services.json`.
   Until then, the Gradle Firebase plugins stay unapplied (the build warns on
   purpose). Steps in `docs/FIREBASE_SETUP.md`.
2. **`curriculum-data` public GitHub repo** — publish `tools/curriculum/*`,
   set up branch protection + the CI validator (`tools/curriculum/validate.yml`)
   so PRs get validated before merge. Content must never live in Firebase.
3. **Release keystore** — needed for P7c signing (generate with `keytool`,
   report the path + passwords, keep `keystore.properties` out of git).

---

## Phase order & gates

| Phase | Deliverable | Gate before next |
|---|---|---|
| 0 | Commit pending card/logo work | Tree clean |
| P7a | Icon + splash + German+ label | User confirms icon on device |
| P7b | Error states + label wrap + polish | User confirms error card + no regressions |
| P7c | R8 + signing | Release APK smokes clean, no crashes |
| P7d | Docs + tag v0.1.0 | User approves before any push |

Show the result at each gate and wait for approval — do not batch phases.
