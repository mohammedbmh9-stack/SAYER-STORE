package com.sayerstore.local.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

enum class SayerThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

val LocalSayerBrandPalette = staticCompositionLocalOf { BrandPalette.Default }

@Composable
fun SayerTheme(
    palette: BrandPalette = BrandPalette.Default,
    mode: SayerThemeMode = SayerThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val useDarkTheme = when (mode) {
        SayerThemeMode.SYSTEM -> isSystemInDarkTheme()
        SayerThemeMode.LIGHT -> false
        SayerThemeMode.DARK -> true
    }

    CompositionLocalProvider(LocalSayerBrandPalette provides palette) {
        MaterialTheme(
            colorScheme = createSayerColorScheme(palette, useDarkTheme),
            typography = SayerTypography,
            shapes = SayerShapes,
            content = content
        )
    }
}

private fun createSayerColorScheme(palette: BrandPalette, dark: Boolean): ColorScheme {
    val primary = if (dark) palette.primary.blend(Color.White, 0.18f) else palette.primary
    val secondary = if (dark) palette.secondary.blend(Color.White, 0.22f) else palette.secondary
    val accent = if (dark) palette.accent.blend(Color.White, 0.16f) else palette.accent
    val background = if (dark) Color(0xFF101722) else Color(0xFFF6F8FB)
    val surface = if (dark) Color(0xFF192434) else Color.White
    val onSurface = if (dark) Color(0xFFE8EEF6) else Color(0xFF172033)

    return if (dark) {
        darkColorScheme(
            primary = primary,
            onPrimary = primary.contentColor(),
            primaryContainer = primary.blend(surface, 0.68f),
            onPrimaryContainer = Color(0xFFF4F8FD),
            secondary = secondary,
            onSecondary = secondary.contentColor(),
            secondaryContainer = secondary.blend(surface, 0.70f),
            onSecondaryContainer = Color(0xFFF4F8FD),
            tertiary = accent,
            onTertiary = accent.contentColor(),
            tertiaryContainer = accent.blend(surface, 0.68f),
            onTertiaryContainer = Color(0xFFFFF5EF),
            background = background,
            onBackground = onSurface,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = Color(0xFF263548),
            onSurfaceVariant = Color(0xFFC2CCDA),
            outline = Color(0xFF64748B),
            outlineVariant = Color(0xFF3B4B60)
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = primary.contentColor(),
            primaryContainer = primary.blend(Color.White, 0.86f),
            onPrimaryContainer = primary.blend(Color.Black, 0.42f),
            secondary = secondary,
            onSecondary = secondary.contentColor(),
            secondaryContainer = secondary.blend(Color.White, 0.87f),
            onSecondaryContainer = secondary.blend(Color.Black, 0.42f),
            tertiary = accent,
            onTertiary = accent.contentColor(),
            tertiaryContainer = accent.blend(Color.White, 0.86f),
            onTertiaryContainer = accent.blend(Color.Black, 0.48f),
            background = background,
            onBackground = onSurface,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = Color(0xFFF0F3F7),
            onSurfaceVariant = Color(0xFF596579),
            outline = Color(0xFF8793A5),
            outlineVariant = Color(0xFFD9E0E9)
        )
    }
}

private fun Color.blend(target: Color, fraction: Float): Color {
    val amount = fraction.coerceIn(0f, 1f)
    return Color(
        red = red + (target.red - red) * amount,
        green = green + (target.green - green) * amount,
        blue = blue + (target.blue - blue) * amount,
        alpha = 1f
    )
}

private fun Color.contentColor(): Color =
    if (relativeLuminance() > 0.52) Color(0xFF111827) else Color.White

private fun Color.relativeLuminance(): Double {
    fun linear(channel: Float): Double {
        val value = channel.toDouble()
        return if (value <= 0.04045) value / 12.92 else Math.pow((value + 0.055) / 1.055, 2.4)
    }
    return 0.2126 * linear(red) + 0.7152 * linear(green) + 0.0722 * linear(blue)
}
