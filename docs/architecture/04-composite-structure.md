# Composite Structure Diagrams

> Internal structure of the four key containers: what parts they have, and which ports
> (provided/required interfaces) each part exposes to the rest of the system.

UML composite structure uses parts + assembly connectors; below each diagram, the **ports**
table lists what each part provides and requires.

---

## 1. `AppContainer` — the composition root

One instance per process, built in `GermanFlowApplication.onCreate()`.

```mermaid
flowchart TB
    subgraph AC["AppContainer — 1 per process"]
        direction TB
        P1["part : AppDatabase<br/><i>provides</i> Daos (chapter, section, srs, review, concept, exam, userState)<br/><i>requires</i> Context"]
        P2["part : SettingsRepository<br/><i>provides</i> Flow&lt;AppSettings&gt;, update()<br/><i>requires</i> DataStore"]
        P3["part : ProgressRepository<br/><i>provides</i> observe/seed/mark/complete<br/><i>requires</i> AppDatabase"]
        P4["part : SrsRepository<br/><i>provides</i> observeDue/ensureCards/answer<br/><i>requires</i> AppDatabase, Sm2"]
        P5["part : AuthRepository<br/><i>provides</i> ensureSignIn/signInAnonymously<br/><i>requires</i> Firebase (optional)"]
        P6["part : ProgressSyncRepository<br/><i>provides</i> backup/prepareRestore/applyRestore<br/><i>requires</i> AppDatabase, AuthRepository"]
        P7["port : appContext<br/><i>provides</i> applicationContext"]
    end

    APP["GermanFlowApplication"] --> AC
    P3 --- P1
    P4 --- P1
    P6 --- P1
    P6 --- P5
    P2 --- DS[("DataStore")]
    P1 --- DBN[("Room file")]

    ACT["MainActivity"] -- "<i>requires</i> settings, progress, srs, auth, cloudSync" --> AC
    VMS["ViewModels"] -- "<i>requires</i> same ports" --> AC
    SYNC2["ContentSyncManager"] -- "<i>requires</i> appContext" --> P7
```

| Part | Provides (ports out) | Requires (ports in) |
|---|---|---|
| `AppDatabase` | 7 DAOs | `Context` (file path) |
| `SettingsRepository` | `settings: Flow<AppSettings>`, `update()` | `Context` → DataStore |
| `ProgressRepository` | observe/seed/mark/complete | `AppDatabase` |
| `SrsRepository` | observeDue/ensureCards/answer/dueCount | `AppDatabase`, `Sm2` |
| `AuthRepository` | `ensureSignIn`, `signInAnonymously`, `upgradeWithGoogle` | Firebase Auth (**optional**) |
| `ProgressSyncRepository` | `backup`, `prepareRestore`, `applyRestore` | `AppDatabase`, `AuthRepository` |
| `appContext` | `applicationContext` | — |

**Note:** `AppContainer` deliberately does **not** own `ContentRepository` or
`ContentSyncManager` — both are `object`s taking `Context` as a parameter. That keeps the
container to seven members and makes content paths trivially fakeable in tests.

---

## 2. `GermanFlowApp` — the UI shell

```mermaid
flowchart TB
    subgraph SHELL["GermanFlowApp (@Composable)"]
        direction TB
        RC["part : rememberNavController()<br/><i>provides</i> NavController<br/><i>requires</i> route graph"]
        NH["part : NavHost<br/><i>provides</i> 7 destinations<br/><i>requires</i> NavController"]
        TB2["part : GlassTabBar + FloatingTabBar<br/><i>provides</i> 5-tab switching<br/><i>requires</i> currentRoute, baseRoutes"]
        BD["part : appBackdrop (LayerBackdrop)<br/><i>provides</i> backdrop source for glass<br/><i>requires</i> graphics layer"]
        SC["parts : 6 screens<br/><i>provides</i> composables<br/><i>requires</i> nav + ViewModel"]
    end

    NH -- "navigate()" --> RC
    TB2 -- "selectTab" --> RC
    RC -- "currentRoute" --> TB2
    TB2 -.->|"hidden on pushed routes"| SC
    SC --> NH
    SHELL --> VMC["ViewModel Factory ports<br/>(6 × viewModelFactory)"]
    SHELL --> CONT["AppContainer"]
    SHELL --> GLE["ui/glass engine"]
```

| Part | Provides | Requires |
|---|---|---|
| `NavHost` | `home`, `learn`, `vocab`, `exam`, `profile`, `section/{ch}/{s}`, `examSession/{ch}` | `NavController` |
| `GlassTabBar` | tab selection, visibility rule (`baseRoutes`) | current route |
| `appBackdrop: LayerBackdrop` | backdrop for all glass surfaces | graphics layer |
| Each screen | composable content | its `ViewModel` (via Factory), `nav` |
| Each ViewModel | `StateFlow<UiState>` | `AppContainer` |

**Visibility rule:** the floating tab bar is rendered only when `currentRoute ∈ baseRoutes`.
Pushed routes (`section`, `examSession`) are full-screen with the bar hidden.

---

## 3. `ContentRepository` — tiered reader

```mermaid
flowchart LR
    subgraph CR["ContentRepository (object)"]
        direction TB
        RT["part : readTiered(path)<br/><i>provides</i> AppResult&lt;String&gt;"]
        J["part : kotlinx-serialization Json<br/><i>provides</i> decode → typed model<br/><i>requires</i> ignoreUnknownKeys = true"]
    end
    RT --> CACHE[("filesDir/curriculum/<br/>priority 1")]
    RT -. "fallback" .-> ASSET[("assets/curriculum/<br/>priority 2")]
    RT --> J --> OUT["AppResult&lt;T&gt;<br/>Success | Failure(Parse)"]
```

| Part | Provides | Requires |
|---|---|---|
| `readTiered` | raw JSON string for a relative path | cache dir + assets |
| `Json` | typed `AppResult<T>` | `schemaVersion` ≤ `SUPPORTED_SCHEMA_VERSION` |

**Failure ports:** missing file → `AppError.Parse("No content at …")`; malformed JSON →
`AppError.Parse`. Both are values, never exceptions (invariant I1).

---

## 4. `ContentSyncManager.sync()` — the OTA pipeline

```mermaid
flowchart TB
    subgraph SYNC["ContentSyncManager.sync(context, remoteManifestUrl)"]
        direction TB
        MF["part : manifest fetch<br/><i>provides</i> raw manifest JSON<br/><i>requires</i> network"]
        SG["part : schema guard<br/><i>provides</i> version gate<br/><i>requires</i> SUPPORTED_SCHEMA_VERSION"]
        DL["part : per-file downloader<br/><i>provides</i> download(key, url)<br/><i>requires</i> baseUrl, bookkeeping"]
        PR2["part : pruner<br/><i>provides</i> delete unreferenced files<br/><i>requires</i> bookkeeping"]
        MW["part : manifest writer<br/><i>provides</i> cache manifest.json<br/><i>requires</i> cache dir"]
        BK["part : bookkeeping writer<br/><i>provides</i> manifestVersion + file versions<br/><i>requires</i> filesDir"]
    end
    MF --> SG --> DL --> PR2 --> MW --> BK
    BK -.->|"next run's diff"| DL
    OUT2["AppResult&lt;SyncOutcome&gt;<br/>Updated(n) | UpToDate | Failure"]
    BK --> OUT2
```

| Part | Provides | Requires | Failure behaviour |
|---|---|---|---|
| manifest fetch | raw manifest | network | `Failure(Network/Parse)` |
| schema guard | skip unknown schema | `SUPPORTED_SCHEMA_VERSION` | degrade to `UpToDate` |
| downloader | file written to cache | parent dir created via `mkdirs()` | `Skipped key (msg)` — logged, keeps going |
| pruner | stale files removed | bookkeeping | best-effort, `delete()` ignored |
| manifest writer | cached `manifest.json` | cache dir | `runCatching` → warn, never throws |
| bookkeeping writer | version map | `filesDir` | `runCatching` |

**Key design point:** every part returns or logs rather than throws, so one bad file cannot
abort the sync coroutine. That contract was hardened by two real device bugs (see
`../phases/`).

---

## 5. `ui/glass` — the portable render engine

```mermaid
flowchart TB
    subgraph ENGINE["ui/glass - 35 files, self-contained"]
        direction TB
        LIQ["part : LiquidGlass / IosOverscroll<br/><i>provides</i> public Modifier/Composable API<br/><i>requires</i> Compose runtime"]
        DBM["part : drawBackdrop pipeline<br/><i>provides</i> Modifier.drawBackdrop<br/><i>requires</i> Backdrop, BackdropStyle"]
        BDK["part : Backdrop implementations<br/><i>provides</i> layer / canvas / combined / empty<br/><i>requires</i> graphics layer"]
        FX["part : effects<br/><i>provides</i> Blur, Lens, ColorFilter, RenderEffect<br/><i>requires</i> BackdropEffectScope"]
        HL["part : highlight + shadow<br/><i>provides</i> specular, inner/outer shadow<br/><i>requires</i> shape"]
        SH["part : Shaders (AGSL)<br/><i>provides</i> refraction, falloff, specular<br/><i>requires</i> uniforms"]
        IN["part : internal<br/><i>provides</i> LayerRecorder, RuntimeShaderCache, InverseLayerScope"]
    end
    LIQ --> DBM --> BDK
    DBM --> FX & HL & SH
    SH --> IN
    BDK --> IN
    ENGINE --> RQ["<i>requires</i> Android graphics SDK only<br/>(no app-content dependency)"]
```

| Part | Provides | Requires |
|---|---|---|
| `LiquidGlass`, `IosOverscroll` | public glass + overscroll API | Compose runtime |
| `drawBackdrop` pipeline | backdrop rendering `Modifier` | `Backdrop` + style |
| Backdrop impls | layer/canvas/combined/empty sources | graphics layer |
| effects | Blur / Lens / ColorFilter / RenderEffect | `BackdropEffectScope` (shape, size, offset) |
| highlight + shadow | specular highlight, inner/outer shadow | shape provider |
| `Shaders` | AGSL programs | typed uniforms |
| `internal` | recording + shader caching | — |

**The engine's only inbound port is the Android graphics SDK.** It never imports
`com.germanflow.app.data.*` or `ui/screens.*` — which is exactly why it was portable from the
reference project.

---

## Next

- Instances at a point in time → [`05-object-diagrams.md`](05-object-diagrams.md)
- Call order → [`../behavior/sequence.md`](../behavior/sequence.md)
