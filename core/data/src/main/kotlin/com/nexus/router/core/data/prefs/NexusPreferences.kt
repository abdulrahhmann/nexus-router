package com.nexus.router.core.data.prefs

import android.content.Context
import com.nexus.router.core.router.model.RouterConnectionConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AppThemeMode(val label: String) {
    DARK("Dark (Obsidian)"),
    LIGHT("Light (Alabaster)"),
    SYSTEM("Follow System")
}

data class NexusSettings(
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val autoDiscoverGateway: Boolean = true,
    val routerHost: String = "192.168.1.1",
    val routerPort: Int = 80,
    val useHttps: Boolean = false,
    val timeoutSeconds: Int = 12,
    val refreshIntervalSeconds: Int = 10,
    val backgroundMonitorMinutes: Int = 15,
    val biometricLockEnabled: Boolean = false,
    val notifyNewDevice: Boolean = true,
    val notifyUnknownDevice: Boolean = true,
    val notifyRouterOffline: Boolean = true,
    val notifyInternetOffline: Boolean = true,
    val notifyRouterBackOnline: Boolean = true,
    val notifyConfigChanges: Boolean = true
) {
    fun toConnectionConfig(resolvedHost: String? = null): RouterConnectionConfig =
        RouterConnectionConfig(
            host = (resolvedHost?.takeIf { autoDiscoverGateway && it.isNotBlank() }) ?: routerHost,
            port = routerPort,
            useHttps = useHttps,
            timeoutSeconds = timeoutSeconds
        )
}

class NexusPreferences(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("nexus_app_settings", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<NexusSettings> = _settings.asStateFlow()

    fun update(transform: (NexusSettings) -> NexusSettings) {
        val updated = transform(_settings.value)
        writeSettings(updated)
        _settings.value = updated
    }

    private fun readSettings(): NexusSettings = NexusSettings(
        themeMode = runCatching {
            AppThemeMode.valueOf(prefs.getString("theme_mode", AppThemeMode.DARK.name)!!)
        }.getOrDefault(AppThemeMode.DARK),
        autoDiscoverGateway = prefs.getBoolean("auto_discover", true),
        routerHost = prefs.getString("router_host", "192.168.1.1") ?: "192.168.1.1",
        routerPort = prefs.getInt("router_port", 80),
        useHttps = prefs.getBoolean("use_https", false),
        timeoutSeconds = prefs.getInt("timeout_sec", 12),
        refreshIntervalSeconds = prefs.getInt("refresh_sec", 10),
        backgroundMonitorMinutes = prefs.getInt("bg_monitor_min", 15),
        biometricLockEnabled = prefs.getBoolean("biometric_lock", false),
        notifyNewDevice = prefs.getBoolean("notify_new_device", true),
        notifyUnknownDevice = prefs.getBoolean("notify_unknown_device", true),
        notifyRouterOffline = prefs.getBoolean("notify_router_offline", true),
        notifyInternetOffline = prefs.getBoolean("notify_internet_offline", true),
        notifyRouterBackOnline = prefs.getBoolean("notify_router_back_online", true),
        notifyConfigChanges = prefs.getBoolean("notify_config_changes", true)
    )

    private fun writeSettings(s: NexusSettings) {
        prefs.edit()
            .putString("theme_mode", s.themeMode.name)
            .putBoolean("auto_discover", s.autoDiscoverGateway)
            .putString("router_host", s.routerHost)
            .putInt("router_port", s.routerPort)
            .putBoolean("use_https", s.useHttps)
            .putInt("timeout_sec", s.timeoutSeconds)
            .putInt("refresh_sec", s.refreshIntervalSeconds)
            .putInt("bg_monitor_min", s.backgroundMonitorMinutes)
            .putBoolean("biometric_lock", s.biometricLockEnabled)
            .putBoolean("notify_new_device", s.notifyNewDevice)
            .putBoolean("notify_unknown_device", s.notifyUnknownDevice)
            .putBoolean("notify_router_offline", s.notifyRouterOffline)
            .putBoolean("notify_internet_offline", s.notifyInternetOffline)
            .putBoolean("notify_router_back_online", s.notifyRouterBackOnline)
            .putBoolean("notify_config_changes", s.notifyConfigChanges)
            .apply()
    }
}
