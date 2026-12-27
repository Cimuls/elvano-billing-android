package com.elvano.tvclient

import org.junit.Assert.assertEquals
import org.junit.Test

class TvDisplayCoordinatorTest {
    private val config = ElvanoTvApplication.TvUiScreen.CONFIG
    private val standby = ElvanoTvApplication.TvUiScreen.STANDBY
    private val timeUp = ElvanoTvApplication.TvUiScreen.TIME_UP
    private val other = ElvanoTvApplication.TvUiScreen.OTHER_IN_APP
    private val background = ElvanoTvApplication.TvUiScreen.NONE_BACKGROUND

    @Test fun configOwnsDisplayForEverySessionCommandState() {
        listOf("IDLE", "RUNNING", "PAUSED", "EXPIRED").forEach { state ->
            assertEquals(TvDisplayCoordinator.Surface.NONE, TvDisplayCoordinator.resolve(state, config, false))
        }
    }

    @Test fun standbyScreenIsVisibleOnlyForIdleState() {
        assertEquals(TvDisplayCoordinator.Surface.STANDBY, TvDisplayCoordinator.resolve("IDLE", standby, false))
        assertEquals(TvDisplayCoordinator.Surface.NONE, TvDisplayCoordinator.resolve("RUNNING", standby, false))
    }

    @Test fun backgroundSessionUsesHudAndNeverStandbyOrTimeUp() {
        assertEquals(TvDisplayCoordinator.Surface.HUD, TvDisplayCoordinator.resolve("RUNNING", background, false))
        assertEquals(TvDisplayCoordinator.Surface.HUD, TvDisplayCoordinator.resolve("PAUSED", background, false))
    }

    @Test fun timeUpScreenWinsAndHudIsNeverShown() {
        assertEquals(TvDisplayCoordinator.Surface.TIME_UP, TvDisplayCoordinator.resolve("EXPIRED", timeUp, false))
        assertEquals(TvDisplayCoordinator.Surface.TIME_UP, TvDisplayCoordinator.resolve("EXPIRED", background, false))
    }

    @Test fun otherInAppScreensAreProtected() {
        assertEquals(TvDisplayCoordinator.Surface.NONE, TvDisplayCoordinator.resolve("RUNNING", other, false))
    }

    @Test fun openingTvClientFromStandbySuppressesStandbySurface() {
        assertEquals(TvDisplayCoordinator.Surface.NONE, TvDisplayCoordinator.resolve("IDLE", other, false))
    }

    @Test fun openingTvClientDuringActiveSessionHidesHudWithoutChangingBackgroundPolicy() {
        assertEquals(TvDisplayCoordinator.Surface.NONE, TvDisplayCoordinator.resolve("RUNNING", config, false))
        assertEquals(TvDisplayCoordinator.Surface.NONE, TvDisplayCoordinator.resolve("PAUSED", other, false))
        assertEquals(TvDisplayCoordinator.Surface.HUD, TvDisplayCoordinator.resolve("RUNNING", background, false))
    }
    @Test fun explicitSuppressionWinsOverWebSocketState() {
        assertEquals(TvDisplayCoordinator.Surface.NONE, TvDisplayCoordinator.resolve("RUNNING", background, true))
        assertEquals(TvDisplayCoordinator.Surface.NONE, TvDisplayCoordinator.resolve("EXPIRED", background, true))
    }
    @Test fun expiredSessionUsesTerminalScreenAcrossStandbyActivityTransition() {
        assertEquals(TvDisplayCoordinator.Surface.TIME_UP,
            TvDisplayCoordinator.resolve("EXPIRED", ElvanoTvApplication.TvUiScreen.NONE_BACKGROUND, false))
        assertEquals(TvDisplayCoordinator.Surface.TIME_UP,
            TvDisplayCoordinator.resolve("EXPIRED", ElvanoTvApplication.TvUiScreen.STANDBY, false))
    }

    @Test fun configurationOwnershipStillSuppressesExpiredScreen() {
        assertEquals(TvDisplayCoordinator.Surface.NONE,
            TvDisplayCoordinator.resolve("EXPIRED", ElvanoTvApplication.TvUiScreen.CONFIG, false))
    }

}
