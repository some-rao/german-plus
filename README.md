# German+

**Learn German the way a textbook teaches it — but on your phone, a few pages at a time.**

German+ is a native Android app for self-learners starting from zero. Each chapter walks you
through short, paged lessons with the German front and centre and plain-English explanations
right beside it, so you can make progress without translating every sentence in your head or
paying for a tutor to hold your hand.

No account required. No ads. Works on the train with no signal.

[![Download the APK](https://img.shields.io/badge/Download-APK-2f6f4e?style=for-the-badge&logo=android&logoColor=white)](../../releases/latest)

---

## Why another language app?

Most apps put you in front of a flashcard and call it learning. German+ keeps the structure of
a real A1 course:

- **Lessons before drills.** You read a page, you understand it, then the exercises test it.
- **Nothing is left unexplained.** Grammar notes and English meanings are part of the lesson,
  not a dictionary you have to leave the app for.
- **Words come back on schedule.** Everything you learn lands in a spaced-repetition deck that
  decides what is due today, so review is a two-minute habit instead of a weekend chore.
- **You can see where you are.** A chapter roadmap, daily goal ring, streak and badges make
  progress visible without turning studying into a slot machine.

---

## Install

1. Grab the latest `GermanPlus-<version>.apk` from **[Releases](../../releases/latest)**.
2. On your phone, open the file and allow installs from your browser when prompted.
3. Open **German+** and start with *Guten Tag!*.

Works on **Android 8.0 (API 26) and newer**. The build in Releases is a sideloaded preview
build — Play Store distribution is still on the roadmap, so your phone will warn you that it
came from outside the store.

---

## What's inside

The current release ships the complete A1 course — **12 chapters, 120 sections and 664
vocabulary entries** — plus a Goethe-style exam after every chapter.

| Chapter | Title | Level |
| --- | --- | --- |
| 1 | Guten Tag! | A1 |
| 2 | Freunde, Kollegen und ich | A1 |
| 3 | In Hamburg | A1 |
| 4 | Guten Appetit! | A1 |
| 5 | Alltag und Familie | A1 |
| 6 | Zeit mit Freunden | A1 |
| 7 | Arbeitsalltag | A1 |
| 8 | Fit und gesund | A1 |
| 9 | Meine Wohnung | A1 |
| 10 | Studium und Beruf | A1 |
| 11 | Die Jacke gefällt mir! | A1 |
| 12 | Ab in den Urlaub! | A1 |

Each section mixes **core reading pages, grammar, vocabulary, sentence patterns, writing
practice and comprehension questions**, so a chapter feels like a unit of a course rather than
a list of words.

### Five tabs, one loop

| Tab | What you do there |
| --- | --- |
| 🏠 **Home** | See your streak, the day's goal ring, the next lesson, and the reviews waiting for you. |
| 📖 **Learn** | Follow the chapter roadmap and work through sections page by page. |
| 🎴 **Vocab** | Study today's SRS deck, browse chapter decks, or search a word — every card carries gender, plural, IPA, meanings and examples. |
| 📝 **Exam** | Take a chapter's Goethe-style simulation — grammar, vocabulary and reading questions under a time limit — and save anything you got wrong as a concept to revisit. |
| 👤 **Profile** | Track stats and badges, set reminders and theme, back up or restore your progress. |

### Details that matter

- **Light and dark**, including a true-black OLED theme.
- **Offline first** — the whole course is bundled in the app. Content updates arrive over the
  air in small diffs and never block you from studying.
- **Glass UI** — a hand-built liquid-glass render engine that degrades gracefully: real blur on
  modern Android, solid calm surfaces on older devices.
- **Reminders** you actually control, and a backup you trigger yourself. Restoring always shows
  you the snapshot before it touches anything.
- **Guest by default.** Firebase is optional and off unless configured; the app never needs an
  account to work.

---

## Roadmap

- [x] The complete A1 course — 12 chapters with exams and SRS
- [x] Offline content pipeline with over-the-air updates
- [x] Optional cloud backup and restore
- [ ] B1/B2 levels
- [ ] Speaking Lab and an AI conversation tutor
- [ ] Google Play release

---

## Under the hood

For anyone who wants to read or build the code: German+ is Kotlin and Jetpack Compose, with a
manual dependency container, Room for progress and SRS state, DataStore for settings, and
kotlinx-serialization for the curriculum.

```bash
# Requires JDK 17 and the Android SDK
.\gradlew.bat :app:assembleDebug          # build
.\gradlew.bat :app:testDebugUnitTest      # 31 unit tests
python3 tools/curriculum/validate.py --root .   # validate course content
```

The full documentation — architecture, UML, data flow, and an API reference for every source
file — lives in [`docs/`](docs/README.md). The design system is specified in
[`DESIGN.md`](DESIGN.md), and the course content lives in the public
[`curriculum-data`](https://github.com/some-rao/curriculum-data) repository, where a pull
request that passes validation goes live on devices.

---

## Credits

The glass components began as a port of UI work from
[BitChord](https://github.com/kushagrasinghx/BitChord) (GPL-3.0); see
[`bitchord_reference/REUSE_GUIDE.md`](bitchord_reference/REUSE_GUIDE.md).
