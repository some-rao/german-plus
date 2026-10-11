package com.germanflow.app.core

import com.google.firebase.Firebase
import com.google.firebase.analytics.analytics
import com.google.firebase.analytics.logEvent
import com.google.firebase.crashlytics.crashlytics

/**
 * Firebase Analytics facade — same contract as Logger: never throws,
 * never blocks, silently no-ops until Firebase is configured. UI and
 * repositories log through these constants so event names stay
 * greppable (dashboard queries reference the same strings).
 *
 * It no-ops for a second, unrelated reason: consent. [setEnabled] is the
 * gate, it starts OFF, and every `log` call is dead until the learner has
 * explicitly allowed analytics (see [setEnabled] for why OFF and not ON).
 * Consent gates telemetry and nothing else — backup, content sync,
 * reminders and every learning feature run identically either way,
 * because a consent wall that also blocks the product is not consent.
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

    /**
     * Whether any event may leave the device at all. FALSE until the
     * learner answers the first-run prompt — and it must stay false
     * *before* that answer exists.
     *
     * Why the default is OFF rather than ON: a consent gate is only real
     * if the thing it gates is off before the user answers. Defaulting to
     * ON would mean every event fired between first launch and the prompt
     * — exactly the window GDPR objects to — had already left the device,
     * and "consent" would only stop events that had not been sent yet.
     * With OFF, a user who declines, or who has not been asked yet,
     * transmits nothing at all.
     *
     * Written from MainActivity only (boot read, the settings observer,
     * and the prompt's own buttons), hence @Volatile: it is read on
     * whatever thread a ViewModel happens to log from.
     */
    @Volatile
    private var enabled: Boolean = false

    /**
     * Does the Firebase Analytics SDK resolve at all? Private to this facade
     * and deliberately a LOOKUP, not a cached boolean: with no
     * google-services.json Firebase.analytics throws, and the answer must
     * stay correct even if configuration is added later in the process.
     */
    private val available: Boolean
        get() = runCatching { Firebase.analytics }.isSuccess

    /**
     * Applies the persisted analytics answer. `false` (and the pre-prompt
     * default) makes [log] a no-op; `true` lets events through to the
     * existing Firebase path. Idempotent, non-suspending, never throws —
     * safe to call as often as the settings flow emits.
     *
     * It also flips BOTH telemetry switches, not just this class's own log
     * path. Gating only [log] would be the half-measure GDPR is not
     * satisfied by: Firebase's automatic events (first_open, session,
     * screen views) would still leave the device for a learner who
     * declined. Crashlytics is included for the same reason and to keep the
     * two consistent — the privacy policy presents them as one choice, and
     * a toggle that silences one telemetry system while the other keeps
     * reporting is exactly what a reviewer picks at. Skipped entirely when
     * Firebase is absent, so guest mode with no google-services.json stays
     * silent.
     */
    fun setEnabled(value: Boolean) {
        enabled = value
        if (!available) return
        runCatching { Firebase.analytics.setAnalyticsCollectionEnabled(value) }
            .onFailure {
                Logger.w("Analytics", "setAnalyticsCollectionEnabled($value) failed: ${it.message}")
            }
        runCatching { Firebase.crashlytics.setCrashlyticsCollectionEnabled(value) }
            .onFailure {
                Logger.w("Analytics", "setCrashlyticsCollectionEnabled($value) failed: ${it.message}")
            }
    }

    fun log(name: String, vararg params: Pair<String, Any>) {
        // Consent first, availability second: a user who never granted
        // consent must not even resolve the Firebase analytics instance,
        // and the check has to be the one that runs unconditionally
        // regardless of whether Firebase is configured at all (guest mode
        // with no google-services.json relies on this staying cheap).
        if (!enabled) return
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
