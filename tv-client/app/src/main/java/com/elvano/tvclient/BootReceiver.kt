package com.elvano.tvclient

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.util.Log

/** Starts the persistent TV host after boot/update; never stops an active session. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        // Credential-encrypted preferences are unavailable during Direct Boot.
        // Wait for BOOT_COMPLETED, which is delivered after the user unlocks storage.
        if (action == Intent.ACTION_LOCKED_BOOT_COMPLETED) {
            Log.i("ElvanoBoot", "Locked boot observed; deferring until BOOT_COMPLETED")
            return
        }
        val accepted = action in setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON"
        )
        if (!accepted) return

        val prefs = context.getSharedPreferences("elvano_tv", Context.MODE_PRIVATE)
        val bootCount = if (Build.VERSION.SDK_INT >= 24) {
            android.provider.Settings.Global.getInt(context.contentResolver, android.provider.Settings.Global.BOOT_COUNT, -1)
        } else -1
        val now = System.currentTimeMillis()
        val bootAction = action in setOf(Intent.ACTION_BOOT_COMPLETED, "android.intent.action.QUICKBOOT_POWERON", "com.htc.intent.action.QUICKBOOT_POWERON")
        val previousBootCount = prefs.getInt("last_boot_count", -2)
        val previousResult = prefs.getString("last_boot_service_result", "").orEmpty()
        val previousEventAt = prefs.getLong("last_boot_event_at", 0L)
        val sameBoot = bootCount >= 0 && bootCount == previousBootCount
        val recentBootEvent = bootCount < 0 && now - previousEventAt in 0L..30_000L
        if (bootAction && previousResult in setOf("PENDING", "REQUESTED", "RUNNING") && (sameBoot || recentBootEvent)) {
            Log.i("ElvanoBoot", "Duplicate boot event ignored: $action")
            return
        }
        if (bootAction) {
            prefs.edit().putLong("last_boot_event_at", now)
                .putInt("last_boot_count", bootCount)
                .putString("last_boot_event_action", action)
                .putString("last_boot_service_result", "PENDING").apply()
        } else {
            // Package replacement restarts the host but must not overwrite the last real boot result.
            prefs.edit().putLong("last_package_replaced_at", now).apply()
        }
        if (!prefs.getBoolean("configured", false)) {
            Log.i("ElvanoBoot", "Boot event received but TV is not configured")
            return
        }

        val serviceIntent = Intent(context, BillingOverlayService::class.java).apply {
            this.action = "HOST"
            putExtra("unit_id", prefs.getInt("unit_id", 1).coerceIn(1, 6))
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(serviceIntent)
            else context.startService(serviceIntent)
            prefs.edit().putLong("last_boot_service_request_at", System.currentTimeMillis())
                .putString("last_boot_service_result", "REQUESTED").apply()
            Log.i("ElvanoBoot", "Foreground host service requested for $action")
        } catch (error: SecurityException) {
            prefs.edit().putString("last_boot_service_result", "BLOCKED_SECURITY").apply()
            Log.e("ElvanoBoot", "OEM/Android blocked foreground service start", error)
        } catch (error: IllegalStateException) {
            prefs.edit().putString("last_boot_service_result", "BLOCKED_STATE").apply()
            Log.e("ElvanoBoot", "Foreground service start not allowed", error)
        } catch (error: RuntimeException) {
            prefs.edit().putString("last_boot_service_result", "FAILED").apply()
            Log.e("ElvanoBoot", "Unable to start TV host after boot", error)
        }

        // A direct Activity launch is only attempted when the user explicitly granted
        // overlay permission. OEM firmware may still require its own Autostart whitelist.
        val overlayAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)
        if (overlayAllowed) {
            try {
                val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
                launchIntent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                if (launchIntent != null) context.startActivity(launchIntent)
            } catch (error: Exception) {
                Log.w("ElvanoBoot", "Launcher activity blocked by TV firmware; service remains requested", error)
            }
        }
    }
}
