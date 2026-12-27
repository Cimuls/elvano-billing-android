package com.elvano.tvclient.data

import org.json.JSONObject

/** Protocol contract for the absolute-time TV session recovery event. */
data class ActiveSessionSnapshot(
    val sessionId: String?,
    val unitId: String,
    val mode: String,
    val status: String,
    val startTimeMillis: Long,
    val endTimeMillis: Long?,
    val isPaused: Boolean,
    val pausedAtMillis: Long?,
    val accumulatedPausedMillis: Long,
    val baseCost: Long,
    val extendCost: Long,
    val fnbCost: Long = 0L,
    val totalExtendMillis: Long,
    val version: Long,
    val updatedAtMillis: Long,
    val tvNowMillis: Long
) {
    fun toJson(session: JSONObject?): JSONObject = JSONObject().apply {
        put("action", "ACTIVE_SESSION_SNAPSHOT")
        put("protocolVersion", 3)
        put("sessionId", sessionId ?: JSONObject.NULL)
        put("unitId", unitId)
        put("mode", mode)
        put("status", status)
        put("startTimeMillis", startTimeMillis)
        put("endTimeMillis", endTimeMillis ?: JSONObject.NULL)
        put("isPaused", isPaused)
        put("pausedAtMillis", pausedAtMillis ?: JSONObject.NULL)
        put("accumulatedPausedMillis", accumulatedPausedMillis)
        put("baseCost", baseCost)
        put("extendCost", extendCost)
        put("fnbCost", fnbCost)
        put("totalExtendMillis", totalExtendMillis)
        put("version", version)
        put("updatedAtMillis", updatedAtMillis)
        put("tvNowMillis", tvNowMillis)
        put("session", session ?: JSONObject.NULL)
    }
}
