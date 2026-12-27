package com.elvano.tvclient

/**
 * Single decision point for mutually-exclusive TV display surfaces.
 * Commands update persisted session state; they never override foreground UI ownership.
 */
object TvDisplayCoordinator {
    enum class Surface { NONE, STANDBY, HUD, TIME_UP }

    fun resolve(
        sessionStatus: String,
        activeScreen: ElvanoTvApplication.TvUiScreen,
        configSuppressed: Boolean
    ): Surface {
        if (configSuppressed || activeScreen == ElvanoTvApplication.TvUiScreen.CONFIG ||
            activeScreen == ElvanoTvApplication.TvUiScreen.OTHER_IN_APP) return Surface.NONE

        if (sessionStatus.uppercase() == "EXPIRED" ||
            activeScreen == ElvanoTvApplication.TvUiScreen.TIME_UP) return Surface.TIME_UP

        if (activeScreen == ElvanoTvApplication.TvUiScreen.STANDBY) {
            return if (sessionStatus.uppercase() in setOf("IDLE", "STANDBY")) Surface.STANDBY else Surface.NONE
        }

        return when (sessionStatus.uppercase()) {
            "RUNNING", "PAUSED" ->
                if (activeScreen == ElvanoTvApplication.TvUiScreen.NONE_BACKGROUND) Surface.HUD else Surface.NONE
            else -> Surface.STANDBY
        }
    }
}
