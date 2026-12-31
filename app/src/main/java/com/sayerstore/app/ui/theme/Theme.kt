package com.sayerstore.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * BMH brand identity for SAYER STORE.
 *
 * Primary blue: #0158A6
 * Deep blue:    #003B78
 * Accent orange:#F15206
 *
 * White and very light neutral surfaces keep the interface clean and legible.
 * The orange accent is reserved for emphasis and important actions.
 */
private val BmhColorScheme = lightColorScheme(
    primary = Color(0xFF0158A6),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCEBFA),
    onPrimaryContainer = Color(0xFF003B78),

    secondary = Color(0xFF003B78),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE4EDF7),
    onSecondaryContainer = Color(0xFF002B59),

    tertiary = Color(0xFFF15206),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFE5D8),
    onTertiaryContainer = Color(0xFF762600),

    background = Color(0xFFF7F9FC),
    onBackground = Color(0xFF142235),

    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF142235),
    surfaceVariant = Color(0xFFEDF2F8),
    onSurfaceVariant = Color(0xFF52647A),

    outline = Color(0xFF9AABBE),
    outlineVariant = Color(0xFFD5DFEA),

    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),

    inverseSurface = Color(0xFF26384D),
    inverseOnSurface = Color(0xFFF0F4FA),
    inversePrimary = Color(0xFF9BCBFF),

    scrim = Color(0x66001B36)
)

@Composable
fun SayerStoreTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = BmhColorScheme,
        content = content
    )
}
