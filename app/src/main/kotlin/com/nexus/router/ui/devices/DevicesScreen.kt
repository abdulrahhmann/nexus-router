package com.nexus.router.ui.devices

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nexus.router.core.data.db.DeviceCategory
import com.nexus.router.core.data.db.DeviceIconKey
import com.nexus.router.core.data.repo.ManagedDevice
import com.nexus.router.core.designsystem.components.NexusHairlineDivider
import com.nexus.router.core.designsystem.components.NexusPanel
import com.nexus.router.core.designsystem.components.NexusSectionHeader
import com.nexus.router.core.designsystem.components.NexusSegmentedControl
import com.nexus.router.core.designsystem.components.NexusStatusTag
import com.nexus.router.core.designsystem.components.NexusTelemetryRow
import com.nexus.router.core.designsystem.components.formatBytes
import com.nexus.router.core.designsystem.theme.NexusRadius
import com.nexus.router.core.designsystem.theme.NexusSpacing
import com.nexus.router.core.designsystem.theme.NexusTheme
import com.nexus.router.core.designsystem.theme.NexusTypography
import com.nexus.router.core.router.model.MacFilterEngine
import com.nexus.router.ui.NexusViewModel
import com.nexus.router.ui.common.deviceIconVector
import com.nexus.router.ui.dashboard.DevicePreviewRow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class DeviceStatusFilter { ALL, ONLINE, OFFLINE, UNKNOWN }

@Composable
fun DevicesScreen(
    devices: List<ManagedDevice>,
    onOpenDevice: (String) -> Unit
) {
    val colors = NexusTheme.colors
    var search by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf(DeviceStatusFilter.ALL) }
    var selectedCategory by remember { mutableStateOf<DeviceCategory?>(null) }

    val filtered = remember(devices, search, statusFilter, selectedCategory) {
        val q = search.trim().lowercase()
        devices.filter { d ->
            val matchesStatus = when (statusFilter) {
                DeviceStatusFilter.ALL -> true
                DeviceStatusFilter.ONLINE -> d.online
                DeviceStatusFilter.OFFLINE -> !d.online
                DeviceStatusFilter.UNKNOWN -> !d.trusted
            }
            val matchesCategory = selectedCategory == null || d.category == selectedCategory
            val matchesQuery = q.isEmpty() ||
                d.displayName.lowercase().contains(q) ||
                d.macAddress.lowercase().contains(q) ||
                d.ipAddress.lowercase().contains(q) ||
                d.routerHostName.lowercase().contains(q) ||
                d.description.lowercase().contains(q)
            matchesStatus && matchesCategory && matchesQuery
        }
    }

    val onlineCount = devices.count { it.online }
    val unknownCount = devices.count { !it.trusted }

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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Devices", style = MaterialTheme.typography.headlineSmall, color = colors.textPrimary)
                    Text(
                        "$onlineCount online • ${devices.size} discovered • $unknownCount unrecognized",
                        style = NexusTypography.monoSmall,
                        color = colors.textMuted
                    )
                }
            }
        }

        item {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Search name, IP, MAC, or note...") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        item {
            NexusSegmentedControl(
                options = listOf(
                    DeviceStatusFilter.ALL to "All (${devices.size})",
                    DeviceStatusFilter.ONLINE to "Online ($onlineCount)",
                    DeviceStatusFilter.OFFLINE to "Offline",
                    DeviceStatusFilter.UNKNOWN to "Unknown ($unknownCount)"
                ),
                selected = statusFilter,
                onSelect = { statusFilter = it },
                accentForOption = { opt ->
                    when (opt) {
                        DeviceStatusFilter.ONLINE -> colors.signalEmerald
                        DeviceStatusFilter.UNKNOWN -> colors.telemetryAmber
                        else -> colors.accentCyan
                    }
                }
            )
        }

        // Category Filter Strip
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(NexusSpacing.sm)
            ) {
                CategoryFilterChip(
                    label = "All Types",
                    selected = selectedCategory == null,
                    onClick = { selectedCategory = null }
                )
                DeviceCategory.entries.forEach { cat ->
                    CategoryFilterChip(
                        label = cat.label,
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = if (selectedCategory == cat) null else cat }
                    )
                }
            }
        }

        item {
            NexusPanel {
                if (filtered.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(NexusSpacing.xl),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No matching devices found",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textMuted
                        )
                    }
                } else {
                    filtered.forEachIndexed { idx, device ->
                        if (idx > 0) NexusHairlineDivider()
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
private fun CategoryFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = NexusTheme.colors
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(NexusRadius.xs))
            .background(if (selected) colors.accentCyanSoft else colors.surface)
            .border(
                1.dp,
                if (selected) colors.accentCyan.copy(alpha = 0.55f) else colors.hairline,
                RoundedCornerShape(NexusRadius.xs)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) colors.accentCyan else colors.textSecondary
        )
    }
}

@Composable
fun DeviceDetailScreen(
    macAddress: String,
    devices: List<ManagedDevice>,
    viewModel: NexusViewModel,
    onBack: () -> Unit,
    onOpenMacFilter: () -> Unit,
    onOpenParental: () -> Unit
) {
    val colors = NexusTheme.colors
    val device = devices.firstOrNull { it.macAddress.equals(macAddress, ignoreCase = true) }
    val history by viewModel.observeDeviceHistory(macAddress).collectAsState(initial = emptyList())
    val snapshot by viewModel.snapshot.collectAsState()
    var showEditDialog by remember { mutableStateOf(false) }

    if (device == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.canvas)
                .padding(NexusSpacing.lg)
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
            }
            Text("Device not found ($macAddress)", color = colors.textSecondary)
        }
        return
    }

    val dateFmt = remember { SimpleDateFormat("MMM d, HH:mm:ss", Locale.getDefault()) }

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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back",
                            tint = colors.textPrimary
                        )
                    }
                    Text("Device Inspector", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
                }
                IconButton(onClick = { showEditDialog = true }) {
                    Icon(Icons.Outlined.Edit, contentDescription = "Edit Device", tint = colors.accentCyan)
                }
            }
        }

        // Identity Header Panel
        item {
            NexusPanel(
                borderColor = if (!device.trusted && device.online) colors.telemetryAmber.copy(alpha = 0.55f) else colors.hairline
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(NexusSpacing.lg),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NexusSpacing.md)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(NexusRadius.md))
                            .background(if (device.trusted) colors.signalEmeraldSoft else colors.telemetryAmberSoft),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = deviceIconVector(device.iconKey),
                            contentDescription = null,
                            tint = if (device.trusted) colors.signalEmerald else colors.telemetryAmber,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(device.displayName, style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
                        Text(
                            "${device.category.label} • ${device.macAddress}",
                            style = NexusTypography.monoSmall,
                            color = colors.textSecondary
                        )
                        if (device.description.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(device.description, style = MaterialTheme.typography.bodySmall, color = colors.textMuted)
                        }
                    }
                    NexusStatusTag(
                        label = if (device.online) "ONLINE" else "OFFLINE",
                        color = if (device.online) colors.signalEmerald else colors.textMuted,
                        backgroundColor = if (device.online) colors.signalEmeraldSoft else colors.surfaceElevated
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(NexusSpacing.sm)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.VerifiedUser,
                            contentDescription = null,
                            tint = if (device.trusted) colors.signalEmerald else colors.telemetryAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (device.trusted) "Trusted Device" else "Unrecognized Device",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.textPrimary
                        )
                    }
                    Switch(
                        checked = device.trusted,
                        onCheckedChange = { viewModel.toggleDeviceTrust(device.macAddress, it) }
                    )
                }
            }
        }

        // Network Telemetry
        item {
            NexusSectionHeader(title = "Network Telemetry")
            NexusPanel {
                NexusTelemetryRow("IPv4 Address", device.ipAddress.ifBlank { "—" })
                NexusHairlineDivider()
                NexusTelemetryRow("MAC Address", device.macAddress)
                if (device.ipv6Address.isNotBlank()) {
                    NexusHairlineDivider()
                    NexusTelemetryRow("IPv6 Address", device.ipv6Address)
                }
                NexusHairlineDivider()
                NexusTelemetryRow("Connection", device.interfaceLabel)
                if (device.ssidName.isNotBlank()) {
                    NexusHairlineDivider()
                    NexusTelemetryRow("SSID", device.ssidName, monoValue = false)
                }
                device.rssiDbm?.let { rssi ->
                    NexusHairlineDivider()
                    NexusTelemetryRow("Signal Strength", "$rssi dBm")
                }
                if (device.rxBytes > 0 || device.txBytes > 0) {
                    NexusHairlineDivider()
                    NexusTelemetryRow("Session Traffic", "↓ ${formatBytes(device.rxBytes)} / ↑ ${formatBytes(device.txBytes)}")
                }
                NexusHairlineDivider()
                NexusTelemetryRow("First Seen", dateFmt.format(Date(device.firstSeenMs)))
                NexusHairlineDivider()
                NexusTelemetryRow("Last Seen", dateFmt.format(Date(device.lastSeenMs)))
            }
        }

        // Router Control Actions
        item {
            NexusSectionHeader(title = "Router Access Controls")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NexusSpacing.sm)
            ) {
                val defaultEngine = snapshot.macFilter?.activeEngine ?: MacFilterEngine.WLAN_ACL
                OutlinedButton(
                    onClick = {
                        viewModel.addMacFilterRule(
                            engine = defaultEngine,
                            mac = device.macAddress,
                            name = device.displayName
                        )
                        onOpenMacFilter()
                    },
                    shape = RoundedCornerShape(NexusRadius.sm),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.Block, contentDescription = null, tint = colors.alertCrimson, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add to MAC Filter", color = colors.textPrimary)
                }
                OutlinedButton(
                    onClick = onOpenParental,
                    shape = RoundedCornerShape(NexusRadius.sm),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.Schedule, contentDescription = null, tint = colors.band5gIndigo, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Schedule Access", color = colors.textPrimary)
                }
            }
        }

        // Connection History
        item {
            NexusSectionHeader(title = "Connection History (${history.size})")
            NexusPanel {
                if (history.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(NexusSpacing.lg),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Connection events will appear as NEXUS observes sessions.", style = MaterialTheme.typography.bodySmall, color = colors.textMuted)
                    }
                } else {
                    history.take(15).forEachIndexed { idx, ev ->
                        if (idx > 0) NexusHairlineDivider()
                        val isConnect = ev.eventType == "CONNECTED"
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = NexusSpacing.lg, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = if (isConnect) "Connected" else "Disconnected",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (isConnect) colors.signalEmerald else colors.textSecondary
                                )
                                Text(
                                    text = "${ev.ipAddress.ifBlank { "—" }} • ${ev.medium}",
                                    style = NexusTypography.monoSmall,
                                    color = colors.textMuted
                                )
                            }
                            Text(
                                text = dateFmt.format(Date(ev.timestampMs)),
                                style = NexusTypography.monoSmall,
                                color = colors.textMuted
                            )
                        }
                    }
                }
            }
        }
    }

    if (showEditDialog) {
        EditDeviceMetadataDialog(
            device = device,
            onDismiss = { showEditDialog = false },
            onSave = { name, cat, icon, desc, trusted ->
                viewModel.updateDeviceMetadata(device.macAddress, name, cat, icon, desc, trusted)
                showEditDialog = false
            }
        )
    }
}

@Composable
private fun EditDeviceMetadataDialog(
    device: ManagedDevice,
    onDismiss: () -> Unit,
    onSave: (String, DeviceCategory, DeviceIconKey, String, Boolean) -> Unit
) {
    val colors = NexusTheme.colors
    var name by remember { mutableStateOf(device.displayName) }
    var description by remember { mutableStateOf(device.description) }
    var category by remember { mutableStateOf(device.category) }
    var iconKey by remember { mutableStateOf(device.iconKey) }
    var trusted by remember { mutableStateOf(device.trusted) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Device Profile") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(NexusSpacing.md)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Device Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Friendly Description / Notes") },
                    singleLine = false,
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("CATEGORY", style = NexusTypography.sectionLabel, color = colors.textMuted)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DeviceCategory.entries.forEach { c ->
                        CategoryFilterChip(
                            label = c.label,
                            selected = category == c,
                            onClick = {
                                category = c
                                iconKey = DeviceIconKey.defaultFor(c)
                            }
                        )
                    }
                }
                Text("ICON", style = NexusTypography.sectionLabel, color = colors.textMuted)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DeviceIconKey.entries.forEach { k ->
                        val selected = iconKey == k
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(NexusRadius.xs))
                                .background(if (selected) colors.accentCyanSoft else colors.surfaceElevated)
                                .border(
                                    1.dp,
                                    if (selected) colors.accentCyan else colors.hairline,
                                    RoundedCornerShape(NexusRadius.xs)
                                )
                                .clickable { iconKey = k },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                deviceIconVector(k),
                                contentDescription = k.label,
                                tint = if (selected) colors.accentCyan else colors.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Mark as Trusted", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = trusted, onCheckedChange = { trusted = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, category, iconKey, description, trusted) },
                colors = ButtonDefaults.buttonColors(containerColor = colors.accentCyan, contentColor = colors.canvas)
            ) {
                Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Save", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
