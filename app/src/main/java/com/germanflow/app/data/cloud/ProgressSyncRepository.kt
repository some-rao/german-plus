package com.germanflow.app.data.cloud

import com.germanflow.app.core.AppError
import com.germanflow.app.core.AppResult
import com.germanflow.app.core.FirebaseGate
import com.germanflow.app.core.Logger
import com.germanflow.app.core.await
import com.germanflow.app.data.db.AppDatabase
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import androidx.room.withTransaction

/**
 * Cloud backup of local progress — Firestore users/{uid}/progress.
 *
 * Direction policy (v1, surfaced in Profile in P6):
 *   upload   → explicit "Back up now" + [AutoBackup]'s two silent triggers
 *              (app start, and section completion — same payload, so one
 *              method serves all three; the write-rate rules live there)
 *   download → explicit "Restore" button (never automatic, never
 *              silently overwrites local progress)
 *
 * Everything degrades through FirebaseGate: no config → Unavailable,
 * offline → Network. Local learning never blocks on the cloud.
 */
class ProgressSyncRepository(private val db: AppDatabase) {
    private companion object {
        const val TAG = "CloudSync"
        const val USERS = "users"
        const val FIELD_JSON = "progress"
        const val FIELD_SAVED_AT = "savedAt"
        const val FIELD_VERSION = "version"

        /**
         * [ProgressSnapshot.codec] with prettyPrint on — the Firestore
         * codec stays dense (bytes cost writes), this one is for a file a
         * person will open. Everything else matches so the exported JSON
         * decodes with the same reader as the backup.
         */
        val EXPORT_CODEC = Json {
            encodeDefaults = true
            ignoreUnknownKeys = true
            isLenient = true
            prettyPrint = true
        }
    }

    private fun uid(): AppResult<String> {
        val user = runCatching { Firebase.auth.currentUser }.getOrNull()
            ?: return AppResult.Failure(AppError.Unavailable("Not signed in"))
        return AppResult.Success(user.uid)
    }

    /** Collect every table into one snapshot object. */
    suspend fun buildSnapshot(): AppResult<ProgressSnapshot> = runCatching {
        ProgressSnapshot(
            uid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull() ?: "",
            savedAt = System.currentTimeMillis(),
            userState = db.userStateDao().get(),
            chapters = db.chapterDao().getAll(),
            sections = db.sectionDao().all(),
            srsCards = db.srsDao().allCards(),
            studyDays = db.studyDayDao().all(),
            concepts = db.conceptDao().all(),
            examAttempts = db.examAttemptDao().all()
        )
    }.fold(
        onSuccess = { AppResult.Success(it) },
        onFailure = { AppResult.Failure(AppError.Storage("Snapshot build failed: ${it.message}", it)) }
    )

    /** Serialize + push. Returns savedAt on success. */
    suspend fun upload(): AppResult<Long> = withContext(Dispatchers.IO) {
        val uid = uid().getOrNull()
            ?: return@withContext AppResult.Failure(AppError.Unavailable("Not signed in — cloud backup off"))
        val snapshot = when (val s = buildSnapshot()) {
            is AppResult.Success -> s.data
            is AppResult.Failure -> return@withContext s
        }
        FirebaseGate.guard("upload") {
            Firebase.firestore.collection(USERS).document(uid)
                .set(
                    mapOf(
                        FIELD_JSON to snapshot.encode(),
                        FIELD_SAVED_AT to snapshot.savedAt,
                        FIELD_VERSION to ProgressSnapshot.SNAPSHOT_VERSION
                    )
                )
                .await()
            snapshot.savedAt
        }
    }

    /** Fetch + decode the cloud snapshot. Success(null) = never backed up. */
    suspend fun download(): AppResult<ProgressSnapshot?> = withContext(Dispatchers.IO) {
        val uid = uid().getOrNull()
            ?: return@withContext AppResult.Failure(AppError.Unavailable("Not signed in — cloud restore off"))
        val raw = FirebaseGate.guard("download") {
            val doc = Firebase.firestore.collection(USERS).document(uid).get().await()
            doc.getString(FIELD_JSON)
        }
        when (raw) {
            is AppResult.Failure -> raw
            is AppResult.Success -> {
                val json = raw.data
                    ?: return@withContext AppResult.Success(null)
                ProgressSnapshot.decode(json)
            }
        }
    }

    /**
     * Remove the stored backup and NOTHING else.
     *
     * Deliberately not part of account deletion: "delete my data from the
     * cloud" and "delete my account" are different intentions, and a user
     * who only wanted the first should not have to lose the second to get
     * it. The Auth user, the Google link and every local row are left
     * exactly as they were — the learner stays signed in and can back up
     * again whenever they choose.
     *
     * Best-effort on the same reasoning as deletion's cloud step: a user
     * asking to remove their data must not be blocked from doing so by a
     * flaky connection, and there is no partial state to corrupt — the
     * document is either gone or it is not.
     */
    suspend fun deleteBackup(): AppResult<Unit> = withContext(Dispatchers.IO) {
        val uid = uid().getOrNull()
            ?: return@withContext AppResult.Failure(AppError.Unavailable("Not signed in — no backup to delete"))
        FirebaseGate.guard("deleteBackup") {
            // `delete()` returns Task<Void>, so `.await()` is `Void?` and
            // guard would infer AppResult<Void?> — which does not match this
            // function's AppResult<Unit>. Return Unit explicitly.
            Firebase.firestore.collection(USERS).document(uid).delete().await()
            Unit
        }
    }

    /**
     * GDPR right to portability: the exact snapshot [upload] would push,
     * as a pretty-printed JSON string for the caller to hand to a file
     * destination picker.
     *
     * Deliberately auth-free. [buildSnapshot] falls back to `uid = ""`
     * when there is no session — or no Firebase config at all — because a
     * guest's progress, streak and saved concepts are still their personal
     * data: export has to work offline, on a device that never signed in.
     *
     * [ProgressSnapshot.codec] does NOT pretty-print (kotlinx defaults
     * `prettyPrint` to false) and it is the on-disk Firestore format, so it
     * stays untouched; this re-encodes the same payload with a codec that
     * is configured identically apart from prettyPrint, since the output is
     * meant to be opened by a human rather than stored by a service.
     * Re-encoding directly (rather than decode-then-encode) keeps the
     * round trip lossless for any field a newer schema might add.
     */
    suspend fun exportJson(): AppResult<String> = when (val snapshot = buildSnapshot()) {
        is AppResult.Failure -> snapshot
        is AppResult.Success -> runCatching {
            EXPORT_CODEC.encodeToString(ProgressSnapshot.serializer(), snapshot.data)
        }.fold(
            onSuccess = { AppResult.Success(it) },
            onFailure = { AppResult.Failure(AppError.Storage("Export encode failed: ${it.message}", it)) }
        )
    }

    /**
     * Replace local state with a snapshot — all tables in ONE
     * transaction, so a failed restore leaves the previous state intact.
     * srs card row ids are re-generated (id=0) — they are device-local.
     */
    suspend fun restore(snapshot: ProgressSnapshot): AppResult<Unit> = runCatching {
        db.withTransaction {
            db.userStateDao().deleteAll()
            db.chapterDao().deleteAll()
            db.sectionDao().deleteAll()
            db.srsDao().deleteAll()
            db.studyDayDao().deleteAll()
            db.conceptDao().deleteAll()
            db.examAttemptDao().deleteAll()

            snapshot.userState?.let { db.userStateDao().upsert(it) }
            db.chapterDao().upsertAll(snapshot.chapters)
            db.sectionDao().upsertAll(snapshot.sections)
            db.srsDao().insertAll(snapshot.srsCards.map { it.copy(id = 0L) })
            db.studyDayDao().upsertAll(snapshot.studyDays)
            db.conceptDao().upsertAll(snapshot.concepts)
            db.examAttemptDao().insertAll(snapshot.examAttempts.map { it.copy(id = 0L) })
        }
        Logger.i(TAG, "Restored snapshot v${snapshot.version} (${snapshot.savedAt})")
    }.fold(
        onSuccess = { AppResult.Success(Unit) },
        onFailure = {
            Logger.e(TAG, "Restore failed", it)
            AppResult.Failure(AppError.Storage("Restore failed: ${it.message}", it))
        }
    )
}
