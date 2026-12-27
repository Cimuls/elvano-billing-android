package com.elvano.tvclient.ui

import android.graphics.PixelFormat
import com.elvano.tvclient.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StandbyVisualPolicyTest {
    @Test fun standbyBackgroundAndWindowAreFullyOpaque() {
        assertTrue(StandbyVisualPolicy.isOpaque(StandbyVisualPolicy.BACKGROUND_COLOR))
        assertEquals(0xFF, StandbyVisualPolicy.BACKGROUND_COLOR ushr 24)
        assertEquals(PixelFormat.OPAQUE, StandbyVisualPolicy.WINDOW_PIXEL_FORMAT)
    }

    @Test fun readyMascotResourceExists() {
        assertTrue(R.drawable.mascot_elvan_ready != 0)
        assertEquals("mascot_elvan_ready", StandbyVisualPolicy.MASCOT_RESOURCE_NAME)
    }
}
