package com.nexus.router.ui.security

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.nexus.router.core.data.repo.AdvisorySeverity
import com.nexus.router.core.data.repo.ManagedDevice
import com.nexus.router.core.data.repo.SecurityAdvisory
import com.nexus.router.core.designsystem.components.NexusHairlineDivider
import com.nexus.router.core.designsystem.components.NexusPanel
import com.nexus.router.core.designsystem.components.NexusSectionHeader
import com.nexus.router.core.designsystem.components.NexusSegmentedControl
import com.nexus.router.core.designsystem.components.NexusStatusTag
import com.nexus.router.core.designsystem.theme.NexusRadius
import com.nexus.router.core.designsystem.theme.NexusSpacing
import com.nexus.router.core.designsystem.theme.NexusTheme
import com.nexus.router.core.designsystem.theme.NexusTypography
import com.nexus.router.core.router.model.CapabilityStatus
import com.nexus.router.core.router.model.FirewallLevel
import com.nexus.router.core.router.model.MacFilterMode
import com.nexus.router.core.router.model.RouterCapability
import com.nexus.router.core.router.model.RouterSnapshot
import com.nexus.router.ui.NexusViewModel
import com.nexus.router.ui.wifi.CapabilityPill

@Composable
fun SecurityScreen(
    snapshot: RouterSnapshot,
    devices: List<ManagedDevice>,
    advisories: List<SecurityAdvisory>,
    isBusy: Boolean,
    viewModel: NexusViewModel,
    onOpenMacFilter: () -> Unit,
    onOpenParental: () -> Unit,
    onOpenDevices: () -> Unit
) {
    val colors = NexusTheme.colors
    val sec = snapshot.security
    val caps = snapshot.capabilities
    var showChangePassword by remember { mutableStateOf(false) }

    val unknownOnline = devices.count { it.online && !it.trusted }
    val macMode = snapshot.macFilter?.effectiveMode() ?: MacFilterMode.DISABLED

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
                Text("Security Center", style = MaterialTheme.typography.headlineSmall, color = colors.textPrimary)
                Text(
                    "Configuration posture, access enforcement, firewall, WPS, UPnP & capability matrix",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted
                )
            }
        }

        // Real Evidence-Based Security Advisories (no arbitrary fake score!)
        item {
            NexusSectionHeader(title = "Security Posture Findings (${advisories.size})")
            NexusPanel {
                advisories.forEachIndexed { idx, adv ->
                    if (idx > 0) NexusHairlineDivider()
                    val (icon, tint) = when (adv.severity) {
                        AdvisorySeverity.CRITICAL -> Icons.Outlined.ErrorOutline to colors.alertCrimson
                        AdvisorySeverity.WARNING -> Icons.Outlined.WarningAmber to colors.telemetryAmber
                        AdvisorySeverity.INFO -> Icons.Outlined.Info to colors.accentCyan
                        AdvisorySeverity.OK -> Icons.Outlined.CheckCircle to colors.signalEmerald
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(NexusSpacing.lg),
                        horizontalArrangement = Arrangement.spacedBy(NexusSpacing.md),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(adv.title, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                            Text(adv.detail, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                            Text(adv.actionHint, style = NexusTypography.monoSmall, color = tint)
                        }
                    }
                }
            }
        }

        // Access Control Shortcuts
        item {
            NexusSectionHeader(title = "Access Control")
            NexusPanel {
                SecurityNavRow(
                    title = "MAC Address Filtering",
                    subtitle = "Mode: ${macMode.name}",
                    badge = macMode.name,
                    badgeColor = when (macMode) {
                        MacFilterMode.ALLOWLIST -> colors.signalEmerald
                        MacFilterMode.BLOCKLIST -> colors.telemetryAmber
                        MacFilterMode.DISABLED -> colors.textMuted
                    },
                    onClick = onOpenMacFilter
                )
                NexusHairlineDivider()
                SecurityNavRow(
                    title = "Unrecognized Devices Monitor",
                    subtitle = "$unknownOnline unrecognized client(s) currently online",
                    badge = "$unknownOnline",
                    badgeColor = if (unknownOnline > 0) colors.telemetryAmber else colors.signalEmerald,
                    onClick = onOpenDevices
                )
                NexusHairlineDivider()
                SecurityNavRow(
                    title = "Parental Controls & Website Filter",
                    subtitle = "${snapshot.parentalRules.size} device schedules • URL filter ${if (snapshot.urlFilter?.enabled == true) "ON" else "OFF"}",
                    badge = "${snapshot.parentalRules.size}",
                    badgeColor = colors.band5gIndigo,
                    onClick = onOpenParental
                )
            }
        }

        // WPS Controls
        item {
            val wpsCap = caps[RouterCapability.WPS]
            NexusSectionHeader(title = "WPS (Wi-Fi Protected Setup)", trailing = { CapabilityPill(wpsCap) })
            NexusPanel {
                val wpsStates = sec?.wpsStates.orEmpty().ifEmpty { snapshot.wifi.wpsStates }
                if (wpsStates.isEmpty()) {
                    Box(modifier = Modifier.padding(NexusSpacing.lg)) {
                        Text(
                            wpsCap?.reason ?: "WPS settings are not exposed by this firmware.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textMuted
                        )
                    }
                } else {
                    wpsStates.forEachIndexed { idx, wps ->
                        if (idx > 0) NexusHairlineDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = NexusSpacing.lg, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("WPS (${wps.band.label})", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                                Text(
                                    if (wps.enabled) "Active — Recommended OFF for stronger security" else "Disabled",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (wps.enabled) colors.telemetryAmber else colors.textMuted
                                )
                            }
                            Switch(
                                checked = wps.enabled,
                                enabled = !isBusy && wpsCap?.status != CapabilityStatus.UNSUPPORTED,
                                onCheckedChange = { viewModel.setWpsEnabled(wps.band, it) }
                            )
                        }
                    }
                }
            }
        }

        // Firewall & DoS Protection
        item {
            val fwCap = caps[RouterCapability.FIREWALL]
            NexusSectionHeader(title = "Firewall & DoS Protection", trailing = { CapabilityPill(fwCap) })
            NexusPanel {
                if (sec?.firewallEnabled == null) {
                    Box(modifier = Modifier.padding(NexusSpacing.lg)) {
                        Text(
                            fwCap?.reason ?: "Firewall settings require superadmin privileges on this F670L firmware.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textMuted
                        )
                    }
                } else {
                    val fwEnabled = sec.firewallEnabled
                    val fwLevel = sec.firewallLevel ?: FirewallLevel.MEDIUM
                    val dosEnabled = sec.dosProtectionEnabled ?: true
                    val dosThreshold = sec.dosThreshold ?: 100

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = NexusSpacing.lg, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("SPI Firewall", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                        Switch(
                            checked = fwEnabled,
                            enabled = !isBusy,
                            onCheckedChange = { viewModel.updateFirewall(it, fwLevel, dosEnabled, dosThreshold) }
                        )
                    }
                    NexusHairlineDivider()
                    Column(
                        modifier = Modifier.padding(NexusSpacing.lg),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("SECURITY LEVEL", style = NexusTypography.sectionLabel, color = colors.textMuted)
                        NexusSegmentedControl(
                            options = listOf(
                                FirewallLevel.LOW to "Low",
                                FirewallLevel.MEDIUM to "Medium",
                                FirewallLevel.HIGH to "High"
                            ),
                            selected = fwLevel,
                            onSelect = { newLevel ->
                                if (!isBusy && newLevel != fwLevel) {
                                    viewModel.updateFirewall(fwEnabled, newLevel, dosEnabled, dosThreshold)
                                }
                            }
                        )
                    }
                    NexusHairlineDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = NexusSpacing.lg, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Anti-DoS Flood Protection", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                            Text("Threshold: $dosThreshold pkt/s", style = NexusTypography.monoSmall, color = colors.textMuted)
                        }
                        Switch(
                            checked = dosEnabled,
                            enabled = !isBusy,
                            onCheckedChange = { viewModel.updateFirewall(fwEnabled, fwLevel, it, dosThreshold) }
                        )
                    }
                }
            }
        }

        // UPnP & Router Admin Password
        item {
            val upnpCap = caps[RouterCapability.UPNP]
            val passCap = caps[RouterCapability.ADMIN_PASSWORD]
            NexusSectionHeader(title = "Services & Admin Account")
            NexusPanel {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = NexusSpacing.lg, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("UPnP Port Mapping", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                        Text(
                            text = if (sec?.upnpEnabled == null) {
                                upnpCap?.reason ?: "Requires superadmin on this firmware"
                            } else if (sec.upnpEnabled) {
                                "Enabled (LAN devices may open WAN ports)"
                            } else {
                                "Disabled"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textMuted
                        )
                    }
                    if (sec?.upnpEnabled != null) {
                        Switch(
                            checked = sec.upnpEnabled,
                            enabled = !isBusy,
                            onCheckedChange = { viewModel.setUpnpEnabled(it) }
                        )
                    } else {
                        CapabilityPill(upnpCap)
                    }
                }
                NexusHairlineDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = passCap?.status != CapabilityStatus.UNSUPPORTED && !isBusy) {
                            showChangePassword = true
                        }
                        .padding(horizontal = NexusSpacing.lg, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(NexusSpacing.md),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.Key, contentDescription = null, tint = colors.accentCyan, modifier = Modifier.size(18.dp))
                        Column {
                            Text("Router Administrator Password", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                            Text(
                                text = sec?.adminUsername?.takeIf { it.isNotBlank() }?.let { "Account: $it (AES+RSA encrypted)" }
                                    ?: passCap?.reason ?: "Change F670L web admin password",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted
                            )
                        }
                    }
                    if (passCap?.status == CapabilityStatus.UNSUPPORTED) {
                        CapabilityPill(passCap)
                    } else {
                        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = colors.textMuted, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // Full Router Capability Matrix (Transparent Hardware Introspection)
        item {
            NexusSectionHeader(title = "ZTE F670L Capability Matrix (${caps.size})")
            NexusPanel {
                RouterCapability.entries.forEachIndexed { idx, cap ->
                    if (idx > 0) NexusHairlineDivider()
                    val entry = caps[cap]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = NexusSpacing.lg, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(cap.displayName, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                            Text(
                                entry?.reason ?: cap.endpointHint,
                                style = NexusTypography.monoSmall,
                                color = colors.textMuted
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        CapabilityPill(entry)
                    }
                }
            }
        }
    }

    if (showChangePassword) {
        ChangeAdminPasswordDialog(
            onDismiss = { showChangePassword = false },
            onConfirm = { cur, newPass ->
                viewModel.changeAdminPassword(cur, newPass)
                showChangePassword = false
            }
        )
    }
}

@Composable
private fun SecurityNavRow(
    title: String,
    subtitle: String,
    badge: String,
    badgeColor: androidx.compose.ui.graphics.Color,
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
        Icon(Icons.Outlined.Shield, contentDescription = null, tint = badgeColor, modifier = Modifier.size(18.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        }
        NexusStatusTag(badge, badgeColor, badgeColor.copy(alpha = 0.14f))
        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = colors.textMuted, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun ChangeAdminPasswordDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit
) {
    val colors = NexusTheme.colors
    var current by remember { mutableStateOf("") }
    var newPass by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val valid = current.isNotEmpty() && newPass.length >= 6 && newPass == confirm

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Change Router Admin Password") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(NexusSpacing.md)) {
                OutlinedTextField(
                    value = current,
                    onValueChange = { current = it },
                    label = { Text("Current Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = newPass,
                    onValueChange = { newPass = it },
                    label = { Text("New Password (min 6 chars)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it },
                    label = { Text("Confirm New Password") },
                    isError = confirm.isNotEmpty() && confirm != newPass,
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(current, newPass) },
                enabled = valid,
                colors = ButtonDefaults.buttonColors(containerColor = colors.accentCyan, contentColor = colors.canvas)
            ) {
                Text("Update Password", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
