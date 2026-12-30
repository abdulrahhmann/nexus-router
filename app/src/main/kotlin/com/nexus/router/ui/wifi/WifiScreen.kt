package com.nexus.router.ui.wifi

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.nexus.router.core.designsystem.components.NexusHairlineDivider
import com.nexus.router.core.designsystem.components.NexusPanel
import com.nexus.router.core.designsystem.components.NexusSectionHeader
import com.nexus.router.core.designsystem.components.NexusStatusTag
import com.nexus.router.core.designsystem.components.NexusTelemetryRow
import com.nexus.router.core.designsystem.theme.NexusRadius
import com.nexus.router.core.designsystem.theme.NexusSpacing
import com.nexus.router.core.designsystem.theme.NexusTheme
import com.nexus.router.core.designsystem.theme.NexusTypography
import com.nexus.router.core.router.model.CapabilityEntry
import com.nexus.router.core.router.model.CapabilityStatus
import com.nexus.router.core.router.model.RouterCapability
import com.nexus.router.core.router.model.WifiBand
import com.nexus.router.core.router.model.WifiRadioConfig
import com.nexus.router.core.router.model.WifiSsidSlot
import com.nexus.router.core.router.model.WifiState
import com.nexus.router.ui.NexusViewModel

@Composable
fun WifiScreen(
    wifiState: WifiState,
    capabilities: Map<RouterCapability, CapabilityEntry>,
    isBusy: Boolean,
    viewModel: NexusViewModel
) {
    val colors = NexusTheme.colors
    var editingSsid by remember { mutableStateOf<WifiSsidSlot?>(null) }
    var editingRadio by remember { mutableStateOf<WifiRadioConfig?>(null) }
    var revealedSsidIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    val ssidCap = capabilities[RouterCapability.WIFI_SSID_CONFIG]
    val rfCap = capabilities[RouterCapability.WIFI_RF_CONFIG]
    val primarySsids = wifiState.ssids.filter { !it.isGuestCandidate }
    val guestSsids = wifiState.ssids.filter { it.isGuestCandidate }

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
                Text("Wi-Fi Management", style = MaterialTheme.typography.headlineSmall, color = colors.textPrimary)
                Text(
                    "Dual-band 2.4 GHz & 5 GHz radios, SSIDs, security, and guest networks",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted
                )
            }
        }

        // Primary Wireless Networks (2.4 GHz & 5 GHz)
        item {
            NexusSectionHeader(
                title = "Primary Wireless Networks",
                trailing = { CapabilityPill(ssidCap) }
            )
            NexusPanel {
                if (primarySsids.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(NexusSpacing.lg)
                    ) {
                        Text(
                            text = ssidCap?.reason ?: "No Wi-Fi SSID slots reported by router.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textMuted
                        )
                    }
                } else {
                    primarySsids.forEachIndexed { idx, slot ->
                        if (idx > 0) NexusHairlineDivider()
                        SsidRow(
                            slot = slot,
                            passwordVisible = slot.instId in revealedSsidIds,
                            canEdit = ssidCap?.status != CapabilityStatus.UNSUPPORTED && !isBusy,
                            onToggleReveal = {
                                revealedSsidIds = if (slot.instId in revealedSsidIds) {
                                    revealedSsidIds - slot.instId
                                } else {
                                    revealedSsidIds + slot.instId
                                }
                            },
                            onEdit = { editingSsid = slot }
                        )
                    }
                }
            }
        }

        // Guest Wi-Fi Networks (Secondary SSID slots: SSID2 / SSID6)
        item {
            val guestCap = capabilities[RouterCapability.GUEST_WIFI]
            NexusSectionHeader(
                title = "Guest Wi-Fi Networks",
                trailing = { CapabilityPill(guestCap) }
            )
            NexusPanel {
                if (guestSsids.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(NexusSpacing.lg)
                    ) {
                        Text(
                            text = guestCap?.reason ?: "Guest SSID slots are not exposed by this F670L firmware.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textMuted
                        )
                    }
                } else {
                    guestSsids.forEachIndexed { idx, slot ->
                        if (idx > 0) NexusHairlineDivider()
                        SsidRow(
                            slot = slot,
                            passwordVisible = slot.instId in revealedSsidIds,
                            canEdit = ssidCap?.status != CapabilityStatus.UNSUPPORTED && !isBusy,
                            onToggleReveal = {
                                revealedSsidIds = if (slot.instId in revealedSsidIds) {
                                    revealedSsidIds - slot.instId
                                } else {
                                    revealedSsidIds + slot.instId
                                }
                            },
                            onEdit = { editingSsid = slot }
                        )
                    }
                }
            }
        }

        // Radio RF Configuration (2.4 GHz & 5 GHz Channels, Bandwidth, Power)
        item {
            NexusSectionHeader(
                title = "Radio & Channel Configuration",
                trailing = { CapabilityPill(rfCap) }
            )
            NexusPanel {
                if (wifiState.radios.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(NexusSpacing.lg)
                    ) {
                        Text(
                            text = rfCap?.reason ?: "Radio RF configuration is not exposed for this router account.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textMuted
                        )
                    }
                } else {
                    wifiState.radios.forEachIndexed { idx, radio ->
                        if (idx > 0) NexusHairlineDivider()
                        RadioConfigRow(
                            radio = radio,
                            canEdit = rfCap?.status != CapabilityStatus.UNSUPPORTED && !isBusy,
                            onConfigure = { editingRadio = radio }
                        )
                    }
                }
            }
        }
    }

    editingSsid?.let { slot ->
        EditSsidDialog(
            slot = slot,
            onDismiss = { editingSsid = null },
            onSave = { essid, enabled, hidden, secMode, newPass ->
                viewModel.updateSsid(slot.instId, essid, enabled, hidden, secMode, newPass)
                editingSsid = null
            }
        )
    }

    editingRadio?.let { radio ->
        EditRadioDialog(
            radio = radio,
            onDismiss = { editingRadio = null },
            onSave = { enabled, autoCh, channel, bw ->
                viewModel.updateRadio(radio.instId, enabled, autoCh, channel, bw)
                editingRadio = null
            }
        )
    }
}

@Composable
private fun SsidRow(
    slot: WifiSsidSlot,
    passwordVisible: Boolean,
    canEdit: Boolean,
    onToggleReveal: () -> Unit,
    onEdit: () -> Unit
) {
    val colors = NexusTheme.colors
    val bandColor = if (slot.band == WifiBand.BAND_5G) colors.band5gIndigo else colors.accentCyan

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(NexusSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Wifi,
                    contentDescription = null,
                    tint = if (slot.enabled) bandColor else colors.textMuted,
                    modifier = Modifier.size(18.dp)
                )
                Column {
                    Text(slot.essid, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                    Text(
                        "${slot.band.label} • ${slot.alias} • ${slot.securityMode}" +
                            if (slot.hidden) " • Hidden" else "",
                        style = NexusTypography.monoSmall,
                        color = colors.textMuted
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                NexusStatusTag(
                    label = if (slot.enabled) "ON" else "OFF",
                    color = if (slot.enabled) colors.signalEmerald else colors.textMuted,
                    backgroundColor = if (slot.enabled) colors.signalEmeraldSoft else colors.surfaceElevated
                )
                if (canEdit) {
                    IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Outlined.Edit, contentDescription = "Edit SSID", tint = colors.accentCyan, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        if (!slot.password.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(NexusRadius.xs))
                    .background(colors.canvas)
                    .border(1.dp, colors.hairline, RoundedCornerShape(NexusRadius.xs))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (passwordVisible) slot.password!! else "•".repeat(slot.password!!.length.coerceIn(8, 16)),
                    style = NexusTypography.monoSmall,
                    color = colors.textSecondary
                )
                IconButton(onClick = onToggleReveal, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = if (passwordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = "Show/hide password",
                        tint = colors.textMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun RadioConfigRow(
    radio: WifiRadioConfig,
    canEdit: Boolean,
    onConfigure: () -> Unit
) {
    val colors = NexusTheme.colors
    val bandColor = if (radio.band == WifiBand.BAND_5G) colors.band5gIndigo else colors.accentCyan
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = NexusSpacing.lg, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NexusStatusTag(radio.band.label, bandColor, bandColor.copy(alpha = 0.14f))
                Text(
                    text = if (radio.enabled) "Radio Active" else "Radio Disabled",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (radio.enabled) colors.textPrimary else colors.textMuted
                )
            }
            if (canEdit) {
                IconButton(onClick = onConfigure, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Outlined.Tune, contentDescription = "Configure radio", tint = colors.accentCyan, modifier = Modifier.size(18.dp))
                }
            }
        }
        NexusTelemetryRow(
            "Channel",
            if (radio.autoChannel) "Auto (Ch ${radio.channelInUse.ifBlank { "—" }})" else "Channel ${radio.channel}"
        )
        NexusTelemetryRow("Channel Width", radio.bandwidth)
        if (radio.standard.isNotBlank()) {
            NexusTelemetryRow("802.11 Mode", radio.standard)
        }
        if (radio.txPower.isNotBlank()) {
            NexusTelemetryRow("TX Power", "${radio.txPower}%")
        }
    }
}

@Composable
fun CapabilityPill(entry: CapabilityEntry?) {
    val colors = NexusTheme.colors
    val status = entry?.status ?: CapabilityStatus.NOT_INVESTIGATED
    val (label, fg, bg) = when (status) {
        CapabilityStatus.SUPPORTED -> Triple("SUPPORTED", colors.signalEmerald, colors.signalEmeraldSoft)
        CapabilityStatus.UNSUPPORTED -> Triple("UNSUPPORTED", colors.alertCrimson, colors.alertCrimsonSoft)
        CapabilityStatus.TEMPORARILY_UNAVAILABLE -> Triple("UNAVAILABLE", colors.telemetryAmber, colors.telemetryAmberSoft)
        CapabilityStatus.NOT_INVESTIGATED -> Triple("UNPROBED", colors.textMuted, colors.surfaceElevated)
    }
    NexusStatusTag(label = label, color = fg, backgroundColor = bg)
}

@Composable
private fun EditSsidDialog(
    slot: WifiSsidSlot,
    onDismiss: () -> Unit,
    onSave: (String, Boolean, Boolean, String, String?) -> Unit
) {
    val colors = NexusTheme.colors
    var essid by remember { mutableStateOf(slot.essid) }
    var enabled by remember { mutableStateOf(slot.enabled) }
    var hidden by remember { mutableStateOf(slot.hidden) }
    var securityMode by remember { mutableStateOf(slot.securityMode) }
    var newPassword by remember { mutableStateOf(slot.password.orEmpty()) }
    var showPass by remember { mutableStateOf(false) }

    val securityModes = listOf("WPA2-PSK (AES)", "WPA/WPA2-PSK", "Open")
    val passValid = securityMode == "Open" || newPassword.isEmpty() || (newPassword.length in 8..63)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Configure ${slot.alias} (${slot.band.label})") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(NexusSpacing.md)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Enable Network", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
                OutlinedTextField(
                    value = essid,
                    onValueChange = { essid = it.take(32) },
                    label = { Text("Wi-Fi Name (SSID)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("SECURITY", style = NexusTypography.sectionLabel, color = colors.textMuted)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    securityModes.forEach { mode ->
                        val selected = securityMode.equals(mode, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(NexusRadius.xs))
                                .background(if (selected) colors.accentCyanSoft else colors.surfaceElevated)
                                .border(
                                    1.dp,
                                    if (selected) colors.accentCyan else colors.hairline,
                                    RoundedCornerShape(NexusRadius.xs)
                                )
                                .clickable { securityMode = mode }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(mode, style = MaterialTheme.typography.labelMedium, color = if (selected) colors.accentCyan else colors.textSecondary)
                        }
                    }
                }
                if (securityMode != "Open") {
                    OutlinedTextField(
                        value = newPassword,
                        onValueChange = { newPassword = it.take(63) },
                        label = { Text("Wi-Fi Password (8–63 chars)") },
                        singleLine = true,
                        isError = !passValid,
                        visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPass = !showPass }) {
                                Icon(
                                    if (showPass) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = "Toggle password"
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Hide SSID Broadcast", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = hidden, onCheckedChange = { hidden = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val passwordToSend = if (securityMode == "Open" || newPassword == slot.password) null else newPassword.takeIf { it.isNotEmpty() }
                    onSave(essid, enabled, hidden, securityMode, passwordToSend)
                },
                enabled = essid.isNotBlank() && passValid,
                colors = ButtonDefaults.buttonColors(containerColor = colors.accentCyan, contentColor = colors.canvas)
            ) {
                Text("Apply to Router", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun EditRadioDialog(
    radio: WifiRadioConfig,
    onDismiss: () -> Unit,
    onSave: (Boolean, Boolean, String, String) -> Unit
) {
    val colors = NexusTheme.colors
    var enabled by remember { mutableStateOf(radio.enabled) }
    var autoChannel by remember { mutableStateOf(radio.autoChannel) }
    var channel by remember { mutableStateOf(radio.channel.takeIf { it.all(Char::isDigit) } ?: if (radio.band == WifiBand.BAND_5G) "36" else "6") }
    var bandwidth by remember { mutableStateOf(radio.bandwidth) }

    val channelOptions = radio.availableChannels.ifEmpty {
        if (radio.band == WifiBand.BAND_5G) listOf("36", "40", "44", "48", "149", "153", "157", "161")
        else (1..11).map { it.toString() }
    }
    val bwOptions = if (radio.band == WifiBand.BAND_5G) listOf("20MHz", "40MHz", "80MHz") else listOf("20MHz", "40MHz", "Auto")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${radio.band.label} Radio Settings") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(NexusSpacing.md)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Radio Enabled", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Automatic Channel", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = autoChannel, onCheckedChange = { autoChannel = it })
                }
                if (!autoChannel) {
                    Text("CHANNEL", style = NexusTypography.sectionLabel, color = colors.textMuted)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        channelOptions.forEach { ch ->
                            val sel = channel == ch
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(NexusRadius.xs))
                                    .background(if (sel) colors.accentCyanSoft else colors.surfaceElevated)
                                    .border(1.dp, if (sel) colors.accentCyan else colors.hairline, RoundedCornerShape(NexusRadius.xs))
                                    .clickable { channel = ch }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(ch, style = NexusTypography.monoSmall, color = if (sel) colors.accentCyan else colors.textSecondary)
                            }
                        }
                    }
                }
                Text("CHANNEL WIDTH", style = NexusTypography.sectionLabel, color = colors.textMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    bwOptions.forEach { bw ->
                        val sel = bandwidth.equals(bw, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(NexusRadius.xs))
                                .background(if (sel) colors.accentCyanSoft else colors.surfaceElevated)
                                .border(1.dp, if (sel) colors.accentCyan else colors.hairline, RoundedCornerShape(NexusRadius.xs))
                                .clickable { bandwidth = bw }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(bw, style = NexusTypography.monoSmall, color = if (sel) colors.accentCyan else colors.textSecondary)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(enabled, autoChannel, channel, bandwidth) },
                colors = ButtonDefaults.buttonColors(containerColor = colors.accentCyan, contentColor = colors.canvas)
            ) {
                Text("Apply", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
