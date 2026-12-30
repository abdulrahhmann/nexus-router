package com.nexus.router.core.router.diagnostics

import com.nexus.router.core.router.model.DiagnosticResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Local-device network diagnostics (Gateway connectivity, DNS resolution, Internet reachability,
 * and ICMP/TCP ping tests). Runs directly on the Android device's local network stack.
 */
object NetworkDiagnostics {

    suspend fun testGatewayConnectivity(host: String, port: Int = 80, timeoutMs: Int = 3000): DiagnosticResult =
        withContext(Dispatchers.IO) {
            val start = System.currentTimeMillis()
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, port), timeoutMs)
                }
                val rtt = System.currentTimeMillis() - start
                DiagnosticResult(
                    title = "Gateway Connectivity",
                    target = "$host:$port",
                    success = true,
                    latencyMs = rtt,
                    detail = "Router management port reachable in ${rtt} ms"
                )
            } catch (e: Exception) {
                DiagnosticResult(
                    title = "Gateway Connectivity",
                    target = "$host:$port",
                    success = false,
                    latencyMs = null,
                    detail = "Cannot reach gateway $host:$port (${e.message ?: "timeout"})"
                )
            }
        }

    suspend fun testDnsResolution(hostname: String = "one.one.one.one"): DiagnosticResult =
        withContext(Dispatchers.IO) {
            val start = System.currentTimeMillis()
            try {
                val addresses = InetAddress.getAllByName(hostname)
                val rtt = System.currentTimeMillis() - start
                val ipList = addresses.joinToString(", ") { it.hostAddress ?: "" }
                DiagnosticResult(
                    title = "DNS Resolution",
                    target = hostname,
                    success = addresses.isNotEmpty(),
                    latencyMs = rtt,
                    detail = "Resolved to $ipList (${rtt} ms)"
                )
            } catch (e: Exception) {
                DiagnosticResult(
                    title = "DNS Resolution",
                    target = hostname,
                    success = false,
                    latencyMs = null,
                    detail = "DNS lookup failed for $hostname: ${e.message ?: "unresolved"}"
                )
            }
        }

    suspend fun testInternetConnectivity(targetIp: String = "1.1.1.1", port: Int = 443, timeoutMs: Int = 4000): DiagnosticResult =
        withContext(Dispatchers.IO) {
            val start = System.currentTimeMillis()
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(targetIp, port), timeoutMs)
                }
                val rtt = System.currentTimeMillis() - start
                DiagnosticResult(
                    title = "Internet Connectivity",
                    target = "$targetIp:$port",
                    success = true,
                    latencyMs = rtt,
                    detail = "External TCP handshake succeeded in ${rtt} ms"
                )
            } catch (e: Exception) {
                DiagnosticResult(
                    title = "Internet Connectivity",
                    target = "$targetIp:$port",
                    success = false,
                    latencyMs = null,
                    detail = "No external internet path to $targetIp:$port (${e.message ?: "unreachable"})"
                )
            }
        }

    suspend fun runPingTest(target: String, count: Int = 3, timeoutMs: Int = 2500): DiagnosticResult =
        withContext(Dispatchers.IO) {
            val host = target.trim()
            if (host.isBlank()) {
                return@withContext DiagnosticResult(
                    title = "Ping Test",
                    target = host,
                    success = false,
                    detail = "Target host cannot be empty"
                )
            }
            val samples = mutableListOf<Long>()
            var resolvedIp = host
            try {
                val addr = InetAddress.getByName(host)
                resolvedIp = addr.hostAddress ?: host
                repeat(count.coerceIn(1, 5)) {
                    val t0 = System.currentTimeMillis()
                    val reachable = addr.isReachable(timeoutMs) || tryTcpFallback(resolvedIp, timeoutMs)
                    if (reachable) {
                        samples.add(System.currentTimeMillis() - t0)
                    }
                }
                if (samples.isNotEmpty()) {
                    val avg = samples.average().toLong()
                    val min = samples.min()
                    val max = samples.max()
                    DiagnosticResult(
                        title = "Ping Test",
                        target = "$host ($resolvedIp)",
                        success = true,
                        latencyMs = avg,
                        detail = "${samples.size}/$count replies • min ${min}ms / avg ${avg}ms / max ${max}ms"
                    )
                } else {
                    DiagnosticResult(
                        title = "Ping Test",
                        target = "$host ($resolvedIp)",
                        success = false,
                        latencyMs = null,
                        detail = "0/$count replies received (100% packet loss)"
                    )
                }
            } catch (e: Exception) {
                DiagnosticResult(
                    title = "Ping Test",
                    target = host,
                    success = false,
                    latencyMs = null,
                    detail = "Ping failed: ${e.message ?: "host unreachable"}"
                )
            }
        }

    private fun tryTcpFallback(ip: String, timeoutMs: Int): Boolean {
        for (port in listOf(443, 80, 53)) {
            val ok = runCatching {
                Socket().use { it.connect(InetSocketAddress(ip, port), timeoutMs / 2) }
                true
            }.getOrDefault(false)
            if (ok) return true
        }
        return false
    }
}
