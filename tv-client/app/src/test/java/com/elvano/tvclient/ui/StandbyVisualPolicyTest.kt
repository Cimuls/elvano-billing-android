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
        assertEquals(0xFF, StandbyVisualPolicy.BORDER_COLOR ushr 24)
        assertEquals(0xFFB7FF00.toInt(), StandbyVisualPolicy.BORDER_COLOR)
        assertTrue(StandbyVisualPolicy.BORDER_INSET_DP >= 18)
        assertTrue(StandbyVisualPolicy.BORDER_WIDTH_DP >= 2)
    }

    @Test fun readyMascotResourceExists() {
        assertTrue(R.drawable.mascot_elvan_ready != 0)
        assertEquals("mascot_elvan_ready", StandbyVisualPolicy.MASCOT_RESOURCE_NAME)
    }
}
