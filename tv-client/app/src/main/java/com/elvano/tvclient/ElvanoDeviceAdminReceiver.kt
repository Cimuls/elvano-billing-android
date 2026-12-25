package com.elvano.tvclient

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Enables true Lock Task kiosk mode when Elvano TV Client is provisioned
 * as the Android TV Device Owner. Without Device Owner, Android only offers
 * the standard screen-pinning experience.
 */
class ElvanoDeviceAdminReceiver : DeviceAdminReceiver() {
    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val admin = ComponentName(context, ElvanoDeviceAdminReceiver::class.java)
        try {
            if (dpm.isDeviceOwnerApp(context.packageName)) {
                dpm.setLockTaskPackages(admin, arrayOf(context.packageName))
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    dpm.setLockTaskFeatures(admin, DevicePolicyManager.LOCK_TASK_FEATURE_NONE)
                }
                Log.i("ElvanoKiosk", "Elvano TV Client allowlisted for kiosk mode")
            }
        } catch (error: Exception) {
            Log.e("ElvanoKiosk", "Could not configure lock task kiosk policy", error)
        }
    }
}
