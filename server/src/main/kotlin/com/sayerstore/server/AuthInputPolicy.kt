package com.sayerstore.server

import java.util.Locale

/**
 * Input bounds for authentication endpoints.
 *
 * Passwords are not trimmed or normalized: whitespace may be part of a password.
 */
internal object AuthInputPolicy {
    const val MAX_IDENTIFIER_LENGTH = 190
    const val MAX_PASSWORD_LENGTH = 128
    const val MIN_OWNER_PASSWORD_LENGTH = 12
    const val MAX_OWNER_NAME_LENGTH = 160

    fun normalizeIdentifier(value: String): String = value.trim().lowercase(Locale.ROOT)

    fun isValidLogin(identifier: String, password: String): Boolean =
        identifier.isNotBlank() &&
            identifier.length <= MAX_IDENTIFIER_LENGTH &&
            password.isNotEmpty() &&
            password.length <= MAX_PASSWORD_LENGTH

    fun isValidOwner(fullName: String, email: String, password: String): Boolean =
        fullName.trim().isNotEmpty() &&
            fullName.trim().length <= MAX_OWNER_NAME_LENGTH &&
            email.trim().isNotEmpty() &&
            email.trim().length <= MAX_IDENTIFIER_LENGTH &&
            password.length in MIN_OWNER_PASSWORD_LENGTH..MAX_PASSWORD_LENGTH
}
