package com.elvano.tvclient

/**
 * Single decision point for mutually-exclusive TV display surfaces.
 * Commands update persisted session state; they never override foreground UI ownership.
 */
object TvDisplayCoordinator {
    enum class Surface { NONE, STANDBY, HUD, TIME_UP }

    fun resolve(
        sessionStatus: String,
        clientInForeground: Boolean,
        configSuppressed: Boolean
    ): Surface {
        if (clientInForeground || configSuppressed) return Surface.NONE
        return when (sessionStatus.uppercase()) {
            "RUNNING", "PAUSED" -> Surface.HUD
            "EXPIRED", "TIME_UP" -> Surface.TIME_UP
            else -> Surface.STANDBY
        }
    }
}
