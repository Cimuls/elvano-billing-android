package com.elvano.admin

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** PBKDF2-backed local cashier PIN storage. All expensive work runs off the UI thread. */
object AdminPinStore {
    private const val PREFS = "admin"
    private const val HASH = "pinHash"
    private const val SALT = "pinSalt"
    private const val ALGORITHM = "pinAlgorithm"
    private const val ITERATIONS = "pinIterations"
    private const val FAILURES = "failedPinAttempts"
    private const val LOCKOUT_UNTIL = "lockoutUntilEpoch"
    private const val KEY_BITS = 256
    private const val SALT_BYTES = 16
    private const val SHA256_ITERATIONS = 100_000
    private const val SHA1_ITERATIONS = 150_000
    private const val MAX_LOCKOUT_MS = 5 * 60_000L

    data class Verification(val valid: Boolean, val lockedForMs: Long = 0L)

    private data class Parameters(val algorithm: String, val iterations: Int) {
        val jcaName: String get() = when (algorithm) {
            "PBKDF2WithHmacSHA256" -> "PBKDF2WithHmacSHA256"
            "PBKDF2WithHmacSHA1" -> "PBKDF2WithHmacSHA1"
            else -> throw IllegalStateException("Unsupported PIN algorithm")
        }
    }

    /**
     * Migrates an existing legacy PIN without inventing a credential for new installs.
     * Returns false when the cashier must create the first PIN before login.
     */
    suspend fun migrateLegacyPin(context: Context): Boolean = withContext(Dispatchers.Default) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        synchronized(this@AdminPinStore) {
            val existingHash = prefs.getString(HASH, null)
            val legacy = prefs.getString("pin", null)
            if (existingHash.isNullOrBlank() && !legacy.isNullOrBlank() && legacy != "1234") {
                val params = preferredParameters()
                val salt = ByteArray(SALT_BYTES).also(SecureRandom()::nextBytes)
                val derived = derive(legacy, salt, params)
                check(prefs.edit()
                    .putString(HASH, Base64.encodeToString(derived, Base64.NO_WRAP))
                    .putString(SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
                    .putString(ALGORITHM, params.algorithm)
                    .putInt(ITERATIONS, params.iterations)
                    .remove("pin")
                    .commit()) { "Unable to persist PIN migration" }
            } else if (legacy != null) {
                check(prefs.edit().remove("pin").commit()) { "Unable to remove legacy PIN" }
            }

            // Older releases hashed the insecure default 1234 during migration. Detect
            // that exact credential and force enrollment rather than preserving it.
            val currentHash = prefs.getString(HASH, null)
            if (!currentHash.isNullOrBlank()) {
                val isDefaultPin = try {
                    val algorithm = prefs.getString(ALGORITHM, null).orEmpty()
                    val iterations = prefs.getInt(ITERATIONS, 0)
                    val saltValue = prefs.getString(SALT, null).orEmpty()
                    val expected = Base64.decode(currentHash, Base64.NO_WRAP)
                    val salt = Base64.decode(saltValue, Base64.NO_WRAP)
                    iterations > 0 && algorithm.isNotBlank() && salt.isNotEmpty() &&
                        MessageDigest.isEqual(expected, derive("1234", salt, Parameters(algorithm, iterations)))
                } catch (_: Exception) {
                    false
                }
                if (isDefaultPin) {
                    check(prefs.edit()
                        .remove(HASH).remove(SALT).remove(ALGORITHM).remove(ITERATIONS)
                        .remove(FAILURES).remove(LOCKOUT_UNTIL).commit()) {
                        "Unable to remove insecure default PIN"
                    }
                }
            }
            !prefs.getString(HASH, null).isNullOrBlank()
        }
    }

    suspend fun verify(context: Context, candidate: String): Verification = withContext(Dispatchers.Default) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        synchronized(this@AdminPinStore) {
            val now = System.currentTimeMillis()
            val until = prefs.getLong(LOCKOUT_UNTIL, 0L)
            val remaining = (until - now).coerceAtLeast(0L)
            if (remaining > 0L) {
                // A clock rollback must never create an unbounded lockout.
                val bounded = remaining.coerceAtMost(MAX_LOCKOUT_MS)
                if (bounded != remaining) prefs.edit().putLong(LOCKOUT_UNTIL, now + bounded).commit()
                return@synchronized Verification(false, bounded)
            }

            val encodedHash = prefs.getString(HASH, null)
            val encodedSalt = prefs.getString(SALT, null)
            val algorithm = prefs.getString(ALGORITHM, null)
            val iterations = prefs.getInt(ITERATIONS, 0)
            val valid = try {
                if (encodedHash.isNullOrBlank() || encodedSalt.isNullOrBlank() || algorithm.isNullOrBlank() || iterations <= 0) {
                    false
                } else {
                    val params = Parameters(algorithm, iterations)
                    val expected = Base64.decode(encodedHash, Base64.NO_WRAP)
                    val salt = Base64.decode(encodedSalt, Base64.NO_WRAP)
                    MessageDigest.isEqual(expected, derive(candidate, salt, params))
                }
            } catch (_: Exception) {
                false
            }

            if (valid) {
                prefs.edit().putInt(FAILURES, 0).putLong(LOCKOUT_UNTIL, 0L).commit()
                Verification(true)
            } else {
                val failures = prefs.getInt(FAILURES, 0) + 1
                val editor = prefs.edit().putInt(FAILURES, failures)
                if (failures % 5 == 0) {
                    val tier = (failures / 5).coerceAtMost(3)
                    val duration = when (tier) {
                        1 -> 30_000L
                        2 -> 60_000L
                        else -> 5 * 60_000L
                    }
                    editor.putLong(LOCKOUT_UNTIL, now + duration)
                    editor.commit()
                    Verification(false, duration)
                } else {
                    editor.commit()
                    Verification(false)
                }
            }
        }
    }

    suspend fun setPin(context: Context, pin: String) = withContext(Dispatchers.Default) {
        require(pin.length >= 6 && pin.all(Char::isDigit)) { "PIN must contain at least six digits" }
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        synchronized(this@AdminPinStore) {
            val params = preferredParameters()
            val salt = ByteArray(SALT_BYTES).also(SecureRandom()::nextBytes)
            val hash = derive(pin, salt, params)
            check(prefs.edit()
                .putString(HASH, Base64.encodeToString(hash, Base64.NO_WRAP))
                .putString(SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
                .putString(ALGORITHM, params.algorithm)
                .putInt(ITERATIONS, params.iterations)
                .putInt(FAILURES, 0)
                .putLong(LOCKOUT_UNTIL, 0L)
                .remove("pin")
                .commit()) { "Unable to save PIN" }
        }
    }

    fun lockoutRemainingMs(context: Context): Long {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val remaining = (prefs.getLong(LOCKOUT_UNTIL, 0L) - now).coerceAtLeast(0L)
        return remaining.coerceAtMost(MAX_LOCKOUT_MS)
    }

    private fun preferredParameters(): Parameters {
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            Parameters("PBKDF2WithHmacSHA256", SHA256_ITERATIONS)
        } catch (_: Exception) {
            Parameters("PBKDF2WithHmacSHA1", SHA1_ITERATIONS)
        }
    }

    private fun derive(pin: String, salt: ByteArray, params: Parameters): ByteArray {
        val chars = pin.toCharArray()
        val spec = PBEKeySpec(chars, salt, params.iterations, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance(params.jcaName).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }
}
