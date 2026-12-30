package com.nexus.router.core.router.model

data class RouterConnectionConfig(
    val host: String = "192.168.1.1",
    val port: Int = 80,
    val useHttps: Boolean = false,
    val timeoutSeconds: Int = 12
) {
    val baseUrl: String
        get() {
            val scheme = if (useHttps) "https" else "http"
            val defaultPort = if (useHttps) 443 else 80
            val cleanHost = host.trim()
                .removePrefix("http://")
                .removePrefix("https://")
                .trimEnd('/')
            return if (port == defaultPort) "$scheme://$cleanHost" else "$scheme://$cleanHost:$port"
        }
}

enum class CapabilityStatus {
    SUPPORTED,
    UNSUPPORTED,
    NOT_INVESTIGATED,
    TEMPORARILY_UNAVAILABLE
}

enum class RouterCapability(val displayName: String, val endpointHint: String) {
    DEVICE_STATUS("Router Status & Telemetry", "statusMgr / devmgr_statusmgr_lua.lua"),
    WAN_INFO("WAN & Internet Status", "ethWanStatus / wan_internetstatus_lua.lua"),
    PON_OPTICAL("GPON Optical Signal", "ponopticalinfo / optical_info_lua.lua"),
    CONNECTED_DEVICES("Connected Devices", "localNetStatus / wlan_client_stat + accessdev_landevs"),
    WLAN_MAC_FILTER("Wi-Fi MAC Filtering (ACL)", "wlanAdvanced / wlan_macfilteraclpolicy + wlan_macfilterrule"),
    FIREWALL_MAC_FILTER("Global Firewall MAC Filter", "filterCriteria / firewall_filterglobal + firewall_macfilterv3"),
    WIFI_SSID_CONFIG("Wi-Fi SSID & Passwords", "wlanBasic / wlan_wlansssidconf_lua.lua"),
    WIFI_RF_CONFIG("Wi-Fi Channels & Bandwidth", "wlanBasic / wlan_wlanbasicadconf_lua.lua"),
    GUEST_WIFI("Guest Wi-Fi Network", "wlanBasic / Secondary SSID slots (SSID2 / SSID6)"),
    WPS("WPS Controls", "wps / wlan_wps_lua.lua"),
    FIREWALL("Firewall & DoS Protection", "firewall / firewall_config + firewall_dos"),
    UPNP("UPnP Service", "upnp / upnp_upnp_lua.lua"),
    DHCP_CONFIG("DHCP Server Configuration", "lanMgrIpv4 / Localnet_LanMgrIpv4_DHCPBasicCfg_lua.lua"),
    DHCP_LEASES("DHCP Client Leases", "lanMgrIpv4 / Localnet_LanMgrIpv4_DHCPHostInfo_lua.lua"),
    PARENTAL_CONTROLS("Parental Access Schedules", "parentCtrl / firewall_parentctrl_lua.lua"),
    URL_FILTER("Website / URL Filtering", "filterCriteria / firewall_urlfilter_m.lua"),
    ADMIN_PASSWORD("Router Admin Password", "accountMgr / devauth_accountmgr_lua.lua"),
    ROUTER_PING("Router Ping Diagnostics", "networkDiag / networkdiag_ping_lua.lua"),
    REBOOT("Router Reboot", "devMgr / devmgr_restartmgr_lua.lua")
}

data class CapabilityEntry(
    val capability: RouterCapability,
    val status: CapabilityStatus = CapabilityStatus.NOT_INVESTIGATED,
    val reason: String? = null
)

data class RouterStatusInfo(
    val modelName: String = "ZXHN F670L",
    val hardwareVersion: String = "",
    val softwareVersion: String = "",
    val serialNumber: String = "",
    val uptimeSeconds: Long = 0L,
    val cpuUsagePercent: Int? = null,
    val memoryUsagePercent: Int? = null
)

data class WanStatusInfo(
    val connected: Boolean = false,
    val connectionName: String = "",
    val connectionType: String = "",
    val ipv4Address: String = "",
    val subnetMask: String = "",
    val gateway: String = "",
    val dnsServers: List<String> = emptyList(),
    val ipv6Address: String = "",
    val wanMac: String = "",
    val uptimeSeconds: Long = 0L,
    val isNatEnabled: Boolean = true
)

data class PonOpticalInfo(
    val registrationState: Int = 0,
    val registrationLabel: String = "Unknown",
    val rxPowerDbm: Double? = null,
    val txPowerDbm: Double? = null,
    val temperatureC: Double? = null,
    val voltageMv: Double? = null,
    val biasCurrentMa: Double? = null,
    val lossOfSignal: Boolean = false,
    val onuId: String = "",
    val ponUptimeSeconds: Long = 0L
)

data class LanPortStat(
    val instId: String,
    val portLabel: String,
    val linkUp: Boolean,
    val speedMbps: Int?,
    val rxBytes: Long,
    val txBytes: Long
)

enum class ConnectionMedium {
    WIFI_24G,
    WIFI_5G,
    ETHERNET,
    UNKNOWN
}

data class ConnectedClient(
    val macAddress: String,
    val ipAddress: String,
    val ipv6Address: String = "",
    val hostName: String = "",
    val medium: ConnectionMedium = ConnectionMedium.UNKNOWN,
    val interfaceLabel: String = "",
    val ssidId: String = "",
    val ssidName: String = "",
    val rssiDbm: Int? = null,
    val snrDb: Int? = null,
    val txRateKbps: Long? = null,
    val rxRateKbps: Long? = null,
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L,
    val linkTimeSeconds: Long? = null,
    val online: Boolean = true
)

enum class MacFilterMode {
    DISABLED,
    ALLOWLIST,
    BLOCKLIST
}

enum class MacFilterEngine {
    WLAN_ACL,
    FIREWALL_GLOBAL
}

data class WlanSsidAclPolicy(
    val ssidId: String,
    val alias: String,
    val essid: String,
    val band: WifiBand,
    val mode: MacFilterMode
)

data class MacFilterRule(
    val instId: String,
    val macAddress: String,
    val name: String,
    val interfaceId: String = "",
    val engine: MacFilterEngine = MacFilterEngine.WLAN_ACL,
    val ruleType: String = "Route"
)

data class MacFilterState(
    val activeEngine: MacFilterEngine,
    val wlanSupported: Boolean,
    val firewallSupported: Boolean,
    val wlanPolicies: List<WlanSsidAclPolicy> = emptyList(),
    val wlanRules: List<MacFilterRule> = emptyList(),
    val firewallMode: MacFilterMode = MacFilterMode.DISABLED,
    val firewallRules: List<MacFilterRule> = emptyList(),
    val urlFilterEnabled: Boolean = false,
    val urlFilterModeRaw: String = "0"
) {
    /**
     * Effective summary mode across primary SSIDs (WLAN ACL) or Firewall global policy.
     */
    fun effectiveMode(engine: MacFilterEngine = activeEngine): MacFilterMode = when (engine) {
        MacFilterEngine.WLAN_ACL -> {
            val activePolicies = wlanPolicies.filter { it.mode != MacFilterMode.DISABLED }
            when {
                activePolicies.any { it.mode == MacFilterMode.ALLOWLIST } -> MacFilterMode.ALLOWLIST
                activePolicies.any { it.mode == MacFilterMode.BLOCKLIST } -> MacFilterMode.BLOCKLIST
                else -> MacFilterMode.DISABLED
            }
        }
        MacFilterEngine.FIREWALL_GLOBAL -> firewallMode
    }

    fun rulesFor(engine: MacFilterEngine = activeEngine): List<MacFilterRule> = when (engine) {
        MacFilterEngine.WLAN_ACL -> wlanRules
        MacFilterEngine.FIREWALL_GLOBAL -> firewallRules
    }
}

enum class WifiBand(val label: String) {
    BAND_24G("2.4 GHz"),
    BAND_5G("5 GHz")
}

data class WifiSsidSlot(
    val instId: String,
    val radioId: String,
    val alias: String,
    val essid: String,
    val band: WifiBand,
    val enabled: Boolean,
    val hidden: Boolean,
    val securityMode: String,
    val password: String?,
    val maxClients: Int?,
    val isGuestCandidate: Boolean
)

data class WifiRadioConfig(
    val instId: String,
    val band: WifiBand,
    val enabled: Boolean,
    val autoChannel: Boolean,
    val channel: String,
    val channelInUse: String,
    val bandwidth: String,
    val standard: String,
    val txPower: String,
    val countryCode: String,
    val availableChannels: List<String> = emptyList()
)

data class WpsBandState(
    val radioId: String,
    val wpsInstId: String,
    val band: WifiBand,
    val enabled: Boolean,
    val wpsMode: String
)

data class WifiState(
    val radios: List<WifiRadioConfig> = emptyList(),
    val ssids: List<WifiSsidSlot> = emptyList(),
    val wpsStates: List<WpsBandState> = emptyList()
)

data class DhcpConfig(
    val enabled: Boolean = true,
    val lanIp: String = "192.168.1.1",
    val subnetMask: String = "255.255.255.0",
    val startIp: String = "192.168.1.2",
    val endIp: String = "192.168.1.254",
    val leaseTimeSeconds: Int = 86400,
    val dns1: String = "",
    val dns2: String = ""
)

data class DhcpLease(
    val instId: String,
    val hostName: String,
    val ipAddress: String,
    val macAddress: String,
    val portName: String,
    val remainingSeconds: Long
)

data class DhcpStaticReservation(
    val instId: String,
    val name: String,
    val macAddress: String,
    val ipAddress: String
)

data class DhcpState(
    val config: DhcpConfig = DhcpConfig(),
    val leases: List<DhcpLease> = emptyList(),
    val reservations: List<DhcpStaticReservation> = emptyList()
)

enum class FirewallLevel(val wireValue: String, val label: String) {
    LOW("Low", "Low"),
    MEDIUM("Middle", "Medium"),
    HIGH("High", "High");

    companion object {
        fun fromWire(raw: String): FirewallLevel = when (raw.trim().lowercase()) {
            "high" -> HIGH
            "low" -> LOW
            else -> MEDIUM
        }
    }
}

data class SecurityState(
    val firewallEnabled: Boolean? = null,
    val firewallLevel: FirewallLevel? = null,
    val dosProtectionEnabled: Boolean? = null,
    val dosThreshold: Int? = null,
    val dmzEnabled: Boolean? = null,
    val dmzClientIp: String = "",
    val dmzInstId: String = "",
    val dmzWanViewName: String = "",
    val upnpEnabled: Boolean? = null,
    val upnpInstId: String = "IGD",
    val wpsStates: List<WpsBandState> = emptyList(),
    val adminUsername: String = "",
    val adminInstId: String = "",
    val adminRight: String = "",
    val adminAccountRequiresEncryption: Boolean = true
)

data class ParentalControlRule(
    val instId: String,
    val name: String,
    val macAddress: String,
    val enabled: Boolean,
    val daysMask: Int,
    val startHour: Int,
    val startMinute: Int,
    val endHour: Int,
    val endMinute: Int,
    val filterMode: String = "NotAllowed"
) {
    val startTimeFormatted: String get() = "%02d:%02d".format(startHour, startMinute)
    val endTimeFormatted: String get() = "%02d:%02d".format(endHour, endMinute)
}

enum class UrlFilterMode(val wireValue: String, val label: String) {
    BLOCKLIST("0", "Blocklist"),
    ALLOWLIST("1", "Allowlist")
}

data class UrlFilterRule(
    val instId: String,
    val name: String,
    val url: String
)

data class UrlFilterState(
    val enabled: Boolean = false,
    val mode: UrlFilterMode = UrlFilterMode.BLOCKLIST,
    val rules: List<UrlFilterRule> = emptyList()
)

data class DiagnosticResult(
    val title: String,
    val target: String,
    val success: Boolean,
    val latencyMs: Long? = null,
    val detail: String
)

data class RouterSnapshot(
    val connected: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis(),
    val status: RouterStatusInfo = RouterStatusInfo(),
    val wan: WanStatusInfo = WanStatusInfo(),
    val pon: PonOpticalInfo? = null,
    val lanPorts: List<LanPortStat> = emptyList(),
    val clients: List<ConnectedClient> = emptyList(),
    val wifi: WifiState = WifiState(),
    val macFilter: MacFilterState? = null,
    val dhcp: DhcpState? = null,
    val security: SecurityState? = null,
    val parentalRules: List<ParentalControlRule> = emptyList(),
    val urlFilter: UrlFilterState? = null,
    val capabilities: Map<RouterCapability, CapabilityEntry> = emptyMap(),
    val totalRxBytes: Long = 0L,
    val totalTxBytes: Long = 0L
)

sealed class RouterException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class Unreachable(message: String, cause: Throwable? = null) : RouterException(message, cause)
    class AuthFailed(message: String) : RouterException(message)
    class SessionExpired(message: String = "Router session expired") : RouterException(message)
    class PermissionDenied(message: String) : RouterException(message)
    class UnsupportedFeature(message: String) : RouterException(message)
    class RouterRejected(message: String, val errorId: String = "", val errorParam: String = "") :
        RouterException(message)
    class VerificationFailed(message: String, val rolledBack: Boolean) : RouterException(message)
    class ProtocolError(message: String, cause: Throwable? = null) : RouterException(message, cause)
}

object MacValidator {
    private val macRegex = Regex("""^([0-9A-Fa-f]{2}[:\-]){5}[0-9A-Fa-f]{2}$""")

    fun isValid(raw: String): Boolean = macRegex.matches(raw.trim())

    fun normalize(raw: String): String =
        raw.trim().replace('-', ':').uppercase()
}
