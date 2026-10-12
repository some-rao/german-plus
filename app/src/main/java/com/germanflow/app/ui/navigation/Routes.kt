package com.germanflow.app.ui.navigation

/**
 * Top-level destinations — one per glass tab.
 *
 * Deliberately carries NO display text: labels come from the string table
 * (`s.nav.*`) and are mapped in GlassTabBar.kt, so the bar's chrome
 * language is data-driven like the rest of the app.
 */
enum class Tab(val key: String) {
    HOME("home"),
    LEARN("learn"),
    VOCAB("vocab"),
    EXAM("exam"),
    PROFILE("profile")
}

object Routes {
    const val HOME = "home"
    const val LEARN = "learn"
    const val VOCAB = "vocab"
    const val EXAM = "exam"
    const val PROFILE = "profile"

    /** Pushed detail routes — full-screen, tab bar hidden. */
    const val SECTION = "section/{chapterId}/{sectionId}"
    const val EXAM_SESSION = "examSession/{chapterId}"

    /**
     * Saved concepts — a pushed detail route, NOT a tab. Reached from Home's
     * concept card and Profile's account of them; [tabFor] returns null for
     * it, so the tab bar hides exactly like [SECTION] and [EXAM_SESSION].
     */
    const val CONCEPTS = "concepts"

    /**
     * My Account — a dedicated page for everything that governs the
     * identity itself: sign-in, sign-out, profile photo, data export and
     * account deletion. It exists because all of that used to sit inline
     * on Profile, where a permanently visible red "Delete account" block
     * made a settings screen read like a warning.
     */
    const val ACCOUNT = "account"

    /**
     * Privacy policy — pushed detail, tab bar hides. Reachable from Profile's
     * About section and from the analytics consent prompt.
     */
    const val PRIVACY = "privacy"

    const val ARG_CHAPTER = "chapterId"
    const val ARG_SECTION = "sectionId"

    fun section(chapterId: String, sectionId: String) = "section/$chapterId/$sectionId"
    fun examSession(chapterId: String) = "examSession/$chapterId"

    /**
     * Routes where the floating tab bar stays visible. Must stay in exact
     * agreement with [tabFor]'s domain — visibility comes from this set,
     * the highlight from [tabFor], and the two are only ever correct
     * together.
     */
    val baseRoutes = setOf(HOME, LEARN, VOCAB, EXAM, PROFILE)

    /**
     * The tab a route belongs to — the lookup the shell DERIVES the
     * selected tab from, so the indicator always mirrors the route that is
     * actually on top of the back stack. A hand-tracked copy desyncs the
     * moment navigation happens outside the tab bar (e.g. Home's
     * "Start reviews" pushes [VOCAB] directly and the bar kept highlighting
     * Home).
     *
     * Returns null for everything that is not a tab route — pushed detail
     * routes ([SECTION], [EXAM_SESSION]) and a missing/unknown route — which
     * is also what hides the bar. Every route in [baseRoutes] must resolve
     * to exactly one tab, and no other route may resolve at all.
     */
    fun tabFor(route: String?): Tab? = when (route) {
        HOME -> Tab.HOME
        LEARN -> Tab.LEARN
        VOCAB -> Tab.VOCAB
        EXAM -> Tab.EXAM
        PROFILE -> Tab.PROFILE
        else -> null
    }
}
