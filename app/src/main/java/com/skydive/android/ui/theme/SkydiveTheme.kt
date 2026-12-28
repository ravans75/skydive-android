package com.skydive.android.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object SkydiveColors {
    val Background = Color(0xFF070B14)
    val Surface = Color(0xFF0F172A)
    val SurfaceVariant = Color(0xFF17233B)
    val Border = Color(0xFF23324F)
    val Primary = Color(0xFF38BDF8)
    val Cyan = Color(0xFF22D3EE)
    val Indigo = Color(0xFF818CF8)
    val Success = Color(0xFF22C55E)
    val Warning = Color(0xFFF59E0B)
    val Danger = Color(0xFFEF4444)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
}

private val SkydiveDarkScheme = darkColorScheme(
    primary = SkydiveColors.Primary,
    onPrimary = Color(0xFF082F49),
    secondary = SkydiveColors.Cyan,
    onSecondary = Color(0xFF083344),
    tertiary = SkydiveColors.Indigo,
    background = SkydiveColors.Background,
    onBackground = SkydiveColors.TextPrimary,
    surface = SkydiveColors.Surface,
    onSurface = SkydiveColors.TextPrimary,
    surfaceVariant = SkydiveColors.SurfaceVariant,
    onSurfaceVariant = SkydiveColors.TextSecondary,
    outline = SkydiveColors.Border,
    error = SkydiveColors.Danger,
    onError = Color.White
)

@Composable
fun SkydiveTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SkydiveDarkScheme,
        content = content
    )
}
