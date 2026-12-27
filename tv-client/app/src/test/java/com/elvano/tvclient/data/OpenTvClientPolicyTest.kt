package com.elvano.tvclient.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenTvClientPolicyTest {
    @Test fun mainAndConfigTargetsAreNormalized() {
        assertEquals("MAIN", OpenTvClientPolicy.normalizeTarget("MAIN"))
        assertEquals("CONFIG", OpenTvClientPolicy.normalizeTarget("config"))
        assertEquals("MAIN", OpenTvClientPolicy.normalizeTarget("unknown"))
        assertEquals("MAIN", OpenTvClientPolicy.normalizeTarget(null))
    }

    @Test fun requestIdsAreDeduplicated() {
        assertTrue(OpenTvClientPolicy.isDuplicate("request-1", setOf("request-1")))
        assertFalse(OpenTvClientPolicy.isDuplicate("request-2", setOf("request-1")))
        assertFalse(OpenTvClientPolicy.isDuplicate("", setOf("")))
    }

    @Test fun launchFailuresDistinguishBackgroundRestrictionFromOtherFailure() {
        assertEquals("BG_LAUNCH_BLOCKED", OpenTvClientPolicy.launchFailureCode(false, false))
        assertEquals("BG_LAUNCH_BLOCKED", OpenTvClientPolicy.launchFailureCode(true, true))
        assertEquals("LAUNCH_FAILED", OpenTvClientPolicy.launchFailureCode(true, false))
    }
}
