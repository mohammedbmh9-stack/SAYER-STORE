package com.sayerstore.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/**
 * BMH brand system for SAYER STORE.
 * The target experience uses a deep navy workspace with BMH blue controls
 * and restrained orange highlights, matching the supplied 45-second reference.
 */
private val BmhColorScheme = darkColorScheme(
    primary = Color(0xFF1476D4),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF123F70),
    onPrimaryContainer = Color(0xFFD8E9FF),

    secondary = Color(0xFF4B9CE8),
    onSecondary = Color(0xFF061629),
    secondaryContainer = Color(0xFF17385A),
    onSecondaryContainer = Color(0xFFD8E9FF),

    tertiary = Color(0xFFF15206),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFF642B12),
    onTertiaryContainer = Color(0xFFFFDCCB),

    background = Color(0xFF071426),
    onBackground = Color(0xFFEAF2FC),

    surface = Color(0xFF0D1D33),
    onSurface = Color(0xFFEAF2FC),
    surfaceVariant = Color(0xFF152943),
    onSurfaceVariant = Color(0xFFB0C2D8),

    outline = Color(0xFF526B89),
    outlineVariant = Color(0xFF263D59),

    error = Color(0xFFFF6B6B),
    onError = Color(0xFF2A0808),
    errorContainer = Color(0xFF5B2025),
    onErrorContainer = Color(0xFFFFDAD6),

    inverseSurface = Color(0xFFEAF2FC),
    inverseOnSurface = Color(0xFF142235),
    inversePrimary = Color(0xFF0158A6),

    scrim = Color(0x99030A14)
)

private val BmhShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun SayerStoreTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = BmhColorScheme,
        shapes = BmhShapes,
        content = content
    )
}
