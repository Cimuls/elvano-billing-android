package com.elvano.tvclient.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "billing_sessions")
data class SessionEntity(
    @PrimaryKey val unitId: Int,
    val sessionId: String,
    val customerName: String,
    /** IDLE, RUNNING, PAUSED, or EXPIRED */
    val status: String,
    val startedAtEpoch: Long,
    val endAtEpoch: Long,
    val pausedRemainingMs: Long,
    val totalDurationMs: Long,
    val updatedAtEpoch: Long,
    val revision: Long
) {
    fun remainingMs(nowEpoch: Long = System.currentTimeMillis()): Long = when (status) {
        "RUNNING" -> (endAtEpoch - nowEpoch).coerceAtLeast(0L)
        "PAUSED" -> pausedRemainingMs.coerceAtLeast(0L)
        else -> 0L
    }
}
