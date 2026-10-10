# Deployment Diagram

> Runtime topology: what runs where, at which process/host boundary, and with which stores.

## 1. Top level

```mermaid
flowchart TB
    subgraph AUTHOR_DEV["Developer machine"]
        IDE["Android Studio / Gradle"]
        KT["Kotlin sources<br/>app/src/main"]
        AS["assets/curriculum/*.json"]
        BUILD["gradlew :app:assembleDebug<br/>R8 minify (release)"]
        SIGN["keystore.properties<br/>signing config"]
    end

    subgraph GH["GitHub — public content repo"]
        REPO["some-rao/curriculum-data"]
        CICD[".github/workflows/validate.yml<br/>tools/validate.py"]
        RAW["raw.githubusercontent.com<br/>/main/*"]
    end

    subgraph CFG["Firebase project (optional)"]
        AUTH["Firebase Auth<br/>anonymous · Google"]
        FS["Firestore<br/>progress_snapshots"]
        CL["Crashlytics"]
    end

    subgraph DEVICE["Android device — 10BE7T1ZA9000JU, Android 15"]
        subgraph PROC["com.germanflow.app process"]
            APP["GermanFlowApplication<br/>+ AppContainer"]
            ACT["MainActivity"]
            CMP["Compose UI"]
            VM["ViewModels"]
            WORK["sync coroutines"]
            REM["ReminderScheduler<br/>AlarmManager"]
        end
        subgraph S["App-private storage"]
            DB[("Room DB")]
            DS2[("DataStore")]
            OTC[("filesDir/curriculum")]
        end
        SB["Splash screen"]
        NOTIF["Notification channel"]
    end

    subgraph BUNDLE["APK contents"]
        DEX["classes.dex"]
        A2["assets/curriculum<br/>chapter_01"]
        RES["res/ — icon, splash, theme"]
        GSJ["google-services.json (debug only)"]
    end

    IDE --> KT & AS --> BUILD --> BUNDLE
    SIGN -.-> BUILD
    BUNDLE -->|"install (adb / Play)"| DEVICE
    BUILD -.->|"content authored, validated"| REPO
    REPO --> CICD
    REPO --> RAW
    RAW --> WORK
    WORK --> OTC
    APP --> DB & DS2
    CMP --> VM --> DB
    WORK -.-> AUTH
    VM -.-> FS
    APP -.-> CL
    ACT --> SB
    REM --> NOTIF

    classDef host fill:#1d2a44,stroke:#4d7cff,color:#e8eeff
    classDef opt stroke-dasharray: 5 5
    classDef store fill:#123a2e,stroke:#3ecf8e,color:#e2fff3
    class DEVICE,PROC,BUNDLE,AUTHORIZER host
    class FS,CL,AUTH opt
    class DB,DS2,OTC store
```

## 2. Process boundaries

| Boundary | What crosses it | Mechanism |
|---|---|---|
| **App process → Android system** | alarms, notifications | `AlarmManager`, `NotificationManager` via `ReminderScheduler` |
| **App → network** | curriculum fetch, cloud backup | `HttpURLConnection` (content), Firebase SDK (cloud) |
| **App → app-private storage** | Room, DataStore, OTA cache | direct file/SQLite — not readable by other apps |
| **App → APK assets** | bundled curriculum, resources | `AssetManager` — read-only |
| **Build → device** | APK | `adb install` / Play delivery |
| **Author → GitHub** | curriculum JSON | git push, PR, CI |

There is **no app server**. Content is served statically by GitHub's raw CDN; backup is
Firebase. The app is otherwise fully client-side.

## 3. Release vs debug

| Concern | Debug | Release |
|---|---|---|
| Package | `com.germanflow.app` | same |
| Signing | debug keystore | `keystore.properties` (P7c) |
| Minify / R8 | off (`isMinifyEnabled = false`) | on (P7c) |
| `google-services.json` | committed locally, **gitignored** | supplied at build time |
| Logs | `Logger.i/w` → logcat, tag `GermanFlow/*` | same, could be gated |
| Content | bundled `chapter_01` + OTA | same |

`google-services.json` is **never committed** — it is in `.gitignore` (P0/P7 decision).

## 4. Content delivery topology

```mermaid
flowchart LR
    subgraph A["Author"]
        E["edit JSON"]
        V["validate.py local"]
        E --> V --> P["open PR"]
    end
    P --> CI2["GitHub Actions<br/>validate job"]
    CI2 -- "green" --> MG["maintainer merges"]
    MG --> CDn["GitHub raw CDN<br/>edge cache"]
    CDn -- "HTTPS GET"| mirror --> DEV2["device<br/>ContentSyncManager"]
    DEV2 --> OTC2[("filesDir/curriculum")]
    OTC2 --> R2["ContentRepository"]
    R2 --> SCR["screens"]

    A2["APK assets<br/>(guaranteed offline)"] -.-> R2
```

**Contract:** PR → CI validation → review → merge = live. Changing a `version` field without
bumping it means clients don't get the update — `validate.py` warns on that.

## 5. Storage locations (all app-private)

| Path | Owner | Contents | Cleared by |
|---|---|---|---|
| `filesDir/curriculum/` | `ContentSyncManager` | OTA curriculum cache | `pm clear` |
| `filesDir/curriculum_sync.json` | `ContentSyncManager` | sync bookkeeping | `pm clear` |
| `filesDir/<db name>` | Room | progress, SRS, concepts, exams | `pm clear` |
| `filesDir/preferences/` | DataStore | `AppSettings` | `pm clear` |
| `assets/curriculum/` | APK | bundled content (read-only) | app uninstall |
| `google-services.json` | build | Firebase config (not deployed to device as a file) | n/a |

**Implication for testing:** `adb shell pm clear com.germanflow.app` resets everything —
that's how the OTA sync test forces a cold bootstrap and proves chapter 2 arrives from the
network rather than the bundle.

## 6. External dependencies at runtime

| Service | Required? | Used for | If absent |
|---|---|---|---|
| GitHub raw CDN | optional | OTA curriculum | bundled asset serves all content |
| Firebase Auth | optional | backup identity | `AppError.Unavailable`, guest mode |
| Firestore | optional | progress snapshots | backup/restore disabled, message shown |
| Crashlytics | optional | crash reports | silently inactive |
| Google Sign-In | optional | account upgrade | anonymous auth continues |

Nothing in the required set sits outside the device.

---

## Next

- Composition of containers → [`04-composite-structure.md`](04-composite-structure.md)
- Build system detail → [`../phases/P0-rebuild.md`](../phases/P0-rebuild.md)
