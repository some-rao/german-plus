package com.germanflow.app.data.cloud

import com.germanflow.app.core.AppResult
import com.germanflow.app.core.Logger
import com.germanflow.app.di.AppContainer
import kotlinx.coroutines.flow.first

/**
 * Silent, once-a-day progress backup for signed-in users.
 *
 * WHY THIS EXISTS: backup was purely manual, so the only people who ever
 * restored anything were the ones who remembered to press the button — and
 * the ones most likely to lose a phone are exactly the ones who never did.
 * A backup nobody takes is not a backup.
 *
 * The important restriction is WHO this runs for. It skips anonymous
 * sessions entirely. An anonymous uid is device-local and unrecoverable, so
 * a document written to one can never be restored on any device, including
 * this one after a reinstall. Auto-backing one up would spend Firestore
 * writes to manufacture false confidence in precisely the users who most
 * need to be told to link a Google account — so for them, silence is the
 * honest behaviour.
 *
 * Restore stays manual forever. Upload may be silent; overwriting local
 * progress must never be.
 */
object AutoBackup {

    private const val TAG = "AutoBackup"

    /**
     * Upload at most this often. Deliberately generous: this is a safety net
     * for a daily-use app, not a sync engine, and every run costs a write.
     */
    private const val MIN_INTERVAL_MS = 24L * 60 * 60 * 1000

    private const val PROVIDER_GOOGLE = "google.com"

    /**
     * Call from app start (Home's bootstrap). Every guard is total: no auth,
     * no network, no config, no Firebase at all — all of them end in a log
     * line and a return, never a throw. Nothing here may ever block or crash
     * the study loop, and guest mode must behave exactly as it did before
     * this file existed.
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
}
