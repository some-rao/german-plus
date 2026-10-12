package com.germanflow.app.ui.i18n

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import com.germanflow.app.core.Logger
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * DESIGN.md §7 — app chrome strings.
 *
 * English is the chrome language and ships as `assets/i18n/en.json`, in
 * the same spirit as the lesson content: a JSON file the runtime decodes,
 * so adding a language later is purely "drop in a new JSON file" — no
 * resource-table rebuild, no `values-xx` plumbing.
 *
 * Every field's DEFAULT VALUE is the compiled-in English text. That does
 * double duty:
 *   1. it is the [Strings.en] fallback when the asset is missing or
 *      malformed, so the app can never render raw keys or crash on i18n;
 *   2. a partially-written JSON still decodes — only the keys it actually
 *      contains override the defaults.
 *
 * Format strings use `java.util.Formatter` placeholders (`%d`, `%s`,
 * `%1$d`) and are interpolated at the call site with `.format(…)`.
 */
@Serializable
data class AppStrings(
    val common: CommonStrings = CommonStrings(),
    val home: HomeStrings = HomeStrings(),
    val learn: LearnStrings = LearnStrings(),
    val vocab: VocabStrings = VocabStrings(),
    val exam: ExamStrings = ExamStrings(),
    val section: SectionStrings = SectionStrings(),
    val profile: ProfileStrings = ProfileStrings(),
    val block: BlockStrings = BlockStrings(),
    val nav: NavStrings = NavStrings(),
    val onboarding: OnboardingStrings = OnboardingStrings(),
    val concepts: ConceptsStrings = ConceptsStrings(),
    val reminder: ReminderStrings = ReminderStrings(),
    val legal: LegalStrings = LegalStrings(),
    val consent: ConsentStrings = ConsentStrings()
)

/** Buttons and units shared across screens. */
@Serializable
data class CommonStrings(
    val back: String = "Back",
    val start: String = "Start",
    val resume: String = "Resume",
    val done: String = "Done",
    val cancel: String = "Cancel",
    val tryAgain: String = "Try again",
    val continueLabel: String = "Continue",
    val finish: String = "Finish",
    val answer: String = "Answer",
    val min: String = "%d min",
    val approxMin: String = "~%d min",

    /** SRS interval preview — "1d", "6d". A duration, not a sentence. */
    val dayInterval: String = "%dd",

    /** Generic "open this" action, e.g. the concept book nudge. */
    val view: String = "View"
)

@Serializable
data class HomeStrings(
    val greeting: String = "Good day",

    /**
     * Greeting with the Google account's own name — the one
     * personalisation the app does. Falls back to [greeting] whenever the
     * name is missing, because a greeting that reads "Good day, null" is
     * worse than no name at all.
     */
    val greetingName: String = "Good day, %s",
    val subtitleFallback: String = "German every day",
    val minUnit: String = "min",
    val goalLabel: String = "Daily goal",
    val goalMet: String = "Goal met — great job!",
    val goalMinutesToGo: String = "%d min to go",
    val continueHeader: String = "Continue learning",
    val currentLesson: String = "Current lesson",
    val reviewsDue: String = "Reviews due",
    val wordsWaiting: String = "Words waiting for review",
    val allCaughtUp: String = "All caught up",
    val reviewsKeepFresh: String = "Spaced repetition keeps them fresh",
    val newCardsUnlock: String = "New cards unlock as you learn",
    val a11yStreak: String = "Streak",

    /** Streak context against the personal best, a footnote in the goal card. */
    val streakFromBest: String = "%d days from your best (%d)",
    val streakPersonalBest: String = "Personal best!",

    /** Weekly activity chart. */
    val weeklyTitle: String = "This week",
    val weeklySummary: String = "%d min this week",
    val a11yWeekly: String = "Minutes studied each day this week",
    val noActivity: String = "No study activity yet",

    /**
     * One-letter weekday labels, Monday first. A list rather than a format
     * string because the initial differs per locale and a translator needs
     * seven independent slots, not one pattern to fight.
     */
    val weekInitials: List<String> = listOf("M", "T", "W", "T", "F", "S", "S"),

    /** Concept book nudge — only rendered when the count is non-zero. */
    val conceptsHeader: String = "Concept book",
    val conceptsSaved: String = "%d saved",
    val conceptsHint: String = "Rules you kept from exams"
)

@Serializable
data class LearnStrings(
    val title: String = "Learn",
    val progress: String = "%1\$s · %2\$d%% complete",
    val bestPercent: String = "· best %d%%",
    val loading: String = "Loading curriculum…",
    val a11yDone: String = "Done",
    val a11yActive: String = "Active",
    val a11yLocked: String = "Locked",

    /** TalkBack labels for the chapter disclosure. */
    val a11yExpand: String = "Expand chapter",
    val a11yCollapse: String = "Collapse chapter"
)

@Serializable
data class VocabStrings(
    val title: String = "Vocab",
    val dueCount: String = "%d due",
    val deckReady: String = "Daily deck ready",
    val noReviewsDue: String = "No reviews due",
    val cardsWaiting: String = "%d cards waiting · spaced repetition",
    val comeBackTomorrow: String = "Come back tomorrow, or learn a new section",
    val review: String = "Review",
    val searchPlaceholder: String = "Search German words",
    val noMatch: String = "No words match your search.",
    val plural: String = "(pl. %s)",
    val fromChapter: String = "from %s",
    val dailyReview: String = "Daily review",
    val cardsReviewed: String = "%d cards reviewed",
    val minutesLogged: String = "~%d min logged · %d to see again soon",
    val tapToReveal: String = "Tap to reveal meaning",
    val rateAgain: String = "Again",
    val rateHard: String = "Hard",
    val rateGood: String = "Good",
    val rateEasy: String = "Easy",

    /** Session counter in the review top bar — "4 / 24". */
    val position: String = "%1\$d / %2\$d"
)

@Serializable
data class ExamStrings(
    val title: String = "Exam",
    val subtitle: String = "Goethe-style simulations per chapter. Save any concept straight to your concept book.",
    val chapterExam: String = "%s exam",
    val questionCount: String = "%d questions",
    val timeLimit: String = "· %d min",
    val passMark: String = "pass %d%%",
    val passedScore: String = "Passed · %d%%",
    val lastTry: String = "Last try · %d%%",
    val empty: String = "No exams published yet.",
    val loading: String = "Loading exam…",
    val loadError: String = "Couldn't load the exam",
    val sessionTitle: String = "Goethe test",
    val position: String = "%1\$d / %2\$d",
    val savedConcept: String = "✓ Saved to concept book",
    val saveConcept: String = "Save this concept",
    val nextQuestion: String = "Next question",
    val passedBadge: String = "PASSED",
    val tryAgainBadge: String = "try again",
    val wellDone: String = "Well done!",
    val notThisTime: String = "Not this time",
    val scoreLine: String = "%1\$d of %2\$d points · pass mark %3\$d%%",
    val retake: String = "Retake",
    val retakeAnyway: String = "Retake anyway"
)

@Serializable
data class SectionStrings(
    val loading: String = "Loading lesson…",
    val loadError: String = "Couldn't load this lesson",
    val lessonComplete: String = "Lesson complete!",
    val lessonRevisited: String = "Lesson revisited",
    val practiceAvailable: String = "Practice stays available any time.",
    val progressSaved: String = "Progress saved — the next section is unlocked.",
    val practiceSummary: String = "%1\$d%% practice · %2\$d words"
)

@Serializable
data class ProfileStrings(
    val a11yProfile: String = "Profile",
    /**
     * Identity label for a session with no Google link.
     *
     * Was "Guest learner" — it read as a brand on a stranger rather than
     * a state, and it was printed on every surface a signed-out learner
     * touched. A guest is the app's DEFAULT, so calling attention to the
     * absence of an account is wrong; this now names the person instead
     * ("Learner") and the sign-in nudge below does the asking.
     */
    val guest: String = "Learner",
    val signedIn: String = "Signed in",
    val streakLine: String = "Day %d streak · %d min studied",
    val statStreak: String = "streak",
    val statReviews: String = "reviews",
    val statExamsPassed: String = "exams passed",
    val statConcepts: String = "concepts",
    val achievements: String = "Achievements",
    val conceptBook: String = "Concept book",
    val savedConcepts: String = "Saved concepts",
    val saveConceptsHint: String = "Save concepts from exam questions",
    val examHistory: String = "Exam history",
    val examFallback: String = "Exam",
    val chapterLabel: String = "Chapter %s",
    val cloudBackup: String = "Cloud backup",
    val lastBackup: String = "Last backup: %s",
    val deviceOnly: String = "Progress is stored on this device",
    val signInForBackup: String = "Sign in for backup",
    val off: String = "Off",
    val keepsSafe: String = "Keeps streak & progress safe",
    val backupNow: String = "Back up now",
    val restoreCloud: String = "Restore from cloud",
    val signOut: String = "Sign out",

    /**
     * Account section — sits ABOVE cloud backup because backup is only
     * trustworthy once the user knows which identity it belongs to. An
     * anonymous uid is device-local and unrecoverable, so without this
     * section "backed up" quietly meant "saved on this phone".
     */
    val account: String = "Account",
    val accountFooter: String = "Sign in with Google and your progress follows you to every device.",
    val continueWithGoogle: String = "Continue with Google",

    /** Dedicated My Account page — everything identity-related lives here. */
    val accountScreenTitle: String = "My Account",
    val accountScreenSubtitle: String = "Your identity, your data and your account.",
    val signInToSave: String = "Sign in with Google to save your progress",
    val signInToSaveBody: String = "Your streak, exam scores and saved concepts are stored on this phone only until you link a Google account. Link one and they follow you to any device.",
    /**
     * Shown ONLY when [com.germanflow.app.ui.screens.ProfileViewModel.signInWithGoogle] returns a
     * failure. Fixed copy rather than the raw SDK message: Firebase throws
     * sentences like "This Google account is already linked to a different
     * user", which would either be jargon or would name another account.
     * Without this the sign-in path had NO error surface at all — a learner
     * could tap, get a rejected link, and see the button exactly as before.
     */
    val signInFailed: String = "Couldn’t sign in. Please try again.",
    val signedInAs: String = "Signed in as %s",

    /**
     * "Delete my backup" — distinct from deleting the ACCOUNT.
     *
     * Deliberately separate because they answer different questions. Some
     *one who wants their data out of the cloud does not want to lose the
     * account they sign in with, and someone who wants the account gone
     * should not have to hunt for where their data actually lives.
     *
     * The footer must say a new backup is made on the next lesson,
     * because that is the honest truth of this build: auto-backup will
     * recreate the document. Saying nothing would make the button read as
     * broken when the backup reappears.
     */
    val deleteBackup: String = "Delete my backup",
    val deleteBackupFooter: String = "Removes the backup stored for your Google account. Your progress on this device stays — a new backup is made the next time you finish a lesson.",
    val deleteBackupTitle: String = "Delete your backup?",
    val deleteBackupBody: String = "Your Google account and your progress on this device are untouched. Only the copy in the cloud is removed.",
    val deleteBackupConfirm: String = "Delete backup",
    val deletingBackup: String = "Deleting…",
    val backupDeleted: String = "Backup deleted",
    val backupFailed: String = "Couldn’t delete the backup. Please try again.",

    /**
     * Offered when a Google link turns up a cloud backup AND this device
     * already has progress of its own — the one case where restoring
     * silently would destroy something the learner did on purpose.
     */
    val restoreKeepLocal: String = "Keep what’s on this device",
    val restoreSignOutOption: String = "Sign out instead",
    val connectingGoogle: String = "Connecting to Google…",

    /**
     * Account deletion — a Play Store policy requirement, not a nice-to-have.
     * The copy is blunt on purpose: "delete" alone is read as "sign out" by
     * most people, and this destroys a cloud backup permanently.
     *
     * [deleteBody] and the old device-only guest pair were REMOVED when
     * deletion stopped wiping local Room. [deleteAccountFooter] is now the
     * dialog's body, and it is accurate on its own: the account and the
     * backup go, and nothing on the device does. A string claiming
     * "progress on this device is cleared too" would be a lie in the build
     * that actually ships, and the next person to wire it up would not
     * notice.
     */
    val deleteAccount: String = "Delete account",
    val deleteAccountFooter: String = "Permanently removes your backup and your account. Your progress on this device is not affected. This cannot be undone.",
    val deleteTitle: String = "Delete your account?",
    val deleteConfirm: String = "Delete account",
    val deleting: String = "Deleting…",
    val deleted: String = "Account deleted",
    /**
     * Backstop copy: the row is hidden from guests, so this is only
     * reachable through a stale screen. It must not invite a retry that
     * would refuse again for the same reason.
     */
    val deleteNotLinked: String = "You’re not signed in with Google, so there is no account to delete.",

    /**
     * Deletion copy for states the generic string cannot honestly cover.
     * An offline or refused delete must say that NOTHING was removed,
     * because the opposite reading is that their progress is gone when it
     * is not.
     */
    val deleteRecentLoginBody: String = "For your security, Google needs you to confirm it’s you before this account can be deleted. Nothing has been removed yet.",
    val deleteOfflineBody: String = "You’re offline, so nothing was deleted. Your progress is still here — try again when you’re connected.",
    val deleteFailedBody: String = "That didn’t finish — your account may not be fully deleted. Please try again.",
    val restoreFailed: String = "Couldn’t restore your backup. Please try again.",
    val exportFailed: String = "Couldn’t save the file. Please try again.",

    /** GDPR portability — the snapshot JSON is already a complete export. */
    val exportData: String = "Download my data",
    val exportFooter: String = "Saves a copy of your progress, streak and saved concepts as a file.",
    val exporting: String = "Preparing file…",
    val exported: String = "Data saved to your files",
    val analyticsSection: String = "Privacy",
    val analyticsToggle: String = "Share anonymous usage analytics",
    val analyticsFooter: String = "Helps us see which lessons work. No advertising, nothing sold, and nothing leaves your device if this is off.",
    val openPrivacy: String = "Privacy Policy",
    val settings: String = "Settings",
    val blurFooter: String = "Dynamic blur follows Reduce Motion — turn it off on low-end devices.",
    val appearance: String = "Appearance",
    val themeSystem: String = "System",
    val themeLight: String = "Light",
    val themeDark: String = "Dark",
    val reduceBlur: String = "Reduce dynamic blur",
    val dailyGoal: String = "Daily goal",
    val reminderFooter: String = "A gentle nudge at the time you choose. Re-arms after reboot when the app opens.",
    val dailyReminder: String = "Daily reminder",
    val reminderTime: String = "Reminder time",
    val about: String = "About",
    val aboutFooter: String = "Curriculum from the public content repo.",
    val version: String = "Version",
    val contentSource: String = "Content",
    val contentBundledOta: String = "Bundled + OTA",
    val appearanceMessage: String = "Choose how the app looks.",
    val goalMessage: String = "How long do you want to study each day?",
    val reminderMessage: String = "When should we nudge you?",
    val restoreTitle: String = "Restore backup?",
    val restoreMessage: String = "Replaces this device's progress with your backup from %s.",
    val noBackupSelected: String = "No backup selected.",
    val restore: String = "Restore",
    val backupBackingUp: String = "Backing up…",
    val backupSuccess: String = "Progress backed up",
    val backupFetching: String = "Fetching backup…",
    val backupNone: String = "No backup found for this account",
    val backupRestoring: String = "Restoring…",
    val backupRestored: String = "Backup restored"
)

/** Lesson-block chrome (note/lesson flavours, exercise feedback). */
@Serializable
data class BlockStrings(
    val noteUsage: String = "Usage note",
    val noteCulture: String = "Culture note",
    val noteMistake: String = "Common mistake",
    val noteTip: String = "Tip",
    val lessonDialogue: String = "Dialogue",
    val lessonGrammar: String = "Grammar",
    val lessonVocab: String = "Vocabulary",
    val lessonPronunciation: String = "Pronunciation",
    val lessonRoleplay: String = "Roleplay",
    val lessonReading: String = "Reading",
    val nextLine: String = "Next line ›",
    val phrases: String = "Phrases",
    val examples: String = "Examples",
    val englishBridge: String = "English bridge",
    val sentenceBreakdown: String = "Sentence breakdown",
    val vocabularyTitle: String = "Vocabulary",
    val questionOf: String = "Question %d of %d",
    val correct: String = "Correct",
    val notQuite: String = "Not quite",
    val typeMissing: String = "Type the missing word.",
    val answerLabel: String = "Answer: %s",
    val check: String = "Check",
    val matchHint: String = "Tap an English word, then tap the German word it belongs to.",
    val noWordList: String = "This exercise has no word list yet.",
    val writing: String = "Writing",
    val summaryTitle: String = "Lesson summary",
    val solved: String = "Solved",
    val tapWords: String = "Tap words below…",
    val showAnswer: String = "Show answer"
)

/** Tab-bar labels ([com.germanflow.app.ui.navigation.Tab]). */
@Serializable
data class NavStrings(
    val home: String = "Home",
    val learn: String = "Learn",
    val vocab: String = "Vocab",
    val exam: String = "Exam",
    val profile: String = "Profile"
)

/**
 * First-run tour — the one screen a new user sees before anything else.
 *
 * Deliberately four pages, not eight: the skill here is that onboarding
 * should get a learner to their first real action, not catalogue every
 * feature. Each page names the tab it refers to so the copy maps onto the
 * shell they are about to see, and the last page carries the CTA rather
 * than adding a fifth page that is only a button.
 */
@Serializable
data class OnboardingStrings(
    val skip: String = "Skip",
    val start: String = "Start learning",
    val progress: String = "%1\$d of %2\$d",

    val welcomeTitle: String = "German, a little every day",
    val welcomeBody: String = "Short lessons, daily word reviews and Goethe-style exams. A few minutes a day is enough to keep a streak alive.",

    val learnTitle: String = "Learn in short lessons",
    val learnBody: String = "Lessons in the Learn tab take about six minutes. Read the examples, work through the exercises and check yourself as you go.",

    val vocabTitle: String = "Words that stick",
    val vocabBody: String = "Every word you meet joins a daily deck in the Vocab tab. Spaced repetition brings it back just before you would forget it.",

    val examTitle: String = "Test yourself",
    val examBody: String = "The Exam tab has a Goethe-style test per chapter. Save any rule you got wrong to your concept book and come back to it.",

    /**
     * Optional fifth page, shown ONLY when Google sign-in is actually
     * configured. When it is not, the tour drops back to four pages and
     * [start] returns to being the last page's own CTA — a screen that
     * promises sync it cannot perform is worse than one that omits it.
     */
    val syncTitle: String = "Save your progress",
    val syncBody: String = "Your progress is stored on this phone only. Sign in with Google and your streak, exam scores and saved concepts are saved to your account — and follow you to any device.",
    val continueWithGoogle: String = "Continue with Google"
)

/**
 * Dedicated saved-concepts screen — reached from Home's concept card and
 * Profile. Profile used to render these inline, which meant the rule text
 * had to be truncated to fit a row; here it does not.
 */
@Serializable
data class ConceptsStrings(
    val title: String = "Saved concepts",
    val searchPlaceholder: String = "Search concepts",
    val empty: String = "Nothing saved yet",
    val emptyHint: String = "Save a rule from any exam question and it will appear here.",
    val noResults: String = "No concepts match your search",
    val count: String = "%d saved",
    val savedAt: String = "Saved %s",
    val delete: String = "Delete",
    val undo: String = "Undo",
    val deleted: String = "Concept deleted",
    val a11yDelete: String = "Delete concept"
)

/**
 * The daily nudge — the ONLY user-visible chrome generated outside a
 * composable, so it cannot use `LocalStrings.current` and is read with
 * [Strings.load] instead (see ReminderReceiver).
 *
 * Channel name and description are included because Android renders them
 * verbatim in system settings, which makes them exactly as user-visible
 * as the notification itself. Android caches channels after first
 * creation, so a locale change won't rename an existing channel — that is
 * a platform limitation, not a bug here.
 */
@Serializable
data class ReminderStrings(
    val title: String = "Time for German!",
    val body: String = "Your daily reviews are waiting for you.",
    val channelName: String = "Daily reminders",
    val channelDescription: String = "A gentle nudge to keep your streak alive.",

    /**
     * Soft lead-in for the POST_NOTIFICATIONS runtime request (API 33+).
     *
     * Shown before the system dialog rather than dropping an unexplained
     * permission prompt on a first-launch learner: the OS dialog with no
     * context is the single most commonly refused prompt there is, and a
     * refusal costs the reminder feature for the whole session.
     */
    val permTitle: String = "Daily reminder",
    val permBody: String = "German+ can nudge you once a day so your streak survives a busy week. Notifications stay silent the rest of the time.",
    val permAllow: String = "Allow notifications",
    val permLater: String = "Not now"
)

/** One heading-and-paragraphs block of the privacy policy. */
@Serializable
data class LegalSection(
    val heading: String,
    val paragraphs: List<String> = emptyList()
)

/**
 * Privacy policy.
 *
 * DELIBERATELY has no compiled-in English default, unlike every other
 * group in this file: the fields fall back to empty and the screen shows a
 * "read it online" state instead. A privacy policy that can silently go
 * stale is a legal liability, and a stale one is invisible — a missing
 * section is not. Google Play requires a HOSTED URL regardless, so the
 * in-app copy is a convenience layer over it and must never be treated as
 * the source of truth.
 */
@Serializable
data class LegalStrings(
    val privacyTitle: String = "Privacy Policy",
    val privacyUpdated: String = "Last updated %s",
    val privacyLink: String = "Open policy online",
    /**
     * Shown when [sections] is empty — the deliberate fallback for a policy
     * that could not be read, rather than a blank screen or a stale
     * compiled-in copy.
     */
    val policyUnavailableTitle: String = "Policy unavailable",
    val policyUnavailableBody: String = "This copy of the privacy policy could not be loaded. The online version is always the current one.",
    val sections: List<LegalSection> = emptyList()
)

/**
 * First-run analytics consent (GDPR).
 *
 * Analytics is the only thing gated here — backup, content sync and every
 * learning feature work identically either way. A consent wall that also
 * blocks the product is not consent.
 */
@Serializable
data class ConsentStrings(
    val title: String = "Your privacy",
    val body: String = "German+ uses analytics to understand which lessons work. Nothing is sold or shared with advertisers, and no analytics runs unless you allow it.",
    val accept: String = "Allow analytics",
    val decline: String = "Not now",
    val footer: String = "You can change this later in Profile.",

    /**
     * The prompt is a TICKED checkbox plus one Continue button, not two
     * equal buttons: unchecking and continuing is how a learner declines.
     *
     * NOTE — flagged to the product owner at build time: a pre-ticked
     * box is not, under EDPB guidance or the Planet49 line of case law,
     * freely given consent. It is what was asked for, the box is
     * unambiguously visible and one tap from off, and declining is never
     * obstructed — but it is the weaker of the two designs and should be
     * revisited if the app is ever aimed at the EU specifically.
     */
    val checkbox: String = "Share anonymous usage analytics",
    val continueButton: String = "Continue"
)

/**
 * Loads and caches the chrome string table.
 *
 * Mirrors [com.germanflow.app.data.content.ContentRepository]: one lenient
 * kotlinx-serialization `Json`, decoding that can never throw past the
 * caller. The asset is read once per process and cached; any failure
 * (missing file, malformed JSON) logs a warning and degrades to the
 * compiled-in [en] table. Fully offline — the strings ship in the APK.
 */
object Strings {
    private const val TAG = "Strings"
    private const val ASSET = "i18n/en.json"

    /** Lenient: unknown keys from future schema versions are ignored. */
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        prettyPrint = false
    }

    /** Compiled-in English fallback — used when the asset cannot be read. */
    val en: AppStrings = AppStrings()

    @Volatile
    private var cached: AppStrings? = null

    /** Reads `assets/i18n/en.json` once, cached; never throws. */
    fun load(context: Context): AppStrings {
        cached?.let { return it }
        val loaded = runCatching {
            context.assets.open(ASSET).bufferedReader().use { reader ->
                json.decodeFromString<AppStrings>(reader.readText())
            }
        }.getOrElse {
            Logger.w(TAG, "$ASSET missing or malformed — using compiled-in English", it)
            en
        }
        cached = loaded
        return loaded
    }
}

/**
 * Access the active string table from any composable —
 * `LocalStrings.current.home.greeting`.
 */
val LocalStrings = staticCompositionLocalOf { Strings.en }

/**
 * Installs the JSON-driven string table for [content]. The navigation
 * shell owns where this is called; until it is, screens still render
 * correctly because [LocalStrings] falls back to [Strings.en].
 */
@Composable
fun ProvideStrings(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val strings = remember(context) { Strings.load(context.applicationContext) }
    CompositionLocalProvider(LocalStrings provides strings, content = content)
}
