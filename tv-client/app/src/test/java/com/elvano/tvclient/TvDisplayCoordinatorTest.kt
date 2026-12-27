package com.elvano.tvclient

import org.junit.Assert.assertEquals
import org.junit.Test

class TvDisplayCoordinatorTest {
    @Test fun configOwnsDisplayForEverySessionCommandState() {
        listOf("IDLE", "RUNNING", "PAUSED", "EXPIRED").forEach { state ->
            assertEquals(TvDisplayCoordinator.Surface.NONE,
                TvDisplayCoordinator.resolve(state, clientInForeground = true, configSuppressed = false))
        }
    }

    @Test fun standbyHudAndTimeUpAreMutuallyExclusive() {
        assertEquals(TvDisplayCoordinator.Surface.STANDBY, TvDisplayCoordinator.resolve("IDLE", false, false))
        assertEquals(TvDisplayCoordinator.Surface.HUD, TvDisplayCoordinator.resolve("RUNNING", false, false))
        assertEquals(TvDisplayCoordinator.Surface.HUD, TvDisplayCoordinator.resolve("PAUSED", false, false))
        assertEquals(TvDisplayCoordinator.Surface.TIME_UP, TvDisplayCoordinator.resolve("EXPIRED", false, false))
    }

    @Test fun explicitSuppressionWinsOverWebSocketState() {
        assertEquals(TvDisplayCoordinator.Surface.NONE, TvDisplayCoordinator.resolve("RUNNING", false, true))
        assertEquals(TvDisplayCoordinator.Surface.NONE, TvDisplayCoordinator.resolve("EXPIRED", false, true))
    }
}
