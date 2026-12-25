package com.elvano.admin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class PricingCalculatorTest {
    @Test fun roundsUpToThirtyMinuteBlocks() {
        assertEquals(1L, PricingCalculator.billedBlocks(1L))
        assertEquals(1L, PricingCalculator.billedBlocks(29L * 60L))
        assertEquals(1L, PricingCalculator.billedBlocks(30L * 60L))
        assertEquals(2L, PricingCalculator.billedBlocks(31L * 60L))
        assertEquals(2L, PricingCalculator.billedBlocks(60L * 60L))
        assertEquals(3L, PricingCalculator.billedBlocks(90L * 60L))
        assertEquals(0L, PricingCalculator.billedBlocks(0L))
        assertEquals(1_800L, PricingCalculator.roundedDurationSeconds(1L))
        assertEquals(3_600L, PricingCalculator.roundedDurationSeconds(31L * 60L))
        assertEquals(5_400L, PricingCalculator.roundedDurationSeconds(61L * 60L))
    }

    @Test fun calculatesPs3AndPs4RatesWithoutFloatingPointCurrency() {
        assertEquals(5_000L, PricingCalculator.calculate(5_000L, 60L * 60L))
        assertEquals(5_000L, PricingCalculator.calculate(5_000L, 31L * 60L))
        assertEquals(7_000L, PricingCalculator.calculate(7_000L, 60L * 60L))
        assertEquals(3_500L, PricingCalculator.calculate(7_000L, 1L))
    }

    @Test fun catalogContainsCorrectSixStationMapping() {
        assertEquals(6, UnitCatalog.defaults.size)
        (1..4).forEach { id ->
            assertEquals("PS3", UnitCatalog.find(id)?.deviceType)
            assertEquals(5_000L, UnitCatalog.find(id)?.hourlyRate)
        }
        assertEquals("PS4", UnitCatalog.find(5)?.deviceType)
        assertEquals(7_000L, UnitCatalog.find(5)?.hourlyRate)
        assertEquals("Steam Deck", UnitCatalog.find(6)?.deviceType)
        assertEquals(7_000L, UnitCatalog.find(6)?.hourlyRate)
        assertNotNull(UnitCatalog.find(6))
    }
}
