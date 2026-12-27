package com.elvano.tvclient

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.content.Intent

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

    private val started = LinkedHashSet<Activity>()
    private val resumed = LinkedHashSet<Activity>()

    override fun onCreate() {
        super.onCreate()
        installCrashRecorder()
        registerActivityLifecycleCallbacks(this)
    }

    /** Persist the last uncaught failure for TVs without ADB, then delegate to Android's handler. */
    private fun installCrashRecorder() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val stamp = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", java.util.Locale.US)
                    .format(java.util.Date())
                java.io.File(filesDir, "last_crash.txt").writeText(
                    "timestamp=" + stamp + "\nthread=" + thread.name + "\n" + error.stackTraceToString().take(48_000)
                )
            } catch (writeError: Exception) {
                android.util.Log.e("ElvanoCrash", "Unable to persist crash report", writeError)
            }
            if (previous != null) previous.uncaughtException(thread, error)
            else throw error
        }
    }

    private fun publish(activity: Activity? = resumed.lastOrNull() ?: started.lastOrNull()) {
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
    override fun onActivityStopped(activity: Activity) { started.remove(activity); resumed.remove(activity); publish() }
    override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) { if (started.contains(activity)) resumed.add(activity); publish(activity) }
    override fun onActivityPaused(activity: Activity) { resumed.remove(activity); publish() }
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) { started.remove(activity); resumed.remove(activity); publish() }
}
