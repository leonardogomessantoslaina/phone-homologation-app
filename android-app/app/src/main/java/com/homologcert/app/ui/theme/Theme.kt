package com.homologcert.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BgDark = Color(0xFF0B1220)
val SurfaceDark = Color(0xFF111B2E)
val SurfaceVariantDark = Color(0xFF1A2742)
val AccentCyan = Color(0xFF38BDF8)
val AccentEmerald = Color(0xFF22C55E)
val AccentAmber = Color(0xFFF59E0B)
val AccentRose = Color(0xFFEF4444)
val TextPrimary = Color(0xFFF8FAFC)
val TextMuted = Color(0xFF94A3B8)

private val HomologColorScheme = darkColorScheme(
    primary = AccentCyan,
    onPrimary = Color(0xFF042F2E),
    secondary = AccentEmerald,
    onSecondary = Color(0xFF052E16),
    tertiary = AccentAmber,
    background = BgDark,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = TextMuted,
    error = AccentRose,
    onError = Color.White
)

@Composable
fun HomologCertTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = HomologColorScheme,
        content = content
    )
}
