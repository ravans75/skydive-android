package com.skydive.android.ui.screens

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ScreenShare
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.skydive.android.accessibility.AccessibilityStatus
import com.skydive.android.ui.theme.SkydiveColors

@Composable
fun PermissionsScreen(
    micGranted: Boolean,
    accessibilityStatus: AccessibilityStatus,
    overlayGranted: Boolean,
    projectionActive: Boolean,
    streamFps: Float,
    streamResolution: String,
    streamError: String?,
    notificationsGranted: Boolean,
    brainConfigured: Boolean,
    brainLabel: String,
    onRequestMic: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onOpenOverlay: () -> Unit,
    onRequestProjection: () -> Unit,
    onStopProjection: () -> Unit,
    onRequestNotifications: () -> Unit,
    onTestTts: () -> Unit
) {
    val a11yConnected = accessibilityStatus == AccessibilityStatus.CONNECTED

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SkydiveColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Device Setup & Diagnostics",
            style = MaterialTheme.typography.headlineSmall,
            color = SkydiveColors.TextPrimary,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Grant these once so Skydive can hear commands, watch your live screen video, and control apps safely.",
            style = MaterialTheme.typography.bodyMedium,
            color = SkydiveColors.TextSecondary
        )

        Spacer(Modifier.height(2.dp))

        PermissionCard(
            icon = Icons.Rounded.Mic,
            title = "Microphone",
            description = "Captures voice commands, confirmations, and mid-task steering.",
            granted = micGranted,
            buttonLabel = "Allow",
            onClick = onRequestMic
        )

        // Accessibility card with Android 13-15 Restricted Settings helper!
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = SkydiveColors.Surface),
            border = BorderStroke(
                1.dp,
                when (accessibilityStatus) {
                    AccessibilityStatus.CONNECTED -> SkydiveColors.Success.copy(alpha = 0.55f)
                    AccessibilityStatus.ENABLED_NOT_BOUND -> SkydiveColors.Warning.copy(alpha = 0.6f)
                    AccessibilityStatus.DISABLED -> SkydiveColors.Border
                }
            ),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (a11yConnected) Icons.Rounded.CheckCircle else Icons.Rounded.AccessibilityNew,
                        contentDescription = null,
                        tint = when (accessibilityStatus) {
                            AccessibilityStatus.CONNECTED -> SkydiveColors.Success
                            AccessibilityStatus.ENABLED_NOT_BOUND -> SkydiveColors.Warning
                            AccessibilityStatus.DISABLED -> SkydiveColors.Primary
                        },
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Accessibility Service • ${accessibilityStatus.label}",
                            color = SkydiveColors.TextPrimary,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = when (accessibilityStatus) {
                                AccessibilityStatus.CONNECTED ->
                                    "Bound and active. Ready to read UI trees and execute taps/swipes."
                                AccessibilityStatus.ENABLED_NOT_BOUND ->
                                    "Enabled in Settings, waiting for Android to rebind. Toggle Skydive Voice Control off & back on if stuck."
                                AccessibilityStatus.DISABLED ->
                                    "On Android 13+, if the switch is greyed out (\"Restricted setting\"), tap App Info below → ⋮ → Allow restricted settings."
                            },
                            color = SkydiveColors.TextSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onOpenAccessibility,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (a11yConnected) SkydiveColors.SurfaceVariant else SkydiveColors.Primary
                        )
                    ) {
                        Text(if (a11yConnected) "Open Settings" else "Enable")
                    }
                    OutlinedButton(
                        onClick = onOpenAppInfo,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Allow Restricted")
                    }
                }
            }
        }

        // Live Video Screen Share card (replaces screenshot-only errors!)
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = SkydiveColors.Surface),
            border = BorderStroke(
                1.dp,
                if (projectionActive) SkydiveColors.Success.copy(alpha = 0.55f) else SkydiveColors.Border
            ),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (projectionActive) Icons.Rounded.CheckCircle else Icons.AutoMirrored.Rounded.ScreenShare,
                        contentDescription = null,
                        tint = if (projectionActive) SkydiveColors.Success else SkydiveColors.Cyan,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (projectionActive) "Live Video Screen Share • LIVE" else "Live Video Screen Share",
                            color = SkydiveColors.TextPrimary,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (projectionActive) {
                                "${"%.1f".format(streamFps)} FPS • ${streamResolution.ifBlank { "streaming" }} via MediaProjection"
                            } else {
                                "Streams live video frames to Skydive with zero screenshot rate-limit errors (Android 14+ foreground service fix included)."
                            },
                            color = SkydiveColors.TextSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (!streamError.isNullOrBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "Last error: $streamError",
                                color = SkydiveColors.Warning,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
                Button(
                    onClick = { if (projectionActive) onStopProjection() else onRequestProjection() },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (projectionActive) SkydiveColors.SurfaceVariant else SkydiveColors.Cyan
                    )
                ) {
                    Text(
                        text = if (projectionActive) "Stop Live Video Share" else "Start Live Video Share",
                        color = if (projectionActive) SkydiveColors.TextPrimary else SkydiveColors.Background,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        PermissionCard(
            icon = Icons.Rounded.Layers,
            title = "Display Over Other Apps",
            description = "Shows the floating voice bubble, Guide circles/arrows, tap ripples, and safety confirmation card.",
            granted = overlayGranted,
            buttonLabel = "Grant",
            onClick = onOpenOverlay
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            PermissionCard(
                icon = Icons.Rounded.Notifications,
                title = "Notifications",
                description = "Displays the persistent foreground pill with quick Speak & Emergency Stop buttons.",
                granted = notificationsGranted,
                buttonLabel = "Allow",
                onClick = onRequestNotifications
            )
        }

        // Built-in Live Self-Test Diagnostics card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = SkydiveColors.Surface),
            border = BorderStroke(1.dp, SkydiveColors.Border),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.HealthAndSafety, null, tint = SkydiveColors.Primary)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Live System Diagnostics",
                        color = SkydiveColors.Primary,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                DiagRow("Microphone", micGranted)
                DiagRow("Accessibility", a11yConnected)
                DiagRow("Floating Overlay", overlayGranted)
                DiagRow("Live Video Stream", projectionActive)
                DiagRow("AI Brain ($brainLabel)", brainConfigured)
                Spacer(Modifier.height(4.dp))
                OutlinedButton(
                    onClick = onTestTts,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Test Voice Output (TTS)")
                }
            }
        }
    }
}

@Composable
private fun DiagRow(label: String, ok: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = SkydiveColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
        Text(
            text = if (ok) "PASS" else "NEEDS SETUP",
            color = if (ok) SkydiveColors.Success else SkydiveColors.Warning,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun PermissionCard(
    icon: ImageVector,
    title: String,
    description: String,
    granted: Boolean,
    buttonLabel: String,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = SkydiveColors.Surface),
        border = BorderStroke(
            1.dp,
            if (granted) SkydiveColors.Success.copy(alpha = 0.55f) else SkydiveColors.Border
        ),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (granted) Icons.Rounded.CheckCircle else icon,
                contentDescription = null,
                tint = if (granted) SkydiveColors.Success else SkydiveColors.Primary,
                modifier = Modifier.size(28.dp)
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = SkydiveColors.TextPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = description,
                    color = SkydiveColors.TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Spacer(Modifier.width(10.dp))
            if (granted) {
                Text(
                    text = "Ready",
                    color = SkydiveColors.Success,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            } else {
                Button(
                    onClick = onClick,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SkydiveColors.Primary)
                ) {
                    Text(buttonLabel)
                }
            }
        }
    }
}
