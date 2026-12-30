package com.sayerstore.local.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.serverStore by preferencesDataStore(name = "sayer_server")

class ServerSettings(private val context: Context) {
    private val urlKey = stringPreferencesKey("server_url")
    private val tokenCipherKey = stringPreferencesKey("session_token_cipher")
    private val tokenIvKey = stringPreferencesKey("session_token_iv")

    suspend fun getServerUrl(): String =
        context.serverStore.data.first()[urlKey].orEmpty()

    suspend fun saveServerUrl(value: String) {
        val normalized = value.trim().trimEnd('/')
        require(normalized.startsWith("https://")) {
            "يجب استخدام اتصال HTTPS مع الخادم المحلي."
        }
        context.serverStore.edit { preferences ->
            preferences[urlKey] = normalized
        }
    }

    suspend fun getToken(): String {
        val preferences = context.serverStore.data.first()
        val cipherText = preferences[tokenCipherKey] ?: return ""
        val ivText = preferences[tokenIvKey] ?: return ""
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            val iv = Base64.decode(ivText, Base64.NO_WRAP)
            cipher.init(Cipher.DECRYPT_MODE, encryptionKey(), GCMParameterSpec(128, iv))
            cipher.doFinal(Base64.decode(cipherText, Base64.NO_WRAP)).toString(Charsets.UTF_8)
        } catch (_: Exception) {
            clearToken()
            ""
        }
    }

    suspend fun saveToken(value: String) {
        require(value.isNotBlank()) { "رمز الجلسة فارغ." }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, encryptionKey())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val iv = cipher.iv
        context.serverStore.edit { preferences ->
            preferences[tokenCipherKey] = Base64.encodeToString(encrypted, Base64.NO_WRAP)
            preferences[tokenIvKey] = Base64.encodeToString(iv, Base64.NO_WRAP)
        }
    }

    suspend fun clearToken() {
        context.serverStore.edit { preferences ->
            preferences.remove(tokenCipherKey)
            preferences.remove(tokenIvKey)
        }
    }

    private fun encryptionKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val specification = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()

        generator.init(specification)
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "com.sayerstore.local.session"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
