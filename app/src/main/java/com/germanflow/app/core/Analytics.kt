package com.germanflow.app.core

import com.google.firebase.Firebase
import com.google.firebase.analytics.analytics
import com.google.firebase.analytics.logEvent

/**
 * Firebase Analytics facade — same contract as Logger: never throws,
 * never blocks, silently no-ops until Firebase is configured. UI and
 * repositories log through these constants so event names stay
 * greppable (dashboard queries reference the same strings).
 */
object Analytics {

    // Canonical event names — keep in sync with the Firebase console.
    const val LESSON_SECTION_COMPLETED = "section_completed"
    const val REVIEW_ANSWERED = "review_answered"
    const val DAILY_GOAL_MET = "daily_goal_met"
    const val STREAK_EXTENDED = "streak_extended"
    const val EXAM_TAKEN = "exam_taken"
    const val CONCEPT_SAVED = "concept_saved"
    const val CONTENT_SYNCED = "content_synced"
    const val SIGN_IN = "sign_in"

    private val available: Boolean
        get() = runCatching { Firebase.analytics }.isSuccess

    fun log(name: String, vararg params: Pair<String, Any>) {
        if (!available) return
        runCatching {
            Firebase.analytics.logEvent(name) {
                params.forEach { (key, value) ->
                    when (value) {
                        is String -> param(key, value)
                        is Int -> param(key, value.toLong())
                        is Long -> param(key, value)
                        is Double -> param(key, value)
                        is Boolean -> param(key, if (value) 1L else 0L)
                        else -> param(key, value.toString())
                    }
                }
            }
        }.onFailure { Logger.w("Analytics", "log($name) failed: ${it.message}") }
    }
}
