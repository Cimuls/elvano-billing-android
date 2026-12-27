package com.elvano.tvclient

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import com.elvano.tvclient.model.TvDisplayConfig
import com.elvano.tvclient.ui.TvUiComponents

/**
 * Opaque terminal screen shown when a billing session expires.
 * Keeping TIME_UP in an Activity avoids attaching a translucent full-screen
 * WindowManager overlay while StandbyActivity is being finished.
 */
class TimeUpActivity : Activity() {
    companion object {
        const val EXTRA_UNIT_ID = "time_up_unit_id"
        const val EXTRA_SUMMARY = "time_up_summary"

        @Volatile private var active: TimeUpActivity? = null
        @Volatile private var launchPending: Boolean = false

        fun isShowing(): Boolean = active?.isFinishing == false

        /** Prevents concurrent expiry callbacks from racing multiple Activity launches. */
        @Synchronized
        fun beginLaunch(): Boolean {
            if (active?.isFinishing == false || launchPending) return false
            launchPending = true
            return true
        }

        @Synchronized
        fun releaseLaunch() {
            launchPending = false
        }

        fun finishActive() {
            val current = active ?: return
            current.runOnUiThread {
                if (active === current && !current.isFinishing) current.finish()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        active = this
        releaseLaunch()
        renderScreen(intent)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        renderScreen(intent)
    }

    override fun onResume() {
        super.onResume()
        active = this
        releaseLaunch()
        configureOpaqueWindow()
    }

    override fun onDestroy() {
        if (active === this) active = null
        releaseLaunch()
        super.onDestroy()
    }

    private fun configureOpaqueWindow() {
        window.setBackgroundDrawable(ColorDrawable(0xFF0B1730.toInt()))
        window.attributes = window.attributes.apply {
            alpha = 1.0f
            dimAmount = 0f
        }
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.hide(
                android.view.WindowInsets.Type.statusBars() or android.view.WindowInsets.Type.navigationBars()
            )
            window.insetsController?.systemBarsBehavior =
                android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                )
        }
    }

    private fun renderScreen(source: android.content.Intent?) {
        val unitId = TimeUpLaunchPolicy.normalizeUnitId(source?.getIntExtra(EXTRA_UNIT_ID, 1) ?: 1)
        val summary = source?.getStringExtra(EXTRA_SUMMARY).orEmpty()
        configureOpaqueWindow()
        try {
            val content = TvUiComponents.createLockScreen(this, unitId, summary, TvDisplayConfig.load(this))
            content.alpha = 1.0f
            content.setLayerType(View.LAYER_TYPE_NONE, null)
            setContentView(content, WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT
            ))
        } catch (error: Exception) {
            android.util.Log.e("ElvanoTimeUp", "Unable to render TIME_UP screen; using opaque fallback", error)
            setContentView(View(this).apply { setBackgroundColor(Color.rgb(11, 23, 48)) },
                WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT))
        } catch (error: OutOfMemoryError) {
            android.util.Log.e("ElvanoTimeUp", "Insufficient memory for TIME_UP artwork; using opaque fallback", error)
            setContentView(View(this).apply { setBackgroundColor(Color.rgb(11, 23, 48)) },
                WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT))
        }
    }
}
