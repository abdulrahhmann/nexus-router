package com.nexus.router.ui.macfilter

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GppGood
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexus.router.core.data.repo.LocalDeviceIdentity
import com.nexus.router.core.data.repo.ManagedDevice
import com.nexus.router.core.designsystem.components.NexusHairlineDivider
import com.nexus.router.core.designsystem.components.NexusPanel
import com.nexus.router.core.designsystem.components.NexusSectionHeader
import com.nexus.router.core.designsystem.components.NexusSegmentedControl
import com.nexus.router.core.designsystem.components.NexusStatusTag
import com.nexus.router.core.designsystem.theme.NexusRadius
import com.nexus.router.core.designsystem.theme.NexusSpacing
import com.nexus.router.core.designsystem.theme.NexusTheme
import com.nexus.router.core.designsystem.theme.NexusTypography
import com.nexus.router.core.router.model.MacFilterEngine
import com.nexus.router.core.router.model.MacFilterMode
import com.nexus.router.core.router.model.MacFilterRule
import com.nexus.router.core.router.model.MacFilterState
import com.nexus.router.core.router.model.MacValidator
import com.nexus.router.ui.NexusViewModel

/**
 * MANDATORY MAC ADDRESS FILTERING CONTROL CENTER
 *
 * Supports real ZTE ZXHN F670L WLAN ACL (`wlan_macfilteraclpolicy_lua.lua` + `wlan_macfilterrule_lua.lua`)
 * and Global Firewall MAC Filter (`firewall_filterglobal_lua.lua` + `firewall_macfilterv3_lua.lua`),
 * with strict Allowlist lockout prevention, automatic self-device protection, post-write router
 * readback verification, and automatic rollback if the router rejects or fails to persist a change.
 */
@Composable
fun MacFilterScreen(
    macFilterState: MacFilterState?,
    devices: List<ManagedDevice>,
    localIdentity: LocalDeviceIdentity?,
    isBusy: Boolean,
    viewModel: NexusViewModel
) {
    val colors = NexusTheme.colors
    var selectedEngine by remember(macFilterState?.activeEngine) {
        mutableStateOf(macFilterState?.activeEngine ?: MacFilterEngine.WLAN_ACL)
    }
    var search by remember { mutableStateOf("") }
    var showAddManualDialog by remember { mutableStateOf(false) }
    var showPickDeviceDialog by remember { mutableStateOf(false) }
    var pendingModeSwitch by remember { mutableStateOf<MacFilterMode?>(null) }
    var editingRule by remember { mutableStateOf<MacFilterRule?>(null) }
    var deletingRule by remember { mutableStateOf<MacFilterRule?>(null) }

    val state = macFilterState
    val currentMode = state?.effectiveMode(selectedEngine) ?: MacFilterMode.DISABLED
    val rules = state?.rulesFor(selectedEngine).orEmpty()
    val onlineMacs = remember(devices) { devices.filter { it.online }.map { it.macAddress.uppercase() }.toSet() }
    val selfMac = localIdentity?.macAddress?.uppercase()
    val selfIsInList = selfMac != null && rules.any { it.macAddress.equals(selfMac, ignoreCase = true) }

    val filteredRules = remember(rules, search) {
        val q = search.trim().lowercase()
        if (q.isEmpty()) rules else rules.filter {
            it.macAddress.lowercase().contains(q) ||
                it.name.lowercase().contains(q) ||
                it.interfaceId.lowercase().contains(q)
        }
    }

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
                Text("MAC Address Filtering", style = MaterialTheme.typography.headlineSmall, color = colors.textPrimary)
                Text(
                    "Real-time ZTE F670L hardware access control with readback verification",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted
                )
            }
        }

        if (state == null || (!state.wlanSupported && !state.firewallSupported)) {
            item {
                NexusPanel(borderColor = colors.telemetryAmber.copy(alpha = 0.5f)) {
                    Column(modifier = Modifier.padding(NexusSpacing.lg), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("MAC Filtering Unavailable", style = MaterialTheme.typography.titleMedium, color = colors.telemetryAmber)
                        Text(
                            "The router did not expose WLAN ACL (wlan_macfilteraclpolicy_lua.lua) or Firewall MAC Filter (firewall_macfilterv3_lua.lua) for this account. Ensure you are logged in with administrator privileges.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                    }
                }
            }
            return@LazyColumn
        }

        // Engine Switcher when both WLAN ACL and Firewall MAC Filter are available on firmware
        if (state.wlanSupported && state.firewallSupported) {
            item {
                NexusSegmentedControl(
                    options = listOf(
                        MacFilterEngine.WLAN_ACL to "Wi-Fi ACL (${state.wlanRules.size})",
                        MacFilterEngine.FIREWALL_GLOBAL to "Global Firewall (${state.firewallRules.size})"
                    ),
                    selected = selectedEngine,
                    onSelect = { selectedEngine = it }
                )
            }
        }

        // Filtering Mode Panel (Disabled / Blocklist / Allowlist)
        item {
            NexusPanel {
                Column(
                    modifier = Modifier.padding(NexusSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(NexusSpacing.md)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("FILTERING MODE", style = NexusTypography.sectionLabel, color = colors.textMuted)
                        NexusStatusTag(
                            label = when (currentMode) {
                                MacFilterMode.ALLOWLIST -> "ALLOWLIST ACTIVE"
                                MacFilterMode.BLOCKLIST -> "BLOCKLIST ACTIVE"
                                MacFilterMode.DISABLED -> "DISABLED"
                            },
                            color = when (currentMode) {
                                MacFilterMode.ALLOWLIST -> colors.signalEmerald
                                MacFilterMode.BLOCKLIST -> colors.telemetryAmber
                                MacFilterMode.DISABLED -> colors.textMuted
                            },
                            backgroundColor = when (currentMode) {
                                MacFilterMode.ALLOWLIST -> colors.signalEmeraldSoft
                                MacFilterMode.BLOCKLIST -> colors.telemetryAmberSoft
                                MacFilterMode.DISABLED -> colors.surfaceElevated
                            }
                        )
                    }

                    NexusSegmentedControl(
                        options = listOf(
                            MacFilterMode.DISABLED to "Disabled",
                            MacFilterMode.BLOCKLIST to "Blocklist",
                            MacFilterMode.ALLOWLIST to "Allowlist"
                        ),
                        selected = currentMode,
                        onSelect = { requested ->
                            if (requested != currentMode && !isBusy) {
                                pendingModeSwitch = requested
                            }
                        },
                        accentForOption = { mode ->
                            when (mode) {
                                MacFilterMode.ALLOWLIST -> colors.signalEmerald
                                MacFilterMode.BLOCKLIST -> colors.telemetryAmber
                                MacFilterMode.DISABLED -> colors.textSecondary
                            }
                        }
                    )

                    Text(
                        text = when (currentMode) {
                            MacFilterMode.ALLOWLIST -> "Only explicitly approved MAC addresses below can connect to the router."
                            MacFilterMode.BLOCKLIST -> "Explicitly listed MAC addresses below are denied network access."
                            MacFilterMode.DISABLED -> "No MAC address filtering is enforced. All devices with valid credentials may connect."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }

                // Current Device Lockout Safety Strip
                NexusHairlineDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (currentMode == MacFilterMode.ALLOWLIST && !selfIsInList) {
                                colors.alertCrimsonSoft
                            } else {
                                colors.surfaceSubtle
                            }
                        )
                        .padding(horizontal = NexusSpacing.lg, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NexusSpacing.md)
                ) {
                    Icon(
                        imageVector = if (selfIsInList) Icons.Outlined.GppGood else Icons.Outlined.WarningAmber,
                        contentDescription = null,
                        tint = when {
                            selfIsInList -> colors.signalEmerald
                            currentMode == MacFilterMode.ALLOWLIST -> colors.alertCrimson
                            else -> colors.accentCyan
                        },
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (selfMac != null) "This Device: $selfMac" else "This Device: IP ${localIdentity?.ipAddress ?: "unknown"}",
                            style = NexusTypography.monoSmall,
                            color = colors.textPrimary
                        )
                        Text(
                            text = when {
                                selfMac == null -> "Refresh while on router Wi-Fi to auto-detect this phone's MAC"
                                selfIsInList -> "Present in current MAC filter list"
                                else -> "Not in list — NEXUS will offer to add it before enabling Allowlist"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                    }
                }
            }
        }

        // Action Buttons: Add Manually + Pick Connected Device
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NexusSpacing.sm)
            ) {
                Button(
                    onClick = { showPickDeviceDialog = true },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(NexusRadius.sm),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accentCyan,
                        contentColor = colors.canvas
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.Devices, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("From Devices", fontWeight = FontWeight.SemiBold)
                }

                OutlinedButton(
                    onClick = { showAddManualDialog = true },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(NexusRadius.sm),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Manual MAC")
                }
            }
        }

        // Search Bar
        item {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Search MAC rules or descriptions...") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Filtered MAC Rules List
        item {
            val listTitle = when (currentMode) {
                MacFilterMode.ALLOWLIST -> "Allowed Devices (${filteredRules.size})"
                MacFilterMode.BLOCKLIST -> "Blocked Devices (${filteredRules.size})"
                MacFilterMode.DISABLED -> "Configured MAC Entries (${filteredRules.size})"
            }
            NexusSectionHeader(title = listTitle)
            NexusPanel {
                if (filteredRules.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(NexusSpacing.xl),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (rules.isEmpty()) {
                                "No MAC addresses configured on the router yet."
                            } else {
                                "No MAC entries match \"$search\""
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textMuted
                        )
                    }
                } else {
                    filteredRules.forEachIndexed { idx, rule ->
                        if (idx > 0) NexusHairlineDivider()
                        val isOnline = rule.macAddress.uppercase() in onlineMacs
                        val isSelf = selfMac != null && rule.macAddress.equals(selfMac, ignoreCase = true)
                        MacRuleRow(
                            rule = rule,
                            isOnline = isOnline,
                            isSelfDevice = isSelf,
                            onEdit = { editingRule = rule },
                            onDelete = { deletingRule = rule }
                        )
                    }
                }
            }
        }
    }

    // --- Safety Confirmation Dialog before switching MAC filter modes ---
    pendingModeSwitch?.let { targetMode ->
        val needsSelfProtection = targetMode == MacFilterMode.ALLOWLIST && !selfIsInList
        AlertDialog(
            onDismissRequest = { pendingModeSwitch = null },
            icon = {
                Icon(
                    imageVector = Icons.Outlined.WarningAmber,
                    contentDescription = null,
                    tint = if (needsSelfProtection) colors.alertCrimson else colors.telemetryAmber
                )
            },
            title = {
                Text(
                    if (needsSelfProtection) "Lockout Protection Warning" else "Confirm MAC Filter Mode Change"
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(NexusSpacing.sm)) {
                    if (needsSelfProtection) {
                        Text(
                            text = "You are about to enable ALLOWLIST mode, which immediately blocks every device not on the allowlist.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.alertCrimson
                        )
                        if (selfMac != null) {
                            Text(
                                text = "This phone ($selfMac) is NOT currently on the allowlist. NEXUS can automatically add your device to the router's allowlist and verify persistence before activating Allowlist mode.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )
                        } else {
                            Text(
                                text = "NEXUS could not auto-detect this phone's MAC address. Strongly recommended: cancel and add your phone's MAC address manually first to avoid locking yourself out.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )
                        }
                    } else {
                        Text(
                            text = when (targetMode) {
                                MacFilterMode.ALLOWLIST -> "Switch router to Allowlist mode? Your device ($selfMac) is already protected on the allowlist. NEXUS will verify the router confirms this change."
                                MacFilterMode.BLOCKLIST -> "Switch router to Blocklist mode? Only the ${rules.size} listed MAC address(es) will be blocked. NEXUS will verify confirmation from the router."
                                MacFilterMode.DISABLED -> "Disable MAC filtering on the router? Existing rules will remain saved but unenforced."
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            },
            confirmButton = {
                if (needsSelfProtection && selfMac != null) {
                    Button(
                        onClick = {
                            viewModel.setMacFilterMode(selectedEngine, MacFilterMode.ALLOWLIST, autoAddCurrentDevice = true)
                            pendingModeSwitch = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = colors.signalEmerald, contentColor = colors.canvas)
                    ) {
                        Text("Add My Device & Enable", fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    Button(
                        onClick = {
                            viewModel.setMacFilterMode(selectedEngine, targetMode, autoAddCurrentDevice = false)
                            pendingModeSwitch = null
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (needsSelfProtection) colors.alertCrimson else colors.accentCyan,
                            contentColor = colors.canvas
                        )
                    ) {
                        Text(if (needsSelfProtection) "Enable Anyway (Risky)" else "Confirm & Apply", fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingModeSwitch = null }) { Text("Cancel") }
            }
        )
    }

    // --- Add MAC Manually Dialog ---
    if (showAddManualDialog) {
        AddMacManualDialog(
            onDismiss = { showAddManualDialog = false },
            onAdd = { mac, label ->
                viewModel.addMacFilterRule(selectedEngine, mac, label)
                showAddManualDialog = false
            }
        )
    }

    // --- Pick Connected Device Dialog ---
    if (showPickDeviceDialog) {
        PickConnectedDeviceDialog(
            devices = devices,
            existingMacs = rules.map { it.macAddress.uppercase() }.toSet(),
            onDismiss = { showPickDeviceDialog = false },
            onSelect = { dev ->
                viewModel.addMacFilterRule(selectedEngine, dev.macAddress, dev.displayName)
                showPickDeviceDialog = false
            }
        )
    }

    // --- Edit Rule Description Dialog ---
    editingRule?.let { rule ->
        var newName by remember(rule) { mutableStateOf(rule.name) }
        AlertDialog(
            onDismissRequest = { editingRule = null },
            title = { Text("Edit Entry Description") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(NexusSpacing.sm)) {
                    Text(rule.macAddress, style = NexusTypography.monoValue, color = colors.accentCyan)
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Device Label") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.renameMacFilterRule(
                            engine = rule.engine,
                            instId = rule.instId,
                            mac = rule.macAddress,
                            newName = newName,
                            interfaceId = rule.interfaceId,
                            ruleType = rule.ruleType
                        )
                        editingRule = null
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editingRule = null }) { Text("Cancel") }
            }
        )
    }

    // --- Confirm Delete Rule Dialog (with Allowlist self-lockout safeguard) ---
    deletingRule?.let { rule ->
        val removingSelfInAllowlist = currentMode == MacFilterMode.ALLOWLIST &&
            selfMac != null && rule.macAddress.equals(selfMac, ignoreCase = true)
        AlertDialog(
            onDismissRequest = { deletingRule = null },
            title = { Text(if (removingSelfInAllowlist) "Warning: Removing This Device" else "Remove MAC Entry?") },
            text = {
                Text(
                    if (removingSelfInAllowlist) {
                        "Allowlist mode is currently active! Removing your own phone (${rule.macAddress}) will immediately disconnect you from Wi-Fi."
                    } else {
                        "Remove ${rule.name.ifBlank { rule.macAddress }} (${rule.macAddress}) from the router's MAC filter list?"
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.removeMacFilterRule(
                            engine = rule.engine,
                            instId = rule.instId,
                            mac = rule.macAddress,
                            name = rule.name,
                            interfaceId = rule.interfaceId,
                            ruleType = rule.ruleType
                        )
                        deletingRule = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.alertCrimson, contentColor = colors.canvas)
                ) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { deletingRule = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun MacRuleRow(
    rule: MacFilterRule,
    isOnline: Boolean,
    isSelfDevice: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = NexusTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = NexusSpacing.lg, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NexusSpacing.md)
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(if (isOnline) colors.signalEmerald else colors.hairlineStrong)
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = rule.name.ifBlank { "Unnamed Device" },
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (isSelfDevice) {
                    NexusStatusTag("THIS DEVICE", colors.accentCyan, colors.accentCyanSoft)
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = rule.macAddress,
                    style = NexusTypography.monoSmall,
                    color = colors.textSecondary
                )
                if (rule.interfaceId.isNotBlank()) {
                    val bandLabel = if (rule.interfaceId.endsWith("AP5") || rule.interfaceId.endsWith("AP6")) "5 GHz" else "2.4 GHz"
                    Text(
                        text = bandLabel,
                        style = NexusTypography.monoSmall,
                        color = colors.textMuted
                    )
                }
                Text(
                    text = if (isOnline) "ONLINE" else "OFFLINE",
                    style = NexusTypography.monoSmall,
                    color = if (isOnline) colors.signalEmerald else colors.textMuted
                )
            }
        }
        IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Outlined.Edit, contentDescription = "Edit description", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove MAC", tint = colors.alertCrimson, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun AddMacManualDialog(
    onDismiss: () -> Unit,
    onAdd: (String, String) -> Unit
) {
    val colors = NexusTheme.colors
    var mac by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    val valid = MacValidator.isValid(mac)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add MAC Address") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(NexusSpacing.md)) {
                OutlinedTextField(
                    value = mac,
                    onValueChange = { mac = it.uppercase().take(17) },
                    label = { Text("MAC Address") },
                    placeholder = { Text("AA:BB:CC:DD:EE:FF") },
                    isError = mac.isNotEmpty() && !valid,
                    supportingText = {
                        if (mac.isNotEmpty() && !valid) {
                            Text("Format must be XX:XX:XX:XX:XX:XX", color = colors.alertCrimson)
                        }
                    },
                    textStyle = NexusTypography.monoValue,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(31) },
                    label = { Text("Description / Device Label") },
                    placeholder = { Text("e.g. Living Room TV") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onAdd(MacValidator.normalize(mac), name) },
                enabled = valid,
                colors = ButtonDefaults.buttonColors(containerColor = colors.accentCyan, contentColor = colors.canvas)
            ) {
                Text("Add to Router", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun PickConnectedDeviceDialog(
    devices: List<ManagedDevice>,
    existingMacs: Set<String>,
    onDismiss: () -> Unit,
    onSelect: (ManagedDevice) -> Unit
) {
    val colors = NexusTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select Connected Device") },
        text = {
            if (devices.isEmpty()) {
                Text("No devices discovered yet.", color = colors.textMuted)
            } else {
                LazyColumn(
                    modifier = Modifier.height(320.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(devices.size) { idx ->
                        val dev = devices[idx]
                        val alreadyAdded = dev.macAddress.uppercase() in existingMacs
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(NexusRadius.xs))
                                .clickable(enabled = !alreadyAdded) { onSelect(dev) }
                                .padding(vertical = 10.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    dev.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (alreadyAdded) colors.textMuted else colors.textPrimary
                                )
                                Text(
                                    "${dev.macAddress} • ${dev.ipAddress.ifBlank { "Offline" }}",
                                    style = NexusTypography.monoSmall,
                                    color = colors.textMuted
                                )
                            }
                            if (alreadyAdded) {
                                NexusStatusTag("ADDED", colors.textMuted, colors.surfaceElevated)
                            } else if (dev.online) {
                                NexusStatusTag("ONLINE", colors.signalEmerald, colors.signalEmeraldSoft)
                            }
                        }
                        NexusHairlineDivider()
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
