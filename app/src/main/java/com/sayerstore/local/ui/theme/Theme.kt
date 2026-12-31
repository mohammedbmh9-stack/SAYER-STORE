package com.sayerstore.local.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Brand palette sampled from the supplied BMH logo.
private val BrandBlue = Color(0xFF0158A6)
private val BrandNavy = Color(0xFF003B78)
private val BrandOrange = Color(0xFFF15206)

private val Light = lightColorScheme(
    primary = BrandBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCEBFA),
    onPrimaryContainer = Color(0xFF062D52),
    secondary = BrandNavy,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE6F2),
    onSecondaryContainer = Color(0xFF092B4D),
    tertiary = BrandOrange,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE4D7),
    onTertiaryContainer = Color(0xFF54200A),
    background = Color(0xFFF7F9FC),
    surface = Color.White,
    onBackground = Color(0xFF172033),
    onSurface = Color(0xFF172033)
)

private val Dark = darkColorScheme(
    primary = Color(0xFF78B9F4),
    onPrimary = Color(0xFF00345F),
    primaryContainer = Color(0xFF064B83),
    secondary = Color(0xFF9DBDE0),
    onSecondary = Color(0xFF173653),
    tertiary = Color(0xFFFF9A69),
    onTertiary = Color(0xFF54200A),
    background = Color(0xFF101722),
    surface = Color(0xFF1B2635),
    onBackground = Color(0xFFE8EEF6),
    onSurface = Color(0xFFE8EEF6)
)

@Composable
fun SayerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        content = content
    )
}
