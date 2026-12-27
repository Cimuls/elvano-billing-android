package com.elvano.tvclient

import org.junit.Assert.assertEquals
import org.junit.Test

class StandbyImageFallbackPolicyTest {
    @Test fun validCustomImageWinsOverBundledDefault() {
        assertEquals(StandbyImageFallbackPolicy.Source.CUSTOM,
            StandbyImageFallbackPolicy.choose(true, true, true))
    }

    @Test fun missingOrCorruptCustomImageFallsBackToBundledDefault() {
        assertEquals(StandbyImageFallbackPolicy.Source.DEFAULT,
            StandbyImageFallbackPolicy.choose(false, false, true))
        assertEquals(StandbyImageFallbackPolicy.Source.DEFAULT,
            StandbyImageFallbackPolicy.choose(true, false, true))
    }

    @Test fun unavailableDefaultUsesSolidFallbackWithoutCrashing() {
        assertEquals(StandbyImageFallbackPolicy.Source.SOLID,
            StandbyImageFallbackPolicy.choose(false, false, false))
        assertEquals(StandbyImageFallbackPolicy.Source.SOLID,
            StandbyImageFallbackPolicy.choose(true, false, false))
    }
}
