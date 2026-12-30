package com.nexus.router

import android.app.Application
import android.os.Build
import android.os.Process
import com.nexus.router.di.AppContainer
import com.nexus.router.worker.RouterMonitorWorker

class NexusApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        if (isCrashProcess()) return

        installCrashHandler()
        container = AppContainer(this)
        runCatching { container.notifications.ensureChannels() }
        runCatching {
            if (container.vault.hasCredentials()) {
                RouterMonitorWorker.schedule(
                    this,
                    container.preferences.settings.value.backgroundMonitorMinutes
                )
            }
        }
    }

    private fun isCrashProcess(): Boolean {
        val processName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { getProcessName() }.getOrNull().orEmpty()
        } else {
            ""
        }
        return processName.endsWith(":crash")
    }

    private fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                CrashReportActivity.launch(applicationContext, throwable)
                Thread.sleep(350L)
            } catch (_: Throwable) {
                previous?.uncaughtException(thread, throwable)
                return@setDefaultUncaughtExceptionHandler
            }
            Process.killProcess(Process.myPid())
            kotlin.system.exitProcess(10)
        }
    }
}
