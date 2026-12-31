package com.sayerstore.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * SAYER STORE premium navy visual foundation.
 *
 * The palette follows the approved 45-second reference:
 * deep navy canvas, layered blue surfaces and restrained cyan highlights.
 * Store-selected brand colors will be introduced as a separate persisted
 * dynamic palette during the store identity setup phase.
 */
private val SayerColorScheme = darkColorScheme(
    primary = Color(0xFF4B8DFF),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF183B78),
    onPrimaryContainer = Color(0xFFDCE8FF),

    secondary = Color(0xFF43C6E8),
    onSecondary = Color(0xFF06212B),
    secondaryContainer = Color(0xFF124354),
    onSecondaryContainer = Color(0xFFC9F3FF),

    tertiary = Color(0xFF9B8CFF),
    onTertiary = Color(0xFF17102E),
    tertiaryContainer = Color(0xFF352B68),
    onTertiaryContainer = Color(0xFFE8E1FF),

    background = Color(0xFF070D1B),
    onBackground = Color(0xFFF1F5FF),

    surface = Color(0xFF101A2D),
    onSurface = Color(0xFFF1F5FF),
    surfaceVariant = Color(0xFF192944),
    onSurfaceVariant = Color(0xFFB7C5DD),

    outline = Color(0xFF344967),
    outlineVariant = Color(0xFF253852),

    error = Color(0xFFFF6B78),
    onError = Color(0xFF2B0710),
    errorContainer = Color(0xFF5A1D2A),
    onErrorContainer = Color(0xFFFFDADF),

    inverseSurface = Color(0xFFE5ECF8),
    inverseOnSurface = Color(0xFF172235),
    inversePrimary = Color(0xFF245BB5),

    scrim = Color(0x99030A18)
)

@Composable
fun SayerStoreTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SayerColorScheme,
        content = content
    )
}
