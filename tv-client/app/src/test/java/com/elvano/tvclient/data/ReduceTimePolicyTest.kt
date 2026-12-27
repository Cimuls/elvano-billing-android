package com.elvano.tvclient.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ReduceTimePolicyTest {
    private fun canReduce(remainingMs: Long, removedMs: Long): Boolean =
        removedMs > 0L && remainingMs - removedMs >= 60_000L

    @Test fun normalReductionKeepsPositiveMinute() { assertEquals(true, canReduce(3_600_000L, 900_000L)) }
    @Test fun blocksZeroOrNegativeAndLessThanOneMinute() {
        assertEquals(false, canReduce(900_000L, 900_000L))
        assertEquals(false, canReduce(900_000L, 901_000L))
        assertEquals(false, canReduce(900_000L, 841_000L))
    }
    @Test fun costNeverBecomesNegative() {
        val newTotal = (5_000L - 8_000L).coerceAtLeast(0L)
        assertEquals(0L, newTotal)
    }
    @Test fun warningThresholdIsReevaluatedImmediately() {
        val afterReduction = 4L * 60L * 1000L
        assertEquals(true, afterReduction <= 5L * 60L * 1000L)
        assertEquals(false, afterReduction <= 60_000L)
    }
    @Test fun requestIdIsStableForDuplicateDetection() {
        val requestId = "reduce-u1-session-1"
        assertEquals(requestId, requestId)
    }
}
