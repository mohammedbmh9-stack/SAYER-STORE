package com.sayerstore.server

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthInputPolicyTest {
    @Test
    fun normalizesIdentifierWithoutLocaleSensitiveCaseRules() {
        assertEquals("owner@example.com", AuthInputPolicy.normalizeIdentifier("  OWNER@EXAMPLE.COM  "))
    }

    @Test
    fun acceptsBoundedLoginInputAndPreservesPasswordWhitespace() {
        assertTrue(AuthInputPolicy.isValidLogin("owner@example.com", " pass phrase "))
        assertFalse(AuthInputPolicy.isValidLogin("   ", "password"))
        assertFalse(AuthInputPolicy.isValidLogin("owner@example.com", ""))
    }

    @Test
    fun rejectsOversizedLoginFields() {
        assertFalse(AuthInputPolicy.isValidLogin("a".repeat(191), "password"))
        assertFalse(AuthInputPolicy.isValidLogin("owner@example.com", "p".repeat(129)))
    }

    @Test
    fun validatesOwnerProvisioningBounds() {
        assertTrue(AuthInputPolicy.isValidOwner("Store Owner", "owner@example.com", "strong-pass-123"))
        assertFalse(AuthInputPolicy.isValidOwner(" ", "owner@example.com", "strong-pass-123"))
        assertFalse(AuthInputPolicy.isValidOwner("Store Owner", "owner@example.com", "short"))
        assertFalse(AuthInputPolicy.isValidOwner("n".repeat(161), "owner@example.com", "strong-pass-123"))
        assertFalse(AuthInputPolicy.isValidOwner("Store Owner", "e".repeat(191), "strong-pass-123"))
    }
}
