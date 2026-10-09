package com.germanflow.app.ui.navigation

/**
 * One-shot navigation signals between tab screens (no shared ViewModel
 * across nav entries — the shell owns tab-to-tab intent).
 */
object NavSignals {
    /** Home "Start reviews" → Vocab tab opens straight into a session. */
    var startReview: Boolean = false
}
