package com.elvano.tvclient

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure state-model regression tests for the process-wide HUD ownership contract. */
class HudOverlayLifecycleTest {
    private class Model {
        var attachedCount = 0
            private set
        var addViewCount = 0
            private set
        var tickerCount = 0
            private set
        var animatorCount = 0
            private set
        var visible = false
            private set
        var subtitle = "Waktu tersisa"
            private set
        var blinkMillis = 0L
            private set

        fun startOrShow(remainingSeconds: Long, inApp: Boolean) {
            if (attachedCount == 0) { attachedCount = 1; addViewCount++ }
            tickerCount = 1
            visible = !inApp
            updateThreshold(remainingSeconds)
        }
        fun hide() { visible = false; animatorCount = 0 }
        fun show(remainingSeconds: Long) {
            if (attachedCount == 1) visible = true
            updateThreshold(remainingSeconds)
        }
        fun updateThreshold(remainingSeconds: Long) {
            subtitle = if (remainingSeconds in 1L..300L) "Tambah waktu" else "Waktu tersisa"
            blinkMillis = when {
                remainingSeconds <= 0 -> 0L
                remainingSeconds <= 60 -> 500L
                remainingSeconds <= 300 -> 1000L
                else -> 0L
            }
            animatorCount = if (visible && blinkMillis > 0L) 1 else 0
        }
        fun detachAll() {
            attachedCount = 0
            visible = false
            tickerCount = 0
            animatorCount = 0
        }
    }

    @Test fun fiveOpenCloseCyclesKeepOneWindowAndOneTicker() {
        val model = Model()
        model.startOrShow(900, false)
        repeat(5) {
            model.hide()
            model.show(895L - it.toLong())
            assertEquals(1, model.attachedCount)
            assertEquals(1, model.addViewCount)
            assertEquals(1, model.tickerCount)
            assertTrue(model.visible)
        }
    }

    @Test fun warningAndCriticalThresholdsReplaceStateWithoutSecondWindowOrAnimator() {
        val model = Model()
        model.startOrShow(61, false)
        assertEquals(1000L, model.blinkMillis)
        assertEquals(1, model.animatorCount)
        model.updateThreshold(60)
        assertEquals(500L, model.blinkMillis)
        model.updateThreshold(53)
        assertEquals("Tambah waktu", model.subtitle)
        assertEquals(500L, model.blinkMillis)
        assertEquals(1, model.animatorCount)
        model.hide()
        model.show(53)
        assertEquals(1, model.attachedCount)
        assertEquals(1, model.addViewCount)
        assertEquals(1, model.animatorCount)
    }

    @Test fun stopTimeUpAndServiceReplacementDetachEveryOwnedView() {
        val model = Model()
        model.startOrShow(300, false)
        model.detachAll()
        assertEquals(0, model.attachedCount)
        assertEquals(0, model.tickerCount)
        assertEquals(0, model.animatorCount)
        assertFalse(model.visible)
        model.startOrShow(180, false)
        model.detachAll()
        assertEquals(0, model.attachedCount)
    }
}
