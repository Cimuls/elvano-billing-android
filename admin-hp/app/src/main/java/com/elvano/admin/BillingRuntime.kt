package com.elvano.admin

import android.content.Context
import android.content.Intent
import org.json.JSONArray
import kotlin.math.ceil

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
            lateinit var instance: BillingServer
            instance = BillingServer(8080) { unitId, online ->
                if (online) syncUnitSnapshot(app, instance, unitId)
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

    private fun syncUnitSnapshot(context: Context, socket: BillingServer, unitId: Int) {
        try {
            val raw = context.getSharedPreferences("sessions", Context.MODE_PRIVATE)
                .getString("data", null) ?: run {
                    socket.sendAction(unitId, "STOP")
                    return
                }
            val array = JSONArray(raw)
            val item = (0 until array.length()).asSequence()
                .map { array.getJSONObject(it) }
                .firstOrNull { it.optInt("id") == unitId }
            if (item == null || !item.optBoolean("running")) {
                socket.sendAction(unitId, "STOP")
                return
            }
            val paused = item.optBoolean("paused")
            val remaining = if (paused) item.optLong("remaining") else {
                val millis = (item.optLong("end") - System.currentTimeMillis()).coerceAtLeast(0L)
                ceil(millis / 1000.0).toLong()
            }
            socket.sendAction(unitId, "START", item.optString("name", "Player"), remaining)
            if (paused) socket.sendAction(unitId, "PAUSE")
        } catch (_: Exception) {
            // A malformed local snapshot must not take down the LAN server.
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
