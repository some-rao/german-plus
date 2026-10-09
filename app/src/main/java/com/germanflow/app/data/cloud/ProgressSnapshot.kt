package com.germanflow.app.data.cloud

import com.germanflow.app.core.AppError
import com.germanflow.app.core.AppResult
import com.germanflow.app.data.db.ChapterProgressEntity
import com.germanflow.app.data.db.ExamAttemptEntity
import com.germanflow.app.data.db.SavedConceptEntity
import com.germanflow.app.data.db.SectionProgressEntity
import com.germanflow.app.data.db.SrsCardEntity
import com.germanflow.app.data.db.StudyDayEntity
import com.germanflow.app.data.db.UserStateEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The cloud backup envelope — one JSON blob per user in Firestore
 * (users/{uid}/progress). We serialize ourselves and store as a string
 * field instead of letting Firestore's reflection mapper shape the
 * schema: our codec, our rules, no POJO/constructor surprises.
 *
 * review_log is deliberately excluded (bulk history, low value);
 * srs_cards ARE included — without them a restore loses the schedule.
 */
@Serializable
data class ProgressSnapshot(
    val version: Int = SNAPSHOT_VERSION,
    val uid: String = "",
    val savedAt: Long = 0L,
    val userState: UserStateEntity? = null,
    val chapters: List<ChapterProgressEntity> = emptyList(),
    val sections: List<SectionProgressEntity> = emptyList(),
    val srsCards: List<SrsCardEntity> = emptyList(),
    val studyDays: List<StudyDayEntity> = emptyList(),
    val concepts: List<SavedConceptEntity> = emptyList(),
    val examAttempts: List<ExamAttemptEntity> = emptyList()
) {
    fun encode(): String = codec.encodeToString(serializer(), this)

    companion object {
        const val SNAPSHOT_VERSION = 1

        /** Explicit fields (encodeDefaults) + lenient toward future versions. */
        val codec = Json {
            encodeDefaults = true
            ignoreUnknownKeys = true
            isLenient = true
        }

        /** Decode with the version guard — a future format never crashes a restore. */
        fun decode(raw: String): AppResult<ProgressSnapshot> = runCatching {
            codec.decodeFromString(serializer(), raw)
        }.fold(
            onSuccess = { snapshot ->
                if (snapshot.version > SNAPSHOT_VERSION) {
                    AppResult.Failure(
                        AppError.Parse("Snapshot v${snapshot.version} > supported $SNAPSHOT_VERSION")
                    )
                } else {
                    AppResult.Success(snapshot)
                }
            },
            onFailure = { AppResult.Failure(AppError.Parse("Snapshot unparseable: ${it.message}", it)) }
        )
    }
}
