package com.elvano.admin

import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Stores only a salted PBKDF2 verifier for the cashier PIN.
 * Existing plaintext PINs are verified once, migrated, and removed.
 */
object AdminPinStore {
    private const val PREFS = "admin"
    private const val SALT_KEY = "pin_salt_v2"
    private const val HASH_KEY = "pin_hash_v2"
    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256
    private const val MAX_FAILURES = 5
    private const val LOCKOUT_MS = 30_000L

    @Synchronized
    fun verify(context: Context, candidate: String): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val lockedUntil = prefs.getLong("pin_locked_until", 0L)
        if (System.currentTimeMillis() < lockedUntil) return false

        val saltText = prefs.getString(SALT_KEY, null)
        val hashText = prefs.getString(HASH_KEY, null)
        val valid = if (!saltText.isNullOrBlank() && !hashText.isNullOrBlank()) {
            val salt = Base64.decode(saltText, Base64.NO_WRAP)
            val expected = Base64.decode(hashText, Base64.NO_WRAP)
            MessageDigest.isEqual(expected, derive(candidate, salt))
        } else {
            val legacyPin = prefs.getString("pin", null) ?: "1234"
            candidate == legacyPin
        }

        if (valid) {
            if (saltText.isNullOrBlank() || hashText.isNullOrBlank()) setPin(context, candidate)
            prefs.edit().remove("pin_failures").remove("pin_locked_until").apply()
        } else {
            val failures = prefs.getInt("pin_failures", 0) + 1
            val editor = prefs.edit().putInt("pin_failures", failures)
            if (failures >= MAX_FAILURES) editor.putLong("pin_locked_until", System.currentTimeMillis() + LOCKOUT_MS)
            editor.apply()
        }
        return valid
    }

    @Synchronized
    fun setPin(context: Context, pin: String) {
        require(pin.length >= 4 && pin.all { it.isDigit() }) { "PIN must contain at least four digits" }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = derive(pin, salt)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(SALT_KEY, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(HASH_KEY, Base64.encodeToString(hash, Base64.NO_WRAP))
            .remove("pin")
            .remove("pin_failures")
            .remove("pin_locked_until")
            .apply()
    }

    private fun derive(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
