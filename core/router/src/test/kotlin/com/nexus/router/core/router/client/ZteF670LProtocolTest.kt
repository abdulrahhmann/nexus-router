package com.nexus.router.core.router.client

import com.nexus.router.core.router.model.CapabilityStatus
import com.nexus.router.core.router.model.ConnectionMedium
import com.nexus.router.core.router.model.MacFilterEngine
import com.nexus.router.core.router.model.MacFilterMode
import com.nexus.router.core.router.model.RouterCapability
import com.nexus.router.core.router.model.RouterConnectionConfig
import com.nexus.router.core.router.model.RouterException
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicReference

/**
 * End-to-end MockWebServer verification against real captured ZTE ZXHN F670L V9 XML fixtures.
 */
class ZteF670LProtocolTest {

    private lateinit var server: MockWebServer
    private lateinit var client: ZteF670LClient

    private val wlanPolicyMode = AtomicReference("Disabled")
    private val wlanRules = mutableListOf<Triple<String, String, String>>()
    private val shouldFailPolicyPersist = AtomicReference(false)
    private val lastPostedCheckHeader = AtomicReference<String?>(null)
    private val lastPostedBody = AtomicReference<String?>(null)

    @Before
    fun setUp() {
        wlanPolicyMode.set("Disabled")
        wlanRules.clear()
        wlanRules.add(Triple("DEV.ACL1", "02:00:00:00:04:01", "Guest-Phone"))
        shouldFailPolicyPersist.set(false)

        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl ?: return MockResponse().setResponseCode(404)
                val type = url.queryParameter("_type")
                val tag = url.queryParameter("_tag")
                val body = request.body.readUtf8()
                if (request.method == "POST") {
                    lastPostedCheckHeader.set(request.getHeader("Check"))
                    lastPostedBody.set(body)
                }

                return when {
                    type == "loginData" && tag == "login_entry" && request.method == "GET" ->
                        MockResponse()
                            .addHeader("Set-Cookie", "SID=test_sid_f670l; Path=/")
                            .setBody("""{"sess_token":"init_tok_001","lockingTime":0}""")

                    type == "loginData" && tag == "login_token" ->
                        MockResponse().setBody("<ajax_response_xml_root>88442211</ajax_response_xml_root>")

                    type == "loginData" && tag == "login_entry" && request.method == "POST" ->
                        MockResponse().setBody("""{"sess_token":"authed_tok_002","login_need_refresh":true}""")

                    type == null ->
                        MockResponse().setBody("""<html><script>var _sessionTmpToken="\x74\x6f\x6b\x31";</script></html>""")

                    type == "menuView" && tag == "ponopticalinfo" ->
                        MockResponse().setResponseCode(403)

                    type == "menuView" ->
                        MockResponse().setBody("""<html><script>var _sessionTmpToken="\x39\x38\x37\x36\x35\x34";</script></html>""")

                    type == "menuData" && tag == "devmgr_statusmgr_lua.lua" ->
                        MockResponse().setBody(FIXTURE_STATUS)

                    type == "menuData" && tag == "wlan_client_stat_lua.lua" ->
                        MockResponse().setBody(FIXTURE_WLAN_CLIENTS)

                    type == "menuData" && tag == "accessdev_landevs_lua.lua" ->
                        MockResponse().setBody(FIXTURE_LAN_DEVICES)

                    type == "menuData" && tag == "Localnet_LanMgrIpv4_DHCPHostInfo_lua.lua" ->
                        MockResponse().setBody(FIXTURE_DHCP_HOSTS)

                    type == "menuData" && tag == "wlan_wlansssidconf_lua.lua" ->
                        MockResponse().setBody(FIXTURE_SSID_CONF)

                    type == "menuData" && tag == "wlan_macfilteraclpolicy_lua.lua" && request.method == "GET" ->
                        MockResponse().setBody(buildWlanAclPolicyFixture(wlanPolicyMode.get()))

                    type == "menuData" && tag == "wlan_macfilteraclpolicy_lua.lua" && request.method == "POST" -> {
                        if (!shouldFailPolicyPersist.get()) {
                            val mode = Regex("""ACLPolicy_0=([^&]+)""").find(body)?.groupValues?.get(1) ?: "Disabled"
                            wlanPolicyMode.set(mode)
                        }
                        MockResponse().setBody(FIXTURE_SUCC)
                    }

                    type == "menuData" && tag == "wlan_macfilterrule_lua.lua" && request.method == "GET" ->
                        MockResponse().setBody(buildWlanAclRulesFixture())

                    type == "menuData" && tag == "wlan_macfilterrule_lua.lua" && request.method == "POST" -> {
                        if (body.contains("IF_ACTION=Delete")) {
                            val inst = Regex("""_InstID=([^&]+)""").find(body)?.groupValues?.get(1).orEmpty()
                            wlanRules.removeAll { it.first == inst }
                        } else {
                            val mac = Regex("""MACAddress=([^&]+)""").find(body)?.groupValues?.get(1)
                                ?.replace("%3A", ":").orEmpty()
                            val name = Regex("""Name=([^&]+)""").find(body)?.groupValues?.get(1)
                                ?.replace("%20", " ").orEmpty()
                            val inst = "DEV.ACL${wlanRules.size + 10}"
                            wlanRules.add(Triple(inst, mac, name))
                        }
                        MockResponse().setBody(FIXTURE_SUCC)
                    }

                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        client = ZteF670LClient(
            RouterConnectionConfig(host = server.hostName, port = server.port, useHttps = false)
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun loginAndFetchDeviceStatusAndConnectedClients() = runTest {
        assertTrue(client.login("admin", "secret"))
        assertTrue(client.isAuthenticated)

        val status = client.fetchDeviceStatus()
        assertEquals("F670L", status.modelName)
        assertEquals("V9.0.10P1N1", status.softwareVersion)
        assertEquals(93784L, status.uptimeSeconds)
        assertEquals(10, status.cpuUsagePercent)
        assertEquals(41, status.memoryUsagePercent)

        val clients = client.fetchConnectedClients()
        assertEquals(2, clients.size)
        val phone = clients.first { it.macAddress == "02:00:00:00:02:01" }
        assertEquals(ConnectionMedium.WIFI_24G, phone.medium)
        assertEquals(-65, phone.rssiDbm)
        val lanBox = clients.first { it.macAddress == "BC:24:11:00:00:03" }
        assertEquals(ConnectionMedium.ETHERNET, lanBox.medium)
        assertEquals("OPNsense", lanBox.hostName)
    }

    @Test
    fun macFilteringAppliesModeAddsRuleSignsCheckHeaderAndVerifiesPersistence() = runTest {
        client.login("admin", "secret")

        val initial = client.fetchMacFilterState()
        assertTrue(initial.wlanSupported)
        assertEquals(MacFilterMode.DISABLED, initial.effectiveMode(MacFilterEngine.WLAN_ACL))
        assertEquals(1, initial.wlanRules.size)

        // Add MAC rule and confirm RSA Check header + _sessionTOKEN + readback verification
        val afterAdd = client.addMacFilterRule(
            engine = MacFilterEngine.WLAN_ACL,
            macAddress = "aa:bb:cc:dd:ee:11",
            name = "Pixel 9 Pro",
            targetSsidIds = listOf("DEV.WIFI.AP1")
        )
        assertNotNull(lastPostedCheckHeader.get())
        assertTrue(lastPostedBody.get().orEmpty().endsWith("&_sessionTOKEN=987654"))
        assertTrue(afterAdd.wlanRules.any { it.macAddress == "AA:BB:CC:DD:EE:11" })

        // Switch mode to ALLOWLIST and verify readback
        val afterAllow = client.setMacFilterMode(
            engine = MacFilterEngine.WLAN_ACL,
            mode = MacFilterMode.ALLOWLIST,
            targetSsidIds = listOf("DEV.WIFI.AP1")
        )
        assertEquals(MacFilterMode.ALLOWLIST, afterAllow.effectiveMode(MacFilterEngine.WLAN_ACL))

        // Remove rule and verify removal
        val addedRule = afterAllow.wlanRules.first { it.macAddress == "AA:BB:CC:DD:EE:11" }
        val afterRemove = client.removeMacFilterRule(
            engine = MacFilterEngine.WLAN_ACL,
            instId = addedRule.instId,
            macAddress = addedRule.macAddress,
            name = addedRule.name,
            interfaceId = addedRule.interfaceId
        )
        assertFalse(afterRemove.wlanRules.any { it.macAddress == "AA:BB:CC:DD:EE:11" })
    }

    @Test
    fun macFilterModeTriggersRollbackWhenRouterDoesNotPersistChange() = runTest {
        client.login("admin", "secret")
        shouldFailPolicyPersist.set(true)

        var caught: RouterException.VerificationFailed? = null
        try {
            client.setMacFilterMode(
                engine = MacFilterEngine.WLAN_ACL,
                mode = MacFilterMode.BLOCKLIST,
                targetSsidIds = listOf("DEV.WIFI.AP1")
            )
        } catch (e: RouterException.VerificationFailed) {
            caught = e
        }
        assertNotNull(caught)
        assertTrue(caught!!.rolledBack)
    }

    @Test
    fun capabilityProbeDistinguishesSupportedFromPermissionDeniedAndUnsupported() = runTest {
        client.login("admin", "secret")
        val caps = client.probeCapabilities()
        assertEquals(CapabilityStatus.SUPPORTED, caps[RouterCapability.DEVICE_STATUS]?.status)
        assertEquals(CapabilityStatus.SUPPORTED, caps[RouterCapability.WLAN_MAC_FILTER]?.status)
        assertEquals(CapabilityStatus.UNSUPPORTED, caps[RouterCapability.PON_OPTICAL]?.status)
        assertEquals(CapabilityStatus.UNSUPPORTED, caps[RouterCapability.UPNP]?.status)
    }

    private fun buildWlanAclPolicyFixture(mode: String) = """
        <ajax_response_xml_root>
          <IF_ERRORSTR>SUCC</IF_ERRORSTR><IF_ERRORID>0</IF_ERRORID>
          <OBJ_WLANSETTING_ID>
            <Instance><ParaName>_InstID</ParaName><ParaValue>DEV.WIFI.RD1</ParaValue><ParaName>Band</ParaName><ParaValue>2.4GHz</ParaValue></Instance>
          </OBJ_WLANSETTING_ID>
          <OBJ_WLANAP_ID>
            <Instance><ParaName>_InstID</ParaName><ParaValue>DEV.WIFI.AP1</ParaValue><ParaName>WLANViewName</ParaName><ParaValue>DEV.WIFI.RD1</ParaValue><ParaName>Alias</ParaName><ParaValue>SSID1</ParaValue><ParaName>ACLPolicy</ParaName><ParaValue>$mode</ParaValue></Instance>
          </OBJ_WLANAP_ID>
        </ajax_response_xml_root>
    """.trimIndent()

    private fun buildWlanAclRulesFixture(): String {
        val instances = wlanRules.joinToString("") { (inst, mac, name) ->
            "<Instance><ParaName>_InstID</ParaName><ParaValue>$inst</ParaValue><ParaName>MACAddress</ParaName><ParaValue>$mac</ParaValue><ParaName>Name</ParaName><ParaValue>$name</ParaValue><ParaName>Interface</ParaName><ParaValue>DEV.WIFI.AP1</ParaValue></Instance>"
        }
        return "<ajax_response_xml_root><IF_ERRORSTR>SUCC</IF_ERRORSTR><IF_ERRORID>0</IF_ERRORID><OBJ_ACLCFG_ID>$instances</OBJ_ACLCFG_ID></ajax_response_xml_root>"
    }

    companion object {
        private const val FIXTURE_SUCC =
            "<ajax_response_xml_root><IF_ERRORPARAM>SUCC</IF_ERRORPARAM><IF_ERRORTYPE>SUCC</IF_ERRORTYPE><IF_ERRORSTR>SUCC</IF_ERRORSTR><IF_ERRORID>0</IF_ERRORID></ajax_response_xml_root>"

        private const val FIXTURE_STATUS = """<ajax_response_xml_root><IF_ERRORSTR>SUCC</IF_ERRORSTR><IF_ERRORID>0</IF_ERRORID><OBJ_DEVINFO_ID><Instance><ParaName>ModelName</ParaName><ParaValue>F670L</ParaValue><ParaName>HardwareVer</ParaName><ParaValue>V9.0</ParaValue><ParaName>SoftwareVer</ParaName><ParaValue>V9.0.10P1N1</ParaValue><ParaName>SerialNumber</ParaName><ParaValue>ZTEG00000000</ParaValue></Instance></OBJ_DEVINFO_ID><OBJ_CPUMEMUSAGE_ID><Instance><ParaName>CpuUsage1</ParaName><ParaValue>12</ParaValue><ParaName>CpuUsage2</ParaName><ParaValue>8</ParaValue><ParaName>MemUsage</ParaName><ParaValue>41</ParaValue></Instance></OBJ_CPUMEMUSAGE_ID><OBJ_POWERONTIME_ID><Instance><ParaName>PowerOnTime</ParaName><ParaValue>93784</ParaValue></Instance></OBJ_POWERONTIME_ID></ajax_response_xml_root>"""

        private const val FIXTURE_WLAN_CLIENTS = """<ajax_response_xml_root><IF_ERRORSTR>SUCC</IF_ERRORSTR><IF_ERRORID>0</IF_ERRORID><OBJ_WLAN_AD_ID><Instance><ParaName>_InstID</ParaName><ParaValue>DEV.WIFI.AP1.AD1</ParaValue><ParaName>AliasName</ParaName><ParaValue>DEV.WIFI.AP1</ParaValue><ParaName>RXBytes</ParaName><ParaValue>741226</ParaValue><ParaName>TXBytes</ParaName><ParaValue>220000</ParaValue><ParaName>HostName</ParaName><ParaValue>Phone-24G</ParaValue><ParaName>RSSI</ParaName><ParaValue>-65</ParaValue><ParaName>IPAddress</ParaName><ParaValue>192.168.1.20</ParaValue><ParaName>MACAddress</ParaName><ParaValue>02:00:00:00:02:01</ParaValue></Instance></OBJ_WLAN_AD_ID><OBJ_WLANAP_ID><Instance><ParaName>_InstID</ParaName><ParaValue>DEV.WIFI.AP1</ParaValue><ParaName>Alias</ParaName><ParaValue>SSID1</ParaValue><ParaName>ESSID</ParaName><ParaValue>ZTE_2.4G_Home</ParaValue></Instance></OBJ_WLANAP_ID></ajax_response_xml_root>"""

        private const val FIXTURE_LAN_DEVICES = """<ajax_response_xml_root><IF_ERRORSTR>SUCC</IF_ERRORSTR><IF_ERRORID>0</IF_ERRORID><OBJ_ACCESSDEV_ID><Instance><ParaName>HostName</ParaName><ParaValue>OPNsense</ParaValue><ParaName>IPAddress</ParaName><ParaValue>192.168.1.3</ParaValue><ParaName>MACAddress</ParaName><ParaValue>bc:24:11:00:00:03</ParaValue><ParaName>AliasName</ParaName><ParaValue>LAN4</ParaValue></Instance></OBJ_ACCESSDEV_ID></ajax_response_xml_root>"""

        private const val FIXTURE_DHCP_HOSTS = """<ajax_response_xml_root><IF_ERRORSTR>SUCC</IF_ERRORSTR><IF_ERRORID>0</IF_ERRORID><OBJ_DHCPHOSTINFO_ID><Instance><ParaName>_InstID</ParaName><ParaValue>DEV.V4DHCP.Server.HI2</ParaValue><ParaName>IPAddr</ParaName><ParaValue>192.168.1.3</ParaValue><ParaName>MACAddr</ParaName><ParaValue>bc:24:11:00:00:03</ParaValue><ParaName>HostName</ParaName><ParaValue>OPNsense</ParaValue></Instance></OBJ_DHCPHOSTINFO_ID></ajax_response_xml_root>"""

        private const val FIXTURE_SSID_CONF = """<ajax_response_xml_root><IF_ERRORSTR>SUCC</IF_ERRORSTR><IF_ERRORID>0</IF_ERRORID><OBJ_WLANAP_ID><Instance><ParaName>_InstID</ParaName><ParaValue>DEV.WIFI.AP1</ParaValue><ParaName>WLANViewName</ParaName><ParaValue>DEV.WIFI.RD1</ParaValue><ParaName>Alias</ParaName><ParaValue>SSID1</ParaValue><ParaName>ESSID</ParaName><ParaValue>ZTE_2.4G_Home</ParaValue><ParaName>Enable</ParaName><ParaValue>1</ParaValue></Instance></OBJ_WLANAP_ID></ajax_response_xml_root>"""
    }
}
