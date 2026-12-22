package com.github.andreyasadchy.xtra.kick.auth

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
 * Encrypted-at-rest storage for Kick OAuth tokens.
 * Values are AES-GCM encrypted with a key held in the AndroidKeyStore and
 * stored as Base64(iv):Base64(ciphertext) in private SharedPreferences.
 * Tokens are never logged.
 */
class KickTokenStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    var accessToken: String?
        get() = getString(KEY_ACCESS)
        set(value) = putString(KEY_ACCESS, value)
    var refreshToken: String?
        get() = getString(KEY_REFRESH)
        set(value) = putString(KEY_REFRESH, value)
    var tokenType: String?
        get() = getString(KEY_TYPE)
        set(value) = putString(KEY_TYPE, value)
    var scopes: String?
        get() = getString(KEY_SCOPES)
        set(value) = putString(KEY_SCOPES, value)
    var username: String?
        get() = getString(KEY_USERNAME)
        set(value) = putString(KEY_USERNAME, value)
    var channelSlug: String?
        get() = getString(KEY_SLUG)
        set(value) = putString(KEY_SLUG, value)
    var profilePicture: String?
        get() = getString(KEY_AVATAR)
        set(value) = putString(KEY_AVATAR, value)
    var expiresAtMs: Long
        get() = prefs.getLong(KEY_EXPIRES_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_EXPIRES_AT, value).apply()

    val isLoggedIn: Boolean get() = !accessToken.isNullOrBlank()

    fun clear() {
        prefs.edit().clear().apply()
    }

    private fun getString(key: String): String? {
        val stored = prefs.getString(key, null) ?: return null
        return runCatching {
            val parts = stored.split(':', limit = 2)
            require(parts.size == 2)
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val cipherText = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(cipherText), Charsets.UTF_8)
        }.getOrElse {
            // Undecryptable (keystore reset / corrupted): drop the value.
            prefs.edit().remove(key).apply()
            null
        }
    }

    private fun putString(key: String, value: String?) {
        if (value.isNullOrBlank()) {
            prefs.edit().remove(key).apply()
            return
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val cipherText = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val stored = Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(cipherText, Base64.NO_WRAP)
        prefs.edit().putString(key, stored).apply()
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val PREFS = "kick_tokens"
        const val KEY_ALIAS = "xtradual_kick_token_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
        const val KEY_ACCESS = "access_token"
        const val KEY_REFRESH = "refresh_token"
        const val KEY_TYPE = "token_type"
        const val KEY_SCOPES = "scopes"
        const val KEY_EXPIRES_AT = "expires_at_ms"
        const val KEY_USERNAME = "username"
        const val KEY_SLUG = "channel_slug"
        const val KEY_AVATAR = "profile_picture"
    }
}
