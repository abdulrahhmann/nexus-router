package com.nexus.router.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.nexus.router.MainActivity
import com.nexus.router.R

class NexusNotificationManager(private val context: Context) {

    fun ensureChannels() = runCatching {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return@runCatching

        val channels = listOf(
            NotificationChannel(
                CHANNEL_DEVICES,
                "Device Activity",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Alerts when new or unrecognized devices join your router"
            },
            NotificationChannel(
                CHANNEL_CONNECTIVITY,
                "Router & Internet Status",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts when the router or WAN internet connection goes offline or recovers"
            },
            NotificationChannel(
                CHANNEL_CONFIG,
                "Configuration Changes",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Confirmations of applied router settings and MAC filter updates"
            }
        )
        channels.forEach { manager.createNotificationChannel(it) }
    }

    fun notifyNewDevice(name: String, mac: String, ip: String, isUnknown: Boolean) {
        val title = if (isUnknown) "Unrecognized device joined" else "New device connected"
        val body = "${name.ifBlank { mac }} • ${ip.ifBlank { mac }}"
        post(
            channelId = CHANNEL_DEVICES,
            notificationId = 1000 + (mac.hashCode() and 0x0FFF),
            title = title,
            body = body
        )
    }

    fun notifyRouterOffline(gateway: String) {
        post(
            channelId = CHANNEL_CONNECTIVITY,
            notificationId = 2001,
            title = "Router unreachable",
            body = "Lost connection to ZTE ZXHN F670L at $gateway"
        )
    }

    fun notifyRouterBackOnline(model: String) {
        post(
            channelId = CHANNEL_CONNECTIVITY,
            notificationId = 2002,
            title = "Router back online",
            body = "$model is reachable again on your local network"
        )
    }

    fun notifyInternetOffline() {
        post(
            channelId = CHANNEL_CONNECTIVITY,
            notificationId = 2003,
            title = "Internet (WAN) disconnected",
            body = "Your router is reachable locally, but the WAN uplink is down"
        )
    }

    fun notifyConfigChange(action: String, detail: String) {
        post(
            channelId = CHANNEL_CONFIG,
            notificationId = 3000 + (action.hashCode() and 0x0FFF),
            title = action,
            body = detail.ifBlank { "Applied and confirmed by router" }
        )
    }

    private fun post(channelId: String, notificationId: Int, title: String, body: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification_nexus)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        }
    }

    companion object {
        const val CHANNEL_DEVICES = "nexus_devices"
        const val CHANNEL_CONNECTIVITY = "nexus_connectivity"
        const val CHANNEL_CONFIG = "nexus_config"
    }
}
