package com.elvano.tvclient

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log

/**
 * Best-effort auto-start after Android TV finishes booting.
 * Some Android TV firmware blocks background activity launches; in that case
 * configure Elvano TV Client as the device's default Home/Launcher app.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED &&
            intent?.action != Intent.ACTION_LOCKED_BOOT_COMPLETED) return

        try {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
                ?: return
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            context.startActivity(launchIntent)
        } catch (error: Exception) {
            Log.e("ElvanoBoot", "Auto-start activity was blocked by TV firmware", error)
        }
    }
}
