package com.elvano.admin

import org.java_websocket.WebSocket
import org.java_websocket.handshake.ClientHandshake
import org.java_websocket.server.WebSocketServer
import org.json.JSONObject
import com.elvano.admin.model.TvDisplayConfig
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap

/** Local WebSocket bridge for TV clients. TV protocol: REGISTER:<1..6>, then JSON actions. */
class BillingServer(
    port: Int = 8080,
    private val onConnectionChanged: (unitId: Int, isOnline: Boolean) -> Unit,
    private val onSessionSync: (unitId: Int, payload: JSONObject) -> Unit = { _, _ -> },
    private val hostAuthToken: String = ""
) : WebSocketServer(InetSocketAddress("0.0.0.0", port)) {

    private val connectedTvs = ConcurrentHashMap<Int, WebSocket>()

    init {
        // Legacy listener retained for compatibility; active topology is Admin client -> TV host.
        setConnectionLostTimeout(30)
    }

    override fun onOpen(conn: WebSocket, handshake: ClientHandshake) {
        android.util.Log.i("ElvanoWS", "Legacy listener accepted a connection")
    }

    override fun onMessage(conn: WebSocket, message: String) {
        if (message.startsWith("REGISTER:")) {
            val unitId = message.removePrefix("REGISTER:").trim().toIntOrNull() ?: return
            if (unitId !in 1..6) {
                conn.close(1008, "Invalid unit ID")
                return
            }
            val previous = connectedTvs.put(unitId, conn)
            if (previous != null && previous !== conn && previous.isOpen) {
                previous.close(1000, "Replaced by a newer connection")
            }
            onConnectionChanged(unitId, true)
            if (hostAuthToken.isNotBlank()) {
                try {
                    conn.send(JSONObject().apply {
                        put("action", "HOST_AUTH")
                        put("token", hostAuthToken)
                    }.toString())
                } catch (_: Exception) { }
            }
            requestSync(unitId)
            return
        }

        val payload = try { JSONObject(message) } catch (error: Exception) {
            android.util.Log.w("ElvanoWS", "Ignoring malformed legacy WebSocket message", error)
            return
        }
        when (payload.optString("action")) {
            "SESSION_SYNC" -> {
                val registeredUnit = connectedTvs.entries.firstOrNull { it.value === conn }?.key ?: return
                val unitId = payload.optInt("unitId", registeredUnit)
                if (unitId == registeredUnit) onSessionSync(unitId, payload)
            }
            // COMMAND_ACK is informational; SESSION_SYNC is the authoritative state.
            "COMMAND_ACK" -> Unit
        }
    }

    override fun onClose(conn: WebSocket, code: Int, reason: String, remote: Boolean) {
        val entry = connectedTvs.entries.firstOrNull { it.value === conn } ?: return
        // Remove only this exact socket; an older socket closing must not mark a new TV offline.
        if (connectedTvs.remove(entry.key, conn)) onConnectionChanged(entry.key, false)
    }

    override fun onError(conn: WebSocket?, ex: Exception) {
        android.util.Log.e("ElvanoWS", "Legacy listener error", ex)
        // Connection status is updated by onClose when the peer is removed.
    }

    override fun onStart() = Unit

    fun sendAction(unitId: Int, action: String, customerName: String = "", seconds: Long = 0L): Boolean {
        val socket = connectedTvs[unitId] ?: return false
        if (!socket.isOpen) return false
        return try {
            val payload = JSONObject().apply {
                put("action", action)
                put("customerName", customerName)
                put("seconds", seconds)
            }
            socket.send(payload.toString())
            true
        } catch (_: Exception) {
            false
        }
    }

    fun sendDisplayMessage(unitId: Int?, payload: JSONObject): Int {
        val targets = if (unitId == null) connectedTvs.values.toList()
            else listOfNotNull(connectedTvs[unitId])
        var sent = 0
        targets.forEach { socket ->
            if (socket.isOpen) {
                try { socket.send(payload.toString()); sent++ } catch (_: Exception) { }
            }
        }
        return sent
    }

    /** Broadcast the complete admin display/billing configuration to connected TV clients. */
    fun sendConfigUpdate(config: TvDisplayConfig, unitId: Int? = null): Int {
        val payload = JSONObject(config.toJson())
        return sendDisplayMessage(unitId, payload)
    }

    /** Ask a connected TV to return its persisted Room session state. */
    fun requestSync(unitId: Int): Boolean {
        val socket = connectedTvs[unitId] ?: return false
        if (!socket.isOpen) return false
        return try {
            socket.send(JSONObject().apply {
                put("action", "REQUEST_SYNC")
                put("unitId", unitId)
                put("requestId", "sync-$unitId-${System.currentTimeMillis()}")
            }.toString())
            true
        } catch (_: Exception) {
            false
        }
    }

    /** Request a fresh persisted state from every connected TV. */
    fun requestSyncAll(): Int = connectedTvs.keys.count { requestSync(it) }

    fun isUnitOnline(unitId: Int): Boolean = connectedTvs[unitId]?.isOpen == true

    fun closeServer() {
        connectedTvs.values.forEach { try { it.close() } catch (_: Exception) {} }
        connectedTvs.clear()
        try { stop(1000) } catch (_: Exception) {}
    }
}
