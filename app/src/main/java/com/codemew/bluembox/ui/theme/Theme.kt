package com.codemew.bluembox.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object Party {
    val Bg = Color(0xFF0B0B14)
    val Surface = Color(0xFF15152A)
    val SurfaceHigh = Color(0xFF1E1E3A)
    val Violet = Color(0xFF7C5CFF)
    val Cyan = Color(0xFF22D3EE)
    val Pink = Color(0xFFF472B6)
    val Green = Color(0xFF34D399)
    val Amber = Color(0xFFFBBF24)
    val Red = Color(0xFFF87171)
    val Muted = Color(0xFF9CA3C7)
    val Glow = Brush.linearGradient(listOf(Violet, Pink))
    val Cool = Brush.linearGradient(listOf(Violet, Cyan))
}

private val scheme = darkColorScheme(
    primary = Party.Violet,
    onPrimary = Color.White,
    secondary = Party.Cyan,
    tertiary = Party.Pink,
    background = Party.Bg,
    surface = Party.Surface,
    surfaceVariant = Party.SurfaceHigh,
    surfaceContainer = Party.Surface,
    surfaceContainerHigh = Party.SurfaceHigh,
    onSurface = Color(0xFFEDEDFB),
    onSurfaceVariant = Party.Muted,
    outline = Color(0xFF34345A),
    error = Party.Red,
)

private val type = Typography().let {
    it.copy(
        headlineSmall = it.headlineSmall.copy(fontWeight = FontWeight.Black, letterSpacing = (-0.5).sp),
        titleLarge = it.titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = it.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.4.sp),
    )
}

@Composable
fun BluemBoxTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = type, content = content)
}
