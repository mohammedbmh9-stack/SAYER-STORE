package com.sayerstore.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val SayerColorScheme = lightColorScheme(
    primary = Color(0xFF145B46),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD8F0E5),
    onPrimaryContainer = Color(0xFF082F23),
    secondary = Color(0xFF9B6B28),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFF4E4C8),
    onSecondaryContainer = Color(0xFF321E05),
    tertiary = Color(0xFF456B78),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD5EAF0),
    onTertiaryContainer = Color(0xFF102F38),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    background = Color(0xFFF5F7F5),
    onBackground = Color(0xFF17231F),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF17231F),
    surfaceVariant = Color(0xFFE9EFEB),
    onSurfaceVariant = Color(0xFF45534C),
    outline = Color(0xFF77847C),
    outlineVariant = Color(0xFFD6DED8),
    scrim = Color(0xFF000000),
    inverseSurface = Color(0xFF2C342F),
    inverseOnSurface = Color(0xFFECF2ED),
    inversePrimary = Color(0xFF9ED5BE),
    surfaceTint = Color(0xFF145B46)
)

@Composable
fun SayerStoreTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SayerColorScheme,
        content = content
    )
}
