package com.nexus.router.ui.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexus.router.core.data.repo.ManagedDevice
import com.nexus.router.core.data.repo.TrafficSample
import com.nexus.router.core.designsystem.components.LiveTrafficWaveform
import com.nexus.router.core.designsystem.components.NexusHairlineDivider
import com.nexus.router.core.designsystem.components.NexusPanel
import com.nexus.router.core.designsystem.components.NexusSectionHeader
import com.nexus.router.core.designsystem.components.NexusStatusTag
import com.nexus.router.core.designsystem.components.SignalStrengthBars
import com.nexus.router.core.designsystem.components.StatusPulseDot
import com.nexus.router.core.designsystem.components.formatBytes
import com.nexus.router.core.designsystem.components.formatThroughput
import com.nexus.router.core.designsystem.components.formatUptime
import com.nexus.router.core.designsystem.theme.NexusRadius
import com.nexus.router.core.designsystem.theme.NexusSpacing
import com.nexus.router.core.designsystem.theme.NexusTheme
import com.nexus.router.core.designsystem.theme.NexusTypography
import com.nexus.router.core.router.model.ConnectionMedium
import com.nexus.router.core.router.model.MacFilterMode
import com.nexus.router.core.router.model.RouterSnapshot
import com.nexus.router.ui.common.deviceIconVector

@Composable
fun DashboardScreen(
    snapshot: RouterSnapshot,
    devices: List<ManagedDevice>,
    trafficHistory: List<TrafficSample>,
    gatewayHost: String,
    isBusy: Boolean,
    onRefresh: () -> Unit,
    onOpenDevice: (String) -> Unit,
    onOpenAllDevices: () -> Unit,
    onOpenMacFilter: () -> Unit,
    onOpenParental: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val colors = NexusTheme.colors
    val onlineDevices = devices.filter { it.online }
    val unknownOnline = onlineDevices.count { !it.trusted }
    val latestSample = trafficHistory.lastOrNull()
    val primarySsids = snapshot.wifi.ssids.filter { it.enabled }.take(2)
    val networkName = primarySsids.firstOrNull()?.essid ?: "ZTE Wi-Fi"
    val macMode = snapshot.macFilter?.effectiveMode() ?: MacFilterMode.DISABLED

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = NexusSpacing.lg,
            end = NexusSpacing.lg,
            top = NexusSpacing.md,
            bottom = 104.dp
        )
    ) {
        // Top Command Bar
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = NexusSpacing.sm),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(NexusSpacing.xs)
                    ) {
                        StatusPulseDot(
                            color = if (snapshot.connected) colors.signalEmerald else colors.alertCrimson,
                            pulsing = snapshot.connected
                        )
                        Text(
                            text = networkName,
                            style = MaterialTheme.typography.headlineSmall,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "${snapshot.status.modelName} • $gatewayHost" +
                            if (snapshot.status.softwareVersion.isNotBlank()) " • ${snapshot.status.softwareVersion}" else "",
                        style = NexusTypography.monoSmall,
                        color = colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onRefresh, enabled = !isBusy) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Refresh",
                            tint = if (isBusy) colors.accentCyan else colors.textSecondary
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = "Settings",
                            tint = colors.textSecondary
                        )
                    }
                }
            }
        }

        // Primary 2x2 Architectural Telemetry Grid (Unified Surface, Hairline Dividers)
        item {
            Spacer(Modifier.height(NexusSpacing.sm))
            NexusPanel {
                Row(modifier = Modifier.fillMaxWidth()) {
                    TelemetryGridCell(
                        label = "INTERNET / WAN",
                        value = if (snapshot.wan.connected) "ONLINE" else "OFFLINE",
                        valueColor = if (snapshot.wan.connected) colors.signalEmerald else colors.alertCrimson,
                        sublabel = snapshot.wan.ipv4Address.ifBlank { snapshot.wan.connectionType.ifBlank { "No WAN IP" } },
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(82.dp)
                            .background(colors.hairline)
                    )
                    TelemetryGridCell(
                        label = "CONNECTED CLIENTS",
                        value = onlineDevices.size.toString(),
                        valueColor = colors.textPrimary,
                        sublabel = if (unknownOnline > 0) "$unknownOnline unrecognized" else "${devices.size} total known",
                        sublabelColor = if (unknownOnline > 0) colors.telemetryAmber else colors.textMuted,
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClick = onOpenAllDevices)
                    )
                }
                NexusHairlineDivider()
                Row(modifier = Modifier.fillMaxWidth()) {
                    TelemetryGridCell(
                        label = "WI-FI RADIOS",
                        value = if (primarySsids.isNotEmpty()) "${primarySsids.size} ACTIVE" else "OFF",
                        valueColor = if (primarySsids.isNotEmpty()) colors.accentCyan else colors.textMuted,
                        sublabel = snapshot.wifi.radios.joinToString(" / ") {
                            "${if (it.band.label.startsWith("5")) "5G" else "2.4G"} Ch${it.channelInUse.ifBlank { "Auto" }}"
                        }.ifBlank { "Dual-Band AC1200" },
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(82.dp)
                            .background(colors.hairline)
                    )
                    TelemetryGridCell(
                        label = "UPTIME",
                        value = formatUptime(snapshot.status.uptimeSeconds),
                        valueColor = colors.textPrimary,
                        sublabel = buildString {
                            snapshot.status.cpuUsagePercent?.let { append("CPU $it%") }
                            snapshot.status.memoryUsagePercent?.let {
                                if (isNotEmpty()) append(" • ")
                                append("RAM $it%")
                            }
                            if (isEmpty()) append("GPON ONT Active")
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Real-Time Network Activity Visualization
        item {
            NexusSectionHeader(
                title = "Live Throughput Telemetry",
                trailing = {
                    snapshot.pon?.rxPowerDbm?.let { rx ->
                        NexusStatusTag(
                            label = "PON %.1f dBm".format(rx),
                            color = if (rx in -25.0..-8.0) colors.signalEmerald else colors.telemetryAmber,
                            backgroundColor = if (rx in -25.0..-8.0) colors.signalEmeraldSoft else colors.telemetryAmberSoft
                        )
                    }
                }
            )
            NexusPanel {
                Column(modifier = Modifier.padding(NexusSpacing.lg)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(NexusSpacing.xs)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ArrowDownward,
                                contentDescription = null,
                                tint = colors.accentCyan,
                                modifier = Modifier.size(16.dp)
                            )
                            Column {
                                Text("DOWNLOAD", style = NexusTypography.sectionLabel, color = colors.textMuted)
                                Text(
                                    text = formatThroughput(latestSample?.downloadKbps ?: 0f),
                                    style = NexusTypography.monoValue,
                                    color = colors.accentCyan
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(NexusSpacing.xs)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ArrowUpward,
                                contentDescription = null,
                                tint = colors.signalEmerald,
                                modifier = Modifier.size(16.dp)
                            )
                            Column {
                                Text("UPLOAD", style = NexusTypography.sectionLabel, color = colors.textMuted)
                                Text(
                                    text = formatThroughput(latestSample?.uploadKbps ?: 0f),
                                    style = NexusTypography.monoValue,
                                    color = colors.signalEmerald
                                )
                            }
                        }

                        Column(horizontalAlignment = Alignment.End) {
                            Text("SESSION RX/TX", style = NexusTypography.sectionLabel, color = colors.textMuted)
                            Text(
                                text = "${formatBytes(snapshot.totalRxBytes)} / ${formatBytes(snapshot.totalTxBytes)}",
                                style = NexusTypography.monoSmall,
                                color = colors.textSecondary
                            )
                        }
                    }

                    Spacer(Modifier.height(NexusSpacing.md))

                    LiveTrafficWaveform(
                        downloadSeriesKbps = trafficHistory.map { it.downloadKbps },
                        uploadSeriesKbps = trafficHistory.map { it.uploadKbps }
                    )
                }
            }
        }

        // Quick Control Strip (MAC Filter, Parental Schedules, Diagnostics)
        item {
            NexusSectionHeader(title = "Control Shortcuts")
            NexusPanel {
                QuickActionRow(
                    icon = Icons.Outlined.Shield,
                    iconTint = when (macMode) {
                        MacFilterMode.ALLOWLIST -> colors.signalEmerald
                        MacFilterMode.BLOCKLIST -> colors.telemetryAmber
                        MacFilterMode.DISABLED -> colors.textMuted
                    },
                    title = "MAC Address Filtering",
                    subtitle = when (macMode) {
                        MacFilterMode.ALLOWLIST -> "Allowlist active • Only approved MACs permitted"
                        MacFilterMode.BLOCKLIST -> "Blocklist active • Explicitly blocked MACs denied"
                        MacFilterMode.DISABLED -> "Disabled • Tap to manage allowlist or blocklist"
                    },
                    tag = macMode.name,
                    onClick = onOpenMacFilter
                )
                NexusHairlineDivider()
                QuickActionRow(
                    icon = Icons.Outlined.Schedule,
                    iconTint = colors.band5gIndigo,
                    title = "Parental Access Schedules",
                    subtitle = "${snapshot.parentalRules.count { it.enabled }} active schedules configured on router",
                    tag = "${snapshot.parentalRules.size}",
                    onClick = onOpenParental
                )
                NexusHairlineDivider()
                QuickActionRow(
                    icon = Icons.Outlined.Speed,
                    iconTint = colors.accentCyan,
                    title = "Network Diagnostics",
                    subtitle = "Gateway reachability, DNS resolution, ICMP ping & optical health",
                    tag = "TEST",
                    onClick = onOpenDiagnostics
                )
            }
        }

        // Connected Devices Preview
        item {
            NexusSectionHeader(
                title = "Active Devices (${onlineDevices.size})",
                trailing = {
                    TextButton(onClick = onOpenAllDevices) {
                        Text("View All", color = colors.accentCyan)
                    }
                }
            )
            NexusPanel {
                if (onlineDevices.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(NexusSpacing.xl),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (snapshot.connected) "No active client sessions reported by router" else "Router offline",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textMuted
                        )
                    }
                } else {
                    onlineDevices.take(6).forEachIndexed { index, device ->
                        if (index > 0) NexusHairlineDivider()
                        DevicePreviewRow(
                            device = device,
                            onClick = { onOpenDevice(device.macAddress) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryGridCell(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color,
    sublabel: String,
    modifier: Modifier = Modifier,
    sublabelColor: androidx.compose.ui.graphics.Color = NexusTheme.colors.textMuted
) {
    Column(
        modifier = modifier.padding(NexusSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            style = NexusTypography.sectionLabel,
            color = NexusTheme.colors.textMuted,
            maxLines = 1
        )
        Text(
            text = value,
            style = NexusTypography.monoValue.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = sublabel,
            style = NexusTypography.monoSmall,
            color = sublabelColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun QuickActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: androidx.compose.ui.graphics.Color,
    title: String,
    subtitle: String,
    tag: String,
    onClick: () -> Unit
) {
    val colors = NexusTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = NexusSpacing.lg, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NexusSpacing.md)
    ) {
        Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        NexusStatusTag(label = tag, color = iconTint, backgroundColor = iconTint.copy(alpha = 0.14f))
        Icon(
            imageVector = Icons.Outlined.ChevronRight,
            contentDescription = null,
            tint = colors.textMuted,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
fun DevicePreviewRow(
    device: ManagedDevice,
    onClick: () -> Unit
) {
    val colors = NexusTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = NexusSpacing.lg, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NexusSpacing.md)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(NexusRadius.sm))
                .background(
                    when {
                        !device.trusted && device.online -> colors.telemetryAmberSoft
                        device.isThisDevice -> colors.accentCyanSoft
                        else -> colors.surfaceElevated
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = deviceIconVector(device.iconKey),
                contentDescription = null,
                tint = when {
                    !device.trusted && device.online -> colors.telemetryAmber
                    device.isThisDevice -> colors.accentCyan
                    device.online -> colors.textPrimary
                    else -> colors.textMuted
                },
                modifier = Modifier.size(18.dp)
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = device.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (device.online) colors.textPrimary else colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (device.isThisDevice) {
                    NexusStatusTag("THIS DEVICE", colors.accentCyan, colors.accentCyanSoft)
                } else if (!device.trusted) {
                    NexusStatusTag("UNKNOWN", colors.telemetryAmber, colors.telemetryAmberSoft)
                }
            }
            Text(
                text = "${device.ipAddress.ifBlank { "No IP" }} • ${device.macAddress}",
                style = NexusTypography.monoSmall,
                color = colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (device.online && device.medium != ConnectionMedium.ETHERNET) {
                    SignalStrengthBars(rssiDbm = device.rssiDbm)
                }
                Text(
                    text = when {
                        !device.online -> "OFFLINE"
                        device.medium == ConnectionMedium.WIFI_5G -> "5 GHz"
                        device.medium == ConnectionMedium.WIFI_24G -> "2.4 GHz"
                        device.medium == ConnectionMedium.ETHERNET -> "ETH"
                        else -> "ONLINE"
                    },
                    style = NexusTypography.monoSmall,
                    color = when {
                        !device.online -> colors.textMuted
                        device.medium == ConnectionMedium.WIFI_5G -> colors.band5gIndigo
                        device.medium == ConnectionMedium.ETHERNET -> colors.signalEmerald
                        else -> colors.accentCyan
                    }
                )
            }
            device.rssiDbm?.let { rssi ->
                if (device.online) {
                    Text(
                        text = "$rssi dBm",
                        style = NexusTypography.monoSmall,
                        color = colors.textMuted
                    )
                }
            }
        }
    }
}
