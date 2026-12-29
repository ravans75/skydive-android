package com.skydive.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skydive.android.auth.GoogleOAuthPkce
import com.skydive.android.data.BrainPreset
import com.skydive.android.data.BrainPresets
import com.skydive.android.data.GoogleAuthMode
import com.skydive.android.data.LlmProvider
import com.skydive.android.data.SkydiveSettings
import com.skydive.android.local.LocalBackendPreference
import com.skydive.android.local.LocalModelCatalog
import com.skydive.android.local.LocalModelSpec
import com.skydive.android.local.ModelDownloadState
import com.skydive.android.local.formatBytes
import com.skydive.android.ui.theme.SkydiveColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LoginScreen(
    settings: SkydiveSettings,
    authMessage: String?,
    bridgeTestStatus: String?,
    isBusy: Boolean,
    downloadState: ModelDownloadState,
    downloadedModelIds: Set<String>,
    importedCustomPath: String?,
    localRuntimeStatus: String,
    localModelLoaded: Boolean,
    availableStorageBytes: Long,
    onUpdateSettings: ((SkydiveSettings) -> SkydiveSettings) -> Unit,
    onApplyPreset: (BrainPreset) -> Unit,
    onDownloadLocalModel: (LocalModelSpec) -> Unit,
    onCancelLocalDownload: () -> Unit,
    onDeleteLocalModel: (LocalModelSpec) -> Unit,
    onActivateLocalModel: (LocalModelSpec) -> Unit,
    onActivateImportedLocalModel: (String) -> Unit,
    onImportLocalModel: () -> Unit,
    onUnloadLocalModel: () -> Unit,
    onGoogleSignIn: () -> Unit,
    onGoogleSignOut: () -> Unit,
    onTestAndConnectBridge: () -> Unit,
    onContinueToCockpit: () -> Unit
) {
    var showApiKey by remember { mutableStateOf(false) }
    var showBridgeToken by remember { mutableStateOf(false) }

    val selectedPreset = BrainPresets.byId(settings.activePresetId) ?: BrainPresets.ALL.first()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SkydiveColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column {
            Text(
                text = "SKYDIVE BRAIN & SIGN-IN",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.5.sp
                ),
                color = SkydiveColors.TextPrimary
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Run offline on your phone (LiteRT-LM), pick a free cloud preset, sign in with Google, or pair `agy` CLI.",
                style = MaterialTheme.typography.bodyMedium,
                color = SkydiveColors.TextSecondary
            )
        }

        // Active status message (success / error)
        if (!authMessage.isNullOrBlank()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = SkydiveColors.Primary.copy(alpha = 0.14f)),
                border = BorderStroke(1.dp, SkydiveColors.Primary.copy(alpha = 0.55f)),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    text = authMessage,
                    color = SkydiveColors.TextPrimary,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }

        // ON-DEVICE LOCAL LLM (LiteRT-LM) — 100% OFFLINE, NO API KEY, ZERO TIMEOUTS!
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = SkydiveColors.Surface),
            border = BorderStroke(
                1.5.dp,
                if (settings.provider == LlmProvider.LOCAL_LITERT) SkydiveColors.Cyan else SkydiveColors.Border
            ),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Memory, null, tint = SkydiveColors.Cyan)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "On-Device Local Brain (Offline)",
                                color = SkydiveColors.Cyan,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "$localRuntimeStatus • Free storage: ${formatBytes(availableStorageBytes)}",
                                color = SkydiveColors.TextSecondary,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                    if (localModelLoaded) {
                        TextButton(onClick = onUnloadLocalModel) {
                            Text("Unload", color = SkydiveColors.Warning, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                // Hardware backend toggle
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LocalBackendPreference.entries.forEach { pref ->
                        val active = settings.localBackendName == pref.name
                        FilterChip(
                            selected = active,
                            onClick = { onUpdateSettings { it.copy(localBackendName = pref.name) } },
                            label = { Text(pref.label, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SkydiveColors.Cyan.copy(alpha = 0.2f),
                                selectedLabelColor = SkydiveColors.Cyan
                            )
                        )
                    }
                }

                // Download progress banner
                if (downloadState.isDownloading) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearProgressIndicator(
                            progress = { downloadState.progress },
                            modifier = Modifier.fillMaxWidth(),
                            color = SkydiveColors.Cyan
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = downloadState.statusText,
                                color = SkydiveColors.TextPrimary,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onCancelLocalDownload) {
                                Text("Pause", color = SkydiveColors.Warning)
                            }
                        }
                    }
                } else if (!downloadState.error.isNullOrBlank()) {
                    Text(
                        text = downloadState.error,
                        color = SkydiveColors.Danger,
                        style = MaterialTheme.typography.labelSmall
                    )
                } else if (downloadState.statusText.isNotBlank()) {
                    Text(
                        text = downloadState.statusText,
                        color = SkydiveColors.Success,
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                // Model cards (Gemma 4 E4B, Gemma 4 E2B, Qwen 3 0.6B)
                LocalModelCatalog.MODELS.forEach { spec ->
                    val isDownloaded = spec.id in downloadedModelIds
                    val isActiveLocal = settings.provider == LlmProvider.LOCAL_LITERT &&
                        settings.localCustomModelPath.isBlank() &&
                        settings.localModelId == spec.id
                    val thisDownloading = downloadState.activeModelId == spec.id

                    Surface(
                        color = if (isActiveLocal) SkydiveColors.Cyan.copy(alpha = 0.12f) else SkydiveColors.SurfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (isActiveLocal) SkydiveColors.Cyan else SkydiveColors.Border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${spec.name} • ${spec.sizeLabel}",
                                    color = SkydiveColors.TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Surface(
                                    color = SkydiveColors.Cyan.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = spec.badge,
                                        color = SkydiveColors.Cyan,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = spec.description,
                                color = SkydiveColors.TextSecondary,
                                style = MaterialTheme.typography.bodySmall
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (isDownloaded) {
                                    Button(
                                        onClick = { onActivateLocalModel(spec) },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (isActiveLocal) SkydiveColors.Success else SkydiveColors.Cyan,
                                            contentColor = SkydiveColors.Background
                                        )
                                    ) {
                                        Icon(Icons.Rounded.CheckCircle, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (isActiveLocal) "Active Offline Brain" else "Use Offline", fontWeight = FontWeight.Bold)
                                    }
                                    IconButton(onClick = { onDeleteLocalModel(spec) }) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete model", tint = SkydiveColors.Danger)
                                    }
                                } else {
                                    Button(
                                        onClick = { if (thisDownloading) onCancelLocalDownload() else onDownloadLocalModel(spec) },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (thisDownloading) SkydiveColors.SurfaceVariant else SkydiveColors.Cyan,
                                            contentColor = if (thisDownloading) SkydiveColors.TextPrimary else SkydiveColors.Background
                                        )
                                    ) {
                                        Icon(Icons.Rounded.Download, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = if (thisDownloading) "Pause Download" else "Download ${spec.sizeLabel} (Wi-Fi)",
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Imported custom `.litertlm` file banner + file picker
                if (!importedCustomPath.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = { onActivateImportedLocalModel(importedCustomPath) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Use Imported: ${importedCustomPath.substringAfterLast('/')}", maxLines = 1)
                    }
                }
                OutlinedButton(
                    onClick = onImportLocalModel,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import Local .litertlm File")
                }
            }
        }

        // 1-Tap Free Cloud Brain Presets Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = SkydiveColors.Surface),
            border = BorderStroke(1.dp, SkydiveColors.Success.copy(alpha = 0.55f)),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Bolt, null, tint = SkydiveColors.Success)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "1-Tap Free Cloud Brain Presets",
                        color = SkydiveColors.Success,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BrainPresets.ALL.forEach { preset ->
                        val active = settings.provider != LlmProvider.LOCAL_LITERT && settings.activePresetId == preset.id
                        FilterChip(
                            selected = active,
                            onClick = { onApplyPreset(preset) },
                            label = { Text(preset.name, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SkydiveColors.Success.copy(alpha = 0.22f),
                                selectedLabelColor = SkydiveColors.Success
                            ),
                            border = BorderStroke(
                                1.dp,
                                if (active) SkydiveColors.Success else SkydiveColors.Border
                            )
                        )
                    }
                }

                Surface(
                    color = SkydiveColors.SurfaceVariant.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "${selectedPreset.name} • ${selectedPreset.badge}",
                            color = SkydiveColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = selectedPreset.description,
                            color = SkydiveColors.TextSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = selectedPreset.keySignupHint,
                            color = SkydiveColors.Cyan,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }

                if (selectedPreset.provider == LlmProvider.GEMINI) {
                    OutlinedTextField(
                        value = settings.geminiApiKey,
                        onValueChange = { v ->
                            onUpdateSettings {
                                it.copy(
                                    geminiApiKey = v.trim(),
                                    provider = LlmProvider.GEMINI,
                                    geminiModel = selectedPreset.model,
                                    googleAuthMode = GoogleAuthMode.API_KEY
                                )
                            }
                        },
                        label = { Text("Gemini API Key (Google AI Studio)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showApiKey = !showApiKey }) {
                                Icon(if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, null)
                            }
                        }
                    )
                } else {
                    OutlinedTextField(
                        value = settings.customApiKey,
                        onValueChange = { v ->
                            onUpdateSettings {
                                it.copy(
                                    customApiKey = v.trim(),
                                    provider = LlmProvider.CUSTOM
                                )
                            }
                        },
                        label = {
                            Text(
                                if (selectedPreset.requiresApiKey) "${selectedPreset.name} API Key"
                                else "${selectedPreset.name} API Key (Optional)"
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showApiKey = !showApiKey }) {
                                Icon(if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, null)
                            }
                        }
                    )
                }

                Button(
                    onClick = {
                        onApplyPreset(selectedPreset)
                        onUpdateSettings { it.copy(onboardingCompleted = true) }
                        onContinueToCockpit()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SkydiveColors.Success,
                        contentColor = SkydiveColors.Background
                    )
                ) {
                    Text("Use ${selectedPreset.name} & Open Cockpit", fontWeight = FontWeight.Bold)
                }
            }
        }

        // Active Google account banner when signed in
        if (settings.googleSession.isSignedIn) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = SkydiveColors.Success.copy(alpha = 0.12f)),
                border = BorderStroke(1.dp, SkydiveColors.Success.copy(alpha = 0.55f)),
                shape = RoundedCornerShape(16.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = SkydiveColors.Success,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = settings.googleDisplayName.ifBlank { "Google Account Connected" },
                            color = SkydiveColors.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = settings.googleEmail.ifBlank { "OAuth 2.0 PKCE session active" },
                            color = SkydiveColors.TextSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    IconButton(onClick = onGoogleSignOut) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Logout,
                            contentDescription = "Sign out",
                            tint = SkydiveColors.Danger
                        )
                    }
                }
            }
        }

        // Google Sign-In (OAuth 2.0 PKCE) for Antigravity Cloud
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = SkydiveColors.Surface),
            border = BorderStroke(
                1.dp,
                if (settings.provider == LlmProvider.ANTIGRAVITY_CLOUD) SkydiveColors.Primary else SkydiveColors.Border
            ),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Cloud, null, tint = SkydiveColors.Primary)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Google Sign-In • Antigravity Cloud",
                        color = SkydiveColors.Primary,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedTextField(
                    value = settings.googleOAuthClientId,
                    onValueChange = { v -> onUpdateSettings { it.copy(googleOAuthClientId = v.trim()) } },
                    label = { Text("Your Google OAuth Client ID") },
                    placeholder = { Text("123456.apps.googleusercontent.com") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Redirect URI: ${GoogleOAuthPkce.REDIRECT_URI}",
                    color = SkydiveColors.Cyan,
                    style = MaterialTheme.typography.labelSmall
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Use Cloud Platform scope", color = SkydiveColors.TextPrimary, style = MaterialTheme.typography.bodySmall)
                        Text("Enable only for Vertex / Gemini Enterprise", color = SkydiveColors.TextSecondary, style = MaterialTheme.typography.labelSmall)
                    }
                    Switch(
                        checked = settings.googleIncludeCloudScope,
                        onCheckedChange = { c -> onUpdateSettings { it.copy(googleIncludeCloudScope = c) } }
                    )
                }

                Button(
                    onClick = {
                        onUpdateSettings {
                            it.copy(
                                provider = LlmProvider.ANTIGRAVITY_CLOUD,
                                googleAuthMode = GoogleAuthMode.OAUTH_GOOGLE
                            )
                        }
                        onGoogleSignIn()
                    },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SkydiveColors.Primary,
                        contentColor = SkydiveColors.Background
                    )
                ) {
                    Icon(Icons.Rounded.AccountCircle, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (settings.googleSession.isSignedIn) "Re-authenticate with Google" else "Continue with Google",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Antigravity CLI Companion Bridge
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = SkydiveColors.Surface),
            border = BorderStroke(
                1.dp,
                if (settings.provider == LlmProvider.ANTIGRAVITY_BRIDGE) SkydiveColors.Cyan else SkydiveColors.Border
            ),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Terminal, null, tint = SkydiveColors.Cyan)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Antigravity CLI Bridge (Pairing Token)",
                        color = SkydiveColors.Cyan,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedTextField(
                    value = settings.bridgeBaseUrl,
                    onValueChange = { v -> onUpdateSettings { it.copy(bridgeBaseUrl = v.trim()) } },
                    label = { Text("Bridge URL (HTTPS recommended)") },
                    placeholder = { Text("https://my-pc.tailnet.ts.net") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = settings.bridgePairingToken,
                    onValueChange = { v -> onUpdateSettings { it.copy(bridgePairingToken = v.trim()) } },
                    label = { Text("Pairing Token") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    visualTransformation = if (showBridgeToken) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showBridgeToken = !showBridgeToken }) {
                            Icon(if (showBridgeToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, null)
                        }
                    }
                )

                if (!bridgeTestStatus.isNullOrBlank()) {
                    Text(
                        text = bridgeTestStatus,
                        color = if (bridgeTestStatus.startsWith("Connected")) SkydiveColors.Success else SkydiveColors.Warning,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                OutlinedButton(
                    onClick = onTestAndConnectBridge,
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Test & Connect CLI Bridge")
                }
            }
        }

        Row(
            modifier = Modifier.padding(horizontal = 4.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = SkydiveColors.TextSecondary,
                modifier = Modifier.size(16.dp).padding(top = 2.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Local LiteRT-LM runs 100% offline with zero network timeouts or API keys. Cloud presets are Section 6 safe.",
                color = SkydiveColors.TextSecondary,
                style = MaterialTheme.typography.labelSmall
            )
        }

        TextButton(
            onClick = {
                onUpdateSettings { it.copy(onboardingCompleted = true) }
                onContinueToCockpit()
            },
            modifier = Modifier.align(Alignment.CenterHorizontally)
        ) {
            Text("Go to Cockpit", color = SkydiveColors.Primary)
        }
    }
}
