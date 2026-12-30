package com.nexus.router.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.nexus.router.core.data.prefs.NexusSettings
import com.nexus.router.core.data.repo.ConnectionPhase
import com.nexus.router.core.designsystem.components.NexusHairlineDivider
import com.nexus.router.core.designsystem.components.NexusPanel
import com.nexus.router.core.designsystem.components.NexusStatusTag
import com.nexus.router.core.designsystem.theme.NexusRadius
import com.nexus.router.core.designsystem.theme.NexusSpacing
import com.nexus.router.core.designsystem.theme.NexusTheme
import com.nexus.router.core.designsystem.theme.NexusTypography
import com.nexus.router.ui.NexusViewModel

@Composable
fun ConnectScreen(
    viewModel: NexusViewModel,
    phase: ConnectionPhase,
    settings: NexusSettings,
    isBusy: Boolean
) {
    val colors = NexusTheme.colors
    val localNet = remember { viewModel.inspectLocalNetwork() }
    var host by remember { mutableStateOf(localNet.gatewayIp ?: settings.routerHost) }
    var portText by remember { mutableStateOf(settings.routerPort.toString()) }
    var useHttps by remember { mutableStateOf(settings.useHttps) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var saveCredentials by remember { mutableStateOf(true) }
    var showAdvanced by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = NexusSpacing.lg, vertical = NexusSpacing.xxl),
        verticalArrangement = Arrangement.spacedBy(NexusSpacing.lg)
    ) {
        Spacer(Modifier.height(NexusSpacing.sm))

        // Architectural Brand Header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NexusSpacing.md)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(NexusRadius.md))
                    .background(colors.accentCyanSoft)
                    .border(1.dp, colors.accentCyan.copy(alpha = 0.4f), RoundedCornerShape(NexusRadius.md)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Router,
                    contentDescription = null,
                    tint = colors.accentCyan,
                    modifier = Modifier.size(24.dp)
                )
            }
            Column {
                Text(
                    text = "NEXUS",
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "ZTE ZXHN F670L • GPON ONT CONSOLE",
                    style = NexusTypography.sectionLabel,
                    color = colors.textMuted
                )
            }
        }

        // Local Wi-Fi Context Strip
        NexusPanel(
            borderColor = if (localNet.isOnWifi) colors.hairline else colors.telemetryAmber.copy(alpha = 0.5f)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(NexusSpacing.lg),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NexusSpacing.md)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Wifi,
                        contentDescription = null,
                        tint = if (localNet.isOnWifi) colors.signalEmerald else colors.telemetryAmber,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = if (localNet.isOnWifi) "Local Wi-Fi Detected" else "Not Connected to Wi-Fi",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.textPrimary
                        )
                        Text(
                            text = localNet.localIpv4?.let { "Device IP: $it • Gateway: ${localNet.gatewayIp ?: "192.168.1.1"}" }
                                ?: "Connect your phone to the ZTE F670L Wi-Fi network",
                            style = NexusTypography.monoSmall,
                            color = colors.textSecondary
                        )
                    }
                }
                NexusStatusTag(
                    label = if (localNet.isOnWifi) "LAN" else "NO WIFI",
                    color = if (localNet.isOnWifi) colors.signalEmerald else colors.telemetryAmber,
                    backgroundColor = if (localNet.isOnWifi) colors.signalEmeraldSoft else colors.telemetryAmberSoft
                )
            }
        }

        // Authentication & Gateway Panel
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
                    Text(
                        text = "ROUTER GATEWAY",
                        style = NexusTypography.sectionLabel,
                        color = colors.textMuted
                    )
                    TextButton(
                        onClick = { host = viewModel.discoverGateway() }
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Radar,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = colors.accentCyan
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Auto-Detect", color = colors.accentCyan)
                    }
                }

                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text("Gateway IP Address") },
                    placeholder = { Text("192.168.1.1") },
                    singleLine = true,
                    textStyle = NexusTypography.monoValue,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Administrator Username") },
                    placeholder = { Text("e.g. admin or user") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Administrator Password") },
                    placeholder = { Text("Enter router admin password") },
                    singleLine = true,
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = "Toggle password visibility"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = saveCredentials,
                            onCheckedChange = { saveCredentials = it }
                        )
                        Text(
                            text = "Save in Android Keystore",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textPrimary
                        )
                    }
                    TextButton(onClick = { showAdvanced = !showAdvanced }) {
                        Text(if (showAdvanced) "Hide Advanced" else "Advanced", color = colors.textSecondary)
                    }
                }

                if (showAdvanced) {
                    NexusHairlineDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(NexusSpacing.md),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = portText,
                            onValueChange = { portText = it.filter { c -> c.isDigit() }.take(5) },
                            label = { Text("Port") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            textStyle = NexusTypography.monoValue,
                            modifier = Modifier.weight(1f)
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(NexusSpacing.sm)
                        ) {
                            Text("HTTPS", style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                            Switch(
                                checked = useHttps,
                                onCheckedChange = {
                                    useHttps = it
                                    if (portText == "80" && it) portText = "443"
                                    if (portText == "443" && !it) portText = "80"
                                }
                            )
                        }
                    }
                }

                if (phase is ConnectionPhase.Error) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(NexusRadius.sm))
                            .background(colors.alertCrimsonSoft)
                            .border(1.dp, colors.alertCrimson.copy(alpha = 0.4f), RoundedCornerShape(NexusRadius.sm))
                            .padding(NexusSpacing.md)
                    ) {
                        Text(
                            text = phase.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.alertCrimson
                        )
                    }
                }

                Button(
                    onClick = {
                        viewModel.connect(
                            host = host.ifBlank { "192.168.1.1" },
                            port = portText.toIntOrNull() ?: if (useHttps) 443 else 80,
                            useHttps = useHttps,
                            username = username,
                            password = password,
                            saveCredentials = saveCredentials
                        )
                    },
                    enabled = !isBusy && host.isNotBlank() && username.isNotBlank(),
                    shape = RoundedCornerShape(NexusRadius.sm),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accentCyan,
                        contentColor = colors.canvas
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = colors.canvas
                        )
                        Spacer(Modifier.width(NexusSpacing.sm))
                        Text(
                            text = when (phase) {
                                ConnectionPhase.ProbingCapabilities -> "Probing F670L capabilities..."
                                else -> "Authenticating (ThinkLua SHA-256)..."
                            },
                            fontWeight = FontWeight.SemiBold
                        )
                    } else {
                        Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(NexusSpacing.sm))
                        Text("Connect to Router", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Security Guarantee Footer
        NexusPanel(backgroundColor = colors.surfaceSubtle) {
            Row(
                modifier = Modifier.padding(NexusSpacing.lg),
                horizontalArrangement = Arrangement.spacedBy(NexusSpacing.md),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Outlined.Shield,
                    contentDescription = null,
                    tint = colors.signalEmerald,
                    modifier = Modifier.size(18.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Direct Local-Network Control",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Communicates strictly with your local ZTE ZXHN F670L over LAN. Credentials are encrypted via hardware-backed Android Keystore (AES-256-GCM) and never transmitted to any external server.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }
            }
        }
    }
}
