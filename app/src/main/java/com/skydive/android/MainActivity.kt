package com.skydive.android

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.skydive.android.accessibility.SkydiveAccessibilityService
import com.skydive.android.service.SkydiveForegroundService
import com.skydive.android.ui.screens.ActivityLogScreen
import com.skydive.android.ui.screens.CockpitScreen
import com.skydive.android.ui.screens.PermissionsScreen
import com.skydive.android.ui.screens.SettingsScreen
import com.skydive.android.ui.theme.SkydiveColors
import com.skydive.android.ui.theme.SkydiveTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as SkydiveApplication

        setContent {
            SkydiveTheme {
                var selectedTab by remember { mutableIntStateOf(0) }

                val uiState by app.engine.uiState.collectAsState()
                val settings by app.settingsRepository.settings.collectAsState()
                val logs by app.activityLogRepository.entries.collectAsState()
                val a11yConnected by SkydiveAccessibilityService.isConnected.collectAsState()
                val projectionActive by app.captureManager.hasMediaProjection.collectAsState()

                var micGranted by remember { mutableStateOf(hasPermission(Manifest.permission.RECORD_AUDIO)) }
                var overlayGranted by remember { mutableStateOf(Settings.canDrawOverlays(this)) }
                var notificationsGranted by remember {
                    mutableStateOf(
                        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                            hasPermission(Manifest.permission.POST_NOTIFICATIONS)
                    )
                }

                // Refresh special system permissions whenever user returns from Settings
                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            micGranted = hasPermission(Manifest.permission.RECORD_AUDIO)
                            overlayGranted = Settings.canDrawOverlays(this@MainActivity)
                            notificationsGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                                hasPermission(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                val micLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    micGranted = granted
                }

                val notifLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    notificationsGranted = granted
                }

                val projectionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartActivityForResult()
                ) { result ->
                    if (result.resultCode == RESULT_OK && result.data != null) {
                        val svcIntent = Intent(this, SkydiveForegroundService::class.java).apply {
                            action = SkydiveForegroundService.ACTION_PROJECTION_READY
                            putExtra(SkydiveForegroundService.EXTRA_RESULT_CODE, result.resultCode)
                            putExtra(SkydiveForegroundService.EXTRA_DATA_INTENT, result.data)
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            startForegroundService(svcIntent)
                        } else {
                            startService(svcIntent)
                        }
                    }
                }

                Scaffold(
                    containerColor = SkydiveColors.Background,
                    bottomBar = {
                        NavigationBar(containerColor = SkydiveColors.Surface) {
                            val navColors = NavigationBarItemDefaults.colors(
                                selectedIconColor = SkydiveColors.Primary,
                                selectedTextColor = SkydiveColors.Primary,
                                indicatorColor = SkydiveColors.Primary.copy(alpha = 0.16f),
                                unselectedIconColor = SkydiveColors.TextSecondary,
                                unselectedTextColor = SkydiveColors.TextSecondary
                            )
                            NavigationBarItem(
                                selected = selectedTab == 0,
                                onClick = { selectedTab = 0 },
                                icon = { Icon(Icons.Rounded.Mic, null) },
                                label = { Text("Cockpit") },
                                colors = navColors
                            )
                            NavigationBarItem(
                                selected = selectedTab == 1,
                                onClick = { selectedTab = 1 },
                                icon = { Icon(Icons.Rounded.Security, null) },
                                label = { Text("Setup") },
                                colors = navColors
                            )
                            NavigationBarItem(
                                selected = selectedTab == 2,
                                onClick = { selectedTab = 2 },
                                icon = { Icon(Icons.Rounded.History, null) },
                                label = { Text("Log") },
                                colors = navColors
                            )
                            NavigationBarItem(
                                selected = selectedTab == 3,
                                onClick = { selectedTab = 3 },
                                icon = { Icon(Icons.Rounded.Settings, null) },
                                label = { Text("Settings") },
                                colors = navColors
                            )
                        }
                    }
                ) { innerPadding ->
                    Box(modifier = Modifier.padding(innerPadding)) {
                        when (selectedTab) {
                            0 -> CockpitScreen(
                                uiState = uiState,
                                settings = settings,
                                accessibilityReady = a11yConnected,
                                overlayPermissionReady = overlayGranted,
                                onMicClick = {
                                    if (!micGranted) {
                                        micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    } else {
                                        app.engine.onPrimaryMicPressed()
                                    }
                                },
                                onStopClick = { app.engine.emergencyStop() },
                                onToggleOverlay = {
                                    if (uiState.overlayVisible) {
                                        SkydiveForegroundService.stopOverlay(this@MainActivity)
                                    } else {
                                        SkydiveForegroundService.startOverlay(this@MainActivity)
                                    }
                                },
                                onModeSelect = { mode ->
                                    app.settingsRepository.update { it.copy(agentMode = mode) }
                                    app.engine.overlay.updateStatus(uiState.state, uiState.statusText, mode)
                                },
                                onSubmitTextGoal = { app.engine.submitTextGoal(it) },
                                onConfirmDecision = { approved ->
                                    app.engine.resolvePendingConfirmation(approved, via = "cockpit button")
                                },
                                onOpenPermissions = { selectedTab = 1 },
                                onOpenSettings = { selectedTab = 3 }
                            )
                            1 -> PermissionsScreen(
                                micGranted = micGranted,
                                accessibilityConnected = a11yConnected,
                                overlayGranted = overlayGranted,
                                projectionActive = projectionActive,
                                notificationsGranted = notificationsGranted,
                                onRequestMic = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                                onOpenAccessibility = {
                                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                },
                                onOpenOverlay = {
                                    val intent = Intent(
                                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        Uri.parse("package:$packageName")
                                    )
                                    startActivity(intent)
                                },
                                onRequestProjection = {
                                    val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                                    projectionLauncher.launch(mgr.createScreenCaptureIntent())
                                },
                                onRequestNotifications = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                }
                            )
                            2 -> ActivityLogScreen(
                                entries = logs,
                                onClear = { app.activityLogRepository.clear() }
                            )
                            3 -> SettingsScreen(
                                settings = settings,
                                onUpdate = { transform -> app.settingsRepository.update(transform) }
                            )
                        }
                    }
                }
            }
        }
    }

    private fun hasPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
    }
}
