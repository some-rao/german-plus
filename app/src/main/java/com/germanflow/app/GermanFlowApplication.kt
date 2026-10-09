package com.germanflow.app

import android.app.Application
import com.germanflow.app.core.Logger
import com.germanflow.app.di.AppContainer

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
        Logger.i("App", "GermanFlow initialized")
    }

    override fun onTerminate() {
        container.close()
        super.onTerminate()
    }
}
