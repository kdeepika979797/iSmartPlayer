package com.ismartplayer.core.security

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stores network stream credentials and optional user API keys (e.g., OpenSubtitles API key)
 * encrypted with Android Keystore AES-256-GCM. Credentials never leave the device except to
 * the user-specified server/service endpoint.
 */
@Singleton
class EncryptedCredentialStore @Inject constructor(
    @ApplicationContext context: Context,
    private val cryptoEngine: KeystoreCryptoEngine
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveCredential(username: String, password: String): String {
        val key = "cred_${UUID.randomUUID()}"
        val payload = "${username.length}:$username$password"
        val encrypted = cryptoEngine.encryptString(payload)
        prefs.edit().putString(key, encrypted).apply()
        return key
    }

    fun getCredential(key: String?): Pair<String, String>? {
        if (key.isNullOrBlank()) return null
        val encrypted = prefs.getString(key, null) ?: return null
        return try {
            val payload = cryptoEngine.decryptString(encrypted)
            val colon = payload.indexOf(':')
            if (colon <= 0) return null
            val userLen = payload.substring(0, colon).toIntOrNull() ?: return null
            val rest = payload.substring(colon + 1)
            if (rest.length < userLen) return null
            rest.substring(0, userLen) to rest.substring(userLen)
        } catch (_: Exception) {
            null
        }
    }

    fun deleteCredential(key: String?) {
        if (!key.isNullOrBlank()) {
            prefs.edit().remove(key).apply()
        }
    }

    fun saveSecretValue(name: String, value: String) {
        if (value.isBlank()) {
            prefs.edit().remove("secret_$name").apply()
            return
        }
        val encrypted = cryptoEngine.encryptString(value)
        prefs.edit().putString("secret_$name", encrypted).apply()
    }

    fun getSecretValue(name: String): String? {
        val encrypted = prefs.getString("secret_$name", null) ?: return null
        return try {
            cryptoEngine.decryptString(encrypted)
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val PREFS_NAME = "ismartplayer_encrypted_creds"
        const val KEY_OPENSUBTITLES_API = "opensubtitles_api_key"
    }
}
