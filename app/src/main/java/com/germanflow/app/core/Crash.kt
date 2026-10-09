package com.germanflow.app.core

import com.google.firebase.Firebase
import com.google.firebase.crashlytics.crashlytics

/**
 * Crashlytics facade — records crashes/non-fatal errors in release,
 * no-ops (with a debug log) until Firebase is configured. Logger.e in
 * release builds should pair with Crash.record so non-fatals surface
 * in the console.
 */
object Crash {

    private val available: Boolean
        get() = runCatching { Firebase.crashlytics }.isSuccess

    fun record(t: Throwable) {
        if (!available) return
        runCatching { Firebase.crashlytics.recordException(t) }
            .onFailure { Logger.w("Crash", "record failed: ${it.message}") }
    }

    fun log(message: String) {
        if (!available) return
        runCatching { Firebase.crashlytics.log(message) }
    }

    fun setUserId(uid: String?) {
        if (!available) return
        runCatching { Firebase.crashlytics.setUserId(uid ?: "signed_out") }
    }

    fun setCustom(key: String, value: String) {
        if (!available) return
        runCatching { Firebase.crashlytics.setCustomKey(key, value) }
    }
}
