package com.elvano.tvclient.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

/**
 * TV-local source of truth. Every mutation is serialized and persisted before
 * the caller updates the UI or acknowledges a command.
 */
class SessionRepository(private val dao: SessionDao) {
    private val mutex = Mutex()

    suspend fun current(unitId: Int): SessionEntity? = mutex.withLock {
        normalizeExpired(dao.get(unitId))
    }

    suspend fun all(): List<SessionEntity> = mutex.withLock {
        val normalized = mutableListOf<SessionEntity>()
        for (session in dao.getAll()) {
            normalizeExpired(session)?.let { normalized.add(it) }
        }
        normalized
    }

    suspend fun start(
        unitId: Int,
        customerName: String,
        durationSeconds: Long
    ): SessionEntity = mutex.withLock {
        val now = System.currentTimeMillis()
        val durationMs = durationSeconds.coerceAtLeast(0L).coerceAtMost(MAX_SESSION_SECONDS) * 1000L
        val state = SessionEntity(
            unitId = unitId,
            sessionId = UUID.randomUUID().toString(),
            customerName = customerName.ifBlank { "Player" },
            status = if (durationMs > 0L) "RUNNING" else "EXPIRED",
            startedAtEpoch = now,
            endAtEpoch = now + durationMs,
            pausedRemainingMs = 0L,
            totalDurationMs = durationMs,
            updatedAtEpoch = now,
            revision = (dao.get(unitId)?.revision ?: 0L) + 1L
        )
        dao.upsert(state)
        state
    }

    suspend fun pause(unitId: Int): SessionEntity? = mutex.withLock {
        val old = normalizeExpired(dao.get(unitId)) ?: return@withLock null
        if (old.status != "RUNNING") return@withLock old
        val now = System.currentTimeMillis()
        val remaining = (old.endAtEpoch - now).coerceAtLeast(0L)
        old.copy(
            status = if (remaining == 0L) "EXPIRED" else "PAUSED",
            pausedRemainingMs = remaining,
            updatedAtEpoch = now,
            revision = old.revision + 1L
        ).also { dao.upsert(it) }
    }

    suspend fun resume(unitId: Int): SessionEntity? = mutex.withLock {
        val old = normalizeExpired(dao.get(unitId)) ?: return@withLock null
        if (old.status != "PAUSED" || old.pausedRemainingMs <= 0L) return@withLock old
        val now = System.currentTimeMillis()
        old.copy(
            status = "RUNNING",
            endAtEpoch = now + old.pausedRemainingMs,
            pausedRemainingMs = 0L,
            updatedAtEpoch = now,
            revision = old.revision + 1L
        ).also { dao.upsert(it) }
    }

    suspend fun adjust(unitId: Int, deltaSeconds: Long): SessionEntity? = mutex.withLock {
        val old = normalizeExpired(dao.get(unitId)) ?: return@withLock null
        if (old.status != "RUNNING" && old.status != "PAUSED") return@withLock old
        val deltaMs = deltaSeconds.coerceIn(-MAX_SESSION_SECONDS, MAX_SESSION_SECONDS) * 1000L
        val now = System.currentTimeMillis()
        val updated = if (old.status == "RUNNING") {
            val newEnd = (old.endAtEpoch + deltaMs).coerceAtLeast(now)
            val newRemaining = (newEnd - now).coerceAtLeast(0L)
            old.copy(
                status = if (newRemaining == 0L) "EXPIRED" else "RUNNING",
                endAtEpoch = newEnd,
                totalDurationMs = (old.totalDurationMs + deltaMs).coerceAtLeast(0L),
                updatedAtEpoch = now,
                revision = old.revision + 1L
            )
        } else {
            val newRemaining = (old.pausedRemainingMs + deltaMs).coerceAtLeast(0L)
            old.copy(
                status = if (newRemaining == 0L) "EXPIRED" else "PAUSED",
                pausedRemainingMs = newRemaining,
                totalDurationMs = (old.totalDurationMs + deltaMs).coerceAtLeast(0L),
                updatedAtEpoch = now,
                revision = old.revision + 1L
            )
        }
        dao.upsert(updated)
        updated
    }

    suspend fun stop(unitId: Int): SessionEntity? = mutex.withLock {
        val old = dao.get(unitId) ?: return@withLock null
        val now = System.currentTimeMillis()
        old.copy(
            status = "IDLE",
            endAtEpoch = now,
            pausedRemainingMs = 0L,
            updatedAtEpoch = now,
            revision = old.revision + 1L
        ).also { dao.upsert(it) }
    }

    private suspend fun normalizeExpired(state: SessionEntity?): SessionEntity? {
        if (state == null || state.status != "RUNNING" ||
            System.currentTimeMillis() < state.endAtEpoch) return state
        val expired = state.copy(
            status = "EXPIRED",
            pausedRemainingMs = 0L,
            updatedAtEpoch = System.currentTimeMillis(),
            revision = state.revision + 1L
        )
        dao.upsert(expired)
        return expired
    }

    companion object {
        private const val MAX_SESSION_SECONDS = 7L * 24L * 60L * 60L
    }
}
