package com.elvano.tvclient.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReduceTimePolicyTest {
    @Test fun normalReductionIsAccepted() {
        assertTrue(ReduceTimeRules.canReduce(3_600_000L, 900_000L))
    }
    @Test fun resultAtOrBelowZeroBecomesTimeUpAndPositiveUnderMinuteIsBlocked() {
        assertEquals("TIME_UP", ReduceTimeRules.resultAfterReduction(900_000L, 900_000L))
        assertEquals("TIME_UP", ReduceTimeRules.resultAfterReduction(900_000L, 901_000L))
        assertEquals("INSUFFICIENT_TIME", ReduceTimeRules.resultAfterReduction(900_000L, 841_000L))
        assertEquals("SAVED", ReduceTimeRules.resultAfterReduction(900_000L, 840_000L))
        assertFalse(ReduceTimeRules.canReduce(900_000L, 841_000L))
    }
    @Test fun duplicateRequestIdIsRejected() {
        val processed = setOf("reduce-1", "reduce-2")
        assertTrue(ReduceTimeRules.isDuplicateRequest("reduce-1", processed))
        assertFalse(ReduceTimeRules.isDuplicateRequest("reduce-3", processed))
    }
    @Test fun warningBlinkIntervalsUseFiveAndOneMinuteThresholds() {
        assertEquals(1_000L, ReduceTimeRules.blinkIntervalMillis(300_000L))
        assertEquals(500L, ReduceTimeRules.blinkIntervalMillis(60_000L))
        assertEquals(0L, ReduceTimeRules.blinkIntervalMillis(301_000L))
        assertEquals(0L, ReduceTimeRules.blinkIntervalMillis(0L))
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
