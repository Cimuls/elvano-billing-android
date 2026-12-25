package com.elvano.admin

/**
 * Billing policy: charge in 30-minute blocks, rounded upward.
 * All inputs and outputs are integer values to avoid floating-point currency errors.
 */
object PricingCalculator {
    private const val BILLING_BLOCK_SECONDS = 1_800L

    fun billedBlocks(seconds: Long): Long {
        if (seconds <= 0L) return 0L
        return (seconds + BILLING_BLOCK_SECONDS - 1L) / BILLING_BLOCK_SECONDS
    }

    /** Round any positive rental duration up to the next 30-minute billing block. */
    fun roundedDurationSeconds(seconds: Long): Long = billedBlocks(seconds) * BILLING_BLOCK_SECONDS

    fun calculate(hourlyRate: Long, billedSeconds: Long): Long {
        require(hourlyRate >= 0L) { "Hourly rate cannot be negative" }
        val halfHourRate = hourlyRate / 2L
        return billedBlocks(billedSeconds) * halfHourRate
    }
}
