package com.sayerstore.local.core.designsystem.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import java.util.Locale

/**
 * The three store-owned brand colors. Persist their HEX values on the central server;
 * this value object is the Android presentation representation only.
 */
data class BrandPalette(
    val primary: Color,
    val secondary: Color,
    val accent: Color
) {
    companion object {
        val Default = BrandPalette(
            primary = Color(0xFF0158A6),
            secondary = Color(0xFF003B78),
            accent = Color(0xFFF15206)
        )

        fun fromHex(primary: String, secondary: String, accent: String): BrandPalette =
            BrandPalette(
                primary = parseHexColor(primary),
                secondary = parseHexColor(secondary),
                accent = parseHexColor(accent)
            )
    }
}

/** Accepts exactly #RRGGBB or RRGGBB; invalid values are rejected, never silently replaced. */
fun parseHexColor(value: String): Color {
    val normalized = value.trim().removePrefix("#")
    require(normalized.length == 6 && normalized.all { it.digitToIntOrNull(16) != null }) {
        "لون HEX غير صالح. استخدم الصيغة #RRGGBB."
    }
    return Color(0xFF000000L or normalized.toLong(16))
}

fun Color.toHexString(): String =
    String.format(Locale.ROOT, "#%06X", toArgb() and 0x00FFFFFF)
