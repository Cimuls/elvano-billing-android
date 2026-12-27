package com.elvano.tvclient

import android.content.Intent

/** Intent flags shared by terminal-screen launches from the foreground service. */
object TimeUpLaunchPolicy {
    const val FLAGS: Int = Intent.FLAG_ACTIVITY_NEW_TASK or
        Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP

    fun normalizeUnitId(value: Int): Int = value.coerceIn(1, 6)
}
