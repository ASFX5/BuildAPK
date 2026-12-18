package com.example.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class GitHubSession(
    val token: String,
    val login: String,
    val avatarUrl: String?,
    val oauthClientId: String?,
    val authMethod: String
)

/**
 * Hardware-backed Android Keystore (AES/GCM/NoPadding) vault for GitHub tokens.
 * Tokens are NEVER stored in Firestore, plain SharedPreferences, or logs.
 */
class TokenVault(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun encrypt(plainText: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + encrypted.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(cipherText: String): String? {
        return try {
            val combined = Base64.decode(cipherText, Base64.NO_WRAP)
            if (combined.size <= IV_SIZE_BYTES) return null
            val iv = combined.copyOfRange(0, IV_SIZE_BYTES)
            val encrypted = combined.copyOfRange(IV_SIZE_BYTES, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    fun saveSession(session: GitHubSession) {
        val encryptedToken = encrypt(session.token)
        prefs.edit()
            .putString(KEY_TOKEN_ENC, encryptedToken)
            .putString(KEY_LOGIN, session.login)
            .putString(KEY_AVATAR, session.avatarUrl)
            .putString(KEY_AUTH_METHOD, session.authMethod)
            .apply()
        if (!session.oauthClientId.isNullOrBlank()) {
            saveOAuthClientId(session.oauthClientId)
        }
    }

    fun loadSession(): GitHubSession? {
        val enc = prefs.getString(KEY_TOKEN_ENC, null) ?: return null
        val token = decrypt(enc) ?: return null
        if (token.isBlank()) return null
        val login = prefs.getString(KEY_LOGIN, null) ?: return null
        return GitHubSession(
            token = token,
            login = login,
            avatarUrl = prefs.getString(KEY_AVATAR, null),
            oauthClientId = loadOAuthClientId(),
            authMethod = prefs.getString(KEY_AUTH_METHOD, "PAT") ?: "PAT"
        )
    }

    fun saveOAuthClientId(clientId: String) {
        prefs.edit().putString(KEY_OAUTH_CLIENT_ID, clientId.trim()).apply()
    }

    fun loadOAuthClientId(): String? = prefs.getString(KEY_OAUTH_CLIENT_ID, null)?.takeIf { it.isNotBlank() }

    fun clearSession() {
        prefs.edit()
            .remove(KEY_TOKEN_ENC)
            .remove(KEY_LOGIN)
            .remove(KEY_AVATAR)
            .remove(KEY_AUTH_METHOD)
            .apply()
    }

    private companion object {
        const val PREFS_NAME = "apkforge_secure_vault"
        const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        const val KEY_ALIAS = "apkforge_github_token_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE_BYTES = 12
        const val GCM_TAG_BITS = 128

        const val KEY_TOKEN_ENC = "enc_token"
        const val KEY_LOGIN = "gh_login"
        const val KEY_AVATAR = "gh_avatar"
        const val KEY_AUTH_METHOD = "gh_auth_method"
        const val KEY_OAUTH_CLIENT_ID = "gh_oauth_client_id"
    }
}
