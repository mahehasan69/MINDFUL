package com.mindful.app

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.net.IDN
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Private, device-local website commitments.
 *
 * Domain names are encrypted with an Android Keystore AES-GCM key before being
 * persisted. The UI intentionally exposes only the number of commitments.
 */
object WebsiteLockStore {
    private const val PREFS = "mindful_private_website_locks"
    private const val KEY_DATA = "encrypted_domains"
    private const val KEY_ALIAS = "mindful.website-lock.aes"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    @Synchronized
    fun add(context: Context, rawAddress: String): Boolean {
        val domain = normalize(rawAddress) ?: return false
        val domains = getDomains(context).toMutableSet()
        if (!domains.add(domain)) return false
        return write(context, domains)
    }

    @Synchronized
    fun count(context: Context): Int = getDomains(context).size

    @Synchronized
    fun getDomains(context: Context): Set<String> {
        val encoded = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_DATA, null) ?: return emptySet()
        return try {
            val packed = Base64.decode(encoded, Base64.NO_WRAP)
            val buffer = ByteBuffer.wrap(packed)
            val ivLength = buffer.int
            if (ivLength !in 12..16 || buffer.remaining() <= ivLength) return emptySet()
            val iv = ByteArray(ivLength).also { buffer.get(it) }
            val encrypted = ByteArray(buffer.remaining()).also { buffer.get(it) }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            cipher.doFinal(encrypted).toString(Charsets.UTF_8)
                .lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        } catch (_: Exception) {
            // Fail closed at the app layer without exposing any stored values.
            emptySet()
        }
    }

    private fun write(context: Context, domains: Set<String>): Boolean = try {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(domains.sorted().joinToString("\n").toByteArray(Charsets.UTF_8))
        val iv = cipher.iv
        val packed = ByteBuffer.allocate(4 + iv.size + encrypted.size)
            .putInt(iv.size).put(iv).put(encrypted).array()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_DATA, Base64.encodeToString(packed, Base64.NO_WRAP))
            .commit()
    } catch (_: Exception) {
        false
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun normalize(rawAddress: String): String? {
        val candidate = rawAddress.trim()
        if (candidate.isEmpty() || candidate.length > 2048) return null
        val uri = try {
            Uri.parse(if (candidate.contains("://")) candidate else "https://$candidate")
        } catch (_: Exception) {
            return null
        }
        val host = uri.host?.trimEnd('.')?.lowercase() ?: return null
        val ascii = try { IDN.toASCII(host).lowercase() } catch (_: Exception) { return null }
        if (ascii.length > 253 || !ascii.contains('.') || ascii == "localhost") return null
        if (ascii.matches(Regex("[0-9.]+"))) return null
        val labels = ascii.removePrefix("www.").split('.')
        if (labels.size < 2 || labels.any { label ->
            label.isEmpty() || label.length > 63 ||
                !label.matches(Regex("[a-z0-9](?:[a-z0-9-]*[a-z0-9])?"))
        }) return null
        return labels.joinToString(".")
    }
}
