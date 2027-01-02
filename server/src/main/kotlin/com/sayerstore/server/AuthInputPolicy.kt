package com.sayerstore.server

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale

/**
 * Input bounds for authentication endpoints.
 *
 * BCrypt only incorporates the first 72 password bytes. Reject longer UTF-8
 * inputs so two distinct passwords cannot silently authenticate as the same hash.
 * Passwords are not trimmed or normalized: whitespace may be part of a password.
 */
internal object AuthInputPolicy {
    const val MAX_IDENTIFIER_LENGTH = 190
    const val MAX_PASSWORD_BYTES = 72
    const val MIN_OWNER_PASSWORD_LENGTH = 12
    const val MAX_OWNER_NAME_LENGTH = 160

    fun normalizeIdentifier(value: String): String = value.trim().lowercase(Locale.ROOT)

    /** Scope throttling to the source and account pair. */
    fun loginAttemptKey(remoteHost: String, identifierHash: String): String {
        val source = remoteHost.trim().ifEmpty { "unknown" }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$source:$identifierHash".toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun isValidPassword(password: String, minimumCharacters: Int = 1): Boolean =
        password.length >= minimumCharacters &&
            password.toByteArray(StandardCharsets.UTF_8).size <= MAX_PASSWORD_BYTES

    fun isValidLogin(identifier: String, password: String): Boolean =
        identifier.isNotBlank() &&
            identifier.length <= MAX_IDENTIFIER_LENGTH &&
            isValidPassword(password)

    fun isValidOwner(fullName: String, email: String, password: String): Boolean =
        fullName.trim().isNotEmpty() &&
            fullName.trim().length <= MAX_OWNER_NAME_LENGTH &&
            email.trim().isNotEmpty() &&
            email.trim().length <= MAX_IDENTIFIER_LENGTH &&
            isValidPassword(password, MIN_OWNER_PASSWORD_LENGTH)
}
