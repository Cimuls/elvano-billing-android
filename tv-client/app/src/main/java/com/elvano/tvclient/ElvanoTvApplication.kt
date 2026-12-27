package com.elvano.tvclient

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.content.Intent
import java.util.Collections
import java.util.IdentityHashMap

/**
 * Tracks the complete TV-client task, not a single Activity's resumed state.
 * A set avoids onResume/onPause ordering races when moving between Activities.
 */
class ElvanoTvApplication : Application(), Application.ActivityLifecycleCallbacks {
    enum class TvUiScreen { CONFIG, STANDBY, TIME_UP, OTHER_IN_APP, NONE_BACKGROUND }

    companion object {
        @Volatile var startedActivityCount: Int = 0
            private set
        @Volatile var activeScreen: TvUiScreen = TvUiScreen.NONE_BACKGROUND
            private set
    }

    private val started = Collections.newSetFromMap(IdentityHashMap<Activity, Boolean>())

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(this)
    }

    private fun publish(activity: Activity?) {
        startedActivityCount = started.size
        activeScreen = if (started.isEmpty()) TvUiScreen.NONE_BACKGROUND else {
            when (activity?.javaClass?.simpleName) {
                "MainActivity", "HdmiSettingsActivity" -> TvUiScreen.CONFIG
                "ElvanoStandbyActivity", "StandbyActivity" -> TvUiScreen.STANDBY
                "TimeUpActivity", "LockActivity" -> TvUiScreen.TIME_UP
                else -> TvUiScreen.OTHER_IN_APP
            }
        }
        sendBroadcast(Intent(BillingOverlayService.ACTION_UI_VISIBILITY).setPackage(packageName).apply {
            putExtra("startedActivityCount", startedActivityCount)
            putExtra("screen", activeScreen.name)
        })
    }

    override fun onActivityStarted(activity: Activity) { started.add(activity); publish(activity) }
    override fun onActivityStopped(activity: Activity) { started.remove(activity); publish(started.lastOrNull()) }
    override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) { if (started.contains(activity)) publish(activity) }
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) { started.remove(activity) }
}
