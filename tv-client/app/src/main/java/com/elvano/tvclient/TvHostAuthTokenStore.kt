package com.elvano.tvclient

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** Keystore-backed storage for the Admin/TV pairing secret. */
internal object TvHostAuthTokenStore {
    private const val SECURE_PREFS = "elvano_tv_pairing"
    private const val TOKEN_KEY = "host_auth_token"
    private const val LEGACY_PREFS = "elvano_tv"
    private const val LEGACY_KEY = "host_auth_token"

    private fun securePreferences(context: Context) = EncryptedSharedPreferences.create(
        context.applicationContext,
        SECURE_PREFS,
        MasterKey.Builder(context.applicationContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun get(context: Context): String {
        val secure = securePreferences(context)
        val legacyPrefs = context.applicationContext.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
        secure.getString(TOKEN_KEY, null)?.takeIf { it.length >= 64 }?.let {
            legacyPrefs.edit().remove(LEGACY_KEY).commit()
            return it
        }
        val legacy = legacyPrefs.getString(LEGACY_KEY, null).orEmpty()
        if (legacy.length < 64) return ""
        check(secure.edit().putString(TOKEN_KEY, legacy).commit()) {
            "Unable to migrate TV pairing credential securely"
        }
        check(legacyPrefs.edit().remove(LEGACY_KEY).commit()) {
            "Unable to remove legacy plaintext TV pairing credential"
        }
        return legacy
    }

    fun save(context: Context, token: String) {
        require(token.length >= 64)
        check(securePreferences(context).edit().putString(TOKEN_KEY, token).commit()) {
            "Unable to persist TV pairing credential securely"
        }
        context.applicationContext.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
            .edit().remove(LEGACY_KEY).commit()
    }
}
