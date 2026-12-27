package com.elvano.tvclient.data

/** Pure guardrails shared by the TV repository and JVM unit tests. */
object ReduceTimeRules {
    fun canReduce(remainingMillis: Long, removedMillis: Long): Boolean =
        removedMillis > 0L && remainingMillis - removedMillis >= 60_000L

    fun nonNegativeCost(value: Long): Long = value.coerceAtLeast(0L)
}
