package com.elvano.tvclient.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionRepositoryBillingLifecycleTest {
    private class MemoryDao : SessionDao {
        private val rows = mutableMapOf<Int, SessionEntity>()
        override suspend fun get(unitId: Int): SessionEntity? = rows[unitId]
        override suspend fun getAll(): List<SessionEntity> = rows.values.toList()
        override suspend fun upsert(session: SessionEntity) { rows[session.unitId] = session }
    }

    @Test fun packageSessionSurvivesRepositoryRecreationAndSupportsBillingMutations() = runBlocking {
        val dao = MemoryDao()
        val repository = SessionRepository(dao)
        val started = repository.start(1, "Player", 3_600L, "PAKET", requestedSessionId = "billing-regression")
        assertEquals("RUNNING", started.status)
        assertEquals(3_600_000L, started.totalDurationMs)

        val extended = repository.adjust(1, 600L)!!
        assertEquals("RUNNING", extended.status)
        assertEquals(4_200_000L, extended.totalDurationMs)
        assertEquals(started.endAtEpoch + 600_000L, extended.endAtEpoch)

        val recreatedRepository = SessionRepository(dao)
        val restored = recreatedRepository.current(1)!!
        assertEquals(started.sessionId, restored.sessionId)
        assertEquals(extended.revision, restored.revision)
        assertTrue(restored.remainingMs() > 0L)

        val paused = recreatedRepository.pause(1)!!
        assertEquals("PAUSED", paused.status)
        val pausedRemaining = paused.pausedRemainingMs
        assertTrue(pausedRemaining > 0L)

        val resumed = recreatedRepository.resume(1)!!
        assertEquals("RUNNING", resumed.status)
        assertTrue(resumed.endAtEpoch >= System.currentTimeMillis() + pausedRemaining - 100L)

        val reduced = recreatedRepository.adjust(1, -300L)!!
        assertEquals("RUNNING", reduced.status)
        assertEquals(3_900_000L, reduced.totalDurationMs)

        val stopped = recreatedRepository.stop(1)!!
        assertEquals("IDLE", stopped.status)
        assertEquals("IDLE", recreatedRepository.current(1)!!.status)
    }

    @Test fun openSessionPauseResumeKeepsElapsedBillingContinuous() = runBlocking {
        val dao = MemoryDao()
        val repository = SessionRepository(dao)
        val started = repository.start(2, "Open Player", 0L, "OPEN")
        assertEquals("RUNNING", started.status)
        assertEquals("OPEN", started.mode)

        val paused = repository.pause(2)!!
        assertEquals("PAUSED", paused.status)
        val elapsedAtPause = paused.pausedRemainingMs
        assertTrue(elapsedAtPause >= 0L)

        val resumed = repository.resume(2)!!
        assertEquals("RUNNING", resumed.status)
        assertEquals("OPEN", resumed.mode)
        assertEquals(0L, resumed.endAtEpoch)
        assertTrue(resumed.accumulatedPausedMillis >= 0L)
        assertNotNull(SessionRepository(dao).current(2))
    }

    @Test fun reduceTimeWhilePausedChangesFrozenRemainderWithoutResumingSession() = runBlocking {
        val dao = MemoryDao()
        val repository = SessionRepository(dao)
        val started = repository.start(6, "Paused Player", 3_600L, "PAKET")
        val paused = repository.pause(6)!!
        val outcome = repository.reduceTime(
            6, started.sessionId, paused.revision, 600L, "paused-reduction"
        )

        assertEquals("SAVED", outcome.status)
        assertEquals("PAUSED", outcome.state!!.status)
        assertEquals(paused.pausedRemainingMs - 600_000L, outcome.state!!.pausedRemainingMs)
        assertEquals(paused.endAtEpoch, outcome.state!!.endAtEpoch)
        assertEquals(paused.totalDurationMs - 600_000L, outcome.state!!.totalDurationMs)
    }

    @Test fun packageTimeAdjustmentCannotExpireOpenBillingSession() = runBlocking {
        val dao = MemoryDao()
        val repository = SessionRepository(dao)
        val started = repository.start(5, "Open Player", 0L, "OPEN")

        val afterAdd = repository.adjust(5, 1_800L)!!
        val afterSubtract = repository.adjust(5, -1_800L)!!

        assertEquals("RUNNING", afterAdd.status)
        assertEquals("RUNNING", afterSubtract.status)
        assertEquals("OPEN", afterSubtract.mode)
        assertEquals(started.endAtEpoch, afterSubtract.endAtEpoch)
        assertEquals(started.revision, afterSubtract.revision)
    }

    @Test fun expiredPackageIsNormalizedToTerminalStateWhenRestored() = runBlocking {
        val dao = MemoryDao()
        val repository = SessionRepository(dao)
        val expiredStart = System.currentTimeMillis() - 120_000L
        repository.start(3, "Expired Player", 60L, "PAKET", requestedStartTimeMillis = expiredStart)

        val restored = SessionRepository(dao).current(3)!!
        assertEquals("EXPIRED", restored.status)
        assertEquals("EXPIRED", dao.get(3)!!.status)
    }

    @Test fun stopPersistsTerminalTombstoneCallback() = runBlocking {
        val dao = MemoryDao()
        val tombstones = mutableListOf<String>()
        val repository = SessionRepository(dao, onTerminalSession = { tombstones.add(it) })
        val started = repository.start(4, "Player", 1_800L)
        repository.stop(4)

        assertEquals(listOf(started.sessionId), tombstones)
    }
}
