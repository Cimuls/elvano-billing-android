package com.elvano.admin

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenTvClientRequestPolicyTest {
    @Test fun offlineUnitCannotReceiveOpenCommand() {
        assertFalse(OpenTvClientRequestPolicy.canSend(false, false, 5000L))
    }

    @Test fun pendingOrRapidDuplicateTapIsRejected() {
        assertFalse(OpenTvClientRequestPolicy.canSend(true, true, 5000L))
        assertFalse(OpenTvClientRequestPolicy.canSend(true, false, 200L))
    }

    @Test fun onlineDebouncedUnitCanReceiveOpenCommand() {
        assertTrue(OpenTvClientRequestPolicy.canSend(true, false, 1500L))
    }
}
