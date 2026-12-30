package com.nexus.router.ui.common

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.DevicesOther
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Speaker
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.TabletMac
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.ui.graphics.vector.ImageVector
import com.nexus.router.core.data.db.DeviceIconKey

fun deviceIconVector(iconKey: DeviceIconKey): ImageVector = when (iconKey) {
    DeviceIconKey.SMARTPHONE -> Icons.Outlined.Smartphone
    DeviceIconKey.LAPTOP -> Icons.Outlined.Computer
    DeviceIconKey.DESKTOP -> Icons.Outlined.DesktopWindows
    DeviceIconKey.TABLET -> Icons.Outlined.TabletMac
    DeviceIconKey.TV -> Icons.Outlined.Tv
    DeviceIconKey.GAMEPAD -> Icons.Outlined.SportsEsports
    DeviceIconKey.IOT_HUB -> Icons.Outlined.Sensors
    DeviceIconKey.SPEAKER -> Icons.Outlined.Speaker
    DeviceIconKey.CAMERA -> Icons.Outlined.CameraAlt
    DeviceIconKey.PRINTER -> Icons.Outlined.Print
    DeviceIconKey.SERVER -> Icons.Outlined.Dns
    DeviceIconKey.WATCH -> Icons.Outlined.Watch
    DeviceIconKey.GENERIC -> Icons.Outlined.DevicesOther
}
