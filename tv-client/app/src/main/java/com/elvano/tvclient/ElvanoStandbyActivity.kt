package com.elvano.tvclient

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Full-screen Elvano idle/promotional screen shown after a rental expires
 * or is stopped. A new START command closes this screen before HDMI switching.
 */
class ElvanoStandbyActivity : Activity() {
    companion object {
        const val ACTION_CLOSE_STANDBY = "com.elvano.tvclient.CLOSE_STANDBY"
    }

    private val closeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            )
        setContentView(createStandbyView())
        val filter = IntentFilter(ACTION_CLOSE_STANDBY)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(closeReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(closeReceiver, filter)
        }
    }

    private fun createStandbyView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 32, 48, 32)
            setBackgroundColor(Color.rgb(5, 9, 17))
        }
        root.addView(TextView(this).apply {
            text = "ELVANO STATION"
            textSize = 38f
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            letterSpacing = 0.12f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(0, 163, 255))
        })
        root.addView(View(this).apply {
            setBackgroundColor(Color.rgb(163, 230, 53))
        }, LinearLayout.LayoutParams(180, 4).apply {
            topMargin = 22
            bottomMargin = 28
        })
        root.addView(TextView(this).apply {
            text = "SESI RENTAL TELAH BERAKHIR"
            textSize = 25f
            typeface = Typeface.create("sans-serif-bold", Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
        })
        root.addView(TextView(this).apply {
            text = "Silakan hubungi kasir untuk memulai sesi berikutnya"
            textSize = 19f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(203, 213, 225))
            setPadding(0, 18, 0, 0)
        })
        root.addView(TextView(this).apply {
            text = "PLAY  •  CONNECT  •  REPEAT"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.16f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(163, 230, 53))
            setPadding(0, 42, 0, 0)
        })
        return root
    }

    override fun onDestroy() {
        try { unregisterReceiver(closeReceiver) } catch (_: Exception) { }
        super.onDestroy()
    }
}
