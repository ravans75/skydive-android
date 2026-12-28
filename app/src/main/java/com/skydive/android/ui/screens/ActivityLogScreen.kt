package com.skydive.android.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.skydive.android.data.ActivityLogEntry
import com.skydive.android.data.LogStatus
import com.skydive.android.ui.theme.SkydiveColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ActivityLogScreen(
    entries: List<ActivityLogEntry>,
    onClear: () -> Unit
) {
    val formatter = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SkydiveColors.Background)
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Activity Log",
                    style = MaterialTheme.typography.headlineSmall,
                    color = SkydiveColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Every voice command, vision step, and safety decision",
                    style = MaterialTheme.typography.bodySmall,
                    color = SkydiveColors.TextSecondary
                )
            }
            if (entries.isNotEmpty()) {
                IconButton(onClick = onClear) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Clear log",
                        tint = SkydiveColors.TextSecondary
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        if (entries.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = SkydiveColors.Surface),
                border = BorderStroke(1.dp, SkydiveColors.Border),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text(
                    text = "No actions recorded yet. Speak a command in Cockpit to see the live step timeline here.",
                    color = SkydiveColors.TextSecondary,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(20.dp)
                )
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(entries, key = { it.id }) { entry ->
                    LogEntryCard(entry, formatter)
                }
            }
        }
    }
}

@Composable
private fun LogEntryCard(entry: ActivityLogEntry, formatter: SimpleDateFormat) {
    val badgeColor = when (entry.status) {
        LogStatus.EXECUTED -> SkydiveColors.Primary
        LogStatus.CONFIRMED -> SkydiveColors.Success
        LogStatus.CANCELLED -> SkydiveColors.Warning
        LogStatus.BLOCKED -> SkydiveColors.Danger
        LogStatus.ERROR -> SkydiveColors.Danger
        LogStatus.INFO -> SkydiveColors.Indigo
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = SkydiveColors.Surface),
        border = BorderStroke(1.dp, SkydiveColors.Border),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = badgeColor.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "${entry.actionVerb.uppercase()} • ${entry.status.label}",
                            color = badgeColor,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    if (entry.hadScreenshot) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Rounded.Visibility,
                            contentDescription = "Vision screenshot attached",
                            tint = SkydiveColors.Cyan,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                Text(
                    text = buildString {
                        append(formatter.format(Date(entry.timestampMs)))
                        if (entry.latencyMs > 0) append(" • ${entry.latencyMs}ms")
                    },
                    color = SkydiveColors.TextSecondary,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            if (entry.voiceTranscript.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "“${entry.voiceTranscript}”",
                    color = SkydiveColors.Cyan,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Spacer(Modifier.height(4.dp))
            Text(
                text = entry.actionDetail,
                color = SkydiveColors.TextPrimary,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )

            if (entry.thought.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = entry.thought,
                    color = SkydiveColors.TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            if (!entry.safetyReason.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Safety: ${entry.safetyReason}",
                    color = SkydiveColors.Warning,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}
