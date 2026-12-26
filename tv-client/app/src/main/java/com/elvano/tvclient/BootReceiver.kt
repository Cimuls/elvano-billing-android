package com.elvano.tvclient

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Best-effort auto-start after Android TV finishes booting.
 * Some Android TV firmware blocks background activity launches; in that case
 * configure Elvano TV Client as the device's default Home/Launcher app.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return

        val prefs = context.getSharedPreferences("elvano_tv", Context.MODE_PRIVATE)
        if (prefs.getBoolean("configured", false) &&
            (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.M || android.provider.Settings.canDrawOverlays(context))) {
            val serviceIntent = Intent(context, BillingOverlayService::class.java).apply {
                action = "HOST"
                putExtra("unit_id", prefs.getInt("unit_id", 1).coerceIn(1, 6))
            }
            try {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) context.startForegroundService(serviceIntent)
                else context.startService(serviceIntent)
                Log.i("ElvanoBoot", "Billing host foreground service requested after boot")
                return
            } catch (error: RuntimeException) {
                Log.e("ElvanoBoot", "Unable to restore billing host after boot; falling back to launcher", error)
            }
        }
        try {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
                ?: return
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            context.startActivity(launchIntent)
        } catch (error: Exception) {
            Log.e("ElvanoBoot", "Auto-start fallback activity was blocked by TV firmware", error)
        }
    }
}
