package com.nexus.router.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nexus.router.core.data.db.DeviceCategory
import com.nexus.router.core.data.db.DeviceIconKey
import com.nexus.router.core.data.prefs.AppThemeMode
import com.nexus.router.core.data.prefs.NexusPreferences
import com.nexus.router.core.data.prefs.NexusSettings
import com.nexus.router.core.data.repo.ConnectionPhase
import com.nexus.router.core.data.repo.ManagedDevice
import com.nexus.router.core.data.repo.NexusRepository
import com.nexus.router.core.data.repo.SecurityAdvisory
import com.nexus.router.core.router.diagnostics.NetworkDiagnostics
import com.nexus.router.core.router.model.DhcpConfig
import com.nexus.router.core.router.model.DiagnosticResult
import com.nexus.router.core.router.model.FirewallLevel
import com.nexus.router.core.router.model.MacFilterEngine
import com.nexus.router.core.router.model.MacFilterMode
import com.nexus.router.core.router.model.ParentalControlRule
import com.nexus.router.core.router.model.UrlFilterMode
import com.nexus.router.core.router.model.WifiBand
import com.nexus.router.worker.NexusNotificationManager
import com.nexus.router.worker.RouterMonitorWorker
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class ActionFeedback(
    val message: String,
    val isError: Boolean = false,
    val id: Long = System.currentTimeMillis()
)

class NexusViewModel(
    private val appContext: Context,
    private val repository: NexusRepository,
    private val preferences: NexusPreferences,
    private val notifications: NexusNotificationManager
) : ViewModel() {

    val phase = repository.phase
    val snapshot = repository.snapshot
    val trafficHistory = repository.trafficHistory
    val localIdentity = repository.localIdentity
    val settings = preferences.settings
    val auditLogs = repository.auditLogs.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val devices: StateFlow<List<ManagedDevice>> = repository.managedDevices.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val securityAdvisories: StateFlow<List<SecurityAdvisory>> = combine(
        snapshot,
        devices
    ) { snap, devs ->
        repository.evaluateSecurityAdvisories(snap, devs)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _feedback = MutableStateFlow<ActionFeedback?>(null)
    val feedback: StateFlow<ActionFeedback?> = _feedback.asStateFlow()

    private val _diagnostics = MutableStateFlow<List<DiagnosticResult>>(emptyList())
    val diagnostics: StateFlow<List<DiagnosticResult>> = _diagnostics.asStateFlow()

    private val _isRunningDiag = MutableStateFlow(false)
    val isRunningDiag: StateFlow<Boolean> = _isRunningDiag.asStateFlow()

    private var pollingJob: Job? = null

    init {
        if (repository.hasSavedCredentials()) {
            viewModelScope.launch {
                repository.reconnectWithSavedCredentials()
                    .onSuccess { startLivePolling() }
            }
        }
    }

    fun clearFeedback() {
        _feedback.value = null
    }

    fun discoverGateway(): String = repository.discoverLocalGateway()
    fun inspectLocalNetwork() = repository.inspectLocalNetwork()
    fun observeDeviceHistory(mac: String) = repository.observeDeviceHistory(mac)

    fun connect(
        host: String,
        port: Int,
        useHttps: Boolean,
        username: String,
        password: String,
        saveCredentials: Boolean
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.connectAndAuthenticate(host, port, useHttps, username, password, saveCredentials)
                .onSuccess {
                    if (saveCredentials) {
                        RouterMonitorWorker.schedule(appContext, settings.value.backgroundMonitorMinutes)
                    }
                    startLivePolling()
                    emitFeedback("Connected to ${it.status.modelName} at $host", isError = false)
                }
                .onFailure { err ->
                    emitFeedback(err.message ?: "Connection failed", isError = true)
                }
            _isBusy.value = false
        }
    }

    fun refreshNow() {
        viewModelScope.launch {
            _isBusy.value = true
            repository.refreshSnapshot()
                .onFailure { emitFeedback(it.message ?: "Failed to refresh router state", isError = true) }
            _isBusy.value = false
        }
    }

    fun disconnect(forgetCredentials: Boolean) {
        pollingJob?.cancel()
        repository.disconnectAndForgetCredentials(forgetCredentials)
        if (forgetCredentials) {
            RouterMonitorWorker.cancel(appContext)
        }
    }

    private fun startLivePolling() {
        pollingJob?.cancel()
        pollingJob = viewModelScope.launch {
            while (isActive) {
                val intervalMs = settings.value.refreshIntervalSeconds.coerceIn(5, 120) * 1000L
                delay(intervalMs)
                if (phase.value == ConnectionPhase.Connected) {
                    repository.refreshSnapshot().onSuccess { delta ->
                        val s = settings.value
                        delta.newlyDiscoveredDevices.forEach { dev ->
                            val unknown = delta.unknownOnlineDevices.any { it.macAddress == dev.macAddress }
                            if ((unknown && s.notifyUnknownDevice) || (!unknown && s.notifyNewDevice)) {
                                notifications.notifyNewDevice(dev.hostName, dev.macAddress, dev.ipAddress, unknown)
                            }
                        }
                    }
                }
            }
        }
    }

    // --- Device Metadata ---

    fun updateDeviceMetadata(
        mac: String,
        name: String,
        category: DeviceCategory,
        iconKey: DeviceIconKey,
        description: String,
        trusted: Boolean
    ) {
        viewModelScope.launch {
            repository.updateDeviceMetadata(mac, name, category, iconKey, description, trusted)
            emitFeedback("Saved device profile for ${name.ifBlank { mac }}")
        }
    }

    fun toggleDeviceTrust(mac: String, trusted: Boolean) {
        viewModelScope.launch {
            repository.setDeviceTrusted(mac, trusted)
            emitFeedback(if (trusted) "Device marked as trusted" else "Device marked as unrecognized")
        }
    }

    // --- MAC Filtering (Verified against router with rollback support) ---

    fun setMacFilterMode(
        engine: MacFilterEngine,
        mode: MacFilterMode,
        autoAddCurrentDevice: Boolean = false
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                if (autoAddCurrentDevice && mode == MacFilterMode.ALLOWLIST) {
                    val selfMac = localIdentity.value?.macAddress
                    if (selfMac.isNullOrBlank()) {
                        emitFeedback(
                            "Could not identify this phone's MAC address automatically. Please add your MAC manually first.",
                            isError = true
                        )
                        return@launch
                    }
                    val addResult = repository.addMacFilterRule(
                        engine = engine,
                        macAddress = selfMac,
                        name = "This Device (Admin)"
                    )
                    if (addResult.isFailure) {
                        emitFeedback(
                            "Aborted Allowlist switch: failed to protect this device first (${addResult.exceptionOrNull()?.message})",
                            isError = true
                        )
                        return@launch
                    }
                }

                repository.setMacFilterMode(engine, mode)
                    .onSuccess {
                        val msg = "Router confirmed MAC Filter mode: ${mode.name}"
                        emitFeedback(msg)
                        if (settings.value.notifyConfigChanges) {
                            notifications.notifyConfigChange("MAC Filter Updated", msg)
                        }
                    }
                    .onFailure { err ->
                        emitFeedback(err.message ?: "Router rejected MAC filter mode change", isError = true)
                    }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun addMacFilterRule(engine: MacFilterEngine, mac: String, name: String, targetSsidIds: List<String> = emptyList()) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.addMacFilterRule(engine, mac, name, targetSsidIds)
                .onSuccess {
                    val msg = "Router confirmed MAC rule added: $mac"
                    emitFeedback(msg)
                    if (settings.value.notifyConfigChanges) {
                        notifications.notifyConfigChange("MAC Rule Added", "$name ($mac)")
                    }
                }
                .onFailure { err ->
                    emitFeedback(err.message ?: "Failed to add MAC address on router", isError = true)
                }
            _isBusy.value = false
        }
    }

    fun renameMacFilterRule(
        engine: MacFilterEngine,
        instId: String,
        mac: String,
        newName: String,
        interfaceId: String,
        ruleType: String
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.updateMacFilterRuleName(engine, instId, mac, newName, interfaceId, ruleType)
                .onSuccess { emitFeedback("Updated MAC entry label to '$newName'") }
                .onFailure { emitFeedback(it.message ?: "Failed to update label", isError = true) }
            _isBusy.value = false
        }
    }

    fun removeMacFilterRule(
        engine: MacFilterEngine,
        instId: String,
        mac: String,
        name: String,
        interfaceId: String,
        ruleType: String
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.removeMacFilterRule(engine, instId, mac, name, interfaceId, ruleType)
                .onSuccess {
                    emitFeedback("Router confirmed removal of $mac")
                    if (settings.value.notifyConfigChanges) {
                        notifications.notifyConfigChange("MAC Rule Removed", mac)
                    }
                }
                .onFailure { err ->
                    emitFeedback(err.message ?: "Failed to remove MAC rule", isError = true)
                }
            _isBusy.value = false
        }
    }

    // --- Wi-Fi ---

    fun updateSsid(
        instId: String,
        essid: String,
        enabled: Boolean,
        hidden: Boolean,
        securityMode: String,
        newPassword: String?
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.updateSsid(instId, essid, enabled, hidden, securityMode, newPassword)
                .onSuccess { emitFeedback("Applied Wi-Fi settings for '$essid'") }
                .onFailure { emitFeedback(it.message ?: "Wi-Fi update failed", isError = true) }
            _isBusy.value = false
        }
    }

    fun updateRadio(radioInstId: String, enabled: Boolean, autoChannel: Boolean, channel: String, bandwidth: String) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.updateRadioConfig(radioInstId, enabled, autoChannel, channel, bandwidth)
                .onSuccess { emitFeedback("Applied radio configuration") }
                .onFailure { emitFeedback(it.message ?: "Radio update failed", isError = true) }
            _isBusy.value = false
        }
    }

    fun setWpsEnabled(band: WifiBand, enabled: Boolean) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.setWpsEnabled(band, enabled)
                .onSuccess { emitFeedback("WPS ${if (enabled) "enabled" else "disabled"} on ${band.label}") }
                .onFailure { emitFeedback(it.message ?: "WPS update failed", isError = true) }
            _isBusy.value = false
        }
    }

    // --- DHCP & Security ---

    fun updateDhcpConfig(config: DhcpConfig) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.updateDhcpConfig(config)
                .onSuccess { emitFeedback("DHCP configuration applied") }
                .onFailure { emitFeedback(it.message ?: "DHCP update failed", isError = true) }
            _isBusy.value = false
        }
    }

    fun addStaticReservation(mac: String, ip: String, name: String) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.addStaticReservation(mac, ip, name)
                .onSuccess { emitFeedback("Reserved $ip for $mac") }
                .onFailure { emitFeedback(it.message ?: "Reservation failed", isError = true) }
            _isBusy.value = false
        }
    }

    fun deleteStaticReservation(instId: String, mac: String, ip: String, name: String) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.deleteStaticReservation(instId, mac, ip, name)
                .onSuccess { emitFeedback("Removed DHCP reservation $ip") }
                .onFailure { emitFeedback(it.message ?: "Delete failed", isError = true) }
            _isBusy.value = false
        }
    }

    fun updateFirewall(enabled: Boolean, level: FirewallLevel, dosEnabled: Boolean, dosThreshold: Int) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.updateFirewall(enabled, level, dosEnabled, dosThreshold)
                .onSuccess { emitFeedback("Firewall policy applied (${level.label})") }
                .onFailure { emitFeedback(it.message ?: "Firewall update failed", isError = true) }
            _isBusy.value = false
        }
    }

    fun setUpnpEnabled(enabled: Boolean) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.setUpnpEnabled(enabled)
                .onSuccess { emitFeedback("UPnP ${if (enabled) "enabled" else "disabled"}") }
                .onFailure { emitFeedback(it.message ?: "UPnP update failed", isError = true) }
            _isBusy.value = false
        }
    }

    fun changeAdminPassword(currentPassword: String, newPassword: String) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.changeAdminPassword(currentPassword, newPassword)
                .onSuccess { emitFeedback("Router administrator password updated & synced to Keystore") }
                .onFailure { emitFeedback(it.message ?: "Password change failed", isError = true) }
            _isBusy.value = false
        }
    }

    // --- Parental Controls & URL Filter ---

    fun saveParentalRule(rule: ParentalControlRule) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.saveParentalRule(rule)
                .onSuccess { emitFeedback("Saved access schedule '${rule.name}'") }
                .onFailure { emitFeedback(it.message ?: "Failed to save schedule", isError = true) }
            _isBusy.value = false
        }
    }

    fun deleteParentalRule(instId: String) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.deleteParentalRule(instId)
                .onSuccess { emitFeedback("Removed access schedule") }
                .onFailure { emitFeedback(it.message ?: "Failed to delete schedule", isError = true) }
            _isBusy.value = false
        }
    }

    fun setUrlFilterPolicy(enabled: Boolean, mode: UrlFilterMode) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.setUrlFilterPolicy(enabled, mode)
                .onSuccess { emitFeedback("Website filter ${if (enabled) mode.label else "disabled"}") }
                .onFailure { emitFeedback(it.message ?: "URL filter update failed", isError = true) }
            _isBusy.value = false
        }
    }

    fun addUrlFilterRule(name: String, url: String) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.addUrlFilterRule(name, url)
                .onSuccess { emitFeedback("Added website rule: $url") }
                .onFailure { emitFeedback(it.message ?: "Failed to add website rule", isError = true) }
            _isBusy.value = false
        }
    }

    fun deleteUrlFilterRule(instId: String, name: String, url: String) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.deleteUrlFilterRule(instId, name, url)
                .onSuccess { emitFeedback("Removed website rule: $url") }
                .onFailure { emitFeedback(it.message ?: "Failed to delete website rule", isError = true) }
            _isBusy.value = false
        }
    }

    // --- Diagnostics & Maintenance ---

    fun runDiagnosticSuite(pingTarget: String = "1.1.1.1") {
        viewModelScope.launch {
            _isRunningDiag.value = true
            val host = settings.value.routerHost
            val port = settings.value.routerPort
            val results = mutableListOf<DiagnosticResult>()
            results.add(NetworkDiagnostics.testGatewayConnectivity(host, port))
            _diagnostics.value = results.toList()
            results.add(NetworkDiagnostics.testDnsResolution("cloudflare.com"))
            _diagnostics.value = results.toList()
            results.add(NetworkDiagnostics.testInternetConnectivity("1.1.1.1", 443))
            _diagnostics.value = results.toList()
            results.add(NetworkDiagnostics.runPingTest(pingTarget))
            _diagnostics.value = results.toList()
            if (phase.value == ConnectionPhase.Connected) {
                repository.runRouterPing(pingTarget).onSuccess {
                    results.add(it)
                    _diagnostics.value = results.toList()
                }
            }
            _isRunningDiag.value = false
        }
    }

    fun rebootRouter() {
        viewModelScope.launch {
            _isBusy.value = true
            repository.rebootRouter()
                .onSuccess { emitFeedback("Reboot command accepted by router. Reconnect in ~60 seconds.") }
                .onFailure { emitFeedback(it.message ?: "Reboot command failed", isError = true) }
            _isBusy.value = false
        }
    }

    // --- Settings ---

    fun updateSettings(transform: (NexusSettings) -> NexusSettings) {
        preferences.update(transform)
        val s = preferences.settings.value
        if (repository.hasSavedCredentials()) {
            RouterMonitorWorker.schedule(appContext, s.backgroundMonitorMinutes)
        }
    }

    fun setThemeMode(mode: AppThemeMode) {
        updateSettings { it.copy(themeMode = mode) }
    }

    private fun emitFeedback(message: String, isError: Boolean = false) {
        _feedback.value = ActionFeedback(message = message, isError = isError)
    }

    class Factory(
        private val appContext: Context,
        private val repository: NexusRepository,
        private val preferences: NexusPreferences,
        private val notifications: NexusNotificationManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            NexusViewModel(appContext, repository, preferences, notifications) as T
    }
}
