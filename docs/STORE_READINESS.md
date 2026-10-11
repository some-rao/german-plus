# Store Readiness — German+

Assessment date: 2026-10-11 · Target: Google Play · App: `com.germanflow.app`

---

## Read this first

**There is no iOS app.** No Xcode project, no Swift, no iOS build target exists in this
repository — it is a Jetpack Compose Android app, exclusively. Therefore:

- App Tracking Transparency does not apply.
- Apple's App Review Guidelines do not apply.
- The App Store sections below are marked N/A and should be ignored until an iOS
  target actually exists. Spending effort on them now is wasted work.

**Launch readiness: 5/10 — cannot submit today.** There are exactly two hard blockers
(§1.1, §1.2). Both are small. Fix them and this moves to ~8/10.

---

## 1. Hard blockers

These will cause rejection or a policy violation. Nothing else matters until they are done.

### 1.1 In-app account deletion — BLOCKER

**Google Play policy (since 2024-05) requires an in-app path to delete an account and
its associated data.** The app creates accounts: anonymous-first auth, optional Google
upgrade, and stores user data in Firestore under `users/{uid}`.

Today there is no deletion path at all. `signOut()` exists; deletion does not.

**Required:** a "Delete account" action in Profile → Account that:

1. Deletes the Firestore document `users/{uid}` (the entire progress snapshot).
2. Deletes the Firebase Auth user.
3. Clears local Room state, so a reinstall does not resurrect old progress.
4. Requires re-authentication if the session is stale.
5. Explains in plain language what is about to be destroyed.

This must be reachable **from inside the app**, not only from a website.

### 1.2 Privacy policy URL — BLOCKER

The app transmits data (Firebase Analytics, Crashlytics, Firestore). Play requires a
**hosted** privacy policy URL, set in both:

- Play Console → App content → Privacy policy
- Data safety form

It should also be linked in-app (Profile → About is the natural home).

**What the policy must cover** (it is short, because the app genuinely collects little):

| Data | Purpose | Retention |
|---|---|---|
| Google account email / display name | Identifying the backup document | Until account deletion |
| Learning progress, streaks, exam scores, saved concepts | Cloud backup & restore | Until account deletion |
| Anonymous usage events (lesson completed, review answered, exam taken) | Understanding which lessons work | Firebase default (14 months) |
| Crash reports | Fixing crashes | Firebase default |
| Reminder preference, daily goal, theme | Device-local only, never transmitted | Until uninstall |

Explicitly state: **no advertising, no third-party sharing, no data sold, no location
tracking, no contacts/photos access.** That is all true and it is a genuine selling point.

---

## 2. High priority (complete before submission, not code changes)

### 2.1 Play Console forms — all in Console, none in code

| Form | Status | Notes |
|---|---|---|
| Data safety | **Required** | Declare: email (collected, not sold), app activity (progress), diagnostics. Encryption in transit ✓, at rest ✓ (Firestore default). Must declare account deletion is possible. |
| Privacy policy | **Required** | See §1.2 |
| Content rating (IARC) | **Required** | Complete the questionnaire. Language learning with no UGC, no violence, no user-to-user contact → almost certainly **Everyone** or **Everyone 10+**. |
| Target API level | **✓ Already met** | `targetSdk = 35` meets the 2025 requirement. |
| Ads declaration | N/A | No ads, no ad SDKs. |
| Data deletion URL | **Required** | Mirror of §1.1. |

### 2.2 AI-generated content disclosure — **NOT REQUIRED**

Play asks you to declare AI-generated content. **This app generates nothing.** All
lesson content, vocabulary and exam questions come from a curated, human-reviewed
content repository delivered over OTA. There is no model inference in the app.

**No declaration is needed.** This is a direct consequence of your product decision —
textbook-inspired teaching rather than AI gimmickry — and it is worth treating as the
feature it is. It removes an entire category of review risk that AI-forward language
apps carry: hallucinated grammar rules, moderation failures, and a disclosure field
you would otherwise have to answer for.

### 2.3 Age rating and minors

A language-learning app will attract under-13 users regardless of intent.

- The IARC questionnaire asks directly. Answer honestly.
- **If you rate for everyone, GDPR-K/COPPA obligations attach.** The app has no age
  gate, no UGC, and no chat, so the practical exposure is low — but Firebase Analytics
  on a child-directed app is a real consideration.
- **Recommendation:** answer the IARC questions truthfully, and if the result is
  Everyone, note in the Play listing that the content is aimed at teens/adults. Do not
  add an age gate unless IARC demands one; it adds friction to a product whose whole
  pitch is "simple navigation".

---

## 3. GDPR / consent

The app is distributed globally, so EU users exist by default.

| Requirement | Status | Action |
|---|---|---|
| Lawful basis for Analytics | Missing | Firebase Consent Mode. Set analytics consent to denied until granted. |
| Consent UI | Missing | A one-time consent prompt, or rely on Firebase's defaults plus a privacy-policy link. |
| Right to erasure | **Missing** | Blocker §1.1 |
| Right to portability | Missing | Not a hard Play requirement, but GDPR has one. The existing `ProgressSnapshot` JSON is already a complete, human-readable export — expose a "Download my data" action that writes it to a file. Low effort, real value. |
| Data minimisation | **✓ Good** | Only 9 analytics events, all learning-progress. None carry PII. |
| Analytics on device | **✓ Good** | `ProgressSnapshot`, streaks and concepts stay in Room until the user opts into backup. |

**The one action item:** Firebase Analytics consent. The app currently logs from first
launch with no consent gate. For EU users this needs a consent decision. The cheapest
compliant answer is Firebase's own consent API gated on first launch.

---

## 4. Technical readiness

| Area | Assessment |
|---|---|
| Crash handling | **✓ Strong** — Crashlytics wired, all data-layer calls degrade via `AppResult`/`FirebaseGate` rather than throwing. |
| Offline support | **✓ Strong** — content bundled + OTA, Room as source of truth, guest mode fully functional with no network and no Firebase config. |
| Notifications | **✓** Runtime-permission gated, channel created correctly. |
| Push notifications | **N/A** — no FCM messaging. The reminder is a local `AlarmManager` alarm. Correct choice; do not add push. |
| Deep links | **Missing** — no `intent-filter` beyond launcher. Not required for approval, but Play's "Referral" and your own marketing both benefit. Low priority. |
| Subscriptions | **N/A** — free app. No billing, no IAP. Nothing to declare. |
| Data safety / encryption | **✓** Firestore encrypts in transit and at rest. Local Room is not encrypted — acceptable, but note it. |
| Account deletion | **✗ Blocker §1.1** |
| Accessibility | Partial — `contentDescription` on the charts and cards, but the concept screen and exam flow are untested with TalkBack. Not a policy blocker; a quality one. |
| Target API | **✓** `targetSdk = 35`, `minSdk = 26`. |
| Permissions | **✓ Excellent** — only `INTERNET` and `POST_NOTIFICATIONS`. Minimal permissions are a genuine review advantage and a good store-listing line. |

---

## 5. Architecture recommendations

1. **Add account deletion as a first-class operation**, not a bolt-on. It is the mirror
   of backup and should live beside `ProgressSyncRepository`. `ConceptDao.deleteAll()`
   and friends already exist — most of the pieces are there.

2. **Encrypt the local Room database.** `SQLCipher` or `androidx.sqlite` encryption.
   Not required today, but once you advertise "your progress is yours", an unencrypted
   local DB is the weak link in that story.

3. **Add a consent-gated analytics wrapper.** `Analytics.log` should refuse to emit
   when consent is not granted. One `if` in one place, and GDPR stops being a rewrite.

4. **Do not add AI features to chase the category.** Your positioning — textbook-grade
   German, not gimmicks — is defensible *precisely because* you skipped the AI layer.
   Every AI feature you add costs you the compliance advantage in §2.2 and adds
   hallucination risk to grammar teaching, where being wrong is unforgivable.

5. **Content provenance is worth advertising.** Every lesson traces to a PR-reviewed
   file in a public repo with a validator. That is a better trust story than most
   language apps can tell, and it belongs in the store listing.

---

## 6. Missing features, by severity

**Blocking:** account deletion, privacy policy URL.

**High:** analytics consent gate, data export.

**Medium:** deep links, TalkBack pass, local DB encryption.

**Low:** in-app "What's new" (changelog), rate-this-app prompt.

**Deliberately absent — do not add:** ads, IAP, social features, AI tutor, push
notifications. Each would add review surface with no benefit to your positioning.

---

## 7. Store assets

### Short description (80 chars max)

> Textbook-grade German. Real lessons, chapter exams, and words you actually keep.

### Full description (structure)

> **Learn German the way a textbook teaches it.**
>
> No gimmicks, no AI pretending to be a tutor. German+ is built from structured,
> textbook-inspired lessons that assume you want to actually learn the language.
>
> **Lessons that build on each other**
> Each chapter is a sequence of sections covering grammar, vocabulary and worked
> examples. Progress carries forward — finish one, the next unlocks.
>
> **Words you keep**
> Every word joins a spaced-repetition deck that brings it back just before you'd
> forget it. A few minutes a day, no cramming.
>
> **A real exam for every chapter**
> Goethe-style tests per chapter. Get a rule wrong and save it to your concept book
> to revisit later.
>
> **Your progress, everywhere**
> Sign in with Google and your streak, lessons and saved concepts follow you to any
> device. Prefer not to? Everything works offline, account or no account.
>
> **A daily nudge, when you want one**
> Set a goal and a reminder time. Keep the streak alive.
>
> **Works offline. No ads. No tracking for advertisers. Your data is never sold.**

### Keywords (App Store format — comma separated, 100 chars)

> german,learn german,deutsch,language,b1,a1,vocabulary,grammar,goethe,exam

### Feature graphic recommendations

Show the **concept book or a lesson screen**, not a mascot. The pitch is substance.
Concretely:

- Background in the app's own pearl gradient so the store page matches the product.
- One legible lesson or vocabulary card at real scale — do not shrink a screenshot
  until the German text is unreadable; readable German *is* the differentiator.
- One line of copy: **"German, taught like a textbook."**
- Avoid stock imagery of flags, pretzels, or people high-fiving over laptops.

### Screenshot recommendations (in order)

1. **Home** — streak, goal ring, weekly chart. Shows it is a real habit tool.
2. **A lesson with grammar content** — the textbook claim, proven.
3. **The concept book screen** — unique; nothing else on the store does this.
4. **An exam result** — Goethe-style scoring, credibility.
5. **The reminder time wheel** — small, but it signals polish.
6. **Profile → Account with Google signed in** — makes the sync promise concrete.

Localise the first two screenshots into German and English; a language app with
English-only store assets undermines its own pitch.

---

## 8. Suggested order of work

1. Account deletion (§1.1) — the only true code blocker.
2. Privacy policy page + host it (§1.2).
3. Analytics consent gate (§3).
4. Fill Play Console: Data safety, IARC, privacy URL (§2.1).
5. Write store assets (§7).
6. TalkBack pass, data export, deep links (§4) — before launch, not blocking submission.
