package com.elvano.tvclient.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionRepositoryReduceTimeTest {
    private class MemoryDao : SessionDao {
        private val rows = mutableMapOf<Int, SessionEntity>()
        override suspend fun get(unitId: Int): SessionEntity? = rows[unitId]
        override suspend fun getAll(): List<SessionEntity> = rows.values.toList()
        override suspend fun upsert(session: SessionEntity) { rows[session.unitId] = session }
    }

    @Test fun normalReductionMovesDeadlineEarlierAndIncrementsVersion() = runBlocking {
        val dao = MemoryDao()
        val repository = SessionRepository(dao)
        val started = repository.start(1, "Player", 3600L, "PAKET")
        val result = repository.reduceTime(1, started.sessionId, started.revision, 900L, "req-normal")
        assertEquals("SAVED", result.status)
        assertNotNull(result.state)
        assertEquals(started.endAtEpoch - 900_000L, result.state!!.endAtEpoch)
        assertEquals(started.revision + 1L, result.state!!.revision)
    }

    @Test fun positiveRemainderUnderOneMinuteIsRejectedWithoutMutation() = runBlocking {
        val dao = MemoryDao()
        val repository = SessionRepository(dao)
        val started = repository.start(1, "Player", 900L, "PAKET")
        val result = repository.reduceTime(1, started.sessionId, started.revision, 841L, "req-short")
        assertEquals("INSUFFICIENT_TIME", result.status)
        assertEquals(started.revision, dao.get(1)!!.revision)
    }

    @Test fun delayedRequestThatPassesDeadlineTransitionsToTimeUp() = runBlocking {
        val dao = MemoryDao()
        val repository = SessionRepository(dao)
        val startedAt = System.currentTimeMillis() - 120_000L
        val started = repository.start(1, "Player", 60L, "PAKET", startedAt)
        val result = repository.reduceTime(1, started.sessionId, started.revision, 1L, "req-expired")
        assertEquals("TIME_UP", result.status)
        assertEquals("EXPIRED", result.state!!.status)
    }

    @Test fun duplicateRequestIdDoesNotApplyReductionTwice() = runBlocking {
        val dao = MemoryDao()
        val repository = SessionRepository(dao)
        val started = repository.start(1, "Player", 3600L, "PAKET")
        val first = repository.reduceTime(1, started.sessionId, started.revision, 900L, "req-duplicate")
        val afterFirst = dao.get(1)!!
        val second = repository.reduceTime(1, started.sessionId, started.revision, 900L, "req-duplicate")
        assertEquals("SAVED", first.status)
        assertEquals("DUPLICATE_REQUEST", second.status)
        assertEquals(afterFirst.revision, dao.get(1)!!.revision)
        assertTrue(dao.get(1)!!.endAtEpoch == afterFirst.endAtEpoch)
    }

    @Test fun staleSessionAndVersionAreRejected() = runBlocking {
        val dao = MemoryDao()
        val repository = SessionRepository(dao)
        val started = repository.start(1, "Player", 3600L, "PAKET")
        assertEquals("STALE_SESSION_ID",
            repository.reduceTime(1, "other-session", started.revision, 60L, "req-stale-session").status)
        assertEquals("STALE_VERSION",
            repository.reduceTime(1, started.sessionId, started.revision + 2L, 60L, "req-stale-version").status)
    }
}
