package com.nexus.router.core.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.NetworkInterface

data class LocalNetworkInfo(
    val isOnWifi: Boolean,
    val gatewayIp: String?,
    val localIpv4: String?
)

/**
 * Inspects the active Android Wi-Fi network to auto-discover the router gateway IP (defaulting to
 * 192.168.1.1) and identify this phone's own local IPv4 address for MAC-filter lockout prevention.
 */
class LocalNetworkInspector(private val context: Context) {

    fun inspect(): LocalNetworkInfo = runCatching {
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return@runCatching LocalNetworkInfo(false, null, null)

        val activeNetwork = cm.activeNetwork
        val caps = activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val isWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val linkProps = activeNetwork?.let { cm.getLinkProperties(it) }

        val gateway = linkProps?.routes
            ?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
            ?.gateway
            ?.hostAddress

        val localIp = linkProps?.linkAddresses
            ?.map { it.address }
            ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?.hostAddress
            ?: findFallbackWifiIpv4()

        LocalNetworkInfo(
            isOnWifi = isWifi,
            gatewayIp = gateway,
            localIpv4 = localIp
        )
    }.getOrDefault(LocalNetworkInfo(false, null, null))

    private fun findFallbackWifiIpv4(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces()?.toList()
            ?.filter { it.isUp && !it.isLoopback && it.name.startsWith("wlan") }
            ?.flatMap { it.inetAddresses.toList() }
            ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?.hostAddress
    }.getOrNull()
}
