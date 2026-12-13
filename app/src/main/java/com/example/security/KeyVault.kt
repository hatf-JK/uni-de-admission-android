package com.example.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.data.ProviderSpec
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed Android Keystore AES-256-GCM encrypted multi-provider API key vault,
 * plus optional RAM-only session mode. Zero cloud backup (excluded in data_extraction_rules.xml),
 * zero plaintext disk storage, zero logging of raw credentials.
 */
object SecretRedactor {
    private val secretPatterns = listOf(
        Regex("""AIza[0-9A-Za-z_\-]{20,}"""),
        Regex("""AQ\.[0-9A-Za-z_\-]{20,}"""),
        Regex("""sk-[0-9A-Za-z_\-]{20,}"""),
        Regex("""sk-ant-[0-9A-Za-z_\-]{20,}"""),
        Regex("""sk-or-[0-9A-Za-z_\-]{20,}"""),
        Regex("""gsk_[0-9A-Za-z_\-]{20,}"""),
    )

    fun redact(text: String): String {
        var out = text
        for (re in secretPatterns) {
            out = re.replace(out) { m -> maskKey(m.value) }
        }
        return out
    }

    fun maskKey(raw: String?): String {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return ""
        if (s.length <= 8) return "••••"
        return "${s.take(4)}••••${s.takeLast(4)}"
    }
}

data class StoredCredential(
    val providerId: String,
    val apiKey: String,
    val keyType: String,
    val baseUrl: String?,
    val defaultModel: String?,
    val storageMode: String, // "encrypted_disk" | "ram_only"
)

class KeyVault(context: Context) {

    private val prefs = context.getSharedPreferences("secure_vault_prefs", Context.MODE_PRIVATE)
    private val ramStore = ConcurrentHashMap<String, StoredCredential>()
    private val lock = Any()

    companion object {
        private const val KEYSTORE_ALIAS = "german_uni_advisor_aes256_gcm"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }

    private fun getOrCreateKey(): SecretKey {
        try {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            (ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey)?.let { return it }
            val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            keyGen.init(
                KeyGenParameterSpec.Builder(
                    KEYSTORE_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            return keyGen.generateKey()
        } catch (e: GeneralSecurityException) {
            throw SecurityException("Hardware Keystore failed to initialize encryption key.", e)
        } catch (e: IOException) {
            throw SecurityException("Unable to access Android Keystore storage.", e)
        }
    }

    private fun encrypt(plainText: String): String {
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val enc = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(1 + iv.size + enc.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(enc, 0, combined, 1 + iv.size, enc.size)
            return Base64.encodeToString(combined, Base64.NO_WRAP)
        } catch (e: GeneralSecurityException) {
            throw SecurityException("Failed to encrypt API key with Android Keystore.", e)
        }
    }

    private fun decrypt(encoded: String): String? = try {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        if (combined.size < 2) {
            null
        } else {
            val ivLen = combined[0].toInt() and 0xFF
            if (ivLen <= 0 || 1 + ivLen >= combined.size) {
                null
            } else {
                val iv = combined.copyOfRange(1, 1 + ivLen)
                val enc = combined.copyOfRange(1 + ivLen, combined.size)
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
                String(cipher.doFinal(enc), Charsets.UTF_8)
            }
        }
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: SecurityException) {
        null
    }

    fun validateKeyFormat(spec: ProviderSpec, rawKey: String): String? {
        val cleaned = rawKey.trim()
        if (cleaned.isEmpty()) return if (spec.keyRequired) "API key cannot be empty." else null
        if (cleaned.any { it.isWhitespace() }) return "API key contains spaces or newlines — please check your paste."
        if (spec.expectedPrefixes.isNotEmpty() && spec.expectedPrefixes.none { cleaned.startsWith(it) }) {
            val expected = spec.expectedPrefixes.joinToString(" or ") { "'$it...'" }
            return "Unusual key format for ${spec.providerId} (typically starts with $expected). Custom gateway keys are still allowed."
        }
        return null
    }

    fun saveCredential(cred: StoredCredential) = synchronized(lock) {
        val pid = cred.providerId.lowercase().trim()
        val normalized = cred.copy(providerId = pid, apiKey = cred.apiKey.trim())
        if (normalized.storageMode == "ram_only") {
            val effectiveKey = normalized.apiKey.ifEmpty {
                ramStore[pid]?.apiKey
                    ?: prefs.getString("${pid}_enc_key", null)?.let { decrypt(it) }.orEmpty()
            }
            ramStore[pid] = normalized.copy(apiKey = effectiveKey)
            removeFromDiskLocked(pid)
        } else {
            ramStore.remove(pid)
            val editor = prefs.edit()
            if (normalized.apiKey.isNotEmpty()) {
                editor.putString("${pid}_enc_key", encrypt(normalized.apiKey))
            }
            editor.putString("${pid}_key_type", normalized.keyType)
            editor.putString("${pid}_base_url", normalized.baseUrl.orEmpty())
            editor.putString("${pid}_default_model", normalized.defaultModel.orEmpty())
            editor.putString("${pid}_storage_mode", "encrypted_disk")
            editor.apply()
        }
    }

    fun getCredential(providerId: String): StoredCredential? = synchronized(lock) {
        val pid = providerId.lowercase().trim()
        ramStore[pid]?.let { return it }
        val encKey = prefs.getString("${pid}_enc_key", null)
        val rawKey = encKey?.let { decrypt(it) }.orEmpty()
        val keyType = prefs.getString("${pid}_key_type", "standard") ?: "standard"
        val baseUrl = prefs.getString("${pid}_base_url", null)?.takeIf { it.isNotBlank() }
        val defaultModel = prefs.getString("${pid}_default_model", null)?.takeIf { it.isNotBlank() }
        if (rawKey.isEmpty() && baseUrl.isNullOrEmpty() && defaultModel.isNullOrEmpty()) return null
        return StoredCredential(
            providerId = pid,
            apiKey = rawKey,
            keyType = keyType,
            baseUrl = baseUrl,
            defaultModel = defaultModel,
            storageMode = prefs.getString("${pid}_storage_mode", "encrypted_disk") ?: "encrypted_disk",
        )
    }

    fun deleteCredential(providerId: String) = synchronized(lock) {
        val pid = providerId.lowercase().trim()
        ramStore.remove(pid)
        removeFromDiskLocked(pid)
    }

    private fun removeFromDiskLocked(pid: String) {
        prefs.edit()
            .remove("${pid}_enc_key")
            .remove("${pid}_key_type")
            .remove("${pid}_base_url")
            .remove("${pid}_default_model")
            .remove("${pid}_storage_mode")
            .apply()
    }
}
