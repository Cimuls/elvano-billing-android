package com.elvano.tvclient

import android.util.Log
import org.java_websocket.WebSocket
import org.java_websocket.handshake.ClientHandshake
import org.java_websocket.server.WebSocketServer
import org.json.JSONObject
import java.net.InetSocketAddress

/**
 * Inbound command endpoint for one Android TV.
 *
 * Every TV listens on TCP port 8080 on its local network interface. The cashier
 * can connect to ws://<tv-ip>:8080 and issue JSON commands or REQUEST_SYNC.
 */
class TvHostWebSocketServer(
    port: Int = 8080,
    private val unitIdProvider: () -> Int,
    private val consoleTypeProvider: () -> String = { "UNKNOWN" },
    private val configVersionProvider: () -> Int = { 0 },
    private val onCommand: (WebSocket, String) -> Unit,
    private val onConnectionChanged: (Boolean) -> Unit = {}
) : WebSocketServer(InetSocketAddress("0.0.0.0", port)) {

    override fun onOpen(conn: WebSocket, handshake: ClientHandshake) {
        onConnectionChanged(true)
        try {
            conn.send(JSONObject().apply {
                put("action", "TV_HOST_READY")
                put("unitId", unitIdProvider())
                put("port", 8080)
                put("consoleType", consoleTypeProvider())
                put("configVersion", configVersionProvider())
            }.toString())
        } catch (error: Exception) {
            Log.w(TAG, "Unable to send host greeting", error)
        }
    }

    override fun onMessage(conn: WebSocket, message: String) {
        onCommand(conn, message)
    }

    override fun onClose(
        conn: WebSocket,
        code: Int,
        reason: String,
        remote: Boolean
    ) {
        onConnectionChanged(connections.any { it.isOpen })
    }

    override fun onError(conn: WebSocket?, ex: Exception) {
        Log.e(TAG, "TV WebSocket host error", ex)
    }

    override fun onStart() {
        Log.i(TAG, "TV WebSocket host listening on port 8080")
    }

    companion object {
        private const val TAG = "ElvanoTvHost"
    }
}
