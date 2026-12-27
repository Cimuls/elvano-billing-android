package com.elvano.tvclient

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimeUpLaunchPolicyTest {
    @Test fun launchesTerminalActivityInItsOwnTaskAndReusesExistingInstance() {
        assertTrue((TimeUpLaunchPolicy.FLAGS and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
        assertTrue((TimeUpLaunchPolicy.FLAGS and Intent.FLAG_ACTIVITY_SINGLE_TOP) != 0)
        assertTrue((TimeUpLaunchPolicy.FLAGS and Intent.FLAG_ACTIVITY_CLEAR_TOP) != 0)
    }

    @Test fun unitIdIsBoundedForSafeRendering() {
        assertEquals(1, TimeUpLaunchPolicy.normalizeUnitId(-1))
        assertEquals(6, TimeUpLaunchPolicy.normalizeUnitId(99))
        assertEquals(3, TimeUpLaunchPolicy.normalizeUnitId(3))
    }
}
