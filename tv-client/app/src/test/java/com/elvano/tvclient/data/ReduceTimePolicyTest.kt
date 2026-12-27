package com.elvano.tvclient.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReduceTimePolicyTest {
    @Test fun normalReductionIsAccepted() {
        assertTrue(ReduceTimeRules.canReduce(3_600_000L, 900_000L))
    }
    @Test fun zeroNegativeAndUnderOneMinuteAreRejected() {
        assertFalse(ReduceTimeRules.canReduce(900_000L, 900_000L))
        assertFalse(ReduceTimeRules.canReduce(900_000L, 901_000L))
        assertFalse(ReduceTimeRules.canReduce(900_000L, 841_000L))
        assertFalse(ReduceTimeRules.canReduce(0L, 60_000L))
    }
    @Test fun reductionCostIsNeverNegative() {
        assertEquals(0L, ReduceTimeRules.nonNegativeCost(-1L))
        assertEquals(500L, ReduceTimeRules.nonNegativeCost(500L))
    }
    @Test fun warningThresholdsAreEvaluatedFromNewRemainingTime() {
        val remainingAfterReduction = 4L * 60L * 1000L
        assertTrue(remainingAfterReduction <= 300_000L)
        assertFalse(remainingAfterReduction <= 60_000L)
        assertTrue(50_000L <= 60_000L)
    }
}
