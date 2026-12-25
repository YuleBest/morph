package com.yule.morph.agent.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts BYOK API keys with a hardware/TEE-backed Android Keystore AES-GCM key.
 * Plaintext keys are never written to SharedPreferences or logs.
 */
class ApiKeyStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var inMemoryKey: String? = null

    fun hasKey(): Boolean = !inMemoryKey.isNullOrBlank() || !prefs.getString(KEY_ENCRYPTED, null).isNullOrBlank()

    fun load(): String? {
        inMemoryKey?.let { return it }
        val encoded = prefs.getString(KEY_ENCRYPTED, null) ?: return null
        val plain = runCatching { decrypt(encoded) }.getOrNull()
        if (!plain.isNullOrBlank()) inMemoryKey = plain
        return plain
    }

    fun save(key: String): Boolean {
        val trimmed = key.trim()
        if (trimmed.isEmpty()) {
            prefs.edit().remove(KEY_ENCRYPTED).commit()
            inMemoryKey = null
            return true
        }
        val encrypted = runCatching { encrypt(trimmed) }.getOrNull() ?: return false
        val ok = prefs.edit().putString(KEY_ENCRYPTED, encrypted).commit()
        if (ok) inMemoryKey = trimmed
        return ok
    }

    fun clear() {
        prefs.edit().remove(KEY_ENCRYPTED).commit()
        inMemoryKey = null
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val combined = byteArrayOf(iv.size.toByte()) + iv + encrypted
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        val ivLength = combined.firstOrNull()?.toInt() ?: throw IllegalArgumentException("Invalid payload")
        require(ivLength in 12..32 && combined.size > ivLength + 1) { "Invalid payload length" }
        val iv = combined.copyOfRange(1, 1 + ivLength)
        val ciphertext = combined.copyOfRange(1 + ivLength, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }

    companion object {
        private const val PREFS_NAME = "morph_ai_secure_prefs"
        private const val KEY_ENCRYPTED = "api_key_gcm"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "morph_byok_key_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
