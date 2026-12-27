package com.elvano.tvclient.data

/** Pure guardrails shared by the TV repository and JVM unit tests. */
object ReduceTimeRules {
    fun canReduce(remainingMillis: Long, removedMillis: Long): Boolean =
        removedMillis > 0L && remainingMillis - removedMillis >= 60_000L

    fun resultAfterReduction(remainingMillis: Long, removedMillis: Long): String = when {
        removedMillis <= 0L -> "INVALID_DURATION"
        remainingMillis - removedMillis <= 0L -> "TIME_UP"
        remainingMillis - removedMillis < 60_000L -> "INSUFFICIENT_TIME"
        else -> "SAVED"
    }

    fun nonNegativeCost(value: Long): Long = value.coerceAtLeast(0L)

    fun isDuplicateRequest(requestId: String, processedIds: Set<String>): Boolean =
        requestId.isBlank() || requestId in processedIds

    fun blinkIntervalMillis(remainingMillis: Long): Long = when {
        remainingMillis <= 0L -> 0L
        remainingMillis <= 60_000L -> 500L
        remainingMillis <= 300_000L -> 1_000L
        else -> 0L
    }
}
