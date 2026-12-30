package com.nexus.router.core.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class StoredRouterCredentials(
    val username: String,
    val password: String
)

/**
 * Hardware-backed Android Keystore credential vault using AES-256-GCM.
 *
 * Security guarantees:
 * - Master key lives strictly inside `AndroidKeyStore` and never leaves secure hardware/TEE.
 * - Every write generates a fresh random 96-bit GCM IV.
 * - Router administrator credentials are never hardcoded, never logged, and never leave the device.
 */
class KeystoreVault(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveCredentials(username: String, password: String) {
        val encUser = encryptString(username)
        val encPass = encryptString(password)
        prefs.edit()
            .putString(KEY_USER, encUser)
            .putString(KEY_PASS, encPass)
            .apply()
    }

    fun loadCredentials(): StoredRouterCredentials? {
        val encUser = prefs.getString(KEY_USER, null) ?: return null
        val encPass = prefs.getString(KEY_PASS, null) ?: return null
        val user = runCatching { decryptString(encUser) }.getOrNull() ?: return null
        val pass = runCatching { decryptString(encPass) }.getOrNull() ?: return null
        if (user.isBlank()) return null
        return StoredRouterCredentials(username = user, password = pass)
    }

    fun hasCredentials(): Boolean = prefs.contains(KEY_USER) && prefs.contains(KEY_PASS)

    fun clearCredentials() {
        prefs.edit().remove(KEY_USER).remove(KEY_PASS).apply()
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encryptString(plaintext: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        val combined = ByteArray(1 + iv.size + ciphertext.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(ciphertext, 0, combined, 1 + iv.size, ciphertext.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decryptString(encoded: String): String {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        val ivLen = combined[0].toInt() and 0xFF
        val iv = combined.copyOfRange(1, 1 + ivLen)
        val ciphertext = combined.copyOfRange(1 + ivLen, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        val plain = cipher.doFinal(ciphertext)
        return String(plain, StandardCharsets.UTF_8)
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "nexus_router_master_aes256_gcm_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val PREFS_NAME = "nexus_secure_vault"
        private const val KEY_USER = "enc_router_user"
        private const val KEY_PASS = "enc_router_pass"
    }
}
