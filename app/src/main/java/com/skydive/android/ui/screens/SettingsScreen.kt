package com.skydive.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import com.skydive.android.data.LlmProvider
import com.skydive.android.data.PerceptionMode
import com.skydive.android.data.SafetyMode
import com.skydive.android.data.SkydiveSettings
import com.skydive.android.ui.theme.SkydiveColors
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: SkydiveSettings,
    onUpdate: ((SkydiveSettings) -> SkydiveSettings) -> Unit,
    onOpenLogin: () -> Unit = {}
) {
    var showKey by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SkydiveColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Settings",
            style = MaterialTheme.typography.headlineSmall,
            color = SkydiveColors.TextPrimary,
            fontWeight = FontWeight.Bold
        )

        // Provider Card
        SectionCard(title = "AI Brain & Account") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LlmProvider.entries.forEach { p ->
                    val selected = settings.provider == p
                    FilterChip(
                        selected = selected,
                        onClick = { onUpdate { it.copy(provider = p) } },
                        label = { Text(p.displayName) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SkydiveColors.Primary.copy(alpha = 0.22f),
                            selectedLabelColor = SkydiveColors.Primary
                        )
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            when (settings.provider) {
                LlmProvider.LOCAL_LITERT -> {
                    Text(
                        text = "Running offline on-device via LiteRT-LM\nActive model: ${settings.activeModel}\nBackend: ${settings.localBackendName}\n\nManage downloads, import .litertlm files, or unload RAM in the Brain tab.",
                        color = SkydiveColors.Cyan,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                LlmProvider.ANTIGRAVITY_CLOUD -> {
                    Text(
                        text = if (settings.googleSession.isSignedIn) {
                            "Signed in as ${settings.googleEmail.ifBlank { "Google Account" }} (OAuth 2.0 PKCE)"
                        } else if (settings.geminiApiKey.isNotBlank()) {
                            "Using Gemini API key for Antigravity Cloud"
                        } else {
                            "Not signed in yet — tap Manage Sign-In & Brain below"
                        },
                        color = SkydiveColors.TextSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = settings.antigravityAgentId,
                        onValueChange = { v -> onUpdate { it.copy(antigravityAgentId = v.trim()) } },
                        label = { Text("Managed Agent ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = settings.antigravityUnderlyingModel,
                        onValueChange = { v -> onUpdate { it.copy(antigravityUnderlyingModel = v.trim()) } },
                        label = { Text("Model (e.g., gemini-4-hydrogen, gemini-4-neon)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                LlmProvider.ANTIGRAVITY_BRIDGE -> {
                    OutlinedTextField(
                        value = settings.bridgeBaseUrl,
                        onValueChange = { v -> onUpdate { it.copy(bridgeBaseUrl = v.trim()) } },
                        label = { Text("Companion Bridge URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = settings.bridgePairingToken,
                        onValueChange = { v -> onUpdate { it.copy(bridgePairingToken = v.trim()) } },
                        label = { Text("Bridge Pairing Token") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showKey = !showKey }) {
                                Icon(if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, null)
                            }
                        }
                    )
                }
                LlmProvider.OPENAI -> {
                    OutlinedTextField(
                        value = settings.openAiApiKey,
                        onValueChange = { v -> onUpdate { it.copy(openAiApiKey = v.trim()) } },
                        label = { Text("OpenAI API Key") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showKey = !showKey }) {
                                Icon(if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, null)
                            }
                        }
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = settings.openAiModel,
                        onValueChange = { v -> onUpdate { it.copy(openAiModel = v.trim()) } },
                        label = { Text("Model (e.g., gpt-4o-mini, gpt-4o)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                LlmProvider.GEMINI -> {
                    OutlinedTextField(
                        value = settings.geminiApiKey,
                        onValueChange = { v -> onUpdate { it.copy(geminiApiKey = v.trim()) } },
                        label = { Text("Gemini API Key") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showKey = !showKey }) {
                                Icon(if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, null)
                            }
                        }
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = settings.geminiModel,
                        onValueChange = { v -> onUpdate { it.copy(geminiModel = v.trim()) } },
                        label = { Text("Model (e.g., gemini-2.5-flash)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                LlmProvider.CUSTOM -> {
                    OutlinedTextField(
                        value = settings.customBaseUrl,
                        onValueChange = { v -> onUpdate { it.copy(customBaseUrl = v.trim()) } },
                        label = { Text("OpenAI-Compatible Base URL") },
                        placeholder = { Text("http://10.0.2.2:11434/v1") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = settings.customApiKey,
                        onValueChange = { v -> onUpdate { it.copy(customApiKey = v.trim()) } },
                        label = { Text("API Key (optional for local servers)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showKey = !showKey }) {
                                Icon(if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, null)
                            }
                        }
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = settings.customModel,
                        onValueChange = { v -> onUpdate { it.copy(customModel = v.trim()) } },
                        label = { Text("Model Name (NemoClaw / Ollama / vLLM)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            androidx.compose.material3.OutlinedButton(
                onClick = onOpenLogin,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Manage Google Sign-In & CLI Bridge")
            }
        }

        // Perception & Live Video Card
        SectionCard(title = "Live Video Stream & Speed") {
            PerceptionMode.entries.forEach { mode ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onUpdate { it.copy(perceptionMode = mode) } }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = mode.label,
                        color = if (settings.perceptionMode == mode) SkydiveColors.Primary else SkydiveColors.TextPrimary,
                        fontWeight = if (settings.perceptionMode == mode) FontWeight.Bold else FontWeight.Normal
                    )
                    Text(
                        text = if (settings.perceptionMode == mode) "Selected" else "",
                        color = SkydiveColors.Primary,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Live video frame rate: ${settings.liveStreamFps} FPS",
                color = SkydiveColors.TextSecondary,
                style = MaterialTheme.typography.bodySmall
            )
            Slider(
                value = settings.liveStreamFps.toFloat(),
                onValueChange = { v -> onUpdate { it.copy(liveStreamFps = v.roundToInt()) } },
                valueRange = 1f..5f,
                steps = 3
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(540, 720, 1080).forEach { dim ->
                    val sel = settings.maxImageDimension == dim
                    FilterChip(
                        selected = sel,
                        onClick = { onUpdate { it.copy(maxImageDimension = dim) } },
                        label = { Text("${dim}p") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SkydiveColors.Cyan.copy(alpha = 0.22f),
                            selectedLabelColor = SkydiveColors.Cyan
                        )
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("Speed Profile", color = SkydiveColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.skydive.android.data.SpeedProfile.entries.forEach { sp ->
                    val sel = settings.speedProfile == sp
                    FilterChip(
                        selected = sel,
                        onClick = { onUpdate { it.copy(speedProfile = sp) } },
                        label = { Text(sp.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SkydiveColors.Primary.copy(alpha = 0.22f),
                            selectedLabelColor = SkydiveColors.Primary
                        )
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Max steps per voice task: ${settings.maxStepsPerTask}",
                color = SkydiveColors.TextSecondary,
                style = MaterialTheme.typography.bodySmall
            )
            Slider(
                value = settings.maxStepsPerTask.toFloat(),
                onValueChange = { v -> onUpdate { it.copy(maxStepsPerTask = v.roundToInt()) } },
                valueRange = 5f..30f,
                steps = 24
            )
        }

        // Safety Card
        SectionCard(title = "Safety & Control") {
            SafetyMode.entries.forEach { mode ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onUpdate { it.copy(safetyMode = mode) } }
                        .padding(vertical = 6.dp)
                ) {
                    Text(
                        text = mode.label,
                        color = if (settings.safetyMode == mode) SkydiveColors.Warning else SkydiveColors.TextPrimary,
                        fontWeight = if (settings.safetyMode == mode) FontWeight.Bold else FontWeight.Medium
                    )
                    Text(
                        text = mode.description,
                        color = SkydiveColors.TextSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Text("Review Pause Auto-Cancel Timer", color = SkydiveColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "Manual OK", 5 to "5s", 10 to "10s", 15 to "15s").forEach { (sec, label) ->
                    val sel = settings.confirmAutoCancelSec == sec
                    FilterChip(
                        selected = sel,
                        onClick = { onUpdate { it.copy(confirmAutoCancelSec = sec) } },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SkydiveColors.Warning.copy(alpha = 0.22f),
                            selectedLabelColor = SkydiveColors.Warning
                        )
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            ToggleRow(
                label = "Touch to Take Over",
                subtitle = "Pauses Skydive immediately when you tap or scroll the screen",
                checked = settings.touchTakeoverEnabled,
                onCheckedChange = { c -> onUpdate { it.copy(touchTakeoverEnabled = c) } }
            )

            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = settings.blockedPackages.joinToString("\n"),
                onValueChange = { raw ->
                    val pkgs = raw.lines().map { it.trim() }.filter { it.isNotEmpty() }.toSet()
                    onUpdate { it.copy(blockedPackages = pkgs) }
                },
                label = { Text("Protected App Packages (1 per line)") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
                maxLines = 5
            )
        }

        // Saved Voice Macros Card
        SectionCard(title = "Saved Quick Macros") {
            OutlinedTextField(
                value = settings.savedMacros.joinToString("\n"),
                onValueChange = { raw ->
                    val items = raw.lines().map { it.trim() }.filter { it.isNotEmpty() }
                    onUpdate { it.copy(savedMacros = items) }
                },
                label = { Text("Macros shown in Cockpit (1 per line)") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
                maxLines = 6
            )
        }

        // Voice Card
        SectionCard(title = "Voice I/O") {
            ToggleRow(
                label = "Spoken Replies (TTS)",
                subtitle = "Speaks short status updates & safety questions",
                checked = settings.ttsEnabled,
                onCheckedChange = { c -> onUpdate { it.copy(ttsEnabled = c) } }
            )
            Spacer(Modifier.height(6.dp))
            ToggleRow(
                label = "Hands-Free Loop",
                subtitle = "Automatically listens for your next command after completing a task",
                checked = settings.handsFreeContinuous,
                onCheckedChange = { c -> onUpdate { it.copy(handsFreeContinuous = c) } }
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Speech rate: ${"%.2f".format(settings.ttsRate)}×",
                color = SkydiveColors.TextSecondary,
                style = MaterialTheme.typography.bodySmall
            )
            Slider(
                value = settings.ttsRate,
                onValueChange = { v -> onUpdate { it.copy(ttsRate = v) } },
                valueRange = 0.7f..1.6f
            )
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = SkydiveColors.Surface),
        border = BorderStroke(1.dp, SkydiveColors.Border),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                color = SkydiveColors.Primary,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun ToggleRow(
    label: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, color = SkydiveColors.TextPrimary, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, color = SkydiveColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
