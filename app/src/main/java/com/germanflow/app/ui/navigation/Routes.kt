package com.germanflow.app.ui.navigation

/** Top-level destinations — one per glass tab. */
enum class Tab(val key: String, val label: String) {
    HOME("home", "Home"),
    LEARN("learn", "Learn"),
    VOCAB("vocab", "Vocab"),
    EXAM("exam", "Exam"),
    PROFILE("profile", "Profile")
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

    const val ARG_CHAPTER = "chapterId"
    const val ARG_SECTION = "sectionId"

    fun section(chapterId: String, sectionId: String) = "section/$chapterId/$sectionId"
    fun examSession(chapterId: String) = "examSession/$chapterId"

    /** Routes where the floating tab bar stays visible. */
    val baseRoutes = setOf(HOME, LEARN, VOCAB, EXAM, PROFILE)
}
