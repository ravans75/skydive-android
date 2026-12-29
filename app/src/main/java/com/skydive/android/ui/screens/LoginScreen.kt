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
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Logout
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skydive.android.auth.GoogleOAuthPkce
import com.skydive.android.data.GoogleAuthMode
import com.skydive.android.data.LlmProvider
import com.skydive.android.data.SkydiveSettings
import com.skydive.android.ui.theme.SkydiveColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LoginScreen(
    settings: SkydiveSettings,
    authMessage: String?,
    bridgeTestStatus: String?,
    isBusy: Boolean,
    onUpdateSettings: ((SkydiveSettings) -> SkydiveSettings) -> Unit,
    onGoogleSignIn: () -> Unit,
    onGoogleSignOut: () -> Unit,
    onTestAndConnectBridge: () -> Unit,
    onContinueToCockpit: () -> Unit
) {
    var showApiKey by remember { mutableStateOf(false) }
    var showBridgeToken by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SkydiveColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 22.dp),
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
                text = "Choose how Skydive connects to Google Antigravity or another AI brain.",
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

        // Active Google account card when signed in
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
                            imageVector = Icons.Rounded.Logout,
                            contentDescription = "Sign out",
                            tint = SkydiveColors.Danger
                        )
                    }
                }
            }
        }

        // Method 1: Google Sign-In (OAuth 2.0 PKCE) for Antigravity Cloud / Gemini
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
                        text = "Method 1 • Google Sign-In (OAuth 2.0 PKCE)",
                        color = SkydiveColors.Primary,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = "Powers Antigravity Cloud (antigravity-preview-09-2026) and Gemini via your own Google Cloud OAuth Client ID.",
                    color = SkydiveColors.TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )

                OutlinedTextField(
                    value = settings.googleOAuthClientId,
                    onValueChange = { v -> onUpdateSettings { it.copy(googleOAuthClientId = v.trim()) } },
                    label = { Text("Your Google OAuth Client ID") },
                    placeholder = { Text("123456.apps.googleusercontent.com") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Redirect URI to register in Google Cloud Console:\n${GoogleOAuthPkce.REDIRECT_URI}",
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
                        Text("Enable only for Vertex / Gemini Enterprise projects", color = SkydiveColors.TextSecondary, style = MaterialTheme.typography.labelSmall)
                    }
                    Switch(
                        checked = settings.googleIncludeCloudScope,
                        onCheckedChange = { c -> onUpdateSettings { it.copy(googleIncludeCloudScope = c) } }
                    )
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("gemini-4-hydrogen", "gemini-4-neon", "gemini-4-carbon", "gemini-3.8-flash").forEach { m ->
                        val selected = settings.antigravityUnderlyingModel == m
                        FilterChip(
                            selected = selected,
                            onClick = { onUpdateSettings { it.copy(antigravityUnderlyingModel = m) } },
                            label = { Text(m, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SkydiveColors.Primary.copy(alpha = 0.2f),
                                selectedLabelColor = SkydiveColors.Primary
                            )
                        )
                    }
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
                    colors = ButtonDefaults.buttonColors(containerColor = SkydiveColors.Primary)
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

        // Method 2 (New Login Method): Antigravity CLI Companion Bridge (Pairing Token)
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
                        text = "Method 2 • Antigravity CLI Bridge (Pairing Token)",
                        color = SkydiveColors.Cyan,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = "Pairs your phone to the unmodified official `agy` CLI running on your computer via companion-bridge/skydive_agy_bridge.py. `agy` handles its own Google login safely.",
                    color = SkydiveColors.TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )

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

        // Method 3: Quick API Key Login (Gemini / Antigravity Cloud / OpenAI)
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = SkydiveColors.Surface),
            border = BorderStroke(1.dp, SkydiveColors.Border),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Key, null, tint = SkydiveColors.Indigo)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Method 3 • Gemini / AI Studio API Key",
                        color = SkydiveColors.Indigo,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedTextField(
                    value = settings.geminiApiKey,
                    onValueChange = { v ->
                        onUpdateSettings {
                            it.copy(
                                geminiApiKey = v.trim(),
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

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            onUpdateSettings {
                                it.copy(
                                    provider = LlmProvider.ANTIGRAVITY_CLOUD,
                                    googleAuthMode = GoogleAuthMode.API_KEY,
                                    onboardingCompleted = true
                                )
                            }
                            onContinueToCockpit()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Use Antigravity")
                    }
                    OutlinedButton(
                        onClick = {
                            onUpdateSettings {
                                it.copy(
                                    provider = LlmProvider.GEMINI,
                                    googleAuthMode = GoogleAuthMode.API_KEY,
                                    onboardingCompleted = true
                                )
                            }
                            onContinueToCockpit()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Use Gemini")
                    }
                }
            }
        }

        // Section 6 transparency note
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
                text = "To protect your Google account under Antigravity Terms Section 6, Skydive never extracts internal Antigravity OAuth tokens. Use your own OAuth Client ID, a Gemini API key, or the unmodified local `agy` companion bridge.",
                color = SkydiveColors.TextSecondary,
                style = MaterialTheme.typography.labelSmall
            )
        }

        Button(
            onClick = {
                onUpdateSettings { it.copy(onboardingCompleted = true) }
                onContinueToCockpit()
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = SkydiveColors.SurfaceVariant)
        ) {
            Text(
                text = if (settings.isConfigured) "Continue to Cockpit (${settings.provider.displayName})" else "Skip for Now",
                color = SkydiveColors.TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
        }

        TextButton(
            onClick = onContinueToCockpit,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        ) {
            Text("Manage OpenAI / Custom Endpoints in Settings", color = SkydiveColors.Primary)
        }
    }
}
