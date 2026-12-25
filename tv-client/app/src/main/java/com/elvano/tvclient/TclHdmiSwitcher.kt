package com.elvano.tvclient

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log

/**
 * TCL Google TV HDMI selector.
 *
 * Uses TCL's public-to-the-device TvPassThroughService VIEW URI. HDMI hardware
 * IDs are firmware-specific; the V6C trial mapping is HW15/HW16/HW17 for ports 1-3.
 * If the firmware rejects the request, the rental session continues unaffected.
 */
object TclHdmiSwitcher {
    private const val TAG = "ElvanoHdmi"
    private const val PREFS = "elvano_tv"
    private const val MAX_ATTEMPTS = 3
    private val handler = Handler(Looper.getMainLooper())

    fun switchToConfiguredInput(context: Context) {
        val port = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt("hdmi_port", 1)
            .coerceIn(1, 3)
        val hardwareId = "HW${14 + port}"
        launchInput(context.applicationContext, hardwareId, 1)
    }

    private fun launchInput(context: Context, hardwareId: String, attempt: Int) {
        val uri = Uri.parse(
            "content://android.media.tv/passthrough/" +
                "com.tcl.tvinput%2F.TvPassThroughService%2F" + hardwareId
        )
        val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        try {
            context.startActivity(intent)
            Log.i(TAG, "HDMI switch request sent: $hardwareId (attempt $attempt)")
        } catch (error: Exception) {
            Log.w(TAG, "HDMI switch request failed: $hardwareId (attempt $attempt)", error)
            if (attempt < MAX_ATTEMPTS) {
                handler.postDelayed({ launchInput(context, hardwareId, attempt + 1) }, 250L)
            }
        }
    }
}
