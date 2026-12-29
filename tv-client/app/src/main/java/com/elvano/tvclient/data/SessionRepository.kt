package com.elvano.tvclient.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

data class ReduceTimeOutcome(val status: String, val state: SessionEntity? = null)

/**
 * TV-local source of truth. Every mutation is serialized and persisted before
 * the caller updates the UI or acknowledges a command.
 */
class SessionRepository(
    private val dao: SessionDao,
    private val terminalTombstones: () -> Set<String> = { emptySet() },
    private val onTerminalSession: (String) -> Unit = {}
) {
    // Preserve an Admin-created UUID when supplied; legacy Admin builds omit it and
    // continue to receive a TV-generated UUID for backward compatibility.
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
        durationSeconds: Long,
        mode: String = "PAKET",
        requestedStartTimeMillis: Long = 0L,
        requestedSessionId: String = ""
    ): SessionEntity = mutex.withLock {
        val now = System.currentTimeMillis()
        val normalizedMode = if (mode.equals("OPEN", true)) "OPEN" else "PAKET"
        val startedAt = requestedStartTimeMillis.takeIf { it > 0L } ?: now
        val durationMs = if (normalizedMode == "OPEN") 0L else durationSeconds.coerceAtLeast(0L).coerceAtMost(MAX_SESSION_SECONDS) * 1000L
        val previous = dao.get(unitId)
        val nextRevision = (previous?.revision ?: 0L) + 1L
        val nextSessionId = requestedSessionId.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        val candidate = SnapshotState(
            sessionId = nextSessionId,
            unitId = "U$unitId",
            mode = normalizedMode,
            status = if (normalizedMode == "OPEN" || durationMs > 0L) "RUNNING" else "TIME_UP",
            startTimeMillis = startedAt,
            endTimeMillis = if (normalizedMode == "OPEN") null else startedAt + durationMs,
            version = nextRevision,
            tvNowMillis = maxOf(now, startedAt),
            remainingMillis = durationMs,
            customerName = customerName.ifBlank { "Player" }
        )
        val previousSnapshot = previous?.let {
            SnapshotState(
                sessionId = it.sessionId,
                unitId = "U$unitId",
                mode = it.mode,
                status = it.status,
                startTimeMillis = it.startedAtEpoch,
                endTimeMillis = it.endAtEpoch.takeIf { end -> end > 0L },
                version = it.revision,
                updatedAtMillis = it.updatedAtEpoch,
                tvNowMillis = now,
                remainingMillis = it.remainingMs(now),
                accumulatedPausedMillis = it.accumulatedPausedMillis,
                pausedAtMillis = it.pausedAtEpoch.takeIf { paused -> paused > 0L },
                customerName = it.customerName
            )
        }
        val guardDecision = SnapshotGuard.evaluate(candidate, previousSnapshot, terminalTombstones())
        check(guardDecision in setOf(SnapshotDecision.ACCEPT, SnapshotDecision.CLAMP_TO_TIME_UP)) {
            "TV rejected incoming START snapshot: $guardDecision"
        }
        val state = SessionEntity(
            unitId = unitId,
            sessionId = nextSessionId,
            customerName = customerName.ifBlank { "Player" },
            status = if (normalizedMode == "OPEN" || durationMs > 0L) "RUNNING" else "EXPIRED",
            startedAtEpoch = startedAt,
            endAtEpoch = if (normalizedMode == "OPEN") 0L else startedAt + durationMs,
            pausedRemainingMs = 0L,
            totalDurationMs = durationMs,
            updatedAtEpoch = now,
            revision = nextRevision,
            mode = normalizedMode,
            accumulatedPausedMillis = 0L,
            pausedAtEpoch = 0L
        )
        dao.upsert(state)
        state
    }

    suspend fun pause(unitId: Int): SessionEntity? = mutex.withLock {
        val old = normalizeExpired(dao.get(unitId)) ?: return@withLock null
        if (old.status != "RUNNING") return@withLock old
        val now = System.currentTimeMillis()
        val remaining = if (old.mode == "OPEN") old.elapsedMs(now) else (old.endAtEpoch - now).coerceAtLeast(0L)
        old.copy(
            status = if (old.mode == "OPEN" || remaining > 0L) "PAUSED" else "EXPIRED",
            pausedRemainingMs = remaining,
            pausedAtEpoch = if (old.mode == "OPEN") now else 0L,
            updatedAtEpoch = now,
            revision = old.revision + 1L
        ).also { dao.upsert(it) }
    }

    suspend fun resume(unitId: Int): SessionEntity? = mutex.withLock {
        val old = normalizeExpired(dao.get(unitId)) ?: return@withLock null
        if (old.status != "PAUSED") return@withLock old
        if (old.mode != "OPEN" && old.pausedRemainingMs <= 0L) return@withLock old
        val now = System.currentTimeMillis()
        old.copy(
            status = "RUNNING",
            endAtEpoch = if (old.mode == "OPEN") 0L else now + old.pausedRemainingMs,
            accumulatedPausedMillis = old.accumulatedPausedMillis + if (old.mode == "OPEN" && old.pausedAtEpoch > 0L) (now - old.pausedAtEpoch).coerceAtLeast(0L) else 0L,
            pausedAtEpoch = 0L,
            pausedRemainingMs = 0L,
            updatedAtEpoch = now,
            revision = old.revision + 1L
        ).also { dao.upsert(it) }
    }

    suspend fun adjust(unitId: Int, deltaSeconds: Long): SessionEntity? = mutex.withLock {
        val old = normalizeExpired(dao.get(unitId)) ?: return@withLock null
        if (old.status != "RUNNING" && old.status != "PAUSED") return@withLock old
        // OPEN sessions are elapsed-time billing without a deadline. Applying a package
        // time delta to endAtEpoch=0 would clamp the deadline to "now" and expire the session.
        if (old.mode.equals("OPEN", true)) return@withLock old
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

    suspend fun reduceTime(unitId: Int, sessionId: String, baseVersion: Long, removedSeconds: Long, requestId: String): ReduceTimeOutcome = mutex.withLock {
        if (requestId.isBlank()) return@withLock ReduceTimeOutcome("INVALID_REQUEST")
        if (requestId in processedReduceRequests) return@withLock ReduceTimeOutcome("DUPLICATE_REQUEST", dao.get(unitId))
        // Read the persisted row without normalizeExpired: if network latency carried the
        // deadline past zero, REDUCE_TIME must persist TIME_UP rather than return stale.
        val old = dao.get(unitId) ?: return@withLock ReduceTimeOutcome("NO_ACTIVE_SESSION")
        if (old.sessionId != sessionId) return@withLock ReduceTimeOutcome("STALE_SESSION_ID", old)
        if (old.revision != baseVersion) return@withLock ReduceTimeOutcome("STALE_VERSION", old)
        if (!old.mode.equals("PAKET", true) || old.status !in setOf("RUNNING", "PAUSED")) {
            return@withLock ReduceTimeOutcome("INVALID_STATE", old)
        }
        val removeMs = removedSeconds.coerceAtLeast(0L).coerceAtMost(MAX_SESSION_SECONDS) * 1000L
        if (removeMs <= 0L) return@withLock ReduceTimeOutcome("INVALID_DURATION", old)
        val now = System.currentTimeMillis()
        val remaining = if (old.status == "PAUSED") old.pausedRemainingMs else (old.endAtEpoch - now).coerceAtLeast(0L)
        val newRemaining = remaining - removeMs
        if (newRemaining <= 0L) {
            val expired = old.copy(status = "EXPIRED", endAtEpoch = now, pausedRemainingMs = 0L,
                totalDurationMs = (old.totalDurationMs - removeMs).coerceAtLeast(0L),
                updatedAtEpoch = now, revision = old.revision + 1L)
            dao.upsert(expired)
            processedReduceRequests.add(requestId)
            return@withLock ReduceTimeOutcome("TIME_UP", expired)
        }
        if (!ReduceTimeRules.canReduce(remaining, removeMs)) {
            return@withLock ReduceTimeOutcome("INSUFFICIENT_TIME", old)
        }
        val updated = old.copy(
            endAtEpoch = if (old.status == "RUNNING") old.endAtEpoch - removeMs else old.endAtEpoch,
            pausedRemainingMs = if (old.status == "PAUSED") newRemaining else old.pausedRemainingMs,
            totalDurationMs = (old.totalDurationMs - removeMs).coerceAtLeast(0L),
            updatedAtEpoch = now,
            revision = old.revision + 1L
        )
        dao.upsert(updated)
        processedReduceRequests.add(requestId)
        ReduceTimeOutcome("SAVED", updated)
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
        ).also {
            dao.upsert(it)
            onTerminalSession(old.sessionId)
        }
    }

    private suspend fun normalizeExpired(state: SessionEntity?): SessionEntity? {
        if (state == null || state.mode == "OPEN" || state.status != "RUNNING" ||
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

    private val processedReduceRequests = mutableSetOf<String>()

    companion object {
        private const val MIN_REMAINING_AFTER_REDUCTION_MS = 60_000L
        private const val MAX_SESSION_SECONDS = 7L * 24L * 60L * 60L
    }
}
