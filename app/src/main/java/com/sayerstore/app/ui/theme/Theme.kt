package com.sayerstore.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val SayerColorScheme = lightColorScheme()

@Composable
fun SayerStoreTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SayerColorScheme,
        content = content
    )
}
