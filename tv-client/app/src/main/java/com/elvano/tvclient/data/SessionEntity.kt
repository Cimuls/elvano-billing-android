package com.elvano.tvclient.data

import androidx.room.ColumnInfo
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
    val revision: Long,
    /** PAKET counts down to endAtEpoch; OPEN counts up without a synthetic end time. */
    @ColumnInfo(defaultValue = "'PAKET'") val mode: String = "PAKET",
    @ColumnInfo(defaultValue = "0") val accumulatedPausedMillis: Long = 0L,
    @ColumnInfo(defaultValue = "0") val pausedAtEpoch: Long = 0L
) {
    fun remainingMs(nowEpoch: Long = System.currentTimeMillis()): Long = when {
        mode == "OPEN" && status == "PAUSED" -> 0L
        mode == "OPEN" -> 0L
        status == "RUNNING" -> (endAtEpoch - nowEpoch).coerceAtLeast(0L)
        status == "PAUSED" -> pausedRemainingMs.coerceAtLeast(0L)
        else -> 0L
    }

    fun elapsedMs(nowEpoch: Long = System.currentTimeMillis()): Long {
        val stopAt = if (status == "PAUSED" && pausedAtEpoch > 0L) pausedAtEpoch else nowEpoch
        return (stopAt - startedAtEpoch - accumulatedPausedMillis).coerceAtLeast(0L)
    }
}
