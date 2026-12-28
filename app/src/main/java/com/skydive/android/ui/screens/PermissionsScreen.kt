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
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.skydive.android.ui.theme.SkydiveColors

@Composable
fun PermissionsScreen(
    micGranted: Boolean,
    accessibilityConnected: Boolean,
    overlayGranted: Boolean,
    projectionActive: Boolean,
    notificationsGranted: Boolean,
    onRequestMic: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenOverlay: () -> Unit,
    onRequestProjection: () -> Unit,
    onRequestNotifications: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SkydiveColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Device Permissions",
            style = MaterialTheme.typography.headlineSmall,
            color = SkydiveColors.TextPrimary,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Grant these once so Skydive can hear commands, see your screen, and draw guidance pointers over any app.",
            style = MaterialTheme.typography.bodyMedium,
            color = SkydiveColors.TextSecondary
        )

        Spacer(Modifier.height(4.dp))

        PermissionCard(
            icon = Icons.Rounded.Mic,
            title = "Microphone",
            description = "Captures your voice commands and mid-task steering.",
            granted = micGranted,
            buttonLabel = "Allow",
            onClick = onRequestMic
        )

        PermissionCard(
            icon = Icons.Rounded.AccessibilityNew,
            title = "Accessibility Service",
            description = "Core engine: inspects UI controls, dispatches taps/swipes, and captures screenshots on Android 11+.",
            granted = accessibilityConnected,
            buttonLabel = "Enable",
            onClick = onOpenAccessibility
        )

        PermissionCard(
            icon = Icons.Rounded.Layers,
            title = "Display Over Other Apps",
            description = "Shows the floating voice bubble, Guide Mode circles, tap ripples, and safety confirmation cards.",
            granted = overlayGranted,
            buttonLabel = "Grant",
            onClick = onOpenOverlay
        )

        PermissionCard(
            icon = Icons.Rounded.Screenshot,
            title = "Screen Capture (Optional)",
            description = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                "Android 11+ already supports zero-prompt screenshots via Accessibility. Enable this only for continuous projection."
            } else {
                "Required on Android 8–10 so Vision mode can see the screen."
            },
            granted = projectionActive,
            buttonLabel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) "Optional" else "Grant",
            onClick = onRequestProjection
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
