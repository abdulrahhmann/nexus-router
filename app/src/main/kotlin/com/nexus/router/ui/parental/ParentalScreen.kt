package com.nexus.router.ui.parental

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Schedule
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nexus.router.core.data.repo.ManagedDevice
import com.nexus.router.core.designsystem.components.NexusHairlineDivider
import com.nexus.router.core.designsystem.components.NexusPanel
import com.nexus.router.core.designsystem.components.NexusSectionHeader
import com.nexus.router.core.designsystem.components.NexusSegmentedControl
import com.nexus.router.core.designsystem.theme.NexusRadius
import com.nexus.router.core.designsystem.theme.NexusSpacing
import com.nexus.router.core.designsystem.theme.NexusTheme
import com.nexus.router.core.designsystem.theme.NexusTypography
import com.nexus.router.core.router.model.CapabilityStatus
import com.nexus.router.core.router.model.MacValidator
import com.nexus.router.core.router.model.ParentalControlRule
import com.nexus.router.core.router.model.RouterCapability
import com.nexus.router.core.router.model.RouterSnapshot
import com.nexus.router.core.router.model.UrlFilterMode
import com.nexus.router.ui.NexusViewModel
import com.nexus.router.ui.wifi.CapabilityPill

/**
 * Parental Controls & Internet Access Scheduling — strictly separate from MAC Address Filtering.
 * Backed by ZTE ZXHN F670L `firewall_parentctrl_lua.lua` and `firewall_urlfilter_m.lua`.
 */
@Composable
fun ParentalScreen(
    snapshot: RouterSnapshot,
    devices: List<ManagedDevice>,
    isBusy: Boolean,
    viewModel: NexusViewModel,
    onBack: () -> Unit
) {
    val colors = NexusTheme.colors
    val parentalCap = snapshot.capabilities[RouterCapability.PARENTAL_CONTROLS]
    val urlCap = snapshot.capabilities[RouterCapability.URL_FILTER]
    val urlFilter = snapshot.urlFilter

    var showCreateSchedule by remember { mutableStateOf(false) }
    var showAddUrlRule by remember { mutableStateOf(false) }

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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
                }
                Column {
                    Text("Parental Controls", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
                    Text(
                        "Time-based internet access schedules & website filtering (separate from MAC Filter)",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted
                    )
                }
            }
        }

        // Access Schedules (`firewall_parentctrl_lua.lua`)
        item {
            NexusSectionHeader(
                title = "Device Access Schedules (${snapshot.parentalRules.size})",
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CapabilityPill(parentalCap)
                        if (parentalCap?.status != CapabilityStatus.UNSUPPORTED) {
                            IconButton(
                                onClick = { showCreateSchedule = true },
                                enabled = !isBusy,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = "Add schedule", tint = colors.accentCyan)
                            }
                        }
                    }
                }
            )
            NexusPanel {
                if (parentalCap?.status == CapabilityStatus.UNSUPPORTED) {
                    Box(modifier = Modifier.padding(NexusSpacing.lg)) {
                        Text(
                            parentalCap.reason ?: "Parental control scheduling is not exposed by this firmware.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textMuted
                        )
                    }
                } else if (snapshot.parentalRules.isEmpty()) {
                    Box(modifier = Modifier.padding(NexusSpacing.xl), contentAlignment = Alignment.Center) {
                        Text(
                            "No access schedules configured. Tap + to create a time window for a device (e.g., restrict internet 23:00–08:00).",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textMuted
                        )
                    }
                } else {
                    snapshot.parentalRules.forEachIndexed { idx, rule ->
                        if (idx > 0) NexusHairlineDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = NexusSpacing.lg, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(NexusSpacing.md)
                        ) {
                            Icon(
                                Icons.Outlined.Schedule,
                                contentDescription = null,
                                tint = if (rule.enabled) colors.band5gIndigo else colors.textMuted,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rule.name.ifBlank { "Schedule" }, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                                Text(
                                    "${rule.macAddress} • ${rule.startTimeFormatted}–${rule.endTimeFormatted}",
                                    style = NexusTypography.monoSmall,
                                    color = colors.textSecondary
                                )
                                Text(
                                    formatDaysMask(rule.daysMask) + " • " +
                                        if (rule.filterMode == "NotAllowed") "Block internet during window" else rule.filterMode,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textMuted
                                )
                            }
                            Switch(
                                checked = rule.enabled,
                                enabled = !isBusy,
                                onCheckedChange = { enabled ->
                                    viewModel.saveParentalRule(rule.copy(enabled = enabled))
                                }
                            )
                            IconButton(
                                onClick = { viewModel.deleteParentalRule(rule.instId) },
                                enabled = !isBusy,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete", tint = colors.alertCrimson, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        // Website / URL Filtering (`firewall_urlfilter_m.lua`)
        item {
            NexusSectionHeader(
                title = "Website Restrictions (URL Filter)",
                trailing = { CapabilityPill(urlCap) }
            )
            NexusPanel {
                if (urlFilter == null || urlCap?.status == CapabilityStatus.UNSUPPORTED) {
                    Box(modifier = Modifier.padding(NexusSpacing.lg)) {
                        Text(
                            urlCap?.reason ?: "Website/URL filtering requires superadmin privileges on this F670L firmware.",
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
                        Text("Enable Website Filter", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                        Switch(
                            checked = urlFilter.enabled,
                            enabled = !isBusy,
                            onCheckedChange = { viewModel.setUrlFilterPolicy(it, urlFilter.mode) }
                        )
                    }
                    NexusHairlineDivider()
                    Column(
                        modifier = Modifier.padding(NexusSpacing.lg),
                        verticalArrangement = Arrangement.spacedBy(NexusSpacing.sm)
                    ) {
                        NexusSegmentedControl(
                            options = listOf(
                                UrlFilterMode.BLOCKLIST to "Block Listed Sites",
                                UrlFilterMode.ALLOWLIST to "Allow Only Listed"
                            ),
                            selected = urlFilter.mode,
                            onSelect = { mode ->
                                if (!isBusy && mode != urlFilter.mode) {
                                    viewModel.setUrlFilterPolicy(urlFilter.enabled, mode)
                                }
                            }
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(onClick = { showAddUrlRule = true }, enabled = !isBusy) {
                                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.accentCyan)
                                Spacer(Modifier.width(4.dp))
                                Text("Add Website", color = colors.accentCyan)
                            }
                        }
                    }

                    urlFilter.rules.forEach { rule ->
                        NexusHairlineDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = NexusSpacing.lg, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(NexusSpacing.md)
                        ) {
                            Icon(Icons.Outlined.Language, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rule.name.ifBlank { rule.url }, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                                Text(rule.url, style = NexusTypography.monoSmall, color = colors.textMuted)
                            }
                            IconButton(
                                onClick = { viewModel.deleteUrlFilterRule(rule.instId, rule.name, rule.url) },
                                enabled = !isBusy
                            ) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove URL", tint = colors.alertCrimson, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateSchedule) {
        CreateParentalScheduleDialog(
            devices = devices,
            onDismiss = { showCreateSchedule = false },
            onSave = { rule ->
                viewModel.saveParentalRule(rule)
                showCreateSchedule = false
            }
        )
    }

    if (showAddUrlRule) {
        var name by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddUrlRule = false },
            title = { Text("Add Website Restriction") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(NexusSpacing.md)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Rule Label") },
                        placeholder = { Text("e.g. Social Media") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("Domain / URL Keyword") },
                        placeholder = { Text("example.com") },
                        textStyle = NexusTypography.monoValue,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.addUrlFilterRule(name, url)
                        showAddUrlRule = false
                    },
                    enabled = url.isNotBlank()
                ) { Text("Add Rule") }
            },
            dismissButton = {
                TextButton(onClick = { showAddUrlRule = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun CreateParentalScheduleDialog(
    devices: List<ManagedDevice>,
    onDismiss: () -> Unit,
    onSave: (ParentalControlRule) -> Unit
) {
    val colors = NexusTheme.colors
    var name by remember { mutableStateOf("") }
    var mac by remember { mutableStateOf(devices.firstOrNull { !it.isThisDevice }?.macAddress.orEmpty()) }
    var startHour by remember { mutableStateOf("23") }
    var startMin by remember { mutableStateOf("00") }
    var endHour by remember { mutableStateOf("08") }
    var endMin by remember { mutableStateOf("00") }
    var daysMask by remember { mutableIntStateOf(127) }

    val dayLabels = listOf("Sun" to 1, "Mon" to 2, "Tue" to 4, "Wed" to 8, "Thu" to 16, "Fri" to 32, "Sat" to 64)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Internet Access Schedule") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(NexusSpacing.md)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(31) },
                    label = { Text("Schedule Name") },
                    placeholder = { Text("e.g. Bedtime Pause") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (devices.isNotEmpty()) {
                    Text("PICK DEVICE", style = NexusTypography.sectionLabel, color = colors.textMuted)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        devices.take(8).forEach { dev ->
                            val sel = mac.equals(dev.macAddress, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(NexusRadius.xs))
                                    .background(if (sel) colors.accentCyanSoft else colors.surfaceElevated)
                                    .border(1.dp, if (sel) colors.accentCyan else colors.hairline, RoundedCornerShape(NexusRadius.xs))
                                    .clickable {
                                        mac = dev.macAddress
                                        if (name.isBlank()) name = dev.displayName
                                    }
                                    .padding(horizontal = 8.dp, vertical = 5.dp)
                            ) {
                                Text(dev.displayName, style = MaterialTheme.typography.labelSmall, color = if (sel) colors.accentCyan else colors.textSecondary)
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = mac,
                    onValueChange = { mac = it.uppercase().take(17) },
                    label = { Text("Target Device MAC") },
                    textStyle = NexusTypography.monoValue,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("RESTRICTED WINDOW (24H)", style = NexusTypography.sectionLabel, color = colors.textMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = startHour,
                        onValueChange = { startHour = it.filter(Char::isDigit).take(2) },
                        label = { Text("Start H") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = startMin,
                        onValueChange = { startMin = it.filter(Char::isDigit).take(2) },
                        label = { Text("Start M") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = endHour,
                        onValueChange = { endHour = it.filter(Char::isDigit).take(2) },
                        label = { Text("End H") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = endMin,
                        onValueChange = { endMin = it.filter(Char::isDigit).take(2) },
                        label = { Text("End M") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Text("ACTIVE DAYS", style = NexusTypography.sectionLabel, color = colors.textMuted)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    dayLabels.forEach { (label, bit) ->
                        val active = (daysMask and bit) != 0
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(NexusRadius.xs))
                                .background(if (active) colors.band5gIndigoSoft else colors.surfaceElevated)
                                .border(1.dp, if (active) colors.band5gIndigo else colors.hairline, RoundedCornerShape(NexusRadius.xs))
                                .clickable { daysMask = daysMask xor bit }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Text(label, style = MaterialTheme.typography.labelSmall, color = if (active) colors.band5gIndigo else colors.textMuted)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        ParentalControlRule(
                            instId = "-1",
                            name = name.ifBlank { "Access Schedule" },
                            macAddress = MacValidator.normalize(mac),
                            enabled = true,
                            daysMask = daysMask.coerceAtLeast(1),
                            startHour = (startHour.toIntOrNull() ?: 23).coerceIn(0, 23),
                            startMinute = (startMin.toIntOrNull() ?: 0).coerceIn(0, 59),
                            endHour = (endHour.toIntOrNull() ?: 8).coerceIn(0, 23),
                            endMinute = (endMin.toIntOrNull() ?: 0).coerceIn(0, 59)
                        )
                    )
                },
                enabled = MacValidator.isValid(mac) && daysMask > 0,
                colors = ButtonDefaults.buttonColors(containerColor = colors.accentCyan, contentColor = colors.canvas)
            ) {
                Text("Save Schedule", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun formatDaysMask(mask: Int): String {
    if (mask == 127) return "Every day"
    if (mask == 62) return "Weekdays"
    if (mask == 65) return "Weekends"
    val labels = listOf("Sun" to 1, "Mon" to 2, "Tue" to 4, "Wed" to 8, "Thu" to 16, "Fri" to 32, "Sat" to 64)
    return labels.filter { (mask and it.second) != 0 }.joinToString(", ") { it.first }.ifBlank { "Custom" }
}
