package com.nexus.router.core.router.client

import com.nexus.router.core.router.model.CapabilityEntry
import com.nexus.router.core.router.model.ConnectedClient
import com.nexus.router.core.router.model.DhcpConfig
import com.nexus.router.core.router.model.DhcpState
import com.nexus.router.core.router.model.DiagnosticResult
import com.nexus.router.core.router.model.FirewallLevel
import com.nexus.router.core.router.model.LanPortStat
import com.nexus.router.core.router.model.MacFilterEngine
import com.nexus.router.core.router.model.MacFilterMode
import com.nexus.router.core.router.model.MacFilterState
import com.nexus.router.core.router.model.ParentalControlRule
import com.nexus.router.core.router.model.PonOpticalInfo
import com.nexus.router.core.router.model.RouterCapability
import com.nexus.router.core.router.model.RouterConnectionConfig
import com.nexus.router.core.router.model.RouterSnapshot
import com.nexus.router.core.router.model.RouterStatusInfo
import com.nexus.router.core.router.model.SecurityState
import com.nexus.router.core.router.model.UrlFilterMode
import com.nexus.router.core.router.model.UrlFilterState
import com.nexus.router.core.router.model.WanStatusInfo
import com.nexus.router.core.router.model.WifiBand
import com.nexus.router.core.router.model.WifiState

interface RouterClient {
    val config: RouterConnectionConfig
    val isAuthenticated: Boolean

    fun updateConfig(config: RouterConnectionConfig)
    suspend fun login(username: String, password: String): Boolean
    fun logout()

    /** Probes every ZTE ZXHN F670L endpoint to classify capabilities on this firmware/account. */
    suspend fun probeCapabilities(): Map<RouterCapability, CapabilityEntry>

    /** Collects a full, consistent snapshot of all supported modules. */
    suspend fun fetchFullSnapshot(
        existingCapabilities: Map<RouterCapability, CapabilityEntry> = emptyMap()
    ): RouterSnapshot

    suspend fun fetchDeviceStatus(): RouterStatusInfo
    suspend fun fetchWanStatus(): WanStatusInfo
    suspend fun fetchPonOpticalInfo(): PonOpticalInfo
    suspend fun fetchLanPorts(): List<LanPortStat>
    suspend fun fetchConnectedClients(): List<ConnectedClient>

    // --- MAC Address Filtering (Mandatory Core Feature) ---
    suspend fun fetchMacFilterState(): MacFilterState

    /**
     * Switches MAC filtering mode (`DISABLED`, `ALLOWLIST`, `BLOCKLIST`) on the chosen engine.
     * Verifies the change on the router and attempts automatic rollback if verification fails.
     */
    suspend fun setMacFilterMode(
        engine: MacFilterEngine,
        mode: MacFilterMode,
        targetSsidIds: List<String> = emptyList()
    ): MacFilterState

    /**
     * Adds a MAC rule (and verifies it appears in router state; rolls back on failure).
     */
    suspend fun addMacFilterRule(
        engine: MacFilterEngine,
        macAddress: String,
        name: String,
        targetSsidIds: List<String> = emptyList()
    ): MacFilterState

    /**
     * Updates a MAC rule's friendly description/name on the router and verifies persistence.
     */
    suspend fun updateMacFilterRuleName(
        engine: MacFilterEngine,
        instId: String,
        macAddress: String,
        newName: String,
        interfaceId: String = "",
        ruleType: String = "Route"
    ): MacFilterState

    /**
     * Removes a MAC rule from the router and verifies it is gone; rolls back on verification failure.
     */
    suspend fun removeMacFilterRule(
        engine: MacFilterEngine,
        instId: String,
        macAddress: String,
        name: String,
        interfaceId: String = "",
        ruleType: String = "Route"
    ): MacFilterState

    // --- Wi-Fi Management ---
    suspend fun fetchWifiState(): WifiState
    suspend fun updateSsid(
        instId: String,
        essid: String,
        enabled: Boolean,
        hidden: Boolean,
        securityMode: String,
        newPassword: String?
    ): WifiState
    suspend fun updateRadioConfig(
        radioInstId: String,
        enabled: Boolean,
        autoChannel: Boolean,
        channel: String,
        bandwidth: String
    ): WifiState
    suspend fun setWpsEnabled(band: WifiBand, enabled: Boolean): WifiState

    // --- Network & DHCP ---
    suspend fun fetchDhcpState(): DhcpState
    suspend fun updateDhcpConfig(config: DhcpConfig): DhcpState
    suspend fun addStaticReservation(macAddress: String, ipAddress: String, name: String): DhcpState
    suspend fun deleteStaticReservation(instId: String, macAddress: String, ipAddress: String, name: String): DhcpState

    // --- Security Center ---
    suspend fun fetchSecurityState(): SecurityState
    suspend fun updateFirewall(enabled: Boolean, level: FirewallLevel, dosEnabled: Boolean, dosThreshold: Int): SecurityState
    suspend fun setUpnpEnabled(enabled: Boolean): SecurityState
    suspend fun changeAdminPassword(currentPassword: String, newPassword: String)

    // --- Parental Controls & URL Filtering (Distinct from MAC Filtering) ---
    suspend fun fetchParentalRules(): List<ParentalControlRule>
    suspend fun saveParentalRule(rule: ParentalControlRule): List<ParentalControlRule>
    suspend fun deleteParentalRule(instId: String): List<ParentalControlRule>

    suspend fun fetchUrlFilterState(): UrlFilterState
    suspend fun setUrlFilterPolicy(enabled: Boolean, mode: UrlFilterMode): UrlFilterState
    suspend fun addUrlFilterRule(name: String, url: String): UrlFilterState
    suspend fun deleteUrlFilterRule(instId: String, name: String, url: String): UrlFilterState

    // --- Diagnostics & Maintenance ---
    suspend fun runRouterPing(targetHost: String): DiagnosticResult
    suspend fun rebootRouter()
}
