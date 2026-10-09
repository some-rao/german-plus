package com.germanflow.app.di

import android.content.Context
import com.germanflow.app.data.auth.AuthRepository
import com.germanflow.app.data.cloud.ProgressSyncRepository
import com.germanflow.app.data.db.AppDatabase
import com.germanflow.app.data.progress.ProgressRepository
import com.germanflow.app.data.settings.SettingsRepository
import com.germanflow.app.data.srs.SrsRepository

/**
 * Manual dependency container (no Hilt by design — see P0 decision).
 * Built once in GermanFlowApplication, reachable from Compose via
 * LocalAppContainer, testable by constructing a fake around a
 * Room.inMemoryDatabaseBuilder.
 */
class AppContainer(context: Context) {

    /** Application context for pieces that need it (sync, reminders). */
    val appContext: Context = context.applicationContext

    val database: AppDatabase = AppDatabase.build(context)

    val settings: SettingsRepository = SettingsRepository(context)

    val progress: ProgressRepository = ProgressRepository(database)

    val srs: SrsRepository = SrsRepository(database)

    val auth: AuthRepository = AuthRepository()

    val cloudSync: ProgressSyncRepository = ProgressSyncRepository(database)

    /** Release DB on teardown — debug leaks would accumulate cursors. */
    fun close() {
        runCatching { database.close() }
    }
}
