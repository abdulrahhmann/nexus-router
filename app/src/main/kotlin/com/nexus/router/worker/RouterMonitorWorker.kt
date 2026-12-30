package com.nexus.router.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.nexus.router.NexusApplication
import java.util.concurrent.TimeUnit

/**
 * Battery-conscious background monitor polling the local ZTE F670L only while connected to Wi-Fi
 * (NetworkType.UNMETERED) on a user-configurable interval (minimum 15 minutes).
 */
class RouterMonitorWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? NexusApplication ?: return Result.success()
        val container = app.container
        if (!container.vault.hasCredentials()) return Result.success()
        if (!container.networkInspector.inspect().isOnWifi) return Result.success()

        val settings = container.preferences.settings.value
        val result = container.repository.refreshSnapshot()
        result.onSuccess { delta ->
            if (delta.routerWentOffline && settings.notifyRouterOffline) {
                container.notifications.notifyRouterOffline(settings.routerHost)
            }
            if (delta.routerCameBackOnline && settings.notifyRouterBackOnline) {
                container.notifications.notifyRouterBackOnline(
                    container.repository.snapshot.value.status.modelName
                )
            }
            if (delta.internetWentOffline && settings.notifyInternetOffline) {
                container.notifications.notifyInternetOffline()
            }
            delta.newlyDiscoveredDevices.forEach { dev ->
                val isUnknown = delta.unknownOnlineDevices.any { it.macAddress == dev.macAddress }
                if ((isUnknown && settings.notifyUnknownDevice) || (!isUnknown && settings.notifyNewDevice)) {
                    container.notifications.notifyNewDevice(
                        name = dev.hostName,
                        mac = dev.macAddress,
                        ip = dev.ipAddress,
                        isUnknown = isUnknown
                    )
                }
            }
        }
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "nexus_router_periodic_monitor"

        fun schedule(context: Context, intervalMinutes: Int) {
            runCatching {
                val safeMinutes = intervalMinutes.coerceIn(15, 240).toLong()
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.UNMETERED)
                    .setRequiresBatteryNotLow(true)
                    .build()
                val request = PeriodicWorkRequestBuilder<RouterMonitorWorker>(safeMinutes, TimeUnit.MINUTES)
                    .setConstraints(constraints)
                    .build()
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    WORK_NAME,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    request
                )
            }
        }

        fun cancel(context: Context) {
            runCatching {
                WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
            }
        }
    }
}
