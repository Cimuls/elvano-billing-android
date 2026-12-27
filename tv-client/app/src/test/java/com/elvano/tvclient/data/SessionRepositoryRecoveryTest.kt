package com.elvano.tvclient.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * Simulates the TV service/process being recreated while Room remains on disk.
 * The same DAO instance represents the persisted Room rows across repository instances.
 */
class SessionRepositoryRecoveryTest {
    private class PersistentFakeSessionDao : SessionDao {
        private val rows = linkedMapOf<Int, SessionEntity>()

        override suspend fun get(unitId: Int): SessionEntity? = rows[unitId]
        override suspend fun getAll(): List<SessionEntity> = rows.values.toList()
        override suspend fun upsert(session: SessionEntity) {
            rows[session.unitId] = session
        }
    }

    @Test
    fun runningSessionIsRestoredAfterRepositoryRecreation() = runBlocking {
        val persistedRoom = PersistentFakeSessionDao()
        val firstProcess = SessionRepository(persistedRoom)
        val started = firstProcess.start(
            unitId = 1,
            customerName = "Recovery Test",
            durationSeconds = 3_600L,
            mode = "PAKET",
            requestedSessionId = "recovery-session-1"
        )

        // A new repository instance models process death + Android service restart.
        val restartedProcess = SessionRepository(persistedRoom)
        val restored = restartedProcess.current(1)

        assertNotNull(restored)
        assertEquals(started.sessionId, restored?.sessionId)
        assertEquals("RUNNING", restored?.status)
        assertEquals(started.revision, restored?.revision)
    }

    @Test
    fun pausedSessionAndRemainingTimeSurviveRepositoryRecreation() = runBlocking {
        val persistedRoom = PersistentFakeSessionDao()
        val firstProcess = SessionRepository(persistedRoom)
        firstProcess.start(
            unitId = 2,
            customerName = "Paused Recovery",
            durationSeconds = 1_800L,
            mode = "PAKET",
            requestedSessionId = "recovery-session-2"
        )
        val paused = firstProcess.pause(2)
        assertNotNull(paused)

        val restartedProcess = SessionRepository(persistedRoom)
        val restored = restartedProcess.current(2)

        assertNotNull(restored)
        assertEquals("PAUSED", restored?.status)
        assertEquals(paused?.pausedRemainingMs, restored?.pausedRemainingMs)
        assertEquals(paused?.revision, restored?.revision)
    }
}
