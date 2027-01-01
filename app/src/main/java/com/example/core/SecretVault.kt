package com.example.core

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.SecureRandom
import java.security.Security
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

sealed class DecryptResult {
    data class Ok(val value: String) : DecryptResult()
    data object Empty : DecryptResult()
    data object Failed : DecryptResult()
}

/**
 * Encrypts sensitive tokens/webhooks using Android Keystore AES-256-GCM.
 * Falls back to a transient process-local AES key ONLY in non-Android JVM / Robolectric unit tests
 * where the AndroidKeyStore provider does not exist. On real Android devices, Keystore failures
 * are propagated rather than silently generating an ephemeral key.
 */
object SecretVault {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "hachihi_secrets_aes_v1"
    private const val PREFIX = "ENC:v1:"
    private const val GCM_IV_LEN = 12
    private const val GCM_TAG_BITS = 128

    @Volatile
    private var jvmFallbackKey: SecretKey? = null

    private fun hasAndroidKeystoreProvider(): Boolean {
        return runCatching { Security.getProvider(KEYSTORE_PROVIDER) != null }.getOrDefault(false)
    }

    private fun getOrCreateKey(): SecretKey {
        if (!hasAndroidKeystoreProvider()) {
            jvmFallbackKey?.let { return it }
            val raw = ByteArray(32)
            SecureRandom().nextBytes(raw)
            return SecretKeySpec(raw, "AES").also { jvmFallbackKey = it }
        }

        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER)
        ks.load(null)
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGen.init(spec)
        return keyGen.generateKey()
    }

    /** Test-only helper to simulate Keystore key loss/rotation in JVM tests. */
    internal fun resetFallbackKeyForTest() {
        jvmFallbackKey = null
    }

    fun isEncrypted(value: String): Boolean = value.startsWith(PREFIX)

    fun encryptResult(plaintext: String): Result<String> {
        if (plaintext.isBlank()) return Result.success("")
        if (isEncrypted(plaintext)) return Result.success(plaintext)
        return try {
            val key = getOrCreateKey()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + ciphertext.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
            Result.success(PREFIX + Base64.getEncoder().encodeToString(combined))
        } catch (e: Throwable) {
            AppLogger.error("VAULT", "Encrypt failed: ${e.javaClass.simpleName}")
            Result.failure(e)
        }
    }

    fun encrypt(plaintext: String): String = encryptResult(plaintext).getOrDefault("")

    fun decryptSafe(stored: String): DecryptResult {
        if (stored.isBlank()) return DecryptResult.Empty
        if (!isEncrypted(stored)) return DecryptResult.Ok(stored) // Legacy plaintext
        return try {
            val combined = Base64.getDecoder().decode(stored.removePrefix(PREFIX))
            if (combined.size <= GCM_IV_LEN) return DecryptResult.Failed
            val iv = combined.copyOfRange(0, GCM_IV_LEN)
            val ciphertext = combined.copyOfRange(GCM_IV_LEN, combined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            DecryptResult.Ok(String(cipher.doFinal(ciphertext), Charsets.UTF_8))
        } catch (e: Throwable) {
            AppLogger.warn("VAULT", "Decrypt failed: ${e.javaClass.simpleName}")
            DecryptResult.Failed
        }
    }

    fun decrypt(stored: String): String {
        return when (val r = decryptSafe(stored)) {
            is DecryptResult.Ok -> r.value
            else -> ""
        }
    }

    fun maskToken(token: String): String {
        val clean = token.trim()
        if (clean.isEmpty()) return ""
        if (clean.length <= 4) return "••••"
        return "••••••••" + clean.takeLast(4)
    }
}
