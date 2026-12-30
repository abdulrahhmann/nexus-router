package com.nexus.router.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.nexus.router.core.data.db.AuditLogEntity
import com.nexus.router.core.data.prefs.AppThemeMode
import com.nexus.router.core.data.prefs.NexusSettings
import com.nexus.router.core.designsystem.components.NexusHairlineDivider
import com.nexus.router.core.designsystem.components.NexusPanel
import com.nexus.router.core.designsystem.components.NexusSectionHeader
import com.nexus.router.core.designsystem.components.NexusSegmentedControl
import com.nexus.router.core.designsystem.components.NexusStatusTag
import com.nexus.router.core.designsystem.components.NexusTelemetryRow
import com.nexus.router.core.designsystem.theme.NexusRadius
import com.nexus.router.core.designsystem.theme.NexusSpacing
import com.nexus.router.core.designsystem.theme.NexusTheme
import com.nexus.router.core.designsystem.theme.NexusTypography
import com.nexus.router.ui.NexusViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    settings: NexusSettings,
    auditLogs: List<AuditLogEntity>,
    canUseBiometrics: Boolean,
    viewModel: NexusViewModel,
    onBack: () -> Unit
) {
    val colors = NexusTheme.colors
    var confirmReboot by remember { mutableStateOf(false) }
    var confirmForget by remember { mutableStateOf(false) }
    val timeFmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas),
        contentPadding = PaddingValues(
            start = NexusSpacing.lg,
            end = NexusSpacing.lg,
            top = NexusSpacing.sm,
            bottom = 104.dp
        ),
        verticalArrangement = Arrangement.spacedBy(NexusSpacing.md)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
                }
                Text("Settings", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
            }
        }

        // Visual Appearance
        item {
            NexusSectionHeader(title = "Appearance")
            NexusPanel {
                Column(
                    modifier = Modifier.padding(NexusSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(NexusSpacing.sm)
                ) {
                    Text("THEME", style = NexusTypography.sectionLabel, color = colors.textMuted)
                    NexusSegmentedControl(
                        options = listOf(
                            AppThemeMode.DARK to "Dark",
                            AppThemeMode.LIGHT to "Light",
                            AppThemeMode.SYSTEM to "System"
                        ),
                        selected = settings.themeMode,
                        onSelect = { viewModel.setThemeMode(it) }
                    )
                }
            }
        }

        // Connection & Polling
        item {
            NexusSectionHeader(title = "Router Connection & Polling")
            NexusPanel {
                SettingsToggleRow(
                    title = "Automatic Gateway Discovery",
                    subtitle = "Detect local Wi-Fi default gateway automatically",
                    checked = settings.autoDiscoverGateway,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(autoDiscoverGateway = v) } }
                )
                NexusHairlineDivider()
                NexusTelemetryRow("Configured Gateway", "${if (settings.useHttps) "https" else "http"}://${settings.routerHost}:${settings.routerPort}")
                NexusHairlineDivider()
                Column(
                    modifier = Modifier.padding(NexusSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("LIVE REFRESH INTERVAL", style = NexusTypography.sectionLabel, color = colors.textMuted)
                    NexusSegmentedControl(
                        options = listOf(5 to "5s", 10 to "10s", 15 to "15s", 30 to "30s"),
                        selected = settings.refreshIntervalSeconds,
                        onSelect = { sec -> viewModel.updateSettings { it.copy(refreshIntervalSeconds = sec) } }
                    )
                }
                NexusHairlineDivider()
                Column(
                    modifier = Modifier.padding(NexusSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("REQUEST TIMEOUT", style = NexusTypography.sectionLabel, color = colors.textMuted)
                    NexusSegmentedControl(
                        options = listOf(8 to "8s", 12 to "12s", 20 to "20s", 30 to "30s"),
                        selected = settings.timeoutSeconds,
                        onSelect = { sec -> viewModel.updateSettings { it.copy(timeoutSeconds = sec) } }
                    )
                }
                NexusHairlineDivider()
                Column(
                    modifier = Modifier.padding(NexusSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("BACKGROUND MONITOR (WI-FI ONLY)", style = NexusTypography.sectionLabel, color = colors.textMuted)
                    NexusSegmentedControl(
                        options = listOf(15 to "15m", 30 to "30m", 60 to "60m"),
                        selected = settings.backgroundMonitorMinutes,
                        onSelect = { mins -> viewModel.updateSettings { it.copy(backgroundMonitorMinutes = mins) } }
                    )
                }
            }
        }

        // App Security
        item {
            NexusSectionHeader(title = "Application Security")
            NexusPanel {
                SettingsToggleRow(
                    title = "Biometric Application Lock",
                    subtitle = if (canUseBiometrics) {
                        "Require fingerprint, face, or device PIN when opening NEXUS"
                    } else {
                        "No biometric or device screen lock enrolled on this phone"
                    },
                    checked = settings.biometricLockEnabled,
                    enabled = canUseBiometrics,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(biometricLockEnabled = v) } }
                )
                NexusHairlineDivider()
                NexusTelemetryRow("Credential Vault", "Android Keystore AES-256-GCM", valueColor = colors.signalEmerald)
            }
        }

        // Notification Preferences
        item {
            NexusSectionHeader(title = "Notifications & Monitoring")
            NexusPanel {
                SettingsToggleRow(
                    title = "New Devices Joining",
                    subtitle = "Alert when a previously unseen device connects",
                    checked = settings.notifyNewDevice,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(notifyNewDevice = v) } }
                )
                NexusHairlineDivider()
                SettingsToggleRow(
                    title = "Unknown Devices Connecting",
                    subtitle = "Alert when an untrusted MAC address appears online",
                    checked = settings.notifyUnknownDevice,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(notifyUnknownDevice = v) } }
                )
                NexusHairlineDivider()
                SettingsToggleRow(
                    title = "Router Disconnection",
                    subtitle = "Notify when ZTE F670L becomes unreachable",
                    checked = settings.notifyRouterOffline,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(notifyRouterOffline = v) } }
                )
                NexusHairlineDivider()
                SettingsToggleRow(
                    title = "Internet (WAN) Disconnection",
                    subtitle = "Notify when fiber WAN uplink drops",
                    checked = settings.notifyInternetOffline,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(notifyInternetOffline = v) } }
                )
                NexusHairlineDivider()
                SettingsToggleRow(
                    title = "Router Back Online",
                    subtitle = "Notify when connectivity to the gateway recovers",
                    checked = settings.notifyRouterBackOnline,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(notifyRouterBackOnline = v) } }
                )
                NexusHairlineDivider()
                SettingsToggleRow(
                    title = "Configuration Change Confirmations",
                    subtitle = "Confirm applied MAC filter and security updates",
                    checked = settings.notifyConfigChanges,
                    onCheckedChange = { v -> viewModel.updateSettings { it.copy(notifyConfigChanges = v) } }
                )
            }
        }

        // Maintenance & Session Actions
        item {
            NexusSectionHeader(title = "Router & Session Actions")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NexusSpacing.sm)
            ) {
                OutlinedButton(
                    onClick = { confirmReboot = true },
                    shape = RoundedCornerShape(NexusRadius.sm),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.RestartAlt, contentDescription = null, tint = colors.telemetryAmber, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Reboot Router", color = colors.textPrimary)
                }
                OutlinedButton(
                    onClick = { confirmForget = true },
                    shape = RoundedCornerShape(NexusRadius.sm),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null, tint = colors.alertCrimson, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Sign Out", color = colors.alertCrimson)
                }
            }
        }

        // Configuration Audit Log
        item {
            NexusSectionHeader(title = "Recent Activity Audit (${auditLogs.size})")
            NexusPanel {
                if (auditLogs.isEmpty()) {
                    Text(
                        "No configuration changes logged yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                        modifier = Modifier.padding(NexusSpacing.lg)
                    )
                } else {
                    auditLogs.take(12).forEachIndexed { idx, log ->
                        if (idx > 0) NexusHairlineDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = NexusSpacing.lg, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(log.action, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                                Text(
                                    "${log.category} • ${log.detail.ifBlank { timeFmt.format(Date(log.timestampMs)) }}",
                                    style = NexusTypography.monoSmall,
                                    color = colors.textMuted
                                )
                            }
                            NexusStatusTag(
                                label = if (log.success) "OK" else "FAIL",
                                color = if (log.success) colors.signalEmerald else colors.alertCrimson,
                                backgroundColor = if (log.success) colors.signalEmeraldSoft else colors.alertCrimsonSoft
                            )
                        }
                    }
                }
            }
        }
    }

    if (confirmReboot) {
        AlertDialog(
            onDismissRequest = { confirmReboot = false },
            title = { Text("Reboot ZTE ZXHN F670L?") },
            text = { Text("All Wi-Fi, Ethernet, and internet connections will drop for approximately 60–90 seconds while the ONT restarts.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.rebootRouter()
                        confirmReboot = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.telemetryAmber, contentColor = colors.canvas)
                ) { Text("Reboot Now", fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmReboot = false }) { Text("Cancel") }
            }
        )
    }

    if (confirmForget) {
        AlertDialog(
            onDismissRequest = { confirmForget = false },
            title = { Text("Sign Out & Wipe Credentials?") },
            text = { Text("This ends the router session, stops background monitoring, and permanently erases stored administrator credentials from Android Keystore.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.disconnect(forgetCredentials = true)
                        confirmForget = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.alertCrimson, contentColor = colors.canvas)
                ) { Text("Sign Out & Wipe", fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmForget = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = NexusTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = NexusSpacing.lg, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = NexusSpacing.md)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.textMuted)
        }
        Switch(checked = checked, enabled = enabled, onCheckedChange = onCheckedChange)
    }
}
