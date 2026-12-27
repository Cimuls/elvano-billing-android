package com.elvano.admin

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.SecureRandom

/** Stores the Admin-to-TV shared pairing secret in Android Keystore-backed preferences. */
internal object HostAuthTokenStore {
    private const val SECURE_PREFS = "elvano_tv_pairing"
    private const val TOKEN_KEY = "tv_host_auth_token"
    private const val LEGACY_PREFS = "admin"
    private const val LEGACY_KEY = "tv_host_auth_token"

    fun getOrCreate(context: Context): String {
        val app = context.applicationContext
        val master = MasterKey.Builder(app)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        val secure = EncryptedSharedPreferences.create(
            app,
            SECURE_PREFS,
            master,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
        val legacyPrefs = app.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
        secure.getString(TOKEN_KEY, null)?.takeIf { it.length >= 64 }?.let {
            legacyPrefs.edit().remove(LEGACY_KEY).commit()
            return it
        }
        val legacy = legacyPrefs.getString(LEGACY_KEY, null)?.takeIf { it.length >= 64 }
        val token = legacy ?: ByteArray(32).also(SecureRandom()::nextBytes)
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        check(secure.edit().putString(TOKEN_KEY, token).commit()) {
            "Unable to securely persist TV pairing token"
        }
        if (legacy != null) {
            check(legacyPrefs.edit().remove(LEGACY_KEY).commit()) {
                "Unable to remove legacy plaintext TV pairing token"
            }
        }
        return token
    }
}
