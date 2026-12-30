package com.nexus.router

import android.app.Application
import com.nexus.router.di.AppContainer
import com.nexus.router.worker.RouterMonitorWorker

class NexusApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.notifications.ensureChannels()
        if (container.vault.hasCredentials()) {
            RouterMonitorWorker.schedule(
                this,
                container.preferences.settings.value.backgroundMonitorMinutes
            )
        }
    }
}
