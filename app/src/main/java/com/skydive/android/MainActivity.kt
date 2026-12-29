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
import androidx.compose.material.icons.rounded.AccountCircle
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.lifecycleScope
import com.skydive.android.accessibility.AccessibilityStateHelper
import com.skydive.android.accessibility.AccessibilityStatus
import com.skydive.android.accessibility.SkydiveAccessibilityService
import com.skydive.android.auth.GoogleOAuthPkce
import com.skydive.android.data.LlmProvider
import com.skydive.android.llm.AntigravityBridgeClient
import com.skydive.android.service.SkydiveForegroundService
import com.skydive.android.ui.screens.ActivityLogScreen
import com.skydive.android.ui.screens.CockpitScreen
import com.skydive.android.ui.screens.LoginScreen
import com.skydive.android.ui.screens.PermissionsScreen
import com.skydive.android.ui.screens.SettingsScreen
import com.skydive.android.ui.theme.SkydiveColors
import com.skydive.android.ui.theme.SkydiveTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val authMessage = MutableStateFlow<String?>(null)
    private val authBusy = MutableStateFlow(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as SkydiveApplication

        handlePotentialOAuthRedirect(intent)

        setContent {
            SkydiveTheme {
                val coroutineScope = rememberCoroutineScope()
                val settings by app.settingsRepository.settings.collectAsState()
                val uiState by app.engine.uiState.collectAsState()
                val logs by app.activityLogRepository.entries.collectAsState()
                val a11yFlowConnected by SkydiveAccessibilityService.isConnected.collectAsState()
                val projectionActive by app.captureManager.hasMediaProjection.collectAsState()
                val streamFps by app.captureManager.streamFps.collectAsState()
                val streamResolution by app.captureManager.streamResolution.collectAsState()
                val streamError by app.captureManager.streamError.collectAsState()
                val livePreviewFrame by app.captureManager.livePreviewFrame.collectAsState()
                val downloadState by app.localModelManager.downloadState.collectAsState()
                val downloadedModelIds by app.localModelManager.downloadedIds.collectAsState()
                val importedCustomPath by app.localModelManager.importedCustomPath.collectAsState()
                val localRuntimeStatus by app.localLiteRtRuntime.status.collectAsState()
                val localModelLoaded by app.localLiteRtRuntime.isLoaded.collectAsState()
                val currentAuthMessage by authMessage.collectAsState()
                val isAuthBusy by authBusy.collectAsState()

                var selectedTab by remember {
                    mutableIntStateOf(if (settings.onboardingCompleted && settings.isConfigured) 1 else 0)
                }
                var bridgeTestStatus by remember { mutableStateOf<String?>(null) }

                var micGranted by remember { mutableStateOf(hasPermission(Manifest.permission.RECORD_AUDIO)) }
                var overlayGranted by remember { mutableStateOf(Settings.canDrawOverlays(this)) }
                var accessibilityStatus by remember { mutableStateOf(AccessibilityStateHelper.checkStatus(this)) }
                var notificationsGranted by remember {
                    mutableStateOf(
                        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                            hasPermission(Manifest.permission.POST_NOTIFICATIONS)
                    )
                }
                var availableBytes by remember { mutableStateOf(app.localModelManager.getAvailableBytes()) }

                val effectiveA11yStatus = if (a11yFlowConnected && SkydiveAccessibilityService.instance != null) {
                    AccessibilityStatus.CONNECTED
                } else {
                    accessibilityStatus
                }

                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            micGranted = hasPermission(Manifest.permission.RECORD_AUDIO)
                            overlayGranted = Settings.canDrawOverlays(this@MainActivity)
                            accessibilityStatus = AccessibilityStateHelper.checkStatus(this@MainActivity)
                            notificationsGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                                hasPermission(Manifest.permission.POST_NOTIFICATIONS)
                            app.localModelManager.refreshCatalog()
                            availableBytes = app.localModelManager.getAvailableBytes()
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

                val importModelLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        coroutineScope.launch {
                            app.localModelManager.importLocalModel(uri)
                                .onSuccess { path ->
                                    app.settingsRepository.update {
                                        it.copy(
                                            provider = LlmProvider.LOCAL_LITERT,
                                            localCustomModelPath = path,
                                            onboardingCompleted = true
                                        )
                                    }
                                    availableBytes = app.localModelManager.getAvailableBytes()
                                    authMessage.value = "Imported & activated ${path.substringAfterLast('/')}"
                                }
                                .onFailure { err ->
                                    authMessage.value = err.message ?: "Import failed"
                                }
                        }
                    }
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
                    } else {
                        app.captureManager.reportError("Screen share permission cancelled.")
                    }
                }

                val startLiveShare: () -> Unit = {
                    val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                    projectionLauncher.launch(mgr.createScreenCaptureIntent())
                }

                val stopLiveShare: () -> Unit = {
                    SkydiveForegroundService.stopProjection(this@MainActivity)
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
                                icon = { Icon(Icons.Rounded.AccountCircle, null) },
                                label = { Text("Brain") },
                                colors = navColors
                            )
                            NavigationBarItem(
                                selected = selectedTab == 1,
                                onClick = { selectedTab = 1 },
                                icon = { Icon(Icons.Rounded.Mic, null) },
                                label = { Text("Cockpit") },
                                colors = navColors
                            )
                            NavigationBarItem(
                                selected = selectedTab == 2,
                                onClick = { selectedTab = 2 },
                                icon = { Icon(Icons.Rounded.Security, null) },
                                label = { Text("Setup") },
                                colors = navColors
                            )
                            NavigationBarItem(
                                selected = selectedTab == 3,
                                onClick = { selectedTab = 3 },
                                icon = { Icon(Icons.Rounded.History, null) },
                                label = { Text("Log") },
                                colors = navColors
                            )
                            NavigationBarItem(
                                selected = selectedTab == 4,
                                onClick = { selectedTab = 4 },
                                icon = { Icon(Icons.Rounded.Settings, null) },
                                label = { Text("Settings") },
                                colors = navColors
                            )
                        }
                    }
                ) { innerPadding ->
                    Box(modifier = Modifier.padding(innerPadding)) {
                        when (selectedTab) {
                            0 -> LoginScreen(
                                settings = settings,
                                authMessage = currentAuthMessage,
                                bridgeTestStatus = bridgeTestStatus,
                                isBusy = isAuthBusy,
                                downloadState = downloadState,
                                downloadedModelIds = downloadedModelIds,
                                importedCustomPath = importedCustomPath,
                                localRuntimeStatus = localRuntimeStatus,
                                localModelLoaded = localModelLoaded,
                                availableStorageBytes = availableBytes,
                                onUpdateSettings = { transform -> app.settingsRepository.update(transform) },
                                onApplyPreset = { preset ->
                                    app.settingsRepository.applyPreset(preset)
                                    authMessage.value = "Preset selected: ${preset.name} (${preset.model})"
                                    coroutineScope.launch { app.localLiteRtRuntime.unload() }
                                },
                                onDownloadLocalModel = { spec ->
                                    authMessage.value = null
                                    app.localModelManager.startDownload(spec)
                                },
                                onCancelLocalDownload = { app.localModelManager.cancelDownload() },
                                onDeleteLocalModel = { spec ->
                                    coroutineScope.launch {
                                        if (settings.localModelId == spec.id) {
                                            app.localLiteRtRuntime.unload()
                                        }
                                        app.localModelManager.deleteModel(spec)
                                        availableBytes = app.localModelManager.getAvailableBytes()
                                        authMessage.value = "Deleted ${spec.name}"
                                    }
                                },
                                onActivateLocalModel = { spec ->
                                    app.settingsRepository.update {
                                        it.copy(
                                            provider = LlmProvider.LOCAL_LITERT,
                                            localModelId = spec.id,
                                            localCustomModelPath = "",
                                            perceptionMode = spec.recommendedPerception,
                                            onboardingCompleted = true
                                        )
                                    }
                                    authMessage.value = "Offline brain active: ${spec.name} (${spec.recommendedPerception.label})"
                                    selectedTab = 1
                                },
                                onActivateImportedLocalModel = { path ->
                                    app.settingsRepository.update {
                                        it.copy(
                                            provider = LlmProvider.LOCAL_LITERT,
                                            localCustomModelPath = path,
                                            onboardingCompleted = true
                                        )
                                    }
                                    authMessage.value = "Offline brain active: ${path.substringAfterLast('/')}"
                                    selectedTab = 1
                                },
                                onImportLocalModel = {
                                    importModelLauncher.launch(arrayOf("*/*"))
                                },
                                onUnloadLocalModel = {
                                    coroutineScope.launch {
                                        app.localLiteRtRuntime.unload()
                                        authMessage.value = "Unloaded local model from RAM."
                                    }
                                },
                                onGoogleSignIn = {
                                    authMessage.value = null
                                    val result = app.googleOAuthManager.startSignIn(
                                        clientId = settings.googleOAuthClientId,
                                        includeCloudPlatformScope = settings.googleIncludeCloudScope
                                    )
                                    result.onFailure { err ->
                                        authMessage.value = err.message ?: "Could not launch Google Sign-In."
                                    }
                                },
                                onGoogleSignOut = {
                                    coroutineScope.launch {
                                        authBusy.value = true
                                        app.googleOAuthManager.revokeToken(
                                            settings.googleRefreshToken.ifBlank { settings.googleAccessToken }
                                        )
                                        app.settingsRepository.clearGoogleSession()
                                        authMessage.value = "Signed out from Google."
                                        authBusy.value = false
                                    }
                                },
                                onTestAndConnectBridge = {
                                    coroutineScope.launch {
                                        authBusy.value = true
                                        bridgeTestStatus = "Testing bridge connection..."
                                        val client = AntigravityBridgeClient(
                                            baseUrl = settings.bridgeBaseUrl,
                                            pairingToken = settings.bridgePairingToken
                                        )
                                        client.pingHealth()
                                            .onSuccess { msg ->
                                                bridgeTestStatus = msg
                                                app.settingsRepository.update {
                                                    it.copy(
                                                        provider = LlmProvider.ANTIGRAVITY_BRIDGE,
                                                        onboardingCompleted = true
                                                    )
                                                }
                                                authMessage.value = "Connected to Antigravity CLI Bridge!"
                                            }
                                            .onFailure { err ->
                                                bridgeTestStatus = "Failed: ${err.message}"
                                            }
                                        authBusy.value = false
                                    }
                                },
                                onContinueToCockpit = { selectedTab = 1 }
                            )
                            1 -> CockpitScreen(
                                uiState = uiState,
                                settings = settings,
                                accessibilityStatus = effectiveA11yStatus,
                                overlayPermissionReady = overlayGranted,
                                isLiveStreaming = projectionActive,
                                streamFps = streamFps,
                                streamResolution = streamResolution,
                                streamError = streamError,
                                livePreviewFrame = livePreviewFrame,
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
                                onStartLiveShare = startLiveShare,
                                onStopLiveShare = stopLiveShare,
                                onModeSelect = { mode ->
                                    app.settingsRepository.update { it.copy(agentMode = mode) }
                                    app.engine.overlay.updateStatus(
                                        state = uiState.state,
                                        subtitle = uiState.statusText,
                                        mode = mode,
                                        isLiveStreaming = projectionActive
                                    )
                                },
                                onCycleSpeed = { nextSpeed ->
                                    app.settingsRepository.update { it.copy(speedProfile = nextSpeed) }
                                },
                                onSubmitTextGoal = { app.engine.submitTextGoal(it) },
                                onConfirmDecision = { approved ->
                                    app.engine.resolvePendingConfirmation(approved, via = "cockpit button")
                                },
                                onOpenPermissions = { selectedTab = 2 },
                                onOpenSettings = { selectedTab = 0 }
                            )
                            2 -> PermissionsScreen(
                                micGranted = micGranted,
                                accessibilityStatus = effectiveA11yStatus,
                                overlayGranted = overlayGranted,
                                projectionActive = projectionActive,
                                streamFps = streamFps,
                                streamResolution = streamResolution,
                                streamError = streamError,
                                notificationsGranted = notificationsGranted,
                                brainConfigured = if (settings.provider == LlmProvider.LOCAL_LITERT) {
                                    app.localModelManager.resolveModelPath(
                                        settings.localModelId,
                                        settings.localCustomModelPath
                                    ) != null
                                } else {
                                    settings.isConfigured
                                },
                                brainLabel = "${settings.provider.displayName} • ${settings.activeModel}",
                                onRequestMic = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                                onOpenAccessibility = {
                                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                },
                                onOpenAppInfo = {
                                    val intent = Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.parse("package:$packageName")
                                    )
                                    startActivity(intent)
                                },
                                onOpenOverlay = {
                                    val intent = Intent(
                                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        Uri.parse("package:$packageName")
                                    )
                                    startActivity(intent)
                                },
                                onRequestProjection = startLiveShare,
                                onStopProjection = stopLiveShare,
                                onRequestNotifications = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                },
                                onTestTts = {
                                    coroutineScope.launch {
                                        app.engine.voiceOutput.speakAndAwait(
                                            "Skydive voice output is working properly.",
                                            settings.ttsRate,
                                            true
                                        )
                                    }
                                }
                            )
                            3 -> ActivityLogScreen(
                                entries = logs,
                                onClear = { app.activityLogRepository.clear() }
                            )
                            4 -> SettingsScreen(
                                settings = settings,
                                onUpdate = { transform ->
                                    app.settingsRepository.update(transform)
                                    val latest = app.settingsRepository.settings.value
                                    app.captureManager.configure(latest.liveStreamFps, latest.maxImageDimension)
                                },
                                onOpenLogin = { selectedTab = 0 }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handlePotentialOAuthRedirect(intent)
    }

    private fun handlePotentialOAuthRedirect(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "com.skydive.android" || data.path != "/oauth2redirect") return

        val app = application as SkydiveApplication
        lifecycleScope.launch {
            authBusy.value = true
            authMessage.value = "Completing Google Sign-In (${GoogleOAuthPkce.REDIRECT_URI})..."
            app.googleOAuthManager.handleRedirectUri(data)
                .onSuccess { session ->
                    app.settingsRepository.saveGoogleSession(session, selectAntigravity = true)
                    authMessage.value = "Signed in as ${session.email.ifBlank { "Google Account" }} • Antigravity Cloud active!"
                }
                .onFailure { err ->
                    authMessage.value = err.message ?: "Google Sign-In failed."
                }
            authBusy.value = false
        }
    }

    private fun hasPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
    }
}
