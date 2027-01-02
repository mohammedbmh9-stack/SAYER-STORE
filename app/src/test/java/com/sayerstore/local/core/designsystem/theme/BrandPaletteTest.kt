package com.sayerstore.local.core.designsystem.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BrandPaletteTest {
    @Test
    fun parsesHexColorsWithOrWithoutHashPrefix() {
        assertEquals("#0158A6", parseHexColor("#0158A6").toHexString())
        assertEquals("#F15206", parseHexColor("F15206").toHexString())
    }

    @Test
    fun rejectsMalformedHexInsteadOfSilentlyUsingFallback() {
        assertThrows(IllegalArgumentException::class.java) {
            parseHexColor("#12XZ90")
        }
        assertThrows(IllegalArgumentException::class.java) {
            parseHexColor("#12345")
        }
    }

    @Test
    fun defaultPaletteUsesTheApprovedThreeBrandColors() {
        assertEquals("#0158A6", BrandPalette.Default.primary.toHexString())
        assertEquals("#003B78", BrandPalette.Default.secondary.toHexString())
        assertEquals("#F15206", BrandPalette.Default.accent.toHexString())
    }
}
