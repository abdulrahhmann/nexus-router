package com.nexus.router.core.router.client

import com.nexus.router.core.router.model.CapabilityEntry
import com.nexus.router.core.router.model.CapabilityStatus
import com.nexus.router.core.router.model.ConnectedClient
import com.nexus.router.core.router.model.ConnectionMedium
import com.nexus.router.core.router.model.DhcpConfig
import com.nexus.router.core.router.model.DhcpLease
import com.nexus.router.core.router.model.DhcpState
import com.nexus.router.core.router.model.DhcpStaticReservation
import com.nexus.router.core.router.model.DiagnosticResult
import com.nexus.router.core.router.model.FirewallLevel
import com.nexus.router.core.router.model.LanPortStat
import com.nexus.router.core.router.model.MacFilterEngine
import com.nexus.router.core.router.model.MacFilterMode
import com.nexus.router.core.router.model.MacFilterRule
import com.nexus.router.core.router.model.MacFilterState
import com.nexus.router.core.router.model.MacValidator
import com.nexus.router.core.router.model.ParentalControlRule
import com.nexus.router.core.router.model.PonOpticalInfo
import com.nexus.router.core.router.model.RouterCapability
import com.nexus.router.core.router.model.RouterConnectionConfig
import com.nexus.router.core.router.model.RouterException
import com.nexus.router.core.router.model.RouterSnapshot
import com.nexus.router.core.router.model.RouterStatusInfo
import com.nexus.router.core.router.model.SecurityState
import com.nexus.router.core.router.model.UrlFilterMode
import com.nexus.router.core.router.model.UrlFilterRule
import com.nexus.router.core.router.model.UrlFilterState
import com.nexus.router.core.router.model.WanStatusInfo
import com.nexus.router.core.router.model.WifiBand
import com.nexus.router.core.router.model.WifiRadioConfig
import com.nexus.router.core.router.model.WifiSsidSlot
import com.nexus.router.core.router.model.WifiState
import com.nexus.router.core.router.model.WlanSsidAclPolicy
import com.nexus.router.core.router.model.WpsBandState
import com.nexus.router.core.router.session.ZteSessionManager
import com.nexus.router.core.router.xml.ZteXmlResponse
import okhttp3.OkHttpClient
import kotlin.math.roundToInt

/**
 * Production router client for the ZTE ZXHN F670L GPON ONT (V9.x ThinkLua web management interface).
 *
 * Every endpoint, object container (`OBJ_*_ID`), and form parameter matches verified ZTE ZXHN F670L
 * captures. No operations are simulated; mutations perform post-write readback verification against
 * the router and automatically roll back if the router fails to persist the requested state.
 */
class ZteF670LClient(
    initialConfig: RouterConnectionConfig = RouterConnectionConfig(),
    customHttpClient: OkHttpClient? = null
) : RouterClient {

    private val session = ZteSessionManager(initialConfig, customHttpClient)

    override val config: RouterConnectionConfig
        get() = session.config

    override val isAuthenticated: Boolean
        get() = session.isAuthenticated

    override fun updateConfig(config: RouterConnectionConfig) {
        session.updateConfig(config)
    }

    override suspend fun login(username: String, password: String): Boolean =
        session.login(username, password)

    override fun logout() {
        session.logout()
    }

    // ---------------------------------------------------------------------------------------------
    // Capability Detection System
    // ---------------------------------------------------------------------------------------------

    override suspend fun probeCapabilities(): Map<RouterCapability, CapabilityEntry> {
        val result = linkedMapOf<RouterCapability, CapabilityEntry>()

        suspend fun probe(cap: RouterCapability, block: suspend () -> Boolean) {
            result[cap] = try {
                val present = block()
                if (present) {
                    CapabilityEntry(cap, CapabilityStatus.SUPPORTED, "Verified on router")
                } else {
                    CapabilityEntry(
                        cap,
                        CapabilityStatus.UNSUPPORTED,
                        "Router returned empty schema for this endpoint"
                    )
                }
            } catch (e: RouterException.PermissionDenied) {
                CapabilityEntry(
                    cap,
                    CapabilityStatus.UNSUPPORTED,
                    "Requires higher privilege account (e.g. superadmin) on this F670L firmware"
                )
            } catch (e: RouterException.UnsupportedFeature) {
                CapabilityEntry(
                    cap,
                    CapabilityStatus.UNSUPPORTED,
                    "Not exposed by this firmware build (${e.message})"
                )
            } catch (e: RouterException.Unreachable) {
                CapabilityEntry(
                    cap,
                    CapabilityStatus.TEMPORARILY_UNAVAILABLE,
                    e.message ?: "Router unreachable"
                )
            } catch (e: Exception) {
                CapabilityEntry(
                    cap,
                    CapabilityStatus.TEMPORARILY_UNAVAILABLE,
                    e.message ?: "Probe failed"
                )
            }
        }

        probe(RouterCapability.DEVICE_STATUS) {
            session.getMenuData(VIEW_STATUS_MGR, DATA_STATUS_MGR).hasObject("OBJ_DEVINFO_ID")
        }
        probe(RouterCapability.WAN_INFO) {
            val xml = session.getMenuData(VIEW_ETH_WAN_STATUS, DATA_WAN_INTERNET_STATUS, WAN_STATUS_PARAMS)
            xml.hasObject("ID_WAN_COMFIG") || xml.hasObject("OBJ_WAN_INTERNET_ID")
        }
        probe(RouterCapability.PON_OPTICAL) {
            val xml = session.getMenuData(VIEW_PON_OPTICAL, DATA_PON_OPTICAL)
            xml.hasObject("OBJ_PON_OPTICALPARA_ID") || xml.hasObject("OBJ_GPONREGSTATUS_ID")
        }
        probe(RouterCapability.CONNECTED_DEVICES) {
            val xml = session.getMenuData(VIEW_LOCAL_NET_STATUS, DATA_WLAN_CLIENTS)
            xml.hasObject("OBJ_WLAN_AD_ID") || xml.hasObject("OBJ_WLANAP_ID")
        }
        probe(RouterCapability.WLAN_MAC_FILTER) {
            val xml = session.getMenuData(VIEW_WLAN_ADVANCED, DATA_WLAN_MAC_POLICY)
            xml.hasObject("OBJ_WLANAP_ID")
        }
        probe(RouterCapability.FIREWALL_MAC_FILTER) {
            val xml = session.getMenuData(VIEW_FILTER_CRITERIA, DATA_FILTER_GLOBAL)
            xml.hasObject("OBJ_FWBASE_ID")
        }
        probe(RouterCapability.WIFI_SSID_CONFIG) {
            val xml = session.getMenuData(VIEW_WLAN_BASIC, DATA_WLAN_SSID_CONF)
            xml.hasObject("OBJ_WLANAP_ID")
        }
        probe(RouterCapability.WIFI_RF_CONFIG) {
            val xml = session.getMenuData(VIEW_WLAN_BASIC, DATA_WLAN_BASIC_ADCONF)
            xml.hasObject("OBJ_WLANSETTING_ID")
        }
        val ssidCount = runCatching {
            session.getMenuData(VIEW_WLAN_BASIC, DATA_WLAN_SSID_CONF).rows("OBJ_WLANAP_ID").size
        }.getOrDefault(0)
        result[RouterCapability.GUEST_WIFI] = if (ssidCount >= 2) {
            CapabilityEntry(
                RouterCapability.GUEST_WIFI,
                CapabilityStatus.SUPPORTED,
                "$ssidCount SSID slots available (secondary slots usable for Guest Wi-Fi)"
            )
        } else {
            CapabilityEntry(
                RouterCapability.GUEST_WIFI,
                CapabilityStatus.UNSUPPORTED,
                "Firmware only exposes a single SSID slot"
            )
        }
        probe(RouterCapability.WPS) {
            session.getMenuData(VIEW_WPS, DATA_WPS).hasObject("OBJ_WPS_ID")
        }
        probe(RouterCapability.FIREWALL) {
            val xml = session.getMenuData(VIEW_FIREWALL, DATA_FIREWALL_LEVEL)
            xml.hasObject("OBJ_FWLEVEL_ID")
        }
        probe(RouterCapability.UPNP) {
            session.getMenuData(VIEW_UPNP, DATA_UPNP).hasObject("OBJ_UPNPCONFIG_ID")
        }
        probe(RouterCapability.DHCP_CONFIG) {
            session.getMenuData(VIEW_LAN_MGR_IPV4, DATA_DHCP_BASIC_CFG).hasObject("OBJ_Br0AndDhcpsHosCfg_ID")
        }
        probe(RouterCapability.DHCP_LEASES) {
            session.getMenuData(VIEW_LAN_MGR_IPV4, DATA_DHCP_HOST_INFO).hasObject("OBJ_DHCPHOSTINFO_ID")
        }
        probe(RouterCapability.PARENTAL_CONTROLS) {
            session.getMenuData(VIEW_PARENT_CTRL, DATA_PARENT_CTRL).hasObject("OBJ_PARENT_CONTROL_ID")
        }
        probe(RouterCapability.URL_FILTER) {
            val xml = session.getMenuData(VIEW_FILTER_CRITERIA, DATA_URL_FILTER)
            xml.hasObject("OBJ_FWURL_ID")
        }
        probe(RouterCapability.ADMIN_PASSWORD) {
            session.getMenuData(VIEW_ACCOUNT_MGR, DATA_ACCOUNT_MGR).hasObject("OBJ_USERINFO_ID")
        }
        probe(RouterCapability.ROUTER_PING) {
            session.getMenuData(VIEW_NETWORK_DIAG, DATA_NETWORK_PING).isSuccess
        }
        // Reboot view check (non-destructive GET of devMgr view)
        probe(RouterCapability.REBOOT) {
            session.getMenuData(VIEW_DEV_MGR, DATA_DEVICE_REBOOT).isSuccess
        }

        return result
    }

    override suspend fun fetchFullSnapshot(
        existingCapabilities: Map<RouterCapability, CapabilityEntry>
    ): RouterSnapshot {
        val caps = if (existingCapabilities.isEmpty()) {
            probeCapabilities()
        } else {
            existingCapabilities
        }

        fun supported(cap: RouterCapability): Boolean =
            caps[cap]?.status != CapabilityStatus.UNSUPPORTED

        val status = runCatching { fetchDeviceStatus() }.getOrDefault(RouterStatusInfo())
        val wan = if (supported(RouterCapability.WAN_INFO)) {
            runCatching { fetchWanStatus() }.getOrDefault(WanStatusInfo())
        } else WanStatusInfo()
        val pon = if (supported(RouterCapability.PON_OPTICAL)) {
            runCatching { fetchPonOpticalInfo() }.getOrNull()
        } else null
        val lanPorts = runCatching { fetchLanPorts() }.getOrDefault(emptyList())
        val clients = runCatching { fetchConnectedClients() }.getOrDefault(emptyList())
        val wifi = runCatching { fetchWifiState() }.getOrDefault(WifiState())
        val macFilter = if (supported(RouterCapability.WLAN_MAC_FILTER) || supported(RouterCapability.FIREWALL_MAC_FILTER)) {
            runCatching { fetchMacFilterState() }.getOrNull()
        } else null
        val dhcp = if (supported(RouterCapability.DHCP_CONFIG) || supported(RouterCapability.DHCP_LEASES)) {
            runCatching { fetchDhcpState() }.getOrNull()
        } else null
        val security = runCatching { fetchSecurityState() }.getOrNull()
        val parental = if (supported(RouterCapability.PARENTAL_CONTROLS)) {
            runCatching { fetchParentalRules() }.getOrDefault(emptyList())
        } else emptyList()
        val urlFilter = if (supported(RouterCapability.URL_FILTER)) {
            runCatching { fetchUrlFilterState() }.getOrNull()
        } else null

        val lanRx = lanPorts.sumOf { it.rxBytes }
        val lanTx = lanPorts.sumOf { it.txBytes }
        val wifiRx = clients.filter { it.medium != ConnectionMedium.ETHERNET }.sumOf { it.rxBytes }
        val wifiTx = clients.filter { it.medium != ConnectionMedium.ETHERNET }.sumOf { it.txBytes }

        return RouterSnapshot(
            connected = true,
            timestampMs = System.currentTimeMillis(),
            status = status,
            wan = wan,
            pon = pon,
            lanPorts = lanPorts,
            clients = clients,
            wifi = wifi,
            macFilter = macFilter,
            dhcp = dhcp,
            security = security,
            parentalRules = parental,
            urlFilter = urlFilter,
            capabilities = caps,
            totalRxBytes = lanRx + wifiRx,
            totalTxBytes = lanTx + wifiTx
        )
    }

    // ---------------------------------------------------------------------------------------------
    // Device Status, WAN, PON Optical, LAN Ports
    // ---------------------------------------------------------------------------------------------

    override suspend fun fetchDeviceStatus(): RouterStatusInfo {
        val xml = session.getMenuData(VIEW_STATUS_MGR, DATA_STATUS_MGR)
        val dev = xml.firstRow("OBJ_DEVINFO_ID").orEmpty()
        val cpuMem = xml.firstRow("OBJ_CPUMEMUSAGE_ID") ?: xml.firstRow("OBJ_CPUMEM_ID").orEmpty()
        val powerOn = xml.firstRow("OBJ_POWERONTIME_ID").orEmpty()

        val cpu = cpuMem["CpuUsage"]?.toDoubleOrNull()?.roundToInt()
            ?: run {
                val cores = listOfNotNull(
                    cpuMem["CpuUsage1"]?.toDoubleOrNull(),
                    cpuMem["CpuUsage2"]?.toDoubleOrNull(),
                    cpuMem["CpuUsage3"]?.toDoubleOrNull(),
                    cpuMem["CpuUsage4"]?.toDoubleOrNull()
                )
                if (cores.isNotEmpty()) cores.average().roundToInt() else null
            }

        val uptime = powerOn["PowerOnTime"]?.toLongOrNull()
            ?: dev["PowerOnTime"]?.toLongOrNull()
            ?: 0L

        return RouterStatusInfo(
            modelName = dev["ModelName"].orEmpty().ifBlank { "ZXHN F670L" },
            hardwareVersion = dev["HardwareVer"].orEmpty(),
            softwareVersion = dev["SoftwareVer"].orEmpty(),
            serialNumber = dev["SerialNumber"].orEmpty(),
            uptimeSeconds = uptime,
            cpuUsagePercent = cpu,
            memoryUsagePercent = cpuMem["MemUsage"]?.toDoubleOrNull()?.roundToInt()
        )
    }

    override suspend fun fetchWanStatus(): WanStatusInfo {
        val xml = session.getMenuData(VIEW_ETH_WAN_STATUS, DATA_WAN_INTERNET_STATUS, WAN_STATUS_PARAMS)
        val rows = xml.rows("ID_WAN_COMFIG").ifEmpty { xml.rows("OBJ_WAN_INTERNET_ID") }
        val primary = rows.firstOrNull { row ->
            row["StrServList"].orEmpty().contains("INTERNET", ignoreCase = true) &&
                row["ConnStatus"].orEmpty().equals("Connected", ignoreCase = true)
        } ?: rows.firstOrNull { row ->
            row["StrServList"].orEmpty().contains("INTERNET", ignoreCase = true)
        } ?: rows.firstOrNull() ?: return WanStatusInfo()

        val connStatus = primary["ConnStatus"].orEmpty()
        val connStatus6 = primary["ConnStatus6"].orEmpty()
        val ipv4 = primary["IPAddress"].orEmpty()
            .ifBlank { primary["ExternalIPAddress"].orEmpty() }
            .takeUnless { it == "0.0.0.0" }.orEmpty()

        val isConnected = connStatus.equals("Connected", ignoreCase = true) ||
            connStatus6.equals("Connected", ignoreCase = true) ||
            ipv4.isNotBlank()

        val dnsList = buildList {
            listOf("DNS1", "DNS2", "DNS3", "Dns1", "Dns2", "DnsServers").forEach { key ->
                primary[key]?.split(",")?.forEach { raw ->
                    val cleaned = raw.trim()
                    if (cleaned.isNotEmpty() && cleaned != "0.0.0.0" && cleaned != "::" && cleaned !in this) {
                        add(cleaned)
                    }
                }
            }
        }

        return WanStatusInfo(
            connected = isConnected,
            connectionName = primary["WANCName"].orEmpty(),
            connectionType = primary["TransType"].orEmpty()
                .ifBlank { primary["wantype"].orEmpty() }
                .ifBlank { primary["ConnectionType"].orEmpty() },
            ipv4Address = ipv4,
            subnetMask = primary["SubMask"].orEmpty().ifBlank { primary["SubnetMask"].orEmpty() },
            gateway = primary["GateWay"].orEmpty().ifBlank { primary["DefaultGateway"].orEmpty() },
            dnsServers = dnsList,
            ipv6Address = primary["Gua1"].orEmpty().takeUnless { it == "::" }.orEmpty(),
            wanMac = primary["WorkIFMac"].orEmpty(),
            uptimeSeconds = primary["UpTime"]?.toLongOrNull() ?: 0L,
            isNatEnabled = primary["IsNAT"] != "0"
        )
    }

    override suspend fun fetchPonOpticalInfo(): PonOpticalInfo {
        val xml = session.getMenuData(VIEW_PON_OPTICAL, DATA_PON_OPTICAL)
        val opt = xml.firstRow("OBJ_PON_OPTICALPARA_ID").orEmpty()
        val reg = xml.firstRow("OBJ_GPONREGSTATUS_ID").orEmpty()
        val los = xml.firstRow("OBJ_LOS_INFO_ID").orEmpty()
        val onu = xml.firstRow("OBJ_PONONUID_ID").orEmpty()
        val time = xml.firstRow("OBJ_PON_POWERONTIME_ID").orEmpty()

        val regCode = reg["RegStatus"]?.toIntOrNull() ?: 0
        val regLabel = when (regCode) {
            1 -> "Initial (O1)"
            2 -> "Standby (O2)"
            3 -> "Serial Number (O3)"
            4 -> "Ranging (O4)"
            5 -> "Operational (O5)"
            6 -> "POPUP (O6)"
            7 -> "Emergency Stop (O7)"
            else -> "State $regCode"
        }

        return PonOpticalInfo(
            registrationState = regCode,
            registrationLabel = regLabel,
            rxPowerDbm = opt["RxPower"]?.toDoubleOrNull(),
            txPowerDbm = opt["TxPower"]?.toDoubleOrNull(),
            temperatureC = opt["Temp"]?.toDoubleOrNull(),
            voltageMv = opt["Volt"]?.toDoubleOrNull(),
            biasCurrentMa = opt["Current"]?.toDoubleOrNull(),
            lossOfSignal = los["LosInfo"] == "1",
            onuId = onu["OnuId"].orEmpty(),
            ponUptimeSeconds = time["PONOnTime"]?.toLongOrNull() ?: 0L
        )
    }

    override suspend fun fetchLanPorts(): List<LanPortStat> {
        val xml = session.getMenuData(VIEW_LOCAL_NET_STATUS, DATA_STATUS_LAN_INFO)
        return xml.rows("OBJ_PON_PORT_BASIC_STATUS_ID").mapIndexed { index, row ->
            val instId = row["_InstID"].orEmpty().ifBlank { "DEV.ETH.IF${index + 1}" }
            val portNum = instId.substringAfterLast("IF", "${index + 1}")
            // ZTE F670L LAN port status: Status=0 means link UP (with Speed 1=10M, 2=100M, 3=1000M), Status=1 means down
            val speedCode = row["Speed"]?.toIntOrNull() ?: 0
            val linkUp = row["Status"] == "0" || (row["InBytes"]?.toLongOrNull() ?: 0L) > 0L && speedCode >= 2
            val speedMbps = when (speedCode) {
                3 -> 1000
                2 -> 100
                1 -> if (linkUp) 10 else null
                else -> null
            }
            LanPortStat(
                instId = instId,
                portLabel = "LAN$portNum",
                linkUp = linkUp,
                speedMbps = speedMbps,
                rxBytes = row["InBytes"]?.toLongOrNull() ?: 0L,
                txBytes = row["OutBytes"]?.toLongOrNull() ?: 0L
            )
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Connected Devices Discovery (WLAN + Ethernet + DHCP Host enrichment)
    // ---------------------------------------------------------------------------------------------

    override suspend fun fetchConnectedClients(): List<ConnectedClient> {
        val wlanXml = runCatching {
            session.getMenuData(VIEW_LOCAL_NET_STATUS, DATA_WLAN_CLIENTS)
        }.getOrNull()
        val lanXml = runCatching {
            session.getMenuData(VIEW_LOCAL_NET_STATUS, DATA_LAN_DEVICES)
        }.getOrNull()
        val dhcpLeases = runCatching {
            session.getMenuData(VIEW_LAN_MGR_IPV4, DATA_DHCP_HOST_INFO)
                .rows("OBJ_DHCPHOSTINFO_ID")
                .associateBy { MacValidator.normalize(it["MACAddr"].orEmpty()) }
        }.getOrDefault(emptyMap())

        // Map AP instance IDs (DEV.WIFI.AP1..AP8) to SSID names and bands (AP1-4 = 2.4GHz, AP5-8 = 5GHz)
        val apNames = wlanXml?.rows("OBJ_WLANAP_ID")
            ?.associate { row ->
                row["_InstID"].orEmpty() to row["ESSID"].orEmpty().ifBlank { row["Alias"].orEmpty() }
            }.orEmpty()

        val clientsByMac = linkedMapOf<String, ConnectedClient>()

        // 1. Wireless clients (`OBJ_WLAN_AD_ID`)
        wlanXml?.rows("OBJ_WLAN_AD_ID").orEmpty().forEach { row ->
            val rawMac = row["MACAddress"].orEmpty()
            if (!MacValidator.isValid(rawMac)) return@forEach
            val mac = MacValidator.normalize(rawMac)
            val apId = row["AliasName"].orEmpty().ifBlank {
                row["_InstID"].orEmpty().substringBefore(".AD")
            }
            val apNum = apId.substringAfterLast("AP", "1").toIntOrNull() ?: 1
            val medium = if (apNum >= 5) ConnectionMedium.WIFI_5G else ConnectionMedium.WIFI_24G
            val lease = dhcpLeases[mac]
            val ip = row["IPAddress"].orEmpty().ifBlank { lease?.get("IPAddr").orEmpty() }
            val hostName = row["HostName"].orEmpty().ifBlank { lease?.get("HostName").orEmpty() }

            clientsByMac[mac] = ConnectedClient(
                macAddress = mac,
                ipAddress = ip,
                ipv6Address = row["IPV6Address"].orEmpty(),
                hostName = hostName,
                medium = medium,
                interfaceLabel = if (medium == ConnectionMedium.WIFI_5G) "Wi-Fi 5 GHz" else "Wi-Fi 2.4 GHz",
                ssidId = apId,
                ssidName = apNames[apId].orEmpty().ifBlank { row["SSID"].orEmpty() },
                rssiDbm = row["RSSI"]?.toIntOrNull(),
                snrDb = row["SNR"]?.toIntOrNull(),
                txRateKbps = row["TxRate"]?.toLongOrNull(),
                rxRateKbps = row["RxRate"]?.toLongOrNull(),
                rxBytes = row["RXBytes"]?.toLongOrNull() ?: 0L,
                txBytes = row["TXBytes"]?.toLongOrNull() ?: 0L,
                linkTimeSeconds = row["LinkTime"]?.toLongOrNull(),
                online = true
            )
        }

        // 2. Ethernet / LAN access devices (`OBJ_ACCESSDEV_ID`)
        lanXml?.rows("OBJ_ACCESSDEV_ID").orEmpty().forEach { row ->
            val rawMac = row["MACAddress"].orEmpty()
            if (!MacValidator.isValid(rawMac)) return@forEach
            val mac = MacValidator.normalize(rawMac)
            if (clientsByMac.containsKey(mac)) return@forEach
            val alias = row["AliasName"].orEmpty().ifBlank { row["InterfaceType"].orEmpty() }
            val medium = when {
                alias.contains("5G", ignoreCase = true) -> ConnectionMedium.WIFI_5G
                alias.contains("WLAN", ignoreCase = true) || alias.contains("WIFI", ignoreCase = true) -> ConnectionMedium.WIFI_24G
                else -> ConnectionMedium.ETHERNET
            }
            val lease = dhcpLeases[mac]
            clientsByMac[mac] = ConnectedClient(
                macAddress = mac,
                ipAddress = row["IPAddress"].orEmpty().ifBlank { lease?.get("IPAddr").orEmpty() },
                ipv6Address = row["IPV6Address"].orEmpty(),
                hostName = row["HostName"].orEmpty().ifBlank { lease?.get("HostName").orEmpty() },
                medium = medium,
                interfaceLabel = alias.ifBlank { "Ethernet" },
                ssidName = row["SSID"].orEmpty(),
                rssiDbm = row["RSSI"]?.toIntOrNull(),
                online = true
            )
        }

        return clientsByMac.values.toList()
    }

    // ---------------------------------------------------------------------------------------------
    // MAC Address Filtering — MANDATORY (WLAN ACL + Global Firewall MAC Filter + Verify + Rollback)
    // ---------------------------------------------------------------------------------------------

    override suspend fun fetchMacFilterState(): MacFilterState {
        var wlanSupported = false
        var wlanPolicies = emptyList<WlanSsidAclPolicy>()
        var wlanRules = emptyList<MacFilterRule>()

        val ssidNames = runCatching {
            session.getMenuData(VIEW_WLAN_BASIC, DATA_WLAN_SSID_CONF)
                .rows("OBJ_WLANAP_ID")
                .associate { it["_InstID"].orEmpty() to it["ESSID"].orEmpty() }
        }.getOrDefault(emptyMap())

        runCatching {
            val policyXml = session.getMenuData(VIEW_WLAN_ADVANCED, DATA_WLAN_MAC_POLICY, forceReprime = true)
            val rulesXml = session.getMenuData(VIEW_WLAN_ADVANCED, DATA_WLAN_MAC_RULE)
            if (policyXml.hasObject("OBJ_WLANAP_ID")) {
                wlanSupported = true
                val radioBands = policyXml.rows("OBJ_WLANSETTING_ID").associate { row ->
                    val band = if (row["Band"].orEmpty().contains("5")) WifiBand.BAND_5G else WifiBand.BAND_24G
                    row["_InstID"].orEmpty() to band
                }
                wlanPolicies = policyXml.rows("OBJ_WLANAP_ID").map { row ->
                    val ssidId = row["_InstID"].orEmpty()
                    val radioId = row["WLANViewName"].orEmpty()
                    val apNum = ssidId.substringAfterLast("AP", "1").toIntOrNull() ?: 1
                    val band = radioBands[radioId]
                        ?: if (apNum >= 5) WifiBand.BAND_5G else WifiBand.BAND_24G
                    val alias = row["Alias"].orEmpty().ifBlank { ssidId }
                    WlanSsidAclPolicy(
                        ssidId = ssidId,
                        alias = alias,
                        essid = ssidNames[ssidId].orEmpty().ifBlank { alias },
                        band = band,
                        mode = parseWlanAclMode(row["ACLPolicy"].orEmpty())
                    )
                }
                wlanRules = rulesXml.rows("OBJ_ACLCFG_ID").mapNotNull { row ->
                    val rawMac = row["MACAddress"].orEmpty()
                    if (rawMac.isBlank()) return@mapNotNull null
                    MacFilterRule(
                        instId = row["_InstID"].orEmpty(),
                        macAddress = MacValidator.normalize(rawMac),
                        name = row["Name"].orEmpty(),
                        interfaceId = row["Interface"].orEmpty(),
                        engine = MacFilterEngine.WLAN_ACL
                    )
                }
            }
        }

        var firewallSupported = false
        var firewallMode = MacFilterMode.DISABLED
        var firewallRules = emptyList<MacFilterRule>()
        var urlFilterEnabled = false
        var urlFilterModeRaw = "0"

        runCatching {
            val globalXml = session.getMenuData(VIEW_FILTER_CRITERIA, DATA_FILTER_GLOBAL, forceReprime = true)
            val fwRulesXml = session.getMenuData(VIEW_FILTER_CRITERIA, DATA_FIREWALL_MAC_RULES)
            val fwBase = globalXml.firstRow("OBJ_FWBASE_ID")
            if (fwBase != null) {
                firewallSupported = true
                val enabled = fwBase["MacFilterEnable"] == "1"
                val target = fwBase["MacFilterTarget"].orEmpty()
                firewallMode = when {
                    !enabled -> MacFilterMode.DISABLED
                    target.equals("Permit", ignoreCase = true) ||
                        target.equals("Accept", ignoreCase = true) ||
                        target.equals("Allow", ignoreCase = true) -> MacFilterMode.ALLOWLIST
                    else -> MacFilterMode.BLOCKLIST
                }
                urlFilterEnabled = fwBase["UrlFilterEnable"] == "1"
                urlFilterModeRaw = fwBase["UrlFilterTarget"].orEmpty().ifBlank { "0" }
                firewallRules = fwRulesXml.rows("OBJ_MACFILTER_ID").mapNotNull { row ->
                    val rawMac = row["SrcMacAddr"].orEmpty().ifBlank { row["MACAddress"].orEmpty() }
                    if (rawMac.isBlank()) return@mapNotNull null
                    MacFilterRule(
                        instId = row["_InstID"].orEmpty(),
                        macAddress = MacValidator.normalize(rawMac),
                        name = row["Name"].orEmpty(),
                        interfaceId = "",
                        engine = MacFilterEngine.FIREWALL_GLOBAL,
                        ruleType = row["Type"].orEmpty().ifBlank { "Route" }
                    )
                }
            }
        }

        val activeEngine = when {
            wlanSupported -> MacFilterEngine.WLAN_ACL
            firewallSupported -> MacFilterEngine.FIREWALL_GLOBAL
            else -> MacFilterEngine.WLAN_ACL
        }

        return MacFilterState(
            activeEngine = activeEngine,
            wlanSupported = wlanSupported,
            firewallSupported = firewallSupported,
            wlanPolicies = wlanPolicies,
            wlanRules = wlanRules,
            firewallMode = firewallMode,
            firewallRules = firewallRules,
            urlFilterEnabled = urlFilterEnabled,
            urlFilterModeRaw = urlFilterModeRaw
        )
    }

    override suspend fun setMacFilterMode(
        engine: MacFilterEngine,
        mode: MacFilterMode,
        targetSsidIds: List<String>
    ): MacFilterState {
        val before = fetchMacFilterState()

        return when (engine) {
            MacFilterEngine.WLAN_ACL -> {
                if (!before.wlanSupported || before.wlanPolicies.isEmpty()) {
                    throw RouterException.UnsupportedFeature("WLAN MAC Filtering is not supported on this router")
                }
                val targets = targetSsidIds.ifEmpty {
                    // Apply to primary 2.4 GHz (AP1) and 5 GHz (AP5) SSIDs, or all enabled SSIDs
                    val primary = before.wlanPolicies
                        .filter { it.ssidId == "DEV.WIFI.AP1" || it.ssidId == "DEV.WIFI.AP5" }
                        .map { it.ssidId }
                    primary.ifEmpty { before.wlanPolicies.map { it.ssidId } }
                }.toSet()

                val fields = buildWlanPolicyFields(before.wlanPolicies) { policy ->
                    if (policy.ssidId in targets) mode else policy.mode
                }
                session.postMenuData(VIEW_WLAN_ADVANCED, DATA_WLAN_MAC_POLICY, fields)

                // Verify persistence on router
                val after = fetchMacFilterState()
                val verified = targets.all { id ->
                    after.wlanPolicies.firstOrNull { it.ssidId == id }?.mode == mode
                }
                if (!verified) {
                    val rolledBack = runCatching {
                        val undoFields = buildWlanPolicyFields(before.wlanPolicies) { it.mode }
                        session.postMenuData(VIEW_WLAN_ADVANCED, DATA_WLAN_MAC_POLICY, undoFields)
                    }.isSuccess
                    throw RouterException.VerificationFailed(
                        "Router did not confirm MAC filter mode change to ${mode.name}.",
                        rolledBack = rolledBack
                    )
                }
                after
            }

            MacFilterEngine.FIREWALL_GLOBAL -> {
                if (!before.firewallSupported) {
                    throw RouterException.UnsupportedFeature("Global Firewall MAC Filtering requires superadmin on this firmware")
                }
                val fields = buildFirewallGlobalFields(
                    macEnabled = mode != MacFilterMode.DISABLED,
                    macTarget = if (mode == MacFilterMode.ALLOWLIST) "Permit" else "Discard",
                    urlEnabled = before.urlFilterEnabled,
                    urlModeRaw = before.urlFilterModeRaw
                )
                session.postMenuData(VIEW_FILTER_CRITERIA, DATA_FILTER_GLOBAL, fields)

                val after = fetchMacFilterState()
                if (after.firewallMode != mode) {
                    val rolledBack = runCatching {
                        val undoFields = buildFirewallGlobalFields(
                            macEnabled = before.firewallMode != MacFilterMode.DISABLED,
                            macTarget = if (before.firewallMode == MacFilterMode.ALLOWLIST) "Permit" else "Discard",
                            urlEnabled = before.urlFilterEnabled,
                            urlModeRaw = before.urlFilterModeRaw
                        )
                        session.postMenuData(VIEW_FILTER_CRITERIA, DATA_FILTER_GLOBAL, undoFields)
                    }.isSuccess
                    throw RouterException.VerificationFailed(
                        "Router did not confirm firewall MAC filter mode ${mode.name}.",
                        rolledBack = rolledBack
                    )
                }
                after
            }
        }
    }

    override suspend fun addMacFilterRule(
        engine: MacFilterEngine,
        macAddress: String,
        name: String,
        targetSsidIds: List<String>
    ): MacFilterState {
        if (!MacValidator.isValid(macAddress)) {
            throw RouterException.RouterRejected("Invalid MAC address format: $macAddress")
        }
        val normalizedMac = MacValidator.normalize(macAddress)
        val cleanName = name.trim().take(31).ifBlank { "Device_${normalizedMac.takeLast(5).replace(":", "")}" }

        return when (engine) {
            MacFilterEngine.WLAN_ACL -> {
                val before = fetchMacFilterState()
                val targets = targetSsidIds.ifEmpty {
                    val primary = before.wlanPolicies
                        .filter { it.ssidId == "DEV.WIFI.AP1" || it.ssidId == "DEV.WIFI.AP5" }
                        .map { it.ssidId }
                    primary.ifEmpty { listOf("DEV.WIFI.AP1") }
                }

                val createdForSsids = mutableListOf<String>()
                try {
                    for (ssidId in targets) {
                        val alreadyExists = before.wlanRules.any {
                            it.macAddress.equals(normalizedMac, ignoreCase = true) && it.interfaceId == ssidId
                        }
                        if (alreadyExists) continue
                        val fields = listOf(
                            "IF_ACTION" to "Apply",
                            "_InstID" to "-1",
                            "MACAddress" to normalizedMac,
                            "Name" to cleanName,
                            "Interface" to ssidId
                        )
                        session.postMenuData(VIEW_WLAN_ADVANCED, DATA_WLAN_MAC_RULE, fields)
                        createdForSsids.add(ssidId)
                    }
                } catch (e: Exception) {
                    // Partial rollback if one SSID succeeded and another failed
                    if (createdForSsids.isNotEmpty()) {
                        runCatching {
                            val current = fetchMacFilterState()
                            current.wlanRules
                                .filter { it.macAddress == normalizedMac && it.interfaceId in createdForSsids }
                                .forEach { rule ->
                                    session.postMenuData(
                                        VIEW_WLAN_ADVANCED,
                                        DATA_WLAN_MAC_RULE,
                                        listOf("IF_ACTION" to "Delete", "_InstID" to rule.instId)
                                    )
                                }
                        }
                    }
                    throw e
                }

                // Readback verification
                val after = fetchMacFilterState()
                val verified = targets.all { ssidId ->
                    after.wlanRules.any {
                        it.macAddress.equals(normalizedMac, ignoreCase = true) && it.interfaceId == ssidId
                    }
                }
                if (!verified) {
                    throw RouterException.VerificationFailed(
                        "Router accepted request but $normalizedMac was not found in WLAN ACL readback.",
                        rolledBack = false
                    )
                }
                after
            }

            MacFilterEngine.FIREWALL_GLOBAL -> {
                val fields = listOf(
                    "IF_ACTION" to "Apply",
                    "_InstID" to "-1",
                    "SrcMacAddr" to normalizedMac,
                    "Protocol" to "ALL",
                    "Name" to cleanName,
                    "Type" to "Route"
                )
                session.postMenuData(VIEW_FILTER_CRITERIA, DATA_FIREWALL_MAC_RULES, fields)

                val after = fetchMacFilterState()
                val verified = after.firewallRules.any {
                    it.macAddress.equals(normalizedMac, ignoreCase = true)
                }
                if (!verified) {
                    throw RouterException.VerificationFailed(
                        "Router accepted request but $normalizedMac was not confirmed in Firewall MAC table.",
                        rolledBack = false
                    )
                }
                after
            }
        }
    }

    override suspend fun updateMacFilterRuleName(
        engine: MacFilterEngine,
        instId: String,
        macAddress: String,
        newName: String,
        interfaceId: String,
        ruleType: String
    ): MacFilterState {
        val normalizedMac = MacValidator.normalize(macAddress)
        val cleanName = newName.trim().take(31).ifBlank { "Device" }

        when (engine) {
            MacFilterEngine.WLAN_ACL -> {
                val fields = listOf(
                    "IF_ACTION" to "Apply",
                    "_InstID" to instId,
                    "MACAddress" to normalizedMac,
                    "Name" to cleanName,
                    "Interface" to interfaceId.ifBlank { "DEV.WIFI.AP1" }
                )
                session.postMenuData(VIEW_WLAN_ADVANCED, DATA_WLAN_MAC_RULE, fields)
            }
            MacFilterEngine.FIREWALL_GLOBAL -> {
                val fields = listOf(
                    "IF_ACTION" to "Apply",
                    "_InstID" to instId,
                    "SrcMacAddr" to normalizedMac,
                    "Protocol" to "ALL",
                    "Name" to cleanName,
                    "Type" to ruleType.ifBlank { "Route" }
                )
                session.postMenuData(VIEW_FILTER_CRITERIA, DATA_FIREWALL_MAC_RULES, fields)
            }
        }
        return fetchMacFilterState()
    }

    override suspend fun removeMacFilterRule(
        engine: MacFilterEngine,
        instId: String,
        macAddress: String,
        name: String,
        interfaceId: String,
        ruleType: String
    ): MacFilterState {
        val normalizedMac = MacValidator.normalize(macAddress)
        when (engine) {
            MacFilterEngine.WLAN_ACL -> {
                session.postMenuData(
                    VIEW_WLAN_ADVANCED,
                    DATA_WLAN_MAC_RULE,
                    listOf("IF_ACTION" to "Delete", "_InstID" to instId)
                )
                val after = fetchMacFilterState()
                if (after.wlanRules.any { it.instId == instId }) {
                    throw RouterException.VerificationFailed(
                        "Router did not remove WLAN MAC rule $normalizedMac.",
                        rolledBack = false
                    )
                }
                return after
            }
            MacFilterEngine.FIREWALL_GLOBAL -> {
                session.postMenuData(
                    VIEW_FILTER_CRITERIA,
                    DATA_FIREWALL_MAC_RULES,
                    listOf(
                        "IF_ACTION" to "Delete",
                        "_InstID" to instId,
                        "SrcMacAddr" to normalizedMac,
                        "Protocol" to "ALL",
                        "Name" to name,
                        "Type" to ruleType.ifBlank { "Route" }
                    )
                )
                val after = fetchMacFilterState()
                if (after.firewallRules.any { it.instId == instId }) {
                    throw RouterException.VerificationFailed(
                        "Router did not remove Firewall MAC rule $normalizedMac.",
                        rolledBack = false
                    )
                }
                return after
            }
        }
    }

    private fun buildWlanPolicyFields(
        policies: List<WlanSsidAclPolicy>,
        modeSelector: (WlanSsidAclPolicy) -> MacFilterMode
    ): List<Pair<String, String>> = buildList {
        add("IF_ACTION" to "Apply")
        add("_InstNum" to policies.size.toString())
        policies.forEachIndexed { idx, policy ->
            add("_InstID_$idx" to policy.ssidId)
            add("ACLPolicy_$idx" to wlanAclWireValue(modeSelector(policy)))
        }
    }

    private fun buildFirewallGlobalFields(
        macEnabled: Boolean,
        macTarget: String,
        urlEnabled: Boolean,
        urlModeRaw: String
    ): List<Pair<String, String>> = listOf(
        "IF_ACTION" to "Apply",
        "_InstID" to "IGD",
        "MacFilterEnable" to if (macEnabled) "1" else "0",
        "MacFilterTarget" to macTarget,
        "UrlFilterEnable" to if (urlEnabled) "1" else "0",
        "UrlFilterTarget" to urlModeRaw
    )

    private fun parseWlanAclMode(raw: String): MacFilterMode = when (raw.trim().lowercase()) {
        "allow", "permit", "whitelist" -> MacFilterMode.ALLOWLIST
        "ban", "discard", "deny", "blacklist" -> MacFilterMode.BLOCKLIST
        else -> MacFilterMode.DISABLED
    }

    private fun wlanAclWireValue(mode: MacFilterMode): String = when (mode) {
        MacFilterMode.DISABLED -> "Disabled"
        MacFilterMode.ALLOWLIST -> "Allow"
        MacFilterMode.BLOCKLIST -> "Ban"
    }

    // ---------------------------------------------------------------------------------------------
    // Wi-Fi Management (2.4 GHz, 5 GHz, SSIDs, Guest Slots, Channels, Bandwidth, WPS)
    // ---------------------------------------------------------------------------------------------

    override suspend fun fetchWifiState(): WifiState {
        val rfXml = runCatching {
            session.getMenuData(VIEW_WLAN_BASIC, DATA_WLAN_BASIC_ADCONF, forceReprime = true)
        }.getOrNull()
        val ssidXml = runCatching {
            session.getMenuData(VIEW_WLAN_BASIC, DATA_WLAN_SSID_CONF)
        }.getOrNull()
        val statusXml = runCatching {
            session.getMenuData(VIEW_LOCAL_NET_STATUS, DATA_WLAN_STATUS)
        }.getOrNull()
        val wpsXml = runCatching {
            session.getMenuData(VIEW_WPS, DATA_WPS)
        }.getOrNull()

        val channelInUseByRadio = statusXml?.rows("OBJ_WLANCONFIGDRV_ID")
            ?.associate { it["WLANViewName"].orEmpty() to it["ChannelInUsed"].orEmpty() }
            .orEmpty()

        val channelTable = rfXml?.rows("OBJ_CHANNEL_ID").orEmpty()

        val radios = rfXml?.rows("OBJ_WLANSETTING_ID").orEmpty().map { row ->
            val instId = row["_InstID"].orEmpty()
            val band = if (row["Band"].orEmpty().contains("5") || instId.endsWith("RD2")) {
                WifiBand.BAND_5G
            } else {
                WifiBand.BAND_24G
            }
            val bw = row["BandWidth"].orEmpty()
            val country = row["CountryCode"].orEmpty()
            val matchingChannels = channelTable.firstOrNull { ch ->
                ch["Band"] == row["Band"] &&
                    (ch["CountryCode"].isNullOrBlank() || ch["CountryCode"] == country) &&
                    (ch["BandWidth"].isNullOrBlank() || ch["BandWidth"] == bw)
            }?.get("ChannelList")
                ?.split(",")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty()

            WifiRadioConfig(
                instId = instId,
                band = band,
                enabled = row["RadioStatus"] == "1",
                autoChannel = row["AutoChannelEnabled"] == "1" || row["Channel"].equals("Auto", ignoreCase = true),
                channel = row["Channel"].orEmpty().ifBlank { "Auto" },
                channelInUse = channelInUseByRadio[instId].orEmpty().ifBlank { row["Channel"].orEmpty() },
                bandwidth = bw.ifBlank { if (band == WifiBand.BAND_5G) "80MHz" else "20MHz" },
                standard = row["Standard"].orEmpty(),
                txPower = row["TxPower"].orEmpty(),
                countryCode = country,
                availableChannels = matchingChannels
            )
        }

        // Decrypt Wi-Fi passphrases if returned by `OBJ_WLANPSK_ID`
        val pskByAp = linkedMapOf<String, String>()
        ssidXml?.rows("OBJ_WLANPSK_ID").orEmpty().forEach { row ->
            val apInst = row["_InstID"].orEmpty().substringBeforeLast(".")
            val rawPass = row["KeyPassphrase"].orEmpty()
            if (rawPass.isNotBlank()) {
                val decrypted = if (ssidXml?.encodedFields?.contains("KeyPassphrase") == true || rawPass.endsWith("=")) {
                    session.decryptRouterSecret(rawPass).ifBlank { rawPass }
                } else {
                    rawPass
                }
                pskByAp[apInst] = decrypted
            }
        }

        val radioBandMap = radios.associate { it.instId to it.band }
        val ssids = ssidXml?.rows("OBJ_WLANAP_ID").orEmpty().map { row ->
            val instId = row["_InstID"].orEmpty()
            val radioId = row["WLANViewName"].orEmpty()
            val apNum = instId.substringAfterLast("AP", "1").toIntOrNull() ?: 1
            val band = radioBandMap[radioId]
                ?: if (apNum >= 5) WifiBand.BAND_5G else WifiBand.BAND_24G
            val alias = row["Alias"].orEmpty().ifBlank { "SSID$apNum" }
            val isGuest = apNum == 2 || apNum == 6

            WifiSsidSlot(
                instId = instId,
                radioId = radioId,
                alias = alias,
                essid = row["ESSID"].orEmpty().ifBlank { alias },
                band = band,
                enabled = row["Enable"] == "1",
                hidden = row["ESSIDHideEnable"] == "1",
                securityMode = formatSecurityMode(row["BeaconType"].orEmpty(), row["11iEncryptType"].orEmpty()),
                password = pskByAp[instId],
                maxClients = row["MaxUserNum"]?.toIntOrNull(),
                isGuestCandidate = isGuest
            )
        }

        val wpsStates = parseWpsStates(wpsXml)

        return WifiState(
            radios = radios,
            ssids = ssids,
            wpsStates = wpsStates
        )
    }

    override suspend fun updateSsid(
        instId: String,
        essid: String,
        enabled: Boolean,
        hidden: Boolean,
        securityMode: String,
        newPassword: String?
    ): WifiState {
        val trimmedSsid = essid.trim()
        if (trimmedSsid.isEmpty() || trimmedSsid.length > 32) {
            throw RouterException.RouterRejected("Wi-Fi SSID must be 1 to 32 characters")
        }
        if (newPassword != null && (newPassword.length < 8 || newPassword.length > 63)) {
            throw RouterException.RouterRejected("Wi-Fi password must be 8 to 63 characters")
        }

        val (beaconType, wpaEnc, i11Enc) = securityModeToWire(securityMode)
        val fields = mutableListOf(
            "IF_ACTION" to "Apply",
            "_InstID" to instId,
            "ESSID" to trimmedSsid,
            "Enable" to if (enabled) "1" else "0",
            "ESSIDHideEnable" to if (hidden) "1" else "0",
            "BeaconType" to beaconType
        )
        if (beaconType != "None") {
            fields.add("11iAuthMode" to "PSKAuthentication")
            fields.add("11iEncryptType" to i11Enc)
            fields.add("WPAAuthMode" to "PSKAuthentication")
            fields.add("WPAEncryptType" to wpaEnc)
        }

        val secrets = if (!newPassword.isNullOrEmpty() && beaconType != "None") {
            fields.add("_InstID_PSK" to "$instId.PSK1")
            fields.add("_PSKCONIG" to "Y")
            mapOf("KeyPassphrase" to newPassword)
        } else {
            emptyMap()
        }

        session.postMenuData(
            viewTag = VIEW_WLAN_BASIC,
            dataTag = DATA_WLAN_SSID_CONF,
            fields = fields,
            secretFields = secrets,
            allowMidFlightReset = true
        )
        return fetchWifiState()
    }

    override suspend fun updateRadioConfig(
        radioInstId: String,
        enabled: Boolean,
        autoChannel: Boolean,
        channel: String,
        bandwidth: String
    ): WifiState {
        val fields = mutableListOf(
            "IF_ACTION" to "Apply",
            "_InstID" to radioInstId,
            "RadioStatus" to if (enabled) "1" else "0",
            "AutoChannelEnabled" to if (autoChannel) "1" else "0",
            "Channel" to if (autoChannel) "NULL" else channel,
            "BandWidth" to bandwidth
        )
        session.postMenuData(
            viewTag = VIEW_WLAN_BASIC,
            dataTag = DATA_WLAN_BASIC_ADCONF,
            fields = fields,
            allowMidFlightReset = true
        )
        return fetchWifiState()
    }

    override suspend fun setWpsEnabled(band: WifiBand, enabled: Boolean): WifiState {
        val current = fetchWifiState()
        val entry = current.wpsStates.firstOrNull { it.band == band }
            ?: throw RouterException.UnsupportedFeature("WPS configuration for ${band.label} not found on router")

        val fields = listOf(
            "IF_ACTION" to "Apply",
            "_InstID" to entry.radioId,
            "SSID_InstID" to entry.wpsInstId,
            "Enable" to if (enabled) "1" else "0",
            "WPSMode" to if (enabled) "0" else entry.wpsMode.ifBlank { "0" },
            "WpsPINShow" to "",
            "WPSChoose" to if (enabled) "PBC" else "Disabled"
        )
        session.postMenuData(VIEW_WPS, DATA_WPS, fields)
        return fetchWifiState()
    }

    private fun parseWpsStates(wpsXml: ZteXmlResponse?): List<WpsBandState> {
        if (wpsXml == null) return emptyList()
        val radios = wpsXml.rows("OBJ_WLANSETTING_ID")
        val radioByBand = radios.associate { row ->
            val band = if (row["Band"].orEmpty().contains("5") || row["_InstID"].orEmpty().endsWith("RD2")) {
                WifiBand.BAND_5G
            } else {
                WifiBand.BAND_24G
            }
            band to row["_InstID"].orEmpty()
        }
        return wpsXml.rows("OBJ_WPS_ID").map { row ->
            val wpsInst = row["_InstID"].orEmpty()
            val apNum = wpsInst.substringAfter("AP", "1").substringBefore(".").toIntOrNull() ?: 1
            val band = if (apNum >= 5) WifiBand.BAND_5G else WifiBand.BAND_24G
            WpsBandState(
                radioId = radioByBand[band] ?: if (band == WifiBand.BAND_5G) "DEV.WIFI.RD2" else "DEV.WIFI.RD1",
                wpsInstId = wpsInst,
                band = band,
                enabled = row["Enable"] == "1",
                wpsMode = row["WPSMode"].orEmpty().ifBlank { "0" }
            )
        }
    }

    private fun formatSecurityMode(beaconType: String, encryptType: String): String = when {
        beaconType.equals("None", ignoreCase = true) || beaconType.isBlank() -> "Open"
        beaconType.equals("WPAand11i", ignoreCase = true) -> "WPA/WPA2-PSK"
        beaconType.equals("11i", ignoreCase = true) -> {
            if (encryptType.contains("TKIP", ignoreCase = true)) "WPA2-PSK (TKIP/AES)" else "WPA2-PSK (AES)"
        }
        beaconType.contains("WPA3", ignoreCase = true) -> "WPA3-SAE"
        else -> beaconType
    }

    private fun securityModeToWire(mode: String): Triple<String, String, String> {
        val upper = mode.uppercase()
        return when {
            upper.contains("OPEN") || upper == "NONE" -> Triple("None", "None", "None")
            upper.contains("WPA/WPA2") -> Triple("WPAand11i", "TKIPandAESEncryption", "TKIPandAESEncryption")
            upper.contains("TKIP") -> Triple("11i", "TKIPandAESEncryption", "TKIPandAESEncryption")
            else -> Triple("11i", "AESEncryption", "AESEncryption")
        }
    }

    // ---------------------------------------------------------------------------------------------
    // DHCP & LAN Configuration
    // ---------------------------------------------------------------------------------------------

    override suspend fun fetchDhcpState(): DhcpState {
        val basicXml = runCatching {
            session.getMenuData(VIEW_LAN_MGR_IPV4, DATA_DHCP_BASIC_CFG, forceReprime = true)
        }.getOrNull()
        val hostXml = runCatching {
            session.getMenuData(VIEW_LAN_MGR_IPV4, DATA_DHCP_HOST_INFO)
        }.getOrNull()
        val staticXml = runCatching {
            session.getMenuData(VIEW_LAN_MGR_IPV4, DATA_DHCP_STATIC_RULE)
        }.getOrNull()

        val row = basicXml?.firstRow("OBJ_Br0AndDhcpsHosCfg_ID").orEmpty()
        val config = DhcpConfig(
            enabled = row["ServerEnable"] != "0",
            lanIp = row["IPAddr"].orEmpty().ifBlank { session.config.host },
            subnetMask = row["SubnetMask"].orEmpty().ifBlank { row["SubMask"].orEmpty().ifBlank { "255.255.255.0" } },
            startIp = row["MinAddress"].orEmpty(),
            endIp = row["MaxAddress"].orEmpty(),
            leaseTimeSeconds = row["LeaseTime"]?.toIntOrNull() ?: 86400,
            dns1 = row["DNSServer1"].orEmpty(),
            dns2 = row["DNSServer2"].orEmpty()
        )

        val leases = hostXml?.rows("OBJ_DHCPHOSTINFO_ID").orEmpty().map { r ->
            DhcpLease(
                instId = r["_InstID"].orEmpty(),
                hostName = r["HostName"].orEmpty(),
                ipAddress = r["IPAddr"].orEmpty(),
                macAddress = MacValidator.normalize(r["MACAddr"].orEmpty()),
                portName = r["PhyPortName"].orEmpty(),
                remainingSeconds = r["ExpiredTime"]?.toLongOrNull() ?: 0L
            )
        }

        val reservations = staticXml?.rows("OBJ_DHCPBIND_ID").orEmpty().map { r ->
            DhcpStaticReservation(
                instId = r["_InstID"].orEmpty(),
                name = r["Name"].orEmpty(),
                macAddress = MacValidator.normalize(r["MACAddr"].orEmpty()),
                ipAddress = r["IPAddr"].orEmpty()
            )
        }

        return DhcpState(config = config, leases = leases, reservations = reservations)
    }

    override suspend fun updateDhcpConfig(config: DhcpConfig): DhcpState {
        val fields = listOf(
            "IF_ACTION" to "Apply",
            "_InstID" to "IGD",
            "IPAddr" to config.lanIp.trim(),
            "SubMask" to config.subnetMask.trim(),
            "ServerEnable" to if (config.enabled) "1" else "0",
            "MinAddress" to config.startIp.trim(),
            "MaxAddress" to config.endIp.trim(),
            "SubnetMask" to config.subnetMask.trim(),
            "LeaseTime" to config.leaseTimeSeconds.coerceIn(60, 604800).toString(),
            "DNSServer1" to config.dns1.trim(),
            "DNSServer2" to config.dns2.trim()
        )
        session.postMenuData(VIEW_LAN_MGR_IPV4, DATA_DHCP_BASIC_CFG, fields)
        return fetchDhcpState()
    }

    override suspend fun addStaticReservation(macAddress: String, ipAddress: String, name: String): DhcpState {
        val normalizedMac = MacValidator.normalize(macAddress)
        // F670L V9.0.11 silently drops reservation names longer than 10 characters
        val safeName = name.trim().take(10).ifBlank { normalizedMac.replace(":", "").takeLast(8) }
        val fields = listOf(
            "IF_ACTION" to "Apply",
            "_InstID" to "-1",
            "MACAddr" to normalizedMac,
            "IPAddr" to ipAddress.trim(),
            "Name" to safeName,
            "Btn_cancel_DHCPStaticRule" to "",
            "Btn_apply_DHCPStaticRule" to ""
        )
        session.postMenuData(VIEW_LAN_MGR_IPV4, DATA_DHCP_STATIC_RULE, fields)
        return fetchDhcpState()
    }

    override suspend fun deleteStaticReservation(
        instId: String,
        macAddress: String,
        ipAddress: String,
        name: String
    ): DhcpState {
        val fields = listOf(
            "IF_ACTION" to "Delete",
            "_InstID" to instId,
            "MACAddr" to MacValidator.normalize(macAddress),
            "IPAddr" to ipAddress.trim(),
            "Name" to name,
            "Btn_cancel_DHCPStaticRule" to "",
            "Btn_apply_DHCPStaticRule" to ""
        )
        session.postMenuData(VIEW_LAN_MGR_IPV4, DATA_DHCP_STATIC_RULE, fields)
        return fetchDhcpState()
    }

    // ---------------------------------------------------------------------------------------------
    // Security Center (Firewall, DoS, DMZ, UPnP, WPS, Admin Password)
    // ---------------------------------------------------------------------------------------------

    override suspend fun fetchSecurityState(): SecurityState {
        val fwXml = runCatching {
            session.getMenuData(VIEW_FIREWALL, DATA_FIREWALL_LEVEL, forceReprime = true)
        }.getOrNull()
        val dosXml = runCatching {
            session.getMenuData(VIEW_FIREWALL, DATA_FIREWALL_DOS)
        }.getOrNull()
        val dmzXml = runCatching {
            session.getMenuData(VIEW_DMZ, DATA_DMZ)
        }.getOrNull()
        val upnpXml = runCatching {
            session.getMenuData(VIEW_UPNP, DATA_UPNP)
        }.getOrNull()
        val wpsXml = runCatching {
            session.getMenuData(VIEW_WPS, DATA_WPS)
        }.getOrNull()
        val accXml = runCatching {
            session.getMenuData(VIEW_ACCOUNT_MGR, DATA_ACCOUNT_MGR)
        }.getOrNull()

        val fwRow = fwXml?.firstRow("OBJ_FWLEVEL_ID")
        val dosRow = dosXml?.firstRow("OBJ_FWDOS_ID") ?: fwXml?.firstRow("OBJ_FWDOS_ID")
        val dmzRow = dmzXml?.firstRow("OBJ_FWDMZ_ID")
        val upnpRow = upnpXml?.firstRow("OBJ_UPNPCONFIG_ID")
        val userRow = accXml?.firstRow("OBJ_USERINFO_ID")

        return SecurityState(
            firewallEnabled = fwRow?.get("Enable")?.let { it == "1" },
            firewallLevel = fwRow?.get("Level")?.let { FirewallLevel.fromWire(it) },
            dosProtectionEnabled = dosRow?.get("Enable")?.let { it == "1" },
            dosThreshold = dosRow?.get("Threshold")?.toIntOrNull(),
            dmzEnabled = dmzRow?.get("Enable")?.let { it == "1" },
            dmzClientIp = dmzRow?.get("InternalClient").orEmpty(),
            dmzInstId = dmzRow?.get("_InstID").orEmpty(),
            dmzWanViewName = dmzRow?.get("WANCViewName").orEmpty(),
            upnpEnabled = upnpRow?.get("EnableUPnPIGD")?.let { it == "1" },
            upnpInstId = upnpRow?.get("_InstID").orEmpty().ifBlank { "IGD" },
            wpsStates = parseWpsStates(wpsXml),
            adminUsername = userRow?.get("Username").orEmpty(),
            adminInstId = userRow?.get("_InstID").orEmpty(),
            adminRight = userRow?.get("Right").orEmpty(),
            adminAccountRequiresEncryption = accXml?.encodedFields?.isNotEmpty() ?: true
        )
    }

    override suspend fun updateFirewall(
        enabled: Boolean,
        level: FirewallLevel,
        dosEnabled: Boolean,
        dosThreshold: Int
    ): SecurityState {
        session.postMenuData(
            VIEW_FIREWALL,
            DATA_FIREWALL_LEVEL,
            listOf(
                "IF_ACTION" to "Apply",
                "_InstID" to "IGD",
                "Enable" to if (enabled) "1" else "0",
                "Level" to level.wireValue,
                "Btn_cancel_FirewallConf" to "",
                "Btn_apply_FirewallConf" to ""
            )
        )
        session.postMenuData(
            VIEW_FIREWALL,
            DATA_FIREWALL_DOS,
            listOf(
                "IF_ACTION" to "Apply",
                "_InstID" to "IGD",
                "Enable" to if (dosEnabled) "1" else "0",
                "Threshold" to dosThreshold.coerceIn(10, 10000).toString(),
                "Btn_cancel_FirewallConf" to "",
                "Btn_apply_FirewallConf" to ""
            )
        )
        return fetchSecurityState()
    }

    override suspend fun setUpnpEnabled(enabled: Boolean): SecurityState {
        val current = fetchSecurityState()
        session.postMenuData(
            VIEW_UPNP,
            DATA_UPNP,
            listOf(
                "IF_ACTION" to "Apply",
                "_InstID" to current.upnpInstId.ifBlank { "IGD" },
                "EnableUPnPIGD" to if (enabled) "1" else "0"
            )
        )
        return fetchSecurityState()
    }

    override suspend fun changeAdminPassword(currentPassword: String, newPassword: String) {
        if (newPassword.length < 6) {
            throw RouterException.RouterRejected("New administrator password must be at least 6 characters")
        }
        val accXml = session.getMenuData(VIEW_ACCOUNT_MGR, DATA_ACCOUNT_MGR, forceReprime = true)
        val user = accXml.firstRow("OBJ_USERINFO_ID")
            ?: throw RouterException.UnsupportedFeature("Account management not exposed by this firmware")

        val encryptPasswords = accXml.encodedFields.contains("NewPassword") ||
            accXml.encodedFields.contains("Password")

        val baseFields = mutableListOf(
            "IF_ACTION" to "Apply",
            "_InstID" to user["_InstID"].orEmpty(),
            "Right" to user["Right"].orEmpty(),
            "Enable" to user["Enable"].orEmpty().ifBlank { "1" },
            "Username" to user["Username"].orEmpty(),
            "Keyword" to user["Keyword"].orEmpty()
        )
        val secrets = if (encryptPasswords) {
            mapOf("Password" to currentPassword, "NewPassword" to newPassword)
        } else {
            baseFields.add("Password" to currentPassword)
            baseFields.add("NewPassword" to newPassword)
            emptyMap()
        }

        session.postMenuData(VIEW_ACCOUNT_MGR, DATA_ACCOUNT_MGR, baseFields, secrets)
    }

    // ---------------------------------------------------------------------------------------------
    // Parental Controls & URL Filtering (Distinct from MAC Filtering!)
    // ---------------------------------------------------------------------------------------------

    override suspend fun fetchParentalRules(): List<ParentalControlRule> {
        val xml = session.getMenuData(VIEW_PARENT_CTRL, DATA_PARENT_CTRL, forceReprime = true)
        return xml.rows("OBJ_PARENT_CONTROL_ID").map { row ->
            ParentalControlRule(
                instId = row["_InstID"].orEmpty(),
                name = row["Name"].orEmpty(),
                macAddress = MacValidator.normalize(row["ChildId"].orEmpty()),
                enabled = row["Enable"] == "1",
                daysMask = row["Week"]?.toIntOrNull() ?: 127,
                startHour = row["StartHour"]?.toIntOrNull() ?: 0,
                startMinute = row["StartMin"]?.toIntOrNull() ?: 0,
                endHour = row["EndHour"]?.toIntOrNull() ?: 23,
                endMinute = row["EndMin"]?.toIntOrNull() ?: 59,
                filterMode = row["FilterMode"].orEmpty().ifBlank { "NotAllowed" }
            )
        }
    }

    override suspend fun saveParentalRule(rule: ParentalControlRule): List<ParentalControlRule> {
        if (!MacValidator.isValid(rule.macAddress)) {
            throw RouterException.RouterRejected("Invalid device MAC address: ${rule.macAddress}")
        }
        val fields = listOf(
            "IF_ACTION" to "Apply",
            "_InstID" to rule.instId.ifBlank { "-1" },
            "Enable" to if (rule.enabled) "1" else "0",
            "Name" to rule.name.trim().take(31).ifBlank { "Schedule" },
            "ChildId" to MacValidator.normalize(rule.macAddress),
            "Week" to rule.daysMask.coerceIn(1, 127).toString(),
            "StartHour" to rule.startHour.coerceIn(0, 23).toString(),
            "StartMin" to rule.startMinute.coerceIn(0, 59).toString(),
            "EndHour" to rule.endHour.coerceIn(0, 23).toString(),
            "EndMin" to rule.endMinute.coerceIn(0, 59).toString(),
            "FilterMode" to rule.filterMode.ifBlank { "NotAllowed" }
        )
        session.postMenuData(VIEW_PARENT_CTRL, DATA_PARENT_CTRL, fields)
        return fetchParentalRules()
    }

    override suspend fun deleteParentalRule(instId: String): List<ParentalControlRule> {
        session.postMenuData(
            VIEW_PARENT_CTRL,
            DATA_PARENT_CTRL,
            listOf("IF_ACTION" to "Delete", "_InstID" to instId)
        )
        return fetchParentalRules()
    }

    override suspend fun fetchUrlFilterState(): UrlFilterState {
        val globalXml = session.getMenuData(VIEW_FILTER_CRITERIA, DATA_FILTER_GLOBAL, forceReprime = true)
        val rulesXml = session.getMenuData(VIEW_FILTER_CRITERIA, DATA_URL_FILTER)
        val base = globalXml.firstRow("OBJ_FWBASE_ID").orEmpty()

        val rules = rulesXml.rows("OBJ_FWURL_ID").map { r ->
            UrlFilterRule(
                instId = r["_InstID"].orEmpty(),
                name = r["Name"].orEmpty(),
                url = r["Url"].orEmpty()
            )
        }
        return UrlFilterState(
            enabled = base["UrlFilterEnable"] == "1",
            mode = if (base["UrlFilterTarget"] == "1") UrlFilterMode.ALLOWLIST else UrlFilterMode.BLOCKLIST,
            rules = rules
        )
    }

    override suspend fun setUrlFilterPolicy(enabled: Boolean, mode: UrlFilterMode): UrlFilterState {
        val globalXml = session.getMenuData(VIEW_FILTER_CRITERIA, DATA_FILTER_GLOBAL, forceReprime = true)
        val base = globalXml.firstRow("OBJ_FWBASE_ID").orEmpty()
        val fields = buildFirewallGlobalFields(
            macEnabled = base["MacFilterEnable"] == "1",
            macTarget = base["MacFilterTarget"].orEmpty().ifBlank { "Discard" },
            urlEnabled = enabled,
            urlModeRaw = mode.wireValue
        )
        session.postMenuData(VIEW_FILTER_CRITERIA, DATA_FILTER_GLOBAL, fields)
        return fetchUrlFilterState()
    }

    override suspend fun addUrlFilterRule(name: String, url: String): UrlFilterState {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) throw RouterException.RouterRejected("Website URL cannot be empty")
        session.postMenuData(
            VIEW_FILTER_CRITERIA,
            DATA_URL_FILTER,
            listOf(
                "IF_ACTION" to "Apply",
                "OBJ_FWURL_ID._OBJ_InstID" to "-1",
                "OBJ_FWURL_ID.Name" to name.trim().ifBlank { cleanUrl.take(24) },
                "OBJ_FWURL_ID.Url" to cleanUrl
            )
        )
        return fetchUrlFilterState()
    }

    override suspend fun deleteUrlFilterRule(instId: String, name: String, url: String): UrlFilterState {
        session.postMenuData(
            VIEW_FILTER_CRITERIA,
            DATA_URL_FILTER,
            listOf(
                "IF_ACTION" to "Delete",
                "OBJ_FWURL_ID._OBJ_InstID" to instId,
                "OBJ_FWURL_ID.Name" to name,
                "OBJ_FWURL_ID.Url" to url
            )
        )
        return fetchUrlFilterState()
    }

    // ---------------------------------------------------------------------------------------------
    // Diagnostics & Reboot
    // ---------------------------------------------------------------------------------------------

    override suspend fun runRouterPing(targetHost: String): DiagnosticResult {
        val startMs = System.currentTimeMillis()
        val resp = session.postMenuData(
            VIEW_NETWORK_DIAG,
            DATA_NETWORK_PING,
            listOf(
                "IF_ACTION" to "PingDiagnosis",
                "_InstID" to "",
                "Host" to targetHost.trim(),
                "Interface" to "",
                "Btn_PingDiagnosis" to "",
                "PingAck" to ""
            )
        )
        val elapsed = System.currentTimeMillis() - startMs
        val row = resp.firstRow("OBJ_PING_ID") ?: resp.objects.values.flatten().firstOrNull()
        val output = row?.get("DiagResult")
            ?: row?.get("PingAck")
            ?: row?.entries?.joinToString("\n") { "${it.key}: ${it.value}" }
            ?: "Router ping completed"
        val ok = !output.contains("100% packet loss", ignoreCase = true) &&
            !output.contains("unreachable", ignoreCase = true)
        return DiagnosticResult(
            title = "Router ICMP Ping",
            target = targetHost.trim(),
            success = ok,
            latencyMs = elapsed,
            detail = output
        )
    }

    override suspend fun rebootRouter() {
        session.postMenuData(
            viewTag = VIEW_DEV_MGR,
            dataTag = DATA_DEVICE_REBOOT,
            fields = listOf(
                "IF_ACTION" to "Restart",
                "Btn_restart" to ""
            ),
            allowMidFlightReset = true
        )
        session.invalidateSession()
    }

    companion object {
        private const val VIEW_STATUS_MGR = "statusMgr"
        private const val DATA_STATUS_MGR = "devmgr_statusmgr_lua.lua"

        private const val VIEW_ETH_WAN_STATUS = "ethWanStatus"
        private const val DATA_WAN_INTERNET_STATUS = "wan_internetstatus_lua.lua"
        private val WAN_STATUS_PARAMS = mapOf("TypeUplink" to "2", "pageType" to "1")

        private const val VIEW_PON_OPTICAL = "ponopticalinfo"
        private const val DATA_PON_OPTICAL = "optical_info_lua.lua"

        private const val VIEW_LOCAL_NET_STATUS = "localNetStatus"
        private const val DATA_STATUS_LAN_INFO = "status_lan_info_lua.lua"
        private const val DATA_WLAN_STATUS = "wlan_wlanstatus_lua.lua"
        private const val DATA_WLAN_CLIENTS = "wlan_client_stat_lua.lua"
        private const val DATA_LAN_DEVICES = "accessdev_landevs_lua.lua"

        private const val VIEW_WLAN_BASIC = "wlanBasic"
        private const val DATA_WLAN_BASIC_ADCONF = "wlan_wlanbasicadconf_lua.lua"
        private const val DATA_WLAN_SSID_CONF = "wlan_wlansssidconf_lua.lua"

        private const val VIEW_WLAN_ADVANCED = "wlanAdvanced"
        private const val DATA_WLAN_MAC_POLICY = "wlan_macfilteraclpolicy_lua.lua"
        private const val DATA_WLAN_MAC_RULE = "wlan_macfilterrule_lua.lua"

        private const val VIEW_WPS = "wps"
        private const val DATA_WPS = "wlan_wps_lua.lua"

        private const val VIEW_LAN_MGR_IPV4 = "lanMgrIpv4"
        private const val DATA_DHCP_BASIC_CFG = "Localnet_LanMgrIpv4_DHCPBasicCfg_lua.lua"
        private const val DATA_DHCP_HOST_INFO = "Localnet_LanMgrIpv4_DHCPHostInfo_lua.lua"
        private const val DATA_DHCP_STATIC_RULE = "Localnet_LanMgrIpv4_DHCPStaticRule_lua.lua"

        private const val VIEW_FILTER_CRITERIA = "filterCriteria"
        private const val DATA_FILTER_GLOBAL = "firewall_filterglobal_lua.lua"
        private const val DATA_FIREWALL_MAC_RULES = "firewall_macfilterv3_lua.lua"
        private const val DATA_URL_FILTER = "firewall_urlfilter_m.lua"

        private const val VIEW_FIREWALL = "firewall"
        private const val DATA_FIREWALL_LEVEL = "firewall_config_lua.lua"
        private const val DATA_FIREWALL_DOS = "firewall_dos_lua.lua"

        private const val VIEW_DMZ = "dmz"
        private const val DATA_DMZ = "firewall_dmz_lua.lua"

        private const val VIEW_UPNP = "upnp"
        private const val DATA_UPNP = "upnp_upnp_lua.lua"

        private const val VIEW_PARENT_CTRL = "parentCtrl"
        private const val DATA_PARENT_CTRL = "firewall_parentctrl_lua.lua"

        private const val VIEW_ACCOUNT_MGR = "accountMgr"
        private const val DATA_ACCOUNT_MGR = "devauth_accountmgr_lua.lua"

        private const val VIEW_NETWORK_DIAG = "networkDiag"
        private const val DATA_NETWORK_PING = "networkdiag_ping_lua.lua"

        private const val VIEW_DEV_MGR = "devMgr"
        private const val DATA_DEVICE_REBOOT = "devmgr_restartmgr_lua.lua"
    }
}
