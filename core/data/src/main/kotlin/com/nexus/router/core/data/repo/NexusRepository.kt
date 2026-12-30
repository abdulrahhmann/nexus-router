package com.nexus.router.core.data.repo

import com.nexus.router.core.data.db.AuditDao
import com.nexus.router.core.data.db.AuditLogEntity
import com.nexus.router.core.data.db.ConnectionEventEntity
import com.nexus.router.core.data.db.DeviceCategory
import com.nexus.router.core.data.db.DeviceDao
import com.nexus.router.core.data.db.DeviceIconKey
import com.nexus.router.core.data.db.KnownDeviceEntity
import com.nexus.router.core.data.network.LocalNetworkInspector
import com.nexus.router.core.data.prefs.NexusPreferences
import com.nexus.router.core.data.security.KeystoreVault
import com.nexus.router.core.router.client.RouterClient
import com.nexus.router.core.router.model.CapabilityEntry
import com.nexus.router.core.router.model.ConnectedClient
import com.nexus.router.core.router.model.ConnectionMedium
import com.nexus.router.core.router.model.DhcpConfig
import com.nexus.router.core.router.model.DiagnosticResult
import com.nexus.router.core.router.model.FirewallLevel
import com.nexus.router.core.router.model.MacFilterEngine
import com.nexus.router.core.router.model.MacFilterMode
import com.nexus.router.core.router.model.MacFilterState
import com.nexus.router.core.router.model.MacValidator
import com.nexus.router.core.router.model.ParentalControlRule
import com.nexus.router.core.router.model.RouterCapability
import com.nexus.router.core.router.model.RouterConnectionConfig
import com.nexus.router.core.router.model.RouterSnapshot
import com.nexus.router.core.router.model.UrlFilterMode
import com.nexus.router.core.router.model.WifiBand
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlin.math.max

data class ManagedDevice(
    val macAddress: String,
    val displayName: String,
    val routerHostName: String,
    val ipAddress: String,
    val ipv6Address: String,
    val medium: ConnectionMedium,
    val interfaceLabel: String,
    val ssidName: String,
    val rssiDbm: Int?,
    val txRateKbps: Long?,
    val rxRateKbps: Long?,
    val rxBytes: Long,
    val txBytes: Long,
    val online: Boolean,
    val category: DeviceCategory,
    val iconKey: DeviceIconKey,
    val description: String,
    val trusted: Boolean,
    val isNew: Boolean,
    val isThisDevice: Boolean,
    val firstSeenMs: Long,
    val lastSeenMs: Long,
    val connectionCount: Int
)

data class TrafficSample(
    val timestampMs: Long,
    val downloadKbps: Float,
    val uploadKbps: Float
)

data class LocalDeviceIdentity(
    val ipAddress: String?,
    val macAddress: String?,
    val hostName: String?
)

enum class AdvisorySeverity { CRITICAL, WARNING, INFO, OK }

data class SecurityAdvisory(
    val id: String,
    val severity: AdvisorySeverity,
    val title: String,
    val detail: String,
    val actionHint: String
)

sealed interface ConnectionPhase {
    data object Disconnected : ConnectionPhase
    data object Connecting : ConnectionPhase
    data object ProbingCapabilities : ConnectionPhase
    data object Connected : ConnectionPhase
    data class Error(val message: String) : ConnectionPhase
}

data class RefreshDelta(
    val newlyDiscoveredDevices: List<ConnectedClient> = emptyList(),
    val unknownOnlineDevices: List<ConnectedClient> = emptyList(),
    val routerWentOffline: Boolean = false,
    val routerCameBackOnline: Boolean = false,
    val internetWentOffline: Boolean = false
)

class NexusRepository(
    private val routerClient: RouterClient,
    private val deviceDao: DeviceDao,
    private val auditDao: AuditDao,
    private val vault: KeystoreVault,
    private val preferences: NexusPreferences,
    private val networkInspector: LocalNetworkInspector
) {
    private val _phase = MutableStateFlow<ConnectionPhase>(ConnectionPhase.Disconnected)
    val phase: StateFlow<ConnectionPhase> = _phase.asStateFlow()

    private val _snapshot = MutableStateFlow(RouterSnapshot())
    val snapshot: StateFlow<RouterSnapshot> = _snapshot.asStateFlow()

    private val _trafficHistory = MutableStateFlow<List<TrafficSample>>(emptyList())
    val trafficHistory: StateFlow<List<TrafficSample>> = _trafficHistory.asStateFlow()

    private val _localIdentity = MutableStateFlow<LocalDeviceIdentity?>(null)
    val localIdentity: StateFlow<LocalDeviceIdentity?> = _localIdentity.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private var cachedCapabilities: Map<RouterCapability, CapabilityEntry> = emptyMap()
    private var previousOnlineMacs: Set<String> = emptySet()
    private var previousRxBytes: Long? = null
    private var previousTxBytes: Long? = null
    private var previousSampleMs: Long? = null
    private var wasRouterOnline: Boolean? = null
    private var wasInternetOnline: Boolean? = null

    val settings = preferences.settings

    val auditLogs: Flow<List<AuditLogEntity>> = auditDao.observeLogs()

    /**
     * Live merged stream combining router-reported connected clients with Room-persisted metadata
     * (custom names, categories, icons, descriptions, trust status, and offline known devices).
     */
    val managedDevices: Flow<List<ManagedDevice>> = combine(
        snapshot,
        deviceDao.observeAllDevices(),
        localIdentity
    ) { snap, storedList, selfId ->
        val storedByMac = storedList.associateBy { it.macAddress }
        val onlineByMac = snap.clients.associateBy { it.macAddress }
        val allMacs = (onlineByMac.keys + storedByMac.keys).distinct()

        allMacs.map { mac ->
            val live = onlineByMac[mac]
            val stored = storedByMac[mac]
            val routerName = live?.hostName?.takeIf { it.isNotBlank() }
                ?: stored?.routerHostName.orEmpty()
            val displayName = stored?.customName?.takeIf { it.isNotBlank() }
                ?: routerName.ifBlank { "Device ${mac.takeLast(5)}" }
            val category = stored?.let { DeviceCategory.fromNameOrDefault(it.category) }
                ?: inferCategory(routerName)
            val icon = stored?.let { DeviceIconKey.fromNameOrDefault(it.iconKey) }
                ?: DeviceIconKey.defaultFor(category)
            val medium = live?.medium
                ?: runCatching { ConnectionMedium.valueOf(stored?.lastMedium ?: "UNKNOWN") }
                    .getOrDefault(ConnectionMedium.UNKNOWN)

            ManagedDevice(
                macAddress = mac,
                displayName = displayName,
                routerHostName = routerName,
                ipAddress = live?.ipAddress?.ifBlank { stored?.lastIp.orEmpty() }
                    ?: stored?.lastIp.orEmpty(),
                ipv6Address = live?.ipv6Address.orEmpty(),
                medium = medium,
                interfaceLabel = live?.interfaceLabel.orEmpty().ifBlank {
                    when (medium) {
                        ConnectionMedium.WIFI_5G -> "Wi-Fi 5 GHz"
                        ConnectionMedium.WIFI_24G -> "Wi-Fi 2.4 GHz"
                        ConnectionMedium.ETHERNET -> "Ethernet"
                        ConnectionMedium.UNKNOWN -> "Offline"
                    }
                },
                ssidName = live?.ssidName.orEmpty(),
                rssiDbm = live?.rssiDbm,
                txRateKbps = live?.txRateKbps,
                rxRateKbps = live?.rxRateKbps,
                rxBytes = live?.rxBytes ?: 0L,
                txBytes = live?.txBytes ?: 0L,
                online = live != null,
                category = category,
                iconKey = icon,
                description = stored?.description.orEmpty(),
                trusted = stored?.trusted ?: false,
                isNew = stored?.isNew ?: true,
                isThisDevice = selfId?.macAddress?.equals(mac, ignoreCase = true) == true,
                firstSeenMs = stored?.firstSeenMs ?: snap.timestampMs,
                lastSeenMs = if (live != null) snap.timestampMs else (stored?.lastSeenMs ?: snap.timestampMs),
                connectionCount = stored?.connectionCount ?: 1
            )
        }.sortedWith(
            compareByDescending<ManagedDevice> { it.online }
                .thenByDescending { it.isThisDevice }
                .thenBy { it.trusted }
                .thenBy { it.displayName.lowercase() }
        )
    }

    fun observeDeviceHistory(macAddress: String): Flow<List<ConnectionEventEntity>> =
        deviceDao.observeHistoryForDevice(MacValidator.normalize(macAddress))

    fun hasSavedCredentials(): Boolean = vault.hasCredentials()

    fun discoverLocalGateway(): String {
        val info = networkInspector.inspect()
        return info.gatewayIp ?: preferences.settings.value.routerHost
    }

    fun inspectLocalNetwork() = networkInspector.inspect()

    suspend fun connectAndAuthenticate(
        host: String,
        port: Int,
        useHttps: Boolean,
        username: String,
        password: String,
        saveCredentials: Boolean
    ): Result<RouterSnapshot> = runCatching {
        _lastError.value = null
        _phase.value = ConnectionPhase.Connecting

        val cfg = RouterConnectionConfig(
            host = host.trim(),
            port = port,
            useHttps = useHttps,
            timeoutSeconds = preferences.settings.value.timeoutSeconds
        )
        preferences.update {
            it.copy(routerHost = cfg.host, routerPort = cfg.port, useHttps = cfg.useHttps)
        }
        routerClient.updateConfig(cfg)
        routerClient.login(username.trim(), password)

        if (saveCredentials) {
            vault.saveCredentials(username.trim(), password)
        }

        _phase.value = ConnectionPhase.ProbingCapabilities
        cachedCapabilities = routerClient.probeCapabilities()

        val snap = routerClient.fetchFullSnapshot(cachedCapabilities)
        processSnapshot(snap)
        _phase.value = ConnectionPhase.Connected
        logAudit("Session", "Connected to ${snap.status.modelName}", "Gateway ${cfg.baseUrl}", true)
        snap
    }.onFailure { err ->
        val msg = err.message ?: "Failed to connect to router"
        _lastError.value = msg
        _phase.value = ConnectionPhase.Error(msg)
    }

    suspend fun reconnectWithSavedCredentials(): Result<RouterSnapshot> {
        val creds = vault.loadCredentials()
            ?: return Result.failure(IllegalStateException("No stored credentials"))
        val settingsVal = preferences.settings.value
        val discoveredHost = if (settingsVal.autoDiscoverGateway) networkInspector.inspect().gatewayIp else null
        val cfg = settingsVal.toConnectionConfig(discoveredHost)
        return connectAndAuthenticate(
            host = cfg.host,
            port = cfg.port,
            useHttps = cfg.useHttps,
            username = creds.username,
            password = creds.password,
            saveCredentials = false
        )
    }

    fun disconnectAndForgetCredentials(forgetCredentials: Boolean) {
        routerClient.logout()
        if (forgetCredentials) {
            vault.clearCredentials()
        }
        cachedCapabilities = emptyMap()
        _phase.value = ConnectionPhase.Disconnected
        _snapshot.value = RouterSnapshot(connected = false)
    }

    suspend fun refreshSnapshot(): Result<RefreshDelta> {
        return try {
            if (!routerClient.isAuthenticated) {
                val creds = vault.loadCredentials()
                if (creds != null) {
                    val settingsVal = preferences.settings.value
                    val discovered = if (settingsVal.autoDiscoverGateway) networkInspector.inspect().gatewayIp else null
                    routerClient.updateConfig(settingsVal.toConnectionConfig(discovered))
                    routerClient.login(creds.username, creds.password)
                }
            }
            val snap = routerClient.fetchFullSnapshot(cachedCapabilities)
            val delta = processSnapshot(snap)
            _phase.value = ConnectionPhase.Connected
            _lastError.value = null
            Result.success(delta)
        } catch (e: Exception) {
            val wentOffline = wasRouterOnline == true
            wasRouterOnline = false
            _snapshot.update { it.copy(connected = false) }
            _lastError.value = e.message ?: "Router unreachable"
            if (wentOffline) {
                Result.success(RefreshDelta(routerWentOffline = true))
            } else {
                Result.failure(e)
            }
        }
    }

    private suspend fun processSnapshot(snap: RouterSnapshot): RefreshDelta {
        val now = snap.timestampMs
        val cameBackOnline = wasRouterOnline == false
        val internetDropped = wasInternetOnline == true && !snap.wan.connected
        wasRouterOnline = true
        wasInternetOnline = snap.wan.connected

        // Identify this Android device on the router's client/DHCP tables for MAC Allowlist safety
        val localNet = networkInspector.inspect()
        val selfIp = localNet.localIpv4
        val matchedClient = if (!selfIp.isNullOrBlank()) {
            snap.clients.firstOrNull { it.ipAddress == selfIp }
        } else null
        val matchedLease = if (matchedClient == null && !selfIp.isNullOrBlank()) {
            snap.dhcp?.leases?.firstOrNull { it.ipAddress == selfIp }
        } else null
        _localIdentity.value = LocalDeviceIdentity(
            ipAddress = selfIp,
            macAddress = matchedClient?.macAddress ?: matchedLease?.macAddress,
            hostName = matchedClient?.hostName?.ifBlank { matchedLease?.hostName }
        )

        // Real-time traffic rate delta computation (KB/s -> Kbps)
        val prevRx = previousRxBytes
        val prevTx = previousTxBytes
        val prevTime = previousSampleMs
        if (prevRx != null && prevTx != null && prevTime != null && now > prevTime) {
            val dtSec = max(0.5, (now - prevTime) / 1000.0)
            val rxDelta = max(0L, snap.totalRxBytes - prevRx)
            val txDelta = max(0L, snap.totalTxBytes - prevTx)
            val downKbps = ((rxDelta * 8.0) / 1000.0 / dtSec).toFloat()
            val upKbps = ((txDelta * 8.0) / 1000.0 / dtSec).toFloat()
            _trafficHistory.update { list ->
                (list + TrafficSample(now, downKbps, upKbps)).takeLast(36)
            }
        } else if (_trafficHistory.value.isEmpty()) {
            _trafficHistory.value = listOf(TrafficSample(now, 0f, 0f))
        }
        previousRxBytes = snap.totalRxBytes
        previousTxBytes = snap.totalTxBytes
        previousSampleMs = now

        // Sync discovered devices & connection history to Room
        val existingDevices = deviceDao.getAllDevicesOnce().associateBy { it.macAddress }
        val newlyDiscovered = mutableListOf<ConnectedClient>()
        val unknownOnline = mutableListOf<ConnectedClient>()
        val currentOnlineMacs = snap.clients.map { it.macAddress }.toSet()

        val toUpsert = mutableListOf<KnownDeviceEntity>()
        for (client in snap.clients) {
            val existing = existingDevices[client.macAddress]
            val isSelf = _localIdentity.value?.macAddress?.equals(client.macAddress, ignoreCase = true) == true
            if (existing == null) {
                newlyDiscovered.add(client)
                if (!isSelf) unknownOnline.add(client)
                val cat = if (isSelf) DeviceCategory.PHONE else inferCategory(client.hostName)
                toUpsert.add(
                    KnownDeviceEntity(
                        macAddress = client.macAddress,
                        customName = if (isSelf) "This Device" else "",
                        routerHostName = client.hostName,
                        category = cat.name,
                        iconKey = DeviceIconKey.defaultFor(cat).name,
                        trusted = isSelf,
                        isNew = !isSelf,
                        lastIp = client.ipAddress,
                        lastMedium = client.medium.name,
                        firstSeenMs = now,
                        lastSeenMs = now,
                        connectionCount = 1
                    )
                )
                deviceDao.insertEvent(
                    ConnectionEventEntity(
                        macAddress = client.macAddress,
                        eventType = "CONNECTED",
                        ipAddress = client.ipAddress,
                        medium = client.medium.name,
                        timestampMs = now
                    )
                )
            } else {
                val reconnected = previousOnlineMacs.isNotEmpty() && client.macAddress !in previousOnlineMacs
                if (!existing.trusted) unknownOnline.add(client)
                toUpsert.add(
                    existing.copy(
                        routerHostName = client.hostName.ifBlank { existing.routerHostName },
                        lastIp = client.ipAddress.ifBlank { existing.lastIp },
                        lastMedium = client.medium.name,
                        lastSeenMs = now,
                        connectionCount = if (reconnected) existing.connectionCount + 1 else existing.connectionCount
                    )
                )
                if (reconnected) {
                    deviceDao.insertEvent(
                        ConnectionEventEntity(
                            macAddress = client.macAddress,
                            eventType = "CONNECTED",
                            ipAddress = client.ipAddress,
                            medium = client.medium.name,
                            timestampMs = now
                        )
                    )
                }
            }
        }

        // Record disconnections
        if (previousOnlineMacs.isNotEmpty()) {
            val wentOfflineMacs = previousOnlineMacs - currentOnlineMacs
            for (mac in wentOfflineMacs) {
                val prev = existingDevices[mac]
                deviceDao.insertEvent(
                    ConnectionEventEntity(
                        macAddress = mac,
                        eventType = "DISCONNECTED",
                        ipAddress = prev?.lastIp.orEmpty(),
                        medium = prev?.lastMedium ?: "UNKNOWN",
                        timestampMs = now
                    )
                )
            }
        }

        if (toUpsert.isNotEmpty()) {
            deviceDao.upsertDevices(toUpsert)
        }
        previousOnlineMacs = currentOnlineMacs
        _snapshot.value = snap

        return RefreshDelta(
            newlyDiscoveredDevices = newlyDiscovered,
            unknownOnlineDevices = unknownOnline,
            routerCameBackOnline = cameBackOnline,
            internetWentOffline = internetDropped
        )
    }

    // ---------------------------------------------------------------------------------------------
    // Device Metadata Operations
    // ---------------------------------------------------------------------------------------------

    suspend fun updateDeviceMetadata(
        macAddress: String,
        customName: String,
        category: DeviceCategory,
        iconKey: DeviceIconKey,
        description: String,
        trusted: Boolean
    ) {
        val mac = MacValidator.normalize(macAddress)
        val existing = deviceDao.getDevice(mac)
        if (existing == null) {
            deviceDao.upsertDevice(
                KnownDeviceEntity(
                    macAddress = mac,
                    customName = customName.trim(),
                    category = category.name,
                    iconKey = iconKey.name,
                    description = description.trim(),
                    trusted = trusted,
                    isNew = false
                )
            )
        } else {
            deviceDao.updateMetadata(
                mac = mac,
                name = customName.trim(),
                category = category.name,
                iconKey = iconKey.name,
                description = description.trim(),
                trusted = trusted
            )
        }
    }

    suspend fun setDeviceTrusted(macAddress: String, trusted: Boolean) {
        deviceDao.setTrusted(MacValidator.normalize(macAddress), trusted)
    }

    // ---------------------------------------------------------------------------------------------
    // MAC Address Filtering Operations (Real Router Calls + Verification + Audit)
    // ---------------------------------------------------------------------------------------------

    suspend fun setMacFilterMode(
        engine: MacFilterEngine,
        mode: MacFilterMode,
        targetSsidIds: List<String> = emptyList()
    ): Result<MacFilterState> = runCatching {
        val updated = routerClient.setMacFilterMode(engine, mode, targetSsidIds)
        _snapshot.update { it.copy(macFilter = updated) }
        logAudit("MAC Filter", "Mode changed to ${mode.name}", "Engine: ${engine.name}", true)
        updated
    }.onFailure { e ->
        logAudit("MAC Filter", "Mode change to ${mode.name} failed", e.message.orEmpty(), false)
    }

    suspend fun addMacFilterRule(
        engine: MacFilterEngine,
        macAddress: String,
        name: String,
        targetSsidIds: List<String> = emptyList()
    ): Result<MacFilterState> = runCatching {
        val updated = routerClient.addMacFilterRule(engine, macAddress, name, targetSsidIds)
        _snapshot.update { it.copy(macFilter = updated) }
        logAudit("MAC Filter", "Added $macAddress ($name)", "Engine: ${engine.name}", true)
        updated
    }.onFailure { e ->
        logAudit("MAC Filter", "Failed to add $macAddress", e.message.orEmpty(), false)
    }

    suspend fun updateMacFilterRuleName(
        engine: MacFilterEngine,
        instId: String,
        macAddress: String,
        newName: String,
        interfaceId: String = "",
        ruleType: String = "Route"
    ): Result<MacFilterState> = runCatching {
        val updated = routerClient.updateMacFilterRuleName(
            engine, instId, macAddress, newName, interfaceId, ruleType
        )
        _snapshot.update { it.copy(macFilter = updated) }
        logAudit("MAC Filter", "Renamed $macAddress", "Label: $newName", true)
        updated
    }

    suspend fun removeMacFilterRule(
        engine: MacFilterEngine,
        instId: String,
        macAddress: String,
        name: String,
        interfaceId: String = "",
        ruleType: String = "Route"
    ): Result<MacFilterState> = runCatching {
        val updated = routerClient.removeMacFilterRule(
            engine, instId, macAddress, name, interfaceId, ruleType
        )
        _snapshot.update { it.copy(macFilter = updated) }
        logAudit("MAC Filter", "Removed $macAddress", "Engine: ${engine.name}", true)
        updated
    }.onFailure { e ->
        logAudit("MAC Filter", "Failed to remove $macAddress", e.message.orEmpty(), false)
    }

    // ---------------------------------------------------------------------------------------------
    // Wi-Fi, DHCP, Security, Parental Controls, Diagnostics
    // ---------------------------------------------------------------------------------------------

    suspend fun updateSsid(
        instId: String,
        essid: String,
        enabled: Boolean,
        hidden: Boolean,
        securityMode: String,
        newPassword: String?
    ) = runCatching {
        val updated = routerClient.updateSsid(instId, essid, enabled, hidden, securityMode, newPassword)
        _snapshot.update { it.copy(wifi = updated) }
        logAudit("Wi-Fi", "Updated SSID $essid", "Slot $instId • Enabled=$enabled", true)
        updated
    }

    suspend fun updateRadioConfig(
        radioInstId: String,
        enabled: Boolean,
        autoChannel: Boolean,
        channel: String,
        bandwidth: String
    ) = runCatching {
        val updated = routerClient.updateRadioConfig(radioInstId, enabled, autoChannel, channel, bandwidth)
        _snapshot.update { it.copy(wifi = updated) }
        logAudit("Wi-Fi RF", "Updated radio $radioInstId", "Ch=${if (autoChannel) "Auto" else channel} • $bandwidth", true)
        updated
    }

    suspend fun setWpsEnabled(band: WifiBand, enabled: Boolean) = runCatching {
        val updated = routerClient.setWpsEnabled(band, enabled)
        _snapshot.update { it.copy(wifi = updated, security = it.security?.copy(wpsStates = updated.wpsStates)) }
        logAudit("Security", "WPS ${if (enabled) "enabled" else "disabled"} (${band.label})", "", true)
        updated
    }

    suspend fun updateDhcpConfig(config: DhcpConfig) = runCatching {
        val updated = routerClient.updateDhcpConfig(config)
        _snapshot.update { it.copy(dhcp = updated) }
        logAudit("DHCP", "Updated DHCP settings", "Pool ${config.startIp}–${config.endIp}", true)
        updated
    }

    suspend fun addStaticReservation(mac: String, ip: String, name: String) = runCatching {
        val updated = routerClient.addStaticReservation(mac, ip, name)
        _snapshot.update { it.copy(dhcp = updated) }
        logAudit("DHCP", "Reserved $ip for $mac", name, true)
        updated
    }

    suspend fun deleteStaticReservation(instId: String, mac: String, ip: String, name: String) = runCatching {
        val updated = routerClient.deleteStaticReservation(instId, mac, ip, name)
        _snapshot.update { it.copy(dhcp = updated) }
        logAudit("DHCP", "Removed reservation $ip ($mac)", name, true)
        updated
    }

    suspend fun updateFirewall(enabled: Boolean, level: FirewallLevel, dosEnabled: Boolean, dosThreshold: Int) =
        runCatching {
            val updated = routerClient.updateFirewall(enabled, level, dosEnabled, dosThreshold)
            _snapshot.update { it.copy(security = updated) }
            logAudit("Security", "Firewall updated", "Enabled=$enabled • Level=${level.label} • DoS=$dosEnabled", true)
            updated
        }

    suspend fun setUpnpEnabled(enabled: Boolean) = runCatching {
        val updated = routerClient.setUpnpEnabled(enabled)
        _snapshot.update { it.copy(security = updated) }
        logAudit("Security", "UPnP ${if (enabled) "enabled" else "disabled"}", "", true)
        updated
    }

    suspend fun changeAdminPassword(currentPassword: String, newPassword: String) = runCatching {
        routerClient.changeAdminPassword(currentPassword, newPassword)
        val creds = vault.loadCredentials()
        if (creds != null) {
            vault.saveCredentials(creds.username, newPassword)
        }
        logAudit("Security", "Router admin password updated", "Keystore vault synced", true)
    }

    suspend fun saveParentalRule(rule: ParentalControlRule) = runCatching {
        val updated = routerClient.saveParentalRule(rule)
        _snapshot.update { it.copy(parentalRules = updated) }
        logAudit("Parental Controls", "Saved schedule '${rule.name}'", "${rule.macAddress} ${rule.startTimeFormatted}–${rule.endTimeFormatted}", true)
        updated
    }

    suspend fun deleteParentalRule(instId: String) = runCatching {
        val updated = routerClient.deleteParentalRule(instId)
        _snapshot.update { it.copy(parentalRules = updated) }
        logAudit("Parental Controls", "Deleted schedule $instId", "", true)
        updated
    }

    suspend fun setUrlFilterPolicy(enabled: Boolean, mode: UrlFilterMode) = runCatching {
        val updated = routerClient.setUrlFilterPolicy(enabled, mode)
        _snapshot.update { it.copy(urlFilter = updated) }
        logAudit("URL Filter", "Updated policy", "Enabled=$enabled • ${mode.label}", true)
        updated
    }

    suspend fun addUrlFilterRule(name: String, url: String) = runCatching {
        val updated = routerClient.addUrlFilterRule(name, url)
        _snapshot.update { it.copy(urlFilter = updated) }
        logAudit("URL Filter", "Added rule $url", name, true)
        updated
    }

    suspend fun deleteUrlFilterRule(instId: String, name: String, url: String) = runCatching {
        val updated = routerClient.deleteUrlFilterRule(instId, name, url)
        _snapshot.update { it.copy(urlFilter = updated) }
        logAudit("URL Filter", "Removed rule $url", name, true)
        updated
    }

    suspend fun runRouterPing(targetHost: String): Result<DiagnosticResult> = runCatching {
        routerClient.runRouterPing(targetHost)
    }

    suspend fun rebootRouter(): Result<Unit> = runCatching {
        routerClient.rebootRouter()
        logAudit("System", "Router reboot initiated", "Gateway ${routerClient.config.host}", true)
    }

    /**
     * Generates meaningful, evidence-based security advisories directly from actual router state
     * (never arbitrary numeric scores).
     */
    fun evaluateSecurityAdvisories(snap: RouterSnapshot, devices: List<ManagedDevice>): List<SecurityAdvisory> {
        val list = mutableListOf<SecurityAdvisory>()

        val unknownCount = devices.count { it.online && !it.trusted }
        if (unknownCount > 0) {
            list.add(
                SecurityAdvisory(
                    id = "unknown_devices",
                    severity = AdvisorySeverity.WARNING,
                    title = "$unknownCount unrecognized device${if (unknownCount == 1) "" else "s"} online",
                    detail = "Devices without a verified trust tag are currently connected to your LAN or Wi-Fi.",
                    actionHint = "Review in Devices or add to MAC Blocklist"
                )
            )
        }

        val openSsids = snap.wifi.ssids.filter { it.enabled && it.securityMode.equals("Open", ignoreCase = true) }
        if (openSsids.isNotEmpty()) {
            list.add(
                SecurityAdvisory(
                    id = "open_wifi",
                    severity = AdvisorySeverity.CRITICAL,
                    title = "Unencrypted Wi-Fi network active",
                    detail = "${openSsids.joinToString { it.essid }} has no WPA2 encryption enabled.",
                    actionHint = "Enable WPA2-PSK (AES) in Wi-Fi"
                )
            )
        }

        val activeWps = snap.security?.wpsStates.orEmpty().filter { it.enabled }
        if (activeWps.isNotEmpty()) {
            list.add(
                SecurityAdvisory(
                    id = "wps_enabled",
                    severity = AdvisorySeverity.WARNING,
                    title = "WPS is enabled on ${activeWps.joinToString { it.band.label }}",
                    detail = "Wi-Fi Protected Setup increases exposure to PIN brute-force attacks.",
                    actionHint = "Disable WPS below"
                )
            )
        }

        if (snap.security?.firewallEnabled == false) {
            list.add(
                SecurityAdvisory(
                    id = "firewall_off",
                    severity = AdvisorySeverity.CRITICAL,
                    title = "Router Firewall is disabled",
                    detail = "Stateful packet inspection on the F670L WAN interface is currently off.",
                    actionHint = "Enable Firewall (Medium or High)"
                )
            )
        }

        if (snap.security?.upnpEnabled == true) {
            list.add(
                SecurityAdvisory(
                    id = "upnp_on",
                    severity = AdvisorySeverity.INFO,
                    title = "UPnP port mapping is active",
                    detail = "LAN apps can automatically open inbound ports. Disable UPnP if not needed for gaming or media servers.",
                    actionHint = "Toggle UPnP in Security Center"
                )
            )
        }

        val sec = snap.security
        if (sec?.dmzEnabled == true) {
            list.add(
                SecurityAdvisory(
                    id = "dmz_on",
                    severity = AdvisorySeverity.WARNING,
                    title = "DMZ host exposed (${sec.dmzClientIp})",
                    detail = "All unsolicited inbound WAN traffic is forwarded directly to ${sec.dmzClientIp}.",
                    actionHint = "Verify DMZ host necessity"
                )
            )
        }

        if (snap.macFilter?.effectiveMode() == MacFilterMode.DISABLED) {
            list.add(
                SecurityAdvisory(
                    id = "mac_filter_off",
                    severity = AdvisorySeverity.INFO,
                    title = "MAC Address Filtering is off",
                    detail = "Consider enabling Blocklist for unwanted devices or Allowlist for strict access control.",
                    actionHint = "Configure in MAC Filter"
                )
            )
        }

        if (list.isEmpty()) {
            list.add(
                SecurityAdvisory(
                    id = "all_clear",
                    severity = AdvisorySeverity.OK,
                    title = "No configuration risks detected",
                    detail = "Encrypted Wi-Fi, active firewall, and verified connected clients match recommended posture.",
                    actionHint = "Continue monitoring"
                )
            )
        }

        return list
    }

    private suspend fun logAudit(category: String, action: String, detail: String, success: Boolean) {
        runCatching {
            auditDao.insert(
                AuditLogEntity(
                    category = category,
                    action = action,
                    detail = detail,
                    success = success
                )
            )
        }
    }

    private fun inferCategory(hostName: String): DeviceCategory {
        val h = hostName.lowercase()
        return when {
            h.contains("iphone") || h.contains("pixel") || h.contains("galaxy") || h.contains("android") || h.contains("phone") || h.contains("oneplus") || h.contains("xiaomi") || h.contains("redmi") -> DeviceCategory.PHONE
            h.contains("ipad") || h.contains("tab") || h.contains("tablet") -> DeviceCategory.TABLET
            h.contains("macbook") || h.contains("desktop") || h.contains("laptop") || h.contains("pc") || h.contains("thinkpad") || h.contains("ubuntu") || h.contains("windows") -> DeviceCategory.COMPUTER
            h.contains("tv") || h.contains("bravia") || h.contains("webos") || h.contains("roku") || h.contains("appletv") || h.contains("chromecast") || h.contains("firetv") -> DeviceCategory.SMART_TV
            h.contains("playstation") || h.contains("ps5") || h.contains("ps4") || h.contains("xbox") || h.contains("nintendo") || h.contains("switch") || h.contains("steamdeck") -> DeviceCategory.GAMING_CONSOLE
            h.contains("esp") || h.contains("tuya") || h.contains("hue") || h.contains("nest") || h.contains("echo") || h.contains("homepod") || h.contains("cam") || h.contains("plug") || h.contains("sensor") -> DeviceCategory.IOT
            else -> DeviceCategory.OTHER
        }
    }
}
