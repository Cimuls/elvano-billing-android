package com.elvano.tvclient.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SnapshotGuardTest {
    private fun snapshot(
        id: String = "session-A", version: Long = 1L, status: String = "ACTIVE",
        start: Long = 1_000L, end: Long? = 3_601_000L, now: Long = 2_000L,
        name: String = "Player"
    ) = SnapshotState(id, "U1", "PAKET", status, start, end, version,
        tvNowMillis = now, remainingMillis = ((end ?: now) - now).coerceAtLeast(0L), customerName = name)

    @Test fun identicalSnapshotIsNoop() {
        val value = snapshot()
        assertEquals(SnapshotDecision.ACCEPT_NOOP_DUPLICATE, SnapshotGuard.evaluate(value, value, emptySet()))
    }

    @Test fun lowerVersionForSameSessionIsRejected() {
        assertEquals(SnapshotDecision.REJECT_STALE_VERSION,
            SnapshotGuard.evaluate(snapshot(version = 2), snapshot(version = 3), emptySet()))
    }

    @Test fun equalVersionUsesDeterministicTieBreak() {
        assertEquals(SnapshotDecision.REJECT_TIE_LOST,
            SnapshotGuard.evaluate(snapshot(name = "A"), snapshot(name = "Z"), emptySet()))
    }

    @Test fun olderDifferentSessionCannotReplaceNewerUnitRevision() {
        assertEquals(SnapshotDecision.REJECT_UNIT_SUPERSEDED,
            SnapshotGuard.evaluate(snapshot(id = "old", version = 4),
                snapshot(id = "new", version = 5), emptySet()))
    }

    @Test fun terminalTombstoneAlwaysRejects() {
        assertEquals(SnapshotDecision.REJECT_TERMINAL_TOMBSTONE,
            SnapshotGuard.evaluate(snapshot(), null, setOf("session-A")))
    }

    @Test fun elapsedPackageIsClampedToTimeUp() {
        val now = 10_000_000L
        assertEquals(SnapshotDecision.CLAMP_TO_TIME_UP,
            SnapshotGuard.evaluate(snapshot(start = now - 7_200_000L, end = now - 1_000L, now = now),
                null, emptySet(), trustedNowMillis = now))
    }

    @Test fun oldUnmatchedNonTerminalIsQuarantined() {
        val start = 1_000_000L
        val now = start + SnapshotGuard.DEFAULT_ORPHAN_TTL_MILLIS + 1L
        assertEquals(SnapshotDecision.QUARANTINE_EXPIRED_ORPHAN,
            SnapshotGuard.evaluate(snapshot(start = start, end = start + 100_000_000L, now = now),
                null, emptySet(), trustedNowMillis = now))
    }

    @Test fun currentLongRunningSessionIsNotAnOrphan() {
        val start = 1_000_000L
        val now = start + SnapshotGuard.DEFAULT_ORPHAN_TTL_MILLIS + 1L
        val value = snapshot(start = start, end = start + 100_000_000L, now = now)
        assertEquals(SnapshotDecision.ACCEPT_NOOP_DUPLICATE,
            SnapshotGuard.evaluate(value, value, emptySet()))
    }

    @Test fun pausedPackageDoesNotExpireFromItsOriginalEndTimestamp() {
        val now = 10_000_000L
        val paused = snapshot(status = "PAUSED", start = now - 7_200_000L, end = now - 1_000L, now = now)
        assertEquals(SnapshotDecision.ACCEPT,
            SnapshotGuard.evaluate(paused, null, emptySet(), trustedNowMillis = now))
    }

    @Test fun tvWallClockAloneDoesNotTriggerExpiryOrOrphanRejection() {
        val now = 10_000_000L
        val expired = snapshot(start = now - 7_200_000L, end = now - 1_000L, now = now)
        assertEquals(SnapshotDecision.ACCEPT, SnapshotGuard.evaluate(expired, null, emptySet()))
    }

    @Test fun tvClockDriftDisablesWallClockExpiryInference() {
        val now = 10_000_000L
        val drifted = snapshot(start = now - 7_200_000L, end = now - 1_000L, now = now + 86_400_000L)
        assertEquals(SnapshotDecision.ACCEPT,
            SnapshotGuard.evaluate(drifted, null, emptySet(), trustedNowMillis = now))
    }

    @Test fun updatedAtCannotOverrideLowerRevision() {
        val incoming = snapshot(version = 2).copy(updatedAtMillis = Long.MAX_VALUE)
        val current = snapshot(version = 3).copy(updatedAtMillis = 1L)
        assertEquals(SnapshotDecision.REJECT_STALE_VERSION,
            SnapshotGuard.evaluate(incoming, current, emptySet()))
    }

    @Test fun updatedAtDifferenceDoesNotRestartIdenticalVersion() {
        val incoming = snapshot(version = 4).copy(updatedAtMillis = 999_999L)
        val current = snapshot(version = 4).copy(updatedAtMillis = 1L)
        assertEquals(SnapshotDecision.ACCEPT_NOOP_DUPLICATE,
            SnapshotGuard.evaluate(incoming, current, emptySet()))
    }

    @Test fun higherVersionCanMoveDeadlineEarlierForSameSession() {
        val current = snapshot(version = 7, end = 3_601_000L)
        val reduced = snapshot(version = 8, end = 2_701_000L)
        assertEquals(SnapshotDecision.ACCEPT, SnapshotGuard.evaluate(reduced, current, emptySet()))
    }

    @Test fun negativeVersionIsInvalid() {
        assertEquals(SnapshotDecision.REJECT_INVALID_PAYLOAD,
            SnapshotGuard.evaluate(snapshot(version = -1L), null, emptySet()))
    }
}
