package com.germanflow.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * App database v1. User progress only — curriculum content stays JSON.
 *
 * exportSchema is false for now; once schema files are wired into CI
 * (Phase 5+) turn it on with a room.schemaDirectory so migrations get
 * checked against the previous release.
 */
@Database(
    entities = [
        ChapterProgressEntity::class,
        SectionProgressEntity::class,
        SrsCardEntity::class,
        ReviewLogEntity::class,
        StudyDayEntity::class,
        SavedConceptEntity::class,
        ExamAttemptEntity::class,
        UserStateEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun chapterDao(): ChapterDao
    abstract fun sectionDao(): SectionDao
    abstract fun srsDao(): SrsDao
    abstract fun reviewLogDao(): ReviewLogDao
    abstract fun studyDayDao(): StudyDayDao
    abstract fun conceptDao(): ConceptDao
    abstract fun examAttemptDao(): ExamAttemptDao
    abstract fun userStateDao(): UserStateDao

    companion object {
        private const val DB_NAME = "germanflow.db"

        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, DB_NAME)
                .build()
    }
}
