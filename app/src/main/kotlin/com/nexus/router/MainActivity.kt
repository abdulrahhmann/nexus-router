package com.nexus.router

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.ViewModelProvider
import com.nexus.router.core.data.prefs.AppThemeMode
import com.nexus.router.core.designsystem.theme.NexusRadius
import com.nexus.router.core.designsystem.theme.NexusSpacing
import com.nexus.router.core.designsystem.theme.NexusTheme
import com.nexus.router.ui.NexusViewModel
import com.nexus.router.ui.navigation.NexusAppShell

class MainActivity : AppCompatActivity() {

    private lateinit var viewModel: NexusViewModel
    private var isUnlocked by mutableStateOf(true)
    private var lockError by mutableStateOf<String?>(null)

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Permission handled gracefully if denied */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching { enableEdgeToEdge() }

        val container = (application as NexusApplication).container
        viewModel = ViewModelProvider(
            this,
            NexusViewModel.Factory(
                appContext = applicationContext,
                repository = container.repository,
                preferences = container.preferences,
                notifications = container.notifications
            )
        )[NexusViewModel::class.java]

        val canUseBiometrics = canAuthenticateBiometrically()
        if (container.preferences.settings.value.biometricLockEnabled && canUseBiometrics) {
            isUnlocked = false
            promptBiometricUnlock()
        }

        requestNotificationsIfNeeded()

        setContent {
            val settings by viewModel.settings.collectAsState()
            val darkTheme = when (settings.themeMode) {
                AppThemeMode.DARK -> true
                AppThemeMode.LIGHT -> false
                AppThemeMode.SYSTEM -> isSystemInDarkTheme()
            }

            NexusTheme(darkTheme = darkTheme) {
                if (isUnlocked) {
                    NexusAppShell(
                        viewModel = viewModel,
                        canUseBiometrics = canUseBiometrics
                    )
                } else {
                    BiometricLockGate(
                        errorMessage = lockError,
                        onUnlockClick = { promptBiometricUnlock() }
                    )
                }
            }
        }
    }

    private fun allowedAuthenticators(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        } else {
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        }

    private fun canAuthenticateBiometrically(): Boolean = runCatching {
        val manager = BiometricManager.from(this)
        manager.canAuthenticate(allowedAuthenticators()) == BiometricManager.BIOMETRIC_SUCCESS
    }.getOrDefault(false)

    private fun promptBiometricUnlock() {
        lockError = null
        runCatching {
            val executor = ContextCompat.getMainExecutor(this)
            val prompt = BiometricPrompt(
                this,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        isUnlocked = true
                        lockError = null
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        lockError = errString.toString()
                    }

                    override fun onAuthenticationFailed() {
                        lockError = "Authentication failed. Try again."
                    }
                }
            )

            val promptInfo = BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock NEXUS")
                .setSubtitle("Verify your identity to access ZTE ZXHN F670L controls")
                .setAllowedAuthenticators(allowedAuthenticators())
                .build()

            prompt.authenticate(promptInfo)
        }.onFailure { err ->
            lockError = err.message ?: "Biometric authentication unavailable on this device."
        }
    }

    private fun requestNotificationsIfNeeded() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
    }
}

@Composable
private fun BiometricLockGate(
    errorMessage: String?,
    onUnlockClick: () -> Unit
) {
    val colors = NexusTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .padding(NexusSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Outlined.Fingerprint,
            contentDescription = null,
            tint = colors.accentCyan,
            modifier = Modifier.size(56.dp)
        )
        Spacer(Modifier.height(NexusSpacing.lg))
        Text("NEXUS Locked", style = MaterialTheme.typography.headlineSmall, color = colors.textPrimary)
        Spacer(Modifier.height(NexusSpacing.xs))
        Text(
            "Biometric or device credential required to access router management.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary
        )
        if (!errorMessage.isNullOrBlank()) {
            Spacer(Modifier.height(NexusSpacing.md))
            Text(errorMessage, style = MaterialTheme.typography.bodySmall, color = colors.alertCrimson)
        }
        Spacer(Modifier.height(NexusSpacing.xl))
        Button(
            onClick = onUnlockClick,
            shape = RoundedCornerShape(NexusRadius.sm),
            colors = ButtonDefaults.buttonColors(containerColor = colors.accentCyan, contentColor = colors.canvas)
        ) {
            Text("Unlock NEXUS", fontWeight = FontWeight.SemiBold)
        }
    }
}
