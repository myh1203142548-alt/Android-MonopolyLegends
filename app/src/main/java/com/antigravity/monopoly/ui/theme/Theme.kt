package com.antigravity.monopoly.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val RichNavyBg = Color(0xFF0B1829)
val RichCardSurface = Color(0xFF132742)
val RichCardElevated = Color(0xFF1B3558)
val RichGold = Color(0xFFF5B942)
val RichGoldLight = Color(0xFFFFDF8E)
val RichEmerald = Color(0xFF10B981)
val RichRuby = Color(0xFFEF4444)
val RichCyan = Color(0xFF06B6D4)
val RichTextPrimary = Color(0xFFF8FAFC)
val RichTextSecondary = Color(0xFF94A3B8)

val PlayerSlotColors = listOf(
    Color(0xFFE53935), // Slot 0: Royal Red
    Color(0xFF1E88E5), // Slot 1: Ocean Blue
    Color(0xFF10B981), // Slot 2: Emerald Green
    Color(0xFFF59E0B)  // Slot 3: Amber Gold
)

private val MonopolyColorScheme = darkColorScheme(
    primary = RichGold,
    onPrimary = Color(0xFF1A1300),
    primaryContainer = Color(0xFF3A2B07),
    onPrimaryContainer = RichGoldLight,
    secondary = RichEmerald,
    onSecondary = Color(0xFF002114),
    tertiary = RichCyan,
    background = RichNavyBg,
    onBackground = RichTextPrimary,
    surface = RichCardSurface,
    onSurface = RichTextPrimary,
    surfaceVariant = RichCardElevated,
    onSurfaceVariant = RichTextSecondary,
    error = RichRuby
)

@Composable
fun MonopolyLegendsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MonopolyColorScheme,
        content = content
    )
}
