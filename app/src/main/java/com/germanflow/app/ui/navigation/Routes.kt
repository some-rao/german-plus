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
}
