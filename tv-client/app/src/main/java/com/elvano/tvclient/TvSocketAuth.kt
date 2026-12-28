package com.elvano.tvclient

import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** HMAC authentication for a single TV-host challenge. Never transmits the shared token on commands. */
object TvSocketAuth {
    fun sign(secret: String, challenge: String, payload: JSONObject): String {
        require(secret.isNotBlank() && challenge.isNotBlank())
        val unsigned = JSONObject(payload.toString()).apply {
            remove("proof")
            remove("token")
        }
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(StandardCharsets.UTF_8), "HmacSHA256"))
        val digest = mac.doFinal((challenge + "\n" + canonical(unsigned)).toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    fun verify(secret: String, challenge: String, payload: JSONObject): Boolean {
        val supplied = payload.optString("proof")
        if (supplied.length != 64) return false
        val expected = sign(secret, challenge, payload)
        return MessageDigest.isEqual(
            expected.toByteArray(StandardCharsets.US_ASCII),
            supplied.lowercase().toByteArray(StandardCharsets.US_ASCII)
        )
    }

    private fun canonical(value: Any?): String = when (value) {
        is JSONObject -> value.keys().asSequence().toList().sorted().joinToString(",", "{", "}") { key ->
            JSONObject.quote(key) + ":" + canonical(value.get(key))
        }
        is JSONArray -> (0 until value.length()).joinToString(",", "[", "]") { index ->
            canonical(value.get(index))
        }
        JSONObject.NULL, null -> "null"
        is String -> JSONObject.quote(value)
        else -> value.toString()
    }
}
