package com.skydive.android.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ScreenShare
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.StopScreenShare
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WarningAmber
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
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skydive.android.accessibility.AccessibilityStatus
import com.skydive.android.agent.AgentLifecycleState
import com.skydive.android.agent.AgentUiSnapshot
import com.skydive.android.data.AgentMode
import com.skydive.android.data.SkydiveSettings
import com.skydive.android.data.SpeedProfile
import com.skydive.android.ui.theme.SkydiveColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CockpitScreen(
    uiState: AgentUiSnapshot,
    settings: SkydiveSettings,
    accessibilityStatus: AccessibilityStatus,
    overlayPermissionReady: Boolean,
    isLiveStreaming: Boolean,
    streamFps: Float,
    streamResolution: String,
    streamError: String?,
    livePreviewFrame: Bitmap?,
    onMicClick: () -> Unit,
    onStopClick: () -> Unit,
    onToggleOverlay: () -> Unit,
    onStartLiveShare: () -> Unit,
    onStopLiveShare: () -> Unit,
    onModeSelect: (AgentMode) -> Unit,
    onCycleSpeed: (SpeedProfile) -> Unit,
    onSubmitTextGoal: (String) -> Unit,
    onConfirmDecision: (Boolean) -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenSettings: () -> Unit
) {
    var textGoal by remember { mutableStateOf("") }
    val scroll = rememberScrollState()
    val accessibilityReady = accessibilityStatus == AccessibilityStatus.CONNECTED

    val orbColor = when (uiState.state) {
        AgentLifecycleState.IDLE -> SkydiveColors.Primary
        AgentLifecycleState.LISTENING -> SkydiveColors.Success
        AgentLifecycleState.OBSERVING, AgentLifecycleState.THINKING -> SkydiveColors.Indigo
        AgentLifecycleState.CONFIRMING -> SkydiveColors.Warning
        AgentLifecycleState.ACTING -> SkydiveColors.Cyan
        AgentLifecycleState.SPEAKING -> Color(0xFFA855F7)
        AgentLifecycleState.PAUSED -> SkydiveColors.TextSecondary
        AgentLifecycleState.ERROR -> SkydiveColors.Danger
    }

    val pulseTransition = rememberInfiniteTransition(label = "orbPulse")
    val idleScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scale"
    )
    val orbScale = if (uiState.state == AgentLifecycleState.LISTENING) {
        1f + uiState.audioLevel * 0.24f
    } else if (uiState.state != AgentLifecycleState.IDLE && uiState.state != AgentLifecycleState.PAUSED) {
        idleScale
    } else {
        1f
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SkydiveColors.Background)
            .verticalScroll(scroll)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Header row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "SKYDIVE",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 2.sp
                    ),
                    color = SkydiveColors.TextPrimary
                )
                Text(
                    text = "${settings.provider.displayName} • ${settings.activeModel}",
                    style = MaterialTheme.typography.labelMedium,
                    color = SkydiveColors.TextSecondary
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // Tappable speed tier chip
                Surface(
                    color = SkydiveColors.Surface,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, SkydiveColors.Border),
                    modifier = Modifier.clickable {
                        val all = SpeedProfile.entries
                        val next = all[(all.indexOf(settings.speedProfile) + 1) % all.size]
                        onCycleSpeed(next)
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Speed, null, tint = SkydiveColors.Cyan, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = settings.speedProfile.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = SkydiveColors.Cyan,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Surface(
                    color = orbColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, orbColor.copy(alpha = 0.55f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(orbColor)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = uiState.state.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = orbColor,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Setup readiness warning banner if needed
        if (!accessibilityReady || !settings.isConfigured) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (!accessibilityReady) onOpenPermissions() else onOpenSettings()
                    },
                colors = CardDefaults.cardColors(containerColor = SkydiveColors.Warning.copy(alpha = 0.12f)),
                border = BorderStroke(1.dp, SkydiveColors.Warning.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(16.dp)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.WarningAmber, null, tint = SkydiveColors.Warning)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = when {
                            accessibilityStatus == AccessibilityStatus.ENABLED_NOT_BOUND ->
                                "Accessibility is enabled but rebinding — tap Setup to check or toggle it off/on."
                            !accessibilityReady ->
                                "Enable Accessibility Service in Setup (tap Allow Restricted Settings if greyed out)."
                            else ->
                                "Pick a free brain preset or sign in on the Brain tab to start."
                        },
                        color = SkydiveColors.TextPrimary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        // Live Video Screen Share Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = SkydiveColors.Surface),
            border = BorderStroke(
                1.dp,
                if (isLiveStreaming) SkydiveColors.Success.copy(alpha = 0.6f) else SkydiveColors.Border
            ),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(if (isLiveStreaming) SkydiveColors.Danger else SkydiveColors.TextSecondary)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isLiveStreaming) "LIVE VIDEO SCREEN SHARE" else "Live Video Screen Share",
                                color = SkydiveColors.TextPrimary,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (isLiveStreaming) {
                                    "${"%.1f".format(streamFps)} FPS • ${streamResolution.ifBlank { "active" }} • zero screenshot limits"
                                } else {
                                    "Stream live video frames instead of screenshots"
                                },
                                color = SkydiveColors.TextSecondary,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = { if (isLiveStreaming) onStopLiveShare() else onStartLiveShare() },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (isLiveStreaming) SkydiveColors.Danger else SkydiveColors.Cyan),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = if (isLiveStreaming) SkydiveColors.Danger else SkydiveColors.Cyan
                        )
                    ) {
                        Icon(
                            imageVector = if (isLiveStreaming) Icons.AutoMirrored.Rounded.StopScreenShare else Icons.AutoMirrored.Rounded.ScreenShare,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (isLiveStreaming) "Stop" else "Share", maxLines = 1)
                    }
                }

                if (!streamError.isNullOrBlank()) {
                    Text(
                        text = streamError,
                        color = SkydiveColors.Warning,
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                if (isLiveStreaming && livePreviewFrame != null) {
                    Image(
                        bitmap = livePreviewFrame.asImageBitmap(),
                        contentDescription = "Live shared screen preview",
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, SkydiveColors.Border, RoundedCornerShape(10.dp)),
                        contentScale = ContentScale.Crop
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Act vs Guide mode switcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(SkydiveColors.Surface)
                .border(1.dp, SkydiveColors.Border, RoundedCornerShape(14.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AgentMode.entries.forEach { mode ->
                val selected = settings.agentMode == mode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) SkydiveColors.Primary.copy(alpha = 0.2f) else Color.Transparent)
                        .border(
                            width = 1.dp,
                            color = if (selected) SkydiveColors.Primary else Color.Transparent,
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable { onModeSelect(mode) }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (mode == AgentMode.ACT) Icons.Rounded.AutoAwesome else Icons.Rounded.Navigation,
                            contentDescription = null,
                            tint = if (selected) SkydiveColors.Primary else SkydiveColors.TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "${mode.label} Mode",
                            color = if (selected) SkydiveColors.TextPrimary else SkydiveColors.TextSecondary,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        // Animated Voice Orb
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(185.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(170.dp)
                    .scale(orbScale)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                orbColor.copy(alpha = 0.35f),
                                orbColor.copy(alpha = 0.05f),
                                Color.Transparent
                            )
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .size(122.dp)
                    .scale(if (uiState.state == AgentLifecycleState.LISTENING) 1f + uiState.audioLevel * 0.1f else 1f)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(orbColor, SkydiveColors.SurfaceVariant)
                        )
                    )
                    .border(2.dp, orbColor.copy(alpha = 0.85f), CircleShape)
                    .clickable { onMicClick() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = "Speak to Skydive",
                    tint = Color.White,
                    modifier = Modifier.size(48.dp)
                )
            }
        }

        Text(
            text = uiState.statusText,
            style = MaterialTheme.typography.bodyLarge,
            color = SkydiveColors.TextPrimary,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center
        )

        if (uiState.lastTranscript.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "“${uiState.lastTranscript}”",
                style = MaterialTheme.typography.bodySmall,
                color = SkydiveColors.Cyan,
                textAlign = TextAlign.Center
            )
        }

        // Inline Safety Confirmation Card with timed review countdown
        if (uiState.pendingConfirmTitle != null && uiState.pendingConfirmReason != null) {
            Spacer(Modifier.height(14.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = SkydiveColors.Surface),
                border = BorderStroke(1.5.dp, SkydiveColors.Warning),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "SAFETY CHECK • ${uiState.pendingConfirmTitle.uppercase()}",
                            color = SkydiveColors.Warning,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (uiState.confirmRemainingSec != null) {
                            Text(
                                text = "Auto-cancel in ${uiState.confirmRemainingSec}s",
                                color = SkydiveColors.Cyan,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = uiState.pendingConfirmReason,
                        color = SkydiveColors.TextPrimary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { onConfirmDecision(false) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Close, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Cancel")
                        }
                        Button(
                            onClick = { onConfirmDecision(true) },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = SkydiveColors.Primary)
                        ) {
                            Icon(Icons.Rounded.CheckCircle, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Confirm")
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // Overlay & Emergency Stop controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = {
                    if (overlayPermissionReady) onToggleOverlay() else onOpenPermissions()
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (uiState.overlayVisible) SkydiveColors.SurfaceVariant else SkydiveColors.Primary,
                    contentColor = if (uiState.overlayVisible) SkydiveColors.TextPrimary else SkydiveColors.Background
                ),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Rounded.Layers, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (uiState.overlayVisible) "Hide Bubble" else "Float Bubble",
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (uiState.state != AgentLifecycleState.IDLE) {
                OutlinedButton(
                    onClick = onStopClick,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, SkydiveColors.Danger),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = SkydiveColors.Danger)
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Stop")
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Text input / mid-task steer fallback
        OutlinedTextField(
            value = textGoal,
            onValueChange = { textGoal = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = {
                Text(
                    if (uiState.state == AgentLifecycleState.IDLE) "Or type a command for Skydive..."
                    else "Steer Skydive mid-task...",
                    color = SkydiveColors.TextSecondary
                )
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = SkydiveColors.Primary,
                unfocusedBorderColor = SkydiveColors.Border,
                focusedContainerColor = SkydiveColors.Surface,
                unfocusedContainerColor = SkydiveColors.Surface
            ),
            trailingIcon = {
                IconButton(
                    onClick = {
                        if (textGoal.isNotBlank()) {
                            onSubmitTextGoal(textGoal)
                            textGoal = ""
                        }
                    }
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Run command",
                        tint = SkydiveColors.Primary
                    )
                }
            }
        )

        Spacer(Modifier.height(14.dp))

        // Saved macros / quick commands
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Quick Macros",
                style = MaterialTheme.typography.labelLarge,
                color = SkydiveColors.TextSecondary
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                settings.savedMacros.forEach { cmd ->
                    FilterChip(
                        selected = false,
                        onClick = { onSubmitTextGoal(cmd) },
                        label = { Text(cmd, style = MaterialTheme.typography.labelMedium) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = SkydiveColors.Surface,
                            labelColor = SkydiveColors.TextPrimary
                        ),
                        border = BorderStroke(1.dp, SkydiveColors.Border)
                    )
                }
            }
        }

        Spacer(Modifier.height(18.dp))
    }
}
