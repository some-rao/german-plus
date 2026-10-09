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
import androidx.room.withTransaction

/**
 * Cloud backup of local progress — Firestore users/{uid}/progress.
 *
 * Direction policy (v1, surfaced in Profile in P6):
 *   upload   → explicit "Back up now" + after study milestones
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
