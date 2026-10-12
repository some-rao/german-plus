package com.germanflow.app.data.cloud

import com.germanflow.app.core.AppResult
import com.germanflow.app.core.FirebaseGate
import com.germanflow.app.core.Logger
import com.germanflow.app.di.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Silent progress backup for signed-in users. Two triggers, one payload:
 *
 *  - [runIfDue] — app start, at most once a day. It is the staleness
 *    ceiling: the thing that makes "your progress is never more than about
 *    a day out of date" true even for a learner who only ever opens the app
 *    and reads.
 *  - [runAfterSection] — the moment a lesson section is recorded complete,
 *    debounced so a burst of completions costs one write instead of three.
 *    Without it, a learner who studies at night and loses the phone before
 *    tomorrow's app open is a whole evening behind the last backup, and the
 *    daily run would have been the first thing to catch it.
 *
 * The important restriction is WHO this runs for. Both triggers skip
 * anonymous sessions entirely. An anonymous uid is device-local and
 * unrecoverable, so a document written to one can never be restored on any
 * device, including this one after a reinstall. Auto-backing one up would
 * spend Firestore writes to manufacture false confidence in precisely the
 * users who most need to be told to link a Google account — so for them,
 * silence is the honest behaviour.
 *
 * Restore stays manual forever. Upload may be silent; overwriting local
 * progress must never be.
 */
object AutoBackup {

    private const val TAG = "AutoBackup"

    /**
     * [runIfDue] gate: upload at most this often. Deliberately generous:
     * this is a safety net for a daily-use app, not a sync engine, and every
     * run costs a write.
     */
    private const val MIN_INTERVAL_MS = 24L * 60 * 60 * 1000

    /**
     * [runAfterSection] gate: this much quiet after the last SUCCESSFUL
     * upload, from either trigger.
     *
     * WHY LEADING, NOT A CLASSIC TRAILING DEBOUNCE: the textbook debounce
     * (wait 45 s, upload if nobody interrupted) would be scheduled from the
     * section's ViewModel scope — and the very next thing a learner does
     * after the completion card is navigate away, which clears that
     * ViewModel and cancels the timer. The backup would be silently dropped
     * exactly when it was due, which is worse than no feature at all. So
     * this fires on the FIRST eligible completion and ignores the rest of
     * the burst: the write always happens while the screen is still alive,
     * a rapid back-to-back run of completions costs one write, and nothing
     * is left waiting on a timer the next navigation can kill.
     *
     * WHY 45s specifically: the top of the useful band. Short enough that a
     * real section (minutes of reading and exercises) still gets its own
     * backup, and short enough that the tail of a burst — completions two
     * and three, whose progress is NOT inside the first write — waits at
     * most one more burst for a trigger of its own. Long enough to swallow
     * the pathological case (replayed sections tapped through in seconds,
     * a double-tap on the completion card) at ~1.3 writes/minute instead of
     * one write per tap. The residual cost is bounded and boring: a grinder
     * who finishes a section every 45s for an hour spends 80 writes on a
     * document they overwrite anyway.
     */
    private const val SECTION_DEBOUNCE_MS = 45_000L

    private const val PROVIDER_GOOGLE = "google.com"

    /**
     * Process-lifetime scope, same shape as GermanFlowApplication's
     * reminder re-arm. A backup must outlive the screen that triggered it:
     * tying it to a ViewModel scope would cancel an in-flight upload the
     * moment the learner taps "Done" on the completion card.
     */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** True while an upload is on the wire, from either trigger. */
    private val inFlight = AtomicBoolean(false)

    /**
     * Call from app start (Home's bootstrap). Every guard is total: no auth,
     * no network, no config, no Firebase at all — all of them end in a log
     * line and a return, never a throw. Nothing here may ever block or crash
     * the study loop, and guest mode must behave exactly as it did before
     * this file existed.
     *
     * Shares one clock with [runAfterSection]: both read `lastBackupAt` and
     * both write it, but only on a real success. See [runAfterSection] for
     * how the two gates divide the work.
     */
    suspend fun runIfDue(c: AppContainer) {
        val user = runCatching { c.auth.currentUser() }.getOrNull() ?: return
        if (user.isAnonymous) return
        if (PROVIDER_GOOGLE !in user.providers) return

        val last = runCatching { c.settings.settings.first().lastBackupAt }.getOrNull() ?: return
        if (System.currentTimeMillis() - last < MIN_INTERVAL_MS) return

        when (val r = c.cloudSync.upload()) {
            is AppResult.Success -> {
                // Only a real success moves the clock, so a failed or skipped
                // backup cannot push the next attempt a day out.
                runCatching { c.settings.setLastBackupAt(r.data) }
                    .onFailure { Logger.w(TAG, "timestamp write failed: ${it.message}") }
                Logger.i(TAG, "auto-backup ok")
            }
            // Offline is the normal state of a phone, not an error the user
            // should ever be shown — the next app open simply retries.
            is AppResult.Failure -> Logger.w(TAG, "auto-backup skipped: ${r.error.message}")
        }
    }

    /**
     * Call when a lesson section is recorded complete. Fire-and-forget: the
     * work is handed to [scope] and this returns on the spot, because the
     * caller sits on the navigation path out of the lesson and a Firestore
     * write can stall for as long as the phone is offline. Never throws and
     * never surfaces anything to the UI — a learner finishing a lesson must
     * never see, or wait on, a backup.
     *
     * HOW THIS INTERACTS WITH [runIfDue] — one clock, two gates. Both paths
     * read `settings.lastBackupAt` and write it ONLY after a successful
     * upload, so that field means "when the last successful upload
     * happened", whichever trigger produced it. The gates then differ on
     * purpose:
     *
     *   runIfDue          fires when `lastBackupAt` is more than 24h old.
     *                     A staleness ceiling.
     *   runAfterSection   fires when `lastBackupAt` is more than 45s old.
     *                     A rate limit, not a staleness limit — it is happy
     *                     to run minutes after the daily one.
     *
     * Yes, a successful section backup pushes the next daily run 24h out,
     * and that is deliberate rather than a leak. The payload is byte-for-byte
     * what [runIfDue] would have sent ([ProgressSyncRepository.upload]
     * snapshots the whole database either way), so the daily run has nothing
     * to add: suppressing a redundant write is the point. What matters is
     * that this can never turn into "progress is silently never backed up",
     * and it cannot: only a real success moves `lastBackupAt`, so an offline
     * or failed section upload leaves the clock exactly where it was and the
     * daily run still fires at the next app open once it is due. The staleness
     * ceiling is unchanged — whenever 24h passes with no successful upload at
     * all (offline week, reader-only sessions), [runIfDue] fires. This path
     * only ever shortens real staleness; it cannot lengthen it.
     */
    fun runAfterSection(c: AppContainer) {
        // Fence the whole body: an uncaught throw inside this scope has no
        // coroutine boundary to absorb it and would take the app down with
        // it. A backup is never allowed to be the reason a lesson ends badly.
        scope.launch {
            runCatching { attempt(c) }
                .onFailure { Logger.w(TAG, "section-backup failed: ${it.message}") }
        }
    }

    /** Guards + upload. Total: every branch ends in a return, not a throw. */
    private suspend fun attempt(c: AppContainer) {
        // Same guard rails as runIfDue, in the same order. A guest with no
        // account, an anonymous session (see the class KDoc), or a build
        // without google-services.json stops here — no network, no Firebase,
        // no settings read.
        val user = runCatching { c.auth.currentUser() }.getOrNull() ?: return
        if (user.isAnonymous) return
        if (PROVIDER_GOOGLE !in user.providers) return
        if (!FirebaseGate.isConfigured) return

        // The shared clock. 0 = never backed up, so a first-ever section
        // completion uploads immediately.
        val last = runCatching { c.settings.settings.first().lastBackupAt }.getOrNull() ?: return
        if (System.currentTimeMillis() - last < SECTION_DEBOUNCE_MS) return

        // Bootstrap and a just-finished section can check the clock a second
        // apart while the first write is still on the wire; one in-flight
        // upload is enough for both.
        if (!inFlight.compareAndSet(false, true)) return
        try {
            when (val r = c.cloudSync.upload()) {
                is AppResult.Success -> {
                    // Same rule as runIfDue: only a real success moves the
                    // clock, so a failure cannot buy the next attempt a
                    // 45s reprieve it has not earned.
                    runCatching { c.settings.setLastBackupAt(r.data) }
                        .onFailure { Logger.w(TAG, "timestamp write failed: ${it.message}") }
                    Logger.i(TAG, "section-backup ok")
                }
                // Offline is the normal state of a phone, not an error — the
                // next section, or the next app open, simply retries.
                is AppResult.Failure -> Logger.w(TAG, "section-backup skipped: ${r.error.message}")
            }
        } finally {
            inFlight.set(false)
        }
    }
}
