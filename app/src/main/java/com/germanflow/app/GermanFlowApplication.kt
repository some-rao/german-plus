package com.germanflow.app

import android.app.Application
import com.germanflow.app.core.Logger
import com.germanflow.app.core.ReminderScheduler
import com.germanflow.app.core.createReminderChannel
import com.germanflow.app.di.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Process-wide singletons live here. One AppContainer per app process;
 * Activities/Compose read it from Application, tests build their own
 * against an in-memory Room database.
 */
class GermanFlowApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        createReminderChannel(this)
        rearmReminder()
        Logger.i("App", "GermanFlow initialized")
    }

    /**
     * Alarms don't survive reboots — re-arm the daily reminder on every
     * app open (cheap DataStore read, idempotent schedule call).
     */
    private fun rearmReminder() {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching {
                val settings = container.settings.settings.first()
                if (settings.reminderEnabled) {
                    ReminderScheduler.schedule(
                        this@GermanFlowApplication,
                        settings.reminderHour,
                        settings.reminderMinute
                    )
                }
            }.onFailure { Logger.w("App", "reminder re-arm failed: ${it.message}") }
        }
    }

    override fun onTerminate() {
        container.close()
        super.onTerminate()
    }
}
