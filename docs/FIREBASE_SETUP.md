# Firebase setup (Phase 5)

The app **runs fully without Firebase** — guest mode, local content,
local progress. Every Firebase call degrades through `FirebaseGate`
into a typed `AppError.Unavailable`. Configuring Firebase turns on:
anonymous auth + Google backup, Firestore progress sync, Analytics,
Crashlytics.

## 1. Create the project (once)

1. <https://console.firebase.google.com> → **Add project** → name it
   (e.g. GermanFlow).
2. Analytics: enable (recommended) → create project.
3. **Add app → Android**:
   - package name: `com.germanflow.app`
   - download **`google-services.json`**
   - place it at **`app/google-services.json`** (inside the `app/`
     module folder, not the repo root)

The Gradle plugins (`google-services`, `firebase-crashlytics`) apply
**automatically** on the next build once the file exists — no source
changes needed. Without the file the build stays green (CI-safe).

```powershell
.\gradlew.bat :app:assembleDebug --console=plain   # rebuild after dropping the file
```

## 2. Enable auth providers

**Build → Authentication → Get started:**

- **Anonymous** → Enable (first-launch sign-in)
- **Google** → Enable (optional upgrade; set support email)

## 3. Firestore (progress backup only — never curriculum)

**Firestore → Create database** (production mode, pick closest region).

Rules — users may only touch *their own* document:

```
rules_version = '2';
service cloud.firestore {
  match /databases/{database}/documents {
    match /users/{uid} {
      allow read, write: if request.auth != null
                         && request.auth.uid == uid;
    }
  }
}
```

Document shape (written by `ProgressSyncRepository`):

```
users/{uid}
  version: 1
  savedAt: <epoch ms>
  progress: <ProgressSnapshot JSON string>
```

Curriculum content is **not** stored in Firestore — it ships in the
APK and syncs from the public GitHub repo (P3). This keeps Firestore
reads near zero, so the free tier holds indefinitely.

## 4. Release safety

- **Crashlytics** needs the google-services + crashlytics Gradle
  plugins (auto-applied once the JSON exists) and
  `firebase-crashlytics` symbol file upload for release builds — the
  debug builds already record non-fatals.
- Analytics events are logged through `core/Analytics.kt` constants:
  `section_completed`, `review_answered`, `daily_goal_met`,
  `streak_extended`, `exam_taken`, `concept_saved`, `content_synced`,
  `sign_in`.

## 5. What the UI will call (wired in P6)

| Surface | Call |
|---|---|
| first launch | `auth.signInAnonymously()` |
| Profile → backup upgrade | obtain Google idToken (Credential Manager), then `auth.upgradeToGoogle(idToken)` |
| Profile → Back up now | `cloudSync.upload()` |
| Profile → Restore | `cloudSync.download()` → confirm dialog → `cloudSync.restore(snapshot)` |
