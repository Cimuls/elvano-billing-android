package com.elvano.tvclient.data

/** Pure protocol policy for owner-triggered TV Client launches. */
object OpenTvClientPolicy {
    fun normalizeTarget(value: String?): String =
        if (value.equals("CONFIG", ignoreCase = true)) "CONFIG" else "MAIN"

    fun isDuplicate(requestId: String, processed: Set<String>): Boolean =
        requestId.isNotBlank() && requestId in processed
}
