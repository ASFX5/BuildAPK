package com.example.data.security

import android.util.Base64
import com.goterl.lazysodium.LazySodiumAndroid
import com.goterl.lazysodium.SodiumAndroid
import com.goterl.lazysodium.utils.Key

/**
 * Encrypts GitHub Actions repository secrets client-side using Libsodium crypto_box_seal.
 * Secret values and keystores are sealed against the repository public key before transmission.
 */
object GitHubSecretEncryptor {
    private val lazySodium: LazySodiumAndroid by lazy {
        LazySodiumAndroid(SodiumAndroid())
    }

    fun sealSecret(plaintext: ByteArray, base64PublicKey: String): String {
        val publicKeyBytes = Base64.decode(base64PublicKey.trim(), Base64.DEFAULT)
        require(publicKeyBytes.size == 32) { "Invalid GitHub Actions public key length" }
        val key = Key.fromBytes(publicKeyBytes)
        val cipherBytes = ByteArray(plaintext.size + 48) // crypto_box_SEALBYTES = 48
        val ok = lazySodium.cryptoBoxSeal(cipherBytes, plaintext, plaintext.size.toLong(), key.asBytes)
        check(ok) { "Libsodium sealed-box encryption failed" }
        return Base64.encodeToString(cipherBytes, Base64.NO_WRAP)
    }

    fun sealStringSecret(secret: String, base64PublicKey: String): String {
        val bytes = secret.toByteArray(Charsets.UTF_8)
        return try {
            sealSecret(bytes, base64PublicKey)
        } finally {
            bytes.fill(0)
        }
    }
}
