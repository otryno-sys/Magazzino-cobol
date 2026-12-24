package com.janus.security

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

/**
 * Hardware-backed credential vault using AndroidKeyStore (AES-256-GCM).
 * Credentials are never hardcoded, never written to SQLite semantic memory, and never logged.
 */
class CredentialVault(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveSecret(aliasKey: String, secret: String) {
        val clean = secret.trim()
        if (clean.isEmpty()) {
            prefs.edit().remove(aliasKey).apply()
            return
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateMasterKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(clean.toByteArray(StandardCharsets.UTF_8))
        val encoded = Base64.encodeToString(iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(encrypted, Base64.NO_WRAP)
        prefs.edit().putString(aliasKey, encoded).apply()
    }

    fun getSecret(aliasKey: String): String {
        val stored = prefs.getString(aliasKey, null) ?: return ""
        return try {
            val parts = stored.split(":")
            if (parts.size != 2) return ""
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val data = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateMasterKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(data), StandardCharsets.UTF_8)
        } catch (_: Exception) {
            ""
        }
    }

    fun hasSecret(aliasKey: String): Boolean = !prefs.getString(aliasKey, null).isNullOrBlank()

    fun deleteSecret(aliasKey: String) {
        prefs.edit().remove(aliasKey).apply()
    }

    private fun getOrCreateMasterKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null)
        if (existing is SecretKey) return existing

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

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "janus_vault_master_key_v1"
        private const val PREFS_NAME = "janus_secure_vault"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        fun redactSecrets(input: String): String {
            var out = input
            out = out.replace(Regex("(?i)Bearer\\s+[A-Za-z0-9._\\-]{6,}"), "Bearer [REDACTED]")
            out = out.replace(Regex("sk-[A-Za-z0-9_\\-]{6,}"), "sk-[REDACTED]")
            out = out.replace(Regex("AIza[A-Za-z0-9_\\-]{8,}"), "AIza[REDACTED]")
            out = out.replace(Regex("ghp_[A-Za-z0-9]{8,}"), "ghp_[REDACTED]")
            out = out.replace(
                Regex("(?i)(x-api-key|api[_-]?key|token|secret|password)\\s*[:=]\\s*['\"]?[^\\s'\",;]{4,}['\"]?"),
                "$1=[REDACTED]"
            )
            return out
        }
    }
}
