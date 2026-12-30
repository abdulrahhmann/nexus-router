package com.nexus.router.ui.navigation

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.nexus.router.core.data.repo.ConnectionPhase
import com.nexus.router.core.designsystem.components.NexusHairlineDivider
import com.nexus.router.core.designsystem.theme.NexusRadius
import com.nexus.router.core.designsystem.theme.NexusSpacing
import com.nexus.router.core.designsystem.theme.NexusTheme
import com.nexus.router.ui.NexusViewModel
import com.nexus.router.ui.auth.ConnectScreen
import com.nexus.router.ui.dashboard.DashboardScreen
import com.nexus.router.ui.devices.DeviceDetailScreen
import com.nexus.router.ui.devices.DevicesScreen
import com.nexus.router.ui.macfilter.MacFilterScreen
import com.nexus.router.ui.network.NetworkScreen
import com.nexus.router.ui.network.NetworkSubTab
import com.nexus.router.ui.parental.ParentalScreen
import com.nexus.router.ui.security.SecurityScreen
import com.nexus.router.ui.settings.SettingsScreen
import com.nexus.router.ui.wifi.WifiScreen

private data class NavTab(
    val route: String,
    val label: String,
    val icon: ImageVector
)

private val PrimaryTabs = listOf(
    NavTab("dashboard", "Home", Icons.Outlined.Dashboard),
    NavTab("devices", "Devices", Icons.Outlined.Devices),
    NavTab("mac_filter", "MAC", Icons.Outlined.FilterAlt),
    NavTab("wifi", "Wi-Fi", Icons.Outlined.Wifi),
    NavTab("network", "Net", Icons.Outlined.Lan),
    NavTab("security", "Sec", Icons.Outlined.Security)
)

@Composable
fun NexusAppShell(
    viewModel: NexusViewModel,
    canUseBiometrics: Boolean
) {
    val colors = NexusTheme.colors
    val phase by viewModel.phase.collectAsState()
    val snapshot by viewModel.snapshot.collectAsState()
    val devices by viewModel.devices.collectAsState()
    val trafficHistory by viewModel.trafficHistory.collectAsState()
    val localIdentity by viewModel.localIdentity.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val auditLogs by viewModel.auditLogs.collectAsState()
    val advisories by viewModel.securityAdvisories.collectAsState()
    val isBusy by viewModel.isBusy.collectAsState()
    val feedback by viewModel.feedback.collectAsState()
    val diagnostics by viewModel.diagnostics.collectAsState()
    val isRunningDiag by viewModel.isRunningDiag.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(feedback?.id) {
        feedback?.let { fb ->
            snackbarHostState.showSnackbar(
                message = fb.message,
                duration = if (fb.isError) SnackbarDuration.Long else SnackbarDuration.Short
            )
            viewModel.clearFeedback()
        }
    }

    if (phase != ConnectionPhase.Connected && !snapshot.connected) {
        Scaffold(
            containerColor = colors.canvas,
            snackbarHost = {
                SnackbarHost(snackbarHostState) { data ->
                    NexusFeedbackSnackbar(data.visuals.message, isError = feedback?.isError == true)
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                ConnectScreen(
                    viewModel = viewModel,
                    phase = phase,
                    settings = settings,
                    isBusy = isBusy
                )
            }
        }
        return
    }

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: "dashboard"
    val showBottomBar = PrimaryTabs.any { it.route == currentRoute }

    Scaffold(
        containerColor = colors.canvas,
        snackbarHost = {
            SnackbarHost(snackbarHostState) { data ->
                NexusFeedbackSnackbar(data.visuals.message, isError = feedback?.isError == true)
            }
        },
        bottomBar = {
            if (showBottomBar) {
                NexusBottomRail(
                    currentRoute = currentRoute,
                    onSelect = { route ->
                        if (route != currentRoute) {
                            navController.navigate(route) {
                                popUpTo("dashboard") { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            NavHost(
                navController = navController,
                startDestination = "dashboard"
            ) {
                composable("dashboard") {
                    DashboardScreen(
                        snapshot = snapshot,
                        devices = devices,
                        trafficHistory = trafficHistory,
                        gatewayHost = settings.routerHost,
                        isBusy = isBusy,
                        onRefresh = { viewModel.refreshNow() },
                        onOpenDevice = { mac -> navController.navigate("device/${Uri.encode(mac)}") },
                        onOpenAllDevices = { navController.navigate("devices") },
                        onOpenMacFilter = { navController.navigate("mac_filter") },
                        onOpenParental = { navController.navigate("parental") },
                        onOpenDiagnostics = { navController.navigate("diagnostics") },
                        onOpenSettings = { navController.navigate("settings") }
                    )
                }

                composable("devices") {
                    DevicesScreen(
                        devices = devices,
                        onOpenDevice = { mac -> navController.navigate("device/${Uri.encode(mac)}") }
                    )
                }

                composable(
                    route = "device/{mac}",
                    arguments = listOf(navArgument("mac") { type = NavType.StringType })
                ) { backStack ->
                    val mac = Uri.decode(backStack.arguments?.getString("mac").orEmpty())
                    DeviceDetailScreen(
                        macAddress = mac,
                        devices = devices,
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                        onOpenMacFilter = { navController.navigate("mac_filter") },
                        onOpenParental = { navController.navigate("parental") }
                    )
                }

                composable("mac_filter") {
                    MacFilterScreen(
                        macFilterState = snapshot.macFilter,
                        devices = devices,
                        localIdentity = localIdentity,
                        isBusy = isBusy,
                        viewModel = viewModel
                    )
                }

                composable("wifi") {
                    WifiScreen(
                        wifiState = snapshot.wifi,
                        capabilities = snapshot.capabilities,
                        isBusy = isBusy,
                        viewModel = viewModel
                    )
                }

                composable("network") {
                    NetworkScreen(
                        snapshot = snapshot,
                        diagnostics = diagnostics,
                        isRunningDiag = isRunningDiag,
                        initialTab = NetworkSubTab.OVERVIEW,
                        viewModel = viewModel
                    )
                }

                composable("diagnostics") {
                    NetworkScreen(
                        snapshot = snapshot,
                        diagnostics = diagnostics,
                        isRunningDiag = isRunningDiag,
                        initialTab = NetworkSubTab.DIAGNOSTICS,
                        viewModel = viewModel
                    )
                }

                composable("security") {
                    SecurityScreen(
                        snapshot = snapshot,
                        devices = devices,
                        advisories = advisories,
                        isBusy = isBusy,
                        viewModel = viewModel,
                        onOpenMacFilter = { navController.navigate("mac_filter") },
                        onOpenParental = { navController.navigate("parental") },
                        onOpenDevices = { navController.navigate("devices") }
                    )
                }

                composable("parental") {
                    ParentalScreen(
                        snapshot = snapshot,
                        devices = devices,
                        isBusy = isBusy,
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable("settings") {
                    SettingsScreen(
                        settings = settings,
                        auditLogs = auditLogs,
                        canUseBiometrics = canUseBiometrics,
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() }
                    )
                }
            }
        }
    }
}

@Composable
private fun NexusBottomRail(
    currentRoute: String,
    onSelect: (String) -> Unit
) {
    val colors = NexusTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .navigationBarsPadding()
    ) {
        NexusHairlineDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            PrimaryTabs.forEach { tab ->
                val selected = currentRoute == tab.route
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(NexusRadius.sm))
                        .background(if (selected) colors.accentCyanSoft else colors.surface)
                        .clickable { onSelect(tab.route) }
                        .padding(vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                        tint = if (selected) colors.accentCyan else colors.textMuted,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) colors.accentCyan else colors.textMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun NexusFeedbackSnackbar(
    message: String,
    isError: Boolean
) {
    val colors = NexusTheme.colors
    val accent = if (isError) colors.alertCrimson else colors.signalEmerald
    Snackbar(
        modifier = Modifier
            .padding(NexusSpacing.md)
            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(NexusRadius.sm)),
        shape = RoundedCornerShape(NexusRadius.sm),
        containerColor = colors.surfaceElevated,
        contentColor = colors.textPrimary
    ) {
        Text(text = message, style = MaterialTheme.typography.bodySmall, color = colors.textPrimary)
    }
}
