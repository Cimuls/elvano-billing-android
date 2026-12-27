package com.elvano.tvclient.ui

import android.graphics.PixelFormat

/** Runtime constants for the fully opaque standby window. */
object StandbyVisualPolicy {
    const val BACKGROUND_COLOR: Int = 0xFF080B12.toInt()
    const val MASCOT_RESOURCE_NAME: String = "mascot_elvan_ready"
    const val WINDOW_PIXEL_FORMAT: Int = PixelFormat.OPAQUE

    fun isOpaque(color: Int): Boolean = (color ushr 24) == 0xFF
}
