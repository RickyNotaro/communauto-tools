package com.communauto.tools.data.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import com.google.gson.Gson
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * What survives a restart. Both tokens are null once Communauto has refused to
 * renew them: we still know who was signed in, but they have to sign in again.
 */
data class StoredSession(
    val customerId: Int,
    val branchId: Int,
    val accessToken: String?,
    val refreshToken: String?,
    val accessTokenExpiresAt: Long,
    val renewedAt: Long,
)

interface SessionStore {
    fun load(): StoredSession?
    fun save(session: StoredSession)
    fun clear()
}

/** Stores the session encrypted with a key that never leaves the Android Keystore. */
class EncryptedSessionStore(context: Context) : SessionStore {
    private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val gson = Gson()

    override fun load(): StoredSession? {
        val stored = prefs.getString(KEY_SESSION, null) ?: return null
        return try {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_SIZE))
            val json = cipher.doFinal(bytes, IV_SIZE, bytes.size - IV_SIZE)
            gson.fromJson(String(json), StoredSession::class.java)
        } catch (e: Exception) {
            // The key is gone or the file is damaged (e.g. restored on another
            // phone). Nothing to recover: sign in again.
            Log.w(TAG, "Unreadable session, discarding it", e)
            clear()
            null
        }
    }

    override fun save(session: StoredSession) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val bytes = cipher.iv + cipher.doFinal(gson.toJson(session).toByteArray())
        // commit(), not apply(): refresh tokens are single-use, so losing the
        // latest one in a crash would sign the user out.
        prefs.edit().putString(KEY_SESSION, Base64.encodeToString(bytes, Base64.NO_WRAP)).commit()
    }

    override fun clear() {
        prefs.edit().clear().commit()
    }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            generateKey()
        }
    }

    private companion object {
        const val TAG = "SessionStore"
        const val FILE = "session"
        const val KEY_SESSION = "session"
        const val KEY_ALIAS = "communauto_session"
        const val PROVIDER = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
    }
}
