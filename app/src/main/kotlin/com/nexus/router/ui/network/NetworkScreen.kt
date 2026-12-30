package com.nexus.router.ui.network

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nexus.router.core.designsystem.components.NexusHairlineDivider
import com.nexus.router.core.designsystem.components.NexusPanel
import com.nexus.router.core.designsystem.components.NexusSectionHeader
import com.nexus.router.core.designsystem.components.NexusSegmentedControl
import com.nexus.router.core.designsystem.components.NexusStatusTag
import com.nexus.router.core.designsystem.components.NexusTelemetryRow
import com.nexus.router.core.designsystem.components.OpticalSignalGauge
import com.nexus.router.core.designsystem.components.formatBytes
import com.nexus.router.core.designsystem.components.formatUptime
import com.nexus.router.core.designsystem.theme.NexusRadius
import com.nexus.router.core.designsystem.theme.NexusSpacing
import com.nexus.router.core.designsystem.theme.NexusTheme
import com.nexus.router.core.designsystem.theme.NexusTypography
import com.nexus.router.core.router.model.CapabilityStatus
import com.nexus.router.core.router.model.DiagnosticResult
import com.nexus.router.core.router.model.MacValidator
import com.nexus.router.core.router.model.RouterCapability
import com.nexus.router.core.router.model.RouterSnapshot
import com.nexus.router.ui.NexusViewModel
import com.nexus.router.ui.wifi.CapabilityPill

enum class NetworkSubTab { OVERVIEW, DHCP, DIAGNOSTICS }

@Composable
fun NetworkScreen(
    snapshot: RouterSnapshot,
    diagnostics: List<DiagnosticResult>,
    isRunningDiag: Boolean,
    initialTab: NetworkSubTab = NetworkSubTab.OVERVIEW,
    viewModel: NexusViewModel
) {
    val colors = NexusTheme.colors
    var subTab by remember(initialTab) { mutableStateOf(initialTab) }
    var pingTarget by remember { mutableStateOf("1.1.1.1") }
    var showAddReservation by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas),
        contentPadding = PaddingValues(
            start = NexusSpacing.lg,
            end = NexusSpacing.lg,
            top = NexusSpacing.md,
            bottom = 104.dp
        ),
        verticalArrangement = Arrangement.spacedBy(NexusSpacing.md)
    ) {
        item {
            Column {
                Text("Network & Fiber", style = MaterialTheme.typography.headlineSmall, color = colors.textPrimary)
                Text(
                    "WAN/LAN addressing, GPON optical telemetry, DHCP leases, and diagnostics",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted
                )
            }
        }

        item {
            NexusSegmentedControl(
                options = listOf(
                    NetworkSubTab.OVERVIEW to "WAN & Fiber",
                    NetworkSubTab.DHCP to "DHCP",
                    NetworkSubTab.DIAGNOSTICS to "Diagnostics"
                ),
                selected = subTab,
                onSelect = { subTab = it }
            )
        }

        when (subTab) {
            NetworkSubTab.OVERVIEW -> {
                // WAN Information
                item {
                    NexusSectionHeader(
                        title = "WAN Connection",
                        trailing = { CapabilityPill(snapshot.capabilities[RouterCapability.WAN_INFO]) }
                    )
                    NexusPanel {
                        NexusTelemetryRow(
                            "Status",
                            if (snapshot.wan.connected) "CONNECTED" else "DISCONNECTED",
                            valueColor = if (snapshot.wan.connected) colors.signalEmerald else colors.alertCrimson
                        )
                        NexusHairlineDivider()
                        NexusTelemetryRow("Connection Type", snapshot.wan.connectionType.ifBlank { "—" })
                        NexusHairlineDivider()
                        NexusTelemetryRow("WAN IPv4", snapshot.wan.ipv4Address.ifBlank { "—" })
                        if (snapshot.wan.ipv6Address.isNotBlank()) {
                            NexusHairlineDivider()
                            NexusTelemetryRow("WAN IPv6", snapshot.wan.ipv6Address)
                        }
                        NexusHairlineDivider()
                        NexusTelemetryRow("Subnet Mask", snapshot.wan.subnetMask.ifBlank { "—" })
                        NexusHairlineDivider()
                        NexusTelemetryRow("Default Gateway", snapshot.wan.gateway.ifBlank { "—" })
                        NexusHairlineDivider()
                        NexusTelemetryRow(
                            "DNS Servers",
                            snapshot.wan.dnsServers.joinToString(", ").ifBlank { "—" }
                        )
                        NexusHairlineDivider()
                        NexusTelemetryRow("WAN Uptime", formatUptime(snapshot.wan.uptimeSeconds))
                    }
                }

                // GPON Optical Telemetry
                item {
                    val ponCap = snapshot.capabilities[RouterCapability.PON_OPTICAL]
                    NexusSectionHeader(
                        title = "GPON Optical Signal",
                        trailing = { CapabilityPill(ponCap) }
                    )
                    NexusPanel {
                        val pon = snapshot.pon
                        if (pon == null) {
                            Box(modifier = Modifier.padding(NexusSpacing.lg)) {
                                Text(
                                    text = ponCap?.reason
                                        ?: "GPON optical telemetry is not exposed for this account level on ZTE F670L.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textMuted
                                )
                            }
                        } else {
                            pon.rxPowerDbm?.let { rx ->
                                Column(modifier = Modifier.padding(NexusSpacing.lg)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("OPTICAL RX POWER", style = NexusTypography.sectionLabel, color = colors.textMuted)
                                        Text(
                                            "%.2f dBm".format(rx),
                                            style = NexusTypography.monoValue,
                                            color = if (rx in -25.0..-8.0) colors.signalEmerald else colors.telemetryAmber
                                        )
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    OpticalSignalGauge(rxPowerDbm = rx)
                                }
                                NexusHairlineDivider()
                            }
                            NexusTelemetryRow(
                                "GPON State",
                                pon.registrationLabel,
                                valueColor = if (pon.registrationState == 5) colors.signalEmerald else colors.telemetryAmber
                            )
                            NexusHairlineDivider()
                            NexusTelemetryRow(
                                "Loss of Signal (LOS)",
                                if (pon.lossOfSignal) "ALARM" else "NORMAL",
                                valueColor = if (pon.lossOfSignal) colors.alertCrimson else colors.signalEmerald
                            )
                            pon.txPowerDbm?.let {
                                NexusHairlineDivider()
                                NexusTelemetryRow("Optical TX Power", "%.2f dBm".format(it))
                            }
                            pon.temperatureC?.let {
                                NexusHairlineDivider()
                                NexusTelemetryRow("Transceiver Temp", "%.1f °C".format(it))
                            }
                            pon.voltageMv?.let {
                                NexusHairlineDivider()
                                NexusTelemetryRow("Supply Voltage", "%.0f mV".format(it))
                            }
                            pon.biasCurrentMa?.let {
                                NexusHairlineDivider()
                                NexusTelemetryRow("Bias Current", "%.2f mA".format(it))
                            }
                        }
                    }
                }

                // LAN Interface & Ethernet Ports
                item {
                    NexusSectionHeader(title = "LAN & Ethernet Ports")
                    NexusPanel {
                        val dhcpCfg = snapshot.dhcp?.config
                        NexusTelemetryRow("LAN IP Address", dhcpCfg?.lanIp ?: "192.168.1.1")
                        NexusHairlineDivider()
                        NexusTelemetryRow("LAN Subnet Mask", dhcpCfg?.subnetMask ?: "255.255.255.0")
                        snapshot.lanPorts.forEach { port ->
                            NexusHairlineDivider()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = NexusSpacing.lg, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(port.portLabel, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                                    Text(
                                        "↓ ${formatBytes(port.rxBytes)} / ↑ ${formatBytes(port.txBytes)}",
                                        style = NexusTypography.monoSmall,
                                        color = colors.textMuted
                                    )
                                }
                                NexusStatusTag(
                                    label = if (port.linkUp) "${port.speedMbps ?: 1000} Mbps" else "DOWN",
                                    color = if (port.linkUp) colors.signalEmerald else colors.textMuted,
                                    backgroundColor = if (port.linkUp) colors.signalEmeraldSoft else colors.surfaceElevated
                                )
                            }
                        }
                    }
                }
            }

            NetworkSubTab.DHCP -> {
                val dhcp = snapshot.dhcp
                val dhcpCap = snapshot.capabilities[RouterCapability.DHCP_CONFIG]
                item {
                    NexusSectionHeader(
                        title = "DHCP Server Configuration",
                        trailing = { CapabilityPill(dhcpCap) }
                    )
                    NexusPanel {
                        if (dhcp == null) {
                            Box(modifier = Modifier.padding(NexusSpacing.lg)) {
                                Text(
                                    text = dhcpCap?.reason ?: "DHCP server settings require administrator privileges on this router.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textMuted
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = NexusSpacing.lg, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("DHCP Server", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                                Switch(
                                    checked = dhcp.config.enabled,
                                    enabled = dhcpCap?.status != CapabilityStatus.UNSUPPORTED,
                                    onCheckedChange = { enabled ->
                                        viewModel.updateDhcpConfig(dhcp.config.copy(enabled = enabled))
                                    }
                                )
                            }
                            NexusHairlineDivider()
                            NexusTelemetryRow("Pool Start", dhcp.config.startIp.ifBlank { "—" })
                            NexusHairlineDivider()
                            NexusTelemetryRow("Pool End", dhcp.config.endIp.ifBlank { "—" })
                            NexusHairlineDivider()
                            NexusTelemetryRow("Lease Time", "${dhcp.config.leaseTimeSeconds}s")
                            if (dhcp.config.dns1.isNotBlank()) {
                                NexusHairlineDivider()
                                NexusTelemetryRow("Primary DNS", dhcp.config.dns1)
                            }
                            if (dhcp.config.dns2.isNotBlank()) {
                                NexusHairlineDivider()
                                NexusTelemetryRow("Secondary DNS", dhcp.config.dns2)
                            }
                        }
                    }
                }

                // Active DHCP Client Leases
                item {
                    val leases = dhcp?.leases.orEmpty()
                    NexusSectionHeader(title = "DHCP Client Leases (${leases.size})")
                    NexusPanel {
                        if (leases.isEmpty()) {
                            Box(modifier = Modifier.padding(NexusSpacing.lg)) {
                                Text("No active DHCP leases reported.", style = MaterialTheme.typography.bodySmall, color = colors.textMuted)
                            }
                        } else {
                            leases.forEachIndexed { idx, lease ->
                                if (idx > 0) NexusHairlineDivider()
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = NexusSpacing.lg, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            lease.hostName.ifBlank { "DHCP Client" },
                                            style = MaterialTheme.typography.titleSmall,
                                            color = colors.textPrimary
                                        )
                                        Text(
                                            "${lease.ipAddress} • ${lease.macAddress}",
                                            style = NexusTypography.monoSmall,
                                            color = colors.textMuted
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(lease.portName.ifBlank { "LAN" }, style = NexusTypography.monoSmall, color = colors.accentCyan)
                                        Text(formatUptime(lease.remainingSeconds), style = NexusTypography.monoSmall, color = colors.textMuted)
                                    }
                                }
                            }
                        }
                    }
                }

                // Static IP Reservations
                item {
                    val reservations = dhcp?.reservations.orEmpty()
                    NexusSectionHeader(
                        title = "Static DHCP Reservations (${reservations.size})",
                        trailing = {
                            if (dhcpCap?.status != CapabilityStatus.UNSUPPORTED) {
                                TextButton(onClick = { showAddReservation = true }) {
                                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.accentCyan)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Reserve IP", color = colors.accentCyan)
                                }
                            }
                        }
                    )
                    NexusPanel {
                        if (reservations.isEmpty()) {
                            Box(modifier = Modifier.padding(NexusSpacing.lg)) {
                                Text("No static IP bindings configured.", style = MaterialTheme.typography.bodySmall, color = colors.textMuted)
                            }
                        } else {
                            reservations.forEachIndexed { idx, res ->
                                if (idx > 0) NexusHairlineDivider()
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = NexusSpacing.lg, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(res.name.ifBlank { res.ipAddress }, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                                        Text("${res.ipAddress} → ${res.macAddress}", style = NexusTypography.monoSmall, color = colors.textSecondary)
                                    }
                                    IconButton(
                                        onClick = { viewModel.deleteStaticReservation(res.instId, res.macAddress, res.ipAddress, res.name) }
                                    ) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete reservation", tint = colors.alertCrimson, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            NetworkSubTab.DIAGNOSTICS -> {
                item {
                    NexusPanel {
                        Column(
                            modifier = Modifier.padding(NexusSpacing.lg),
                            verticalArrangement = Arrangement.spacedBy(NexusSpacing.md)
                        ) {
                            Text("DIAGNOSTIC SUITE", style = NexusTypography.sectionLabel, color = colors.textMuted)
                            OutlinedTextField(
                                value = pingTarget,
                                onValueChange = { pingTarget = it },
                                label = { Text("Ping Target Host or IP") },
                                singleLine = true,
                                textStyle = NexusTypography.monoValue,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = { viewModel.runDiagnosticSuite(pingTarget) },
                                enabled = !isRunningDiag,
                                shape = RoundedCornerShape(NexusRadius.sm),
                                colors = ButtonDefaults.buttonColors(containerColor = colors.accentCyan, contentColor = colors.canvas),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (isRunningDiag) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = colors.canvas)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Running Network Checks...", fontWeight = FontWeight.SemiBold)
                                } else {
                                    Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Run Full Diagnostics", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }

                item {
                    NexusSectionHeader(title = "Diagnostic Results")
                    NexusPanel {
                        if (diagnostics.isEmpty()) {
                            Box(modifier = Modifier.padding(NexusSpacing.xl), contentAlignment = Alignment.Center) {
                                Text(
                                    "Tests Gateway reachability, DNS resolution, Internet connectivity, ICMP/TCP Ping, and Router-side Ping.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textMuted
                                )
                            }
                        } else {
                            diagnostics.forEachIndexed { idx, res ->
                                if (idx > 0) NexusHairlineDivider()
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(NexusSpacing.lg),
                                    horizontalArrangement = Arrangement.spacedBy(NexusSpacing.md),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(
                                        imageVector = if (res.success) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                                        contentDescription = null,
                                        tint = if (res.success) colors.signalEmerald else colors.alertCrimson,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(res.title, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                                            res.latencyMs?.let {
                                                Text("${it} ms", style = NexusTypography.monoSmall, color = colors.accentCyan)
                                            }
                                        }
                                        Text(res.target, style = NexusTypography.monoSmall, color = colors.textMuted)
                                        Text(res.detail, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddReservation) {
        var mac by remember { mutableStateOf("") }
        var ip by remember { mutableStateOf("192.168.1.") }
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddReservation = false },
            title = { Text("Add Static DHCP Binding") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(NexusSpacing.md)) {
                    OutlinedTextField(
                        value = mac,
                        onValueChange = { mac = it.uppercase().take(17) },
                        label = { Text("MAC Address") },
                        placeholder = { Text("AA:BB:CC:DD:EE:FF") },
                        textStyle = NexusTypography.monoValue,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = ip,
                        onValueChange = { ip = it },
                        label = { Text("Static IPv4 Address") },
                        textStyle = NexusTypography.monoValue,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(10) },
                        label = { Text("Label (max 10 chars on F670L)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.addStaticReservation(mac, ip, name)
                        showAddReservation = false
                    },
                    enabled = MacValidator.isValid(mac) && ip.isNotBlank()
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showAddReservation = false }) { Text("Cancel") }
            }
        )
    }
}
