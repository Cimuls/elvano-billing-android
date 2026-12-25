package com.elvano.admin

import android.content.Context
import android.content.Intent

/**
 * Process-wide socket owner. The foreground service starts it; Activities only observe
 * connection broadcasts and issue commands. This prevents Activity recreation from
 * tearing down the LAN server.
 */
object BillingRuntime {
    const val ACTION_TV_CONNECTION = "com.elvano.admin.TV_CONNECTION"
    const val EXTRA_UNIT_ID = "unit_id"
    const val EXTRA_ONLINE = "online"

    @Volatile private var server: BillingServer? = null

    @Synchronized fun start(context: Context): Boolean {
        if (server != null) return true
        return try {
            val app = context.applicationContext
            val instance = BillingServer(8080) { unitId, online ->
                app.sendBroadcast(Intent(ACTION_TV_CONNECTION).apply {
                    setPackage(app.packageName)
                    putExtra(EXTRA_UNIT_ID, unitId)
                    putExtra(EXTRA_ONLINE, online)
                })
            }
            instance.start()
            server = instance
            true
        } catch (_: Exception) {
            false
        }
    }

    fun sendAction(unitId: Int, action: String, customerName: String = "", seconds: Long = 0L): Boolean =
        server?.sendAction(unitId, action, customerName, seconds) ?: false

    fun isUnitOnline(unitId: Int): Boolean = server?.isUnitOnline(unitId) == true

    @Synchronized fun stop() {
        try { server?.closeServer() } catch (_: Exception) { }
        server = null
    }
}
