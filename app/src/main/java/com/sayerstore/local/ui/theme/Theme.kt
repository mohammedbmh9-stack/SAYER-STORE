package com.sayerstore.local.ui.theme

import androidx.compose.runtime.Composable
import com.sayerstore.local.core.designsystem.theme.BrandPalette
import com.sayerstore.local.core.designsystem.theme.SayerTheme as CoreSayerTheme
import com.sayerstore.local.core.designsystem.theme.SayerThemeMode

/**
 * Compatibility entry point retained for existing screens.
 * New screens should import the core design-system theme directly when they need
 * to pass a store-specific palette or an explicit theme mode.
 */
@Composable
fun SayerTheme(
    palette: BrandPalette = BrandPalette.Default,
    mode: SayerThemeMode = SayerThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    CoreSayerTheme(palette = palette, mode = mode, content = content)
}
