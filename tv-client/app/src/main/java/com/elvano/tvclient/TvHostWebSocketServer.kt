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
    private val standbyImageVersionProvider: () -> Long = { 0L },
    private val versionNameProvider: () -> String = { "unknown" },
    private val versionCodeProvider: () -> Long = { 0L },
    private val onCommand: (WebSocket, String) -> Unit,
    private val onConnectionChanged: (Boolean) -> Unit = {},
    private val onServerStarted: () -> Unit = {},
    private val onServerError: (Exception) -> Unit = {}
) : WebSocketServer(InetSocketAddress("0.0.0.0", port)) {

    init {
        // Java-WebSocket exchanges ping/pong frames to detect half-open LAN sockets.
        setConnectionLostTimeout(30)
    }

    override fun onOpen(conn: WebSocket, handshake: ClientHandshake) {
        onConnectionChanged(true)
        try {
            conn.send(JSONObject().apply {
                put("action", "TV_HOST_READY")
                put("unitId", unitIdProvider())
                put("port", 8080)
                put("consoleType", consoleTypeProvider())
                put("configVersion", configVersionProvider())
                put("standbyImageVersion", standbyImageVersionProvider())
                put("versionName", versionNameProvider())
                put("versionCode", versionCodeProvider())
            }.toString())
        } catch (error: Exception) {
            Log.w(TAG, "Unable to send host greeting", error)
        }
    }

    override fun onMessage(conn: WebSocket, message: String) {
        try {
            onCommand(conn, message)
        } catch (error: RuntimeException) {
            Log.e(TAG, "Unhandled command callback failure", error)
            try { conn.close(1011, "Command processing failed") } catch (closeError: Exception) {
                Log.w(TAG, "Unable to close failed command socket", closeError)
            }
        }
    }

    override fun onClose(
        conn: WebSocket,
        code: Int,
        reason: String,
        remote: Boolean
    ) {
        Log.i(TAG, "Client disconnected code=$code remote=$remote reason=$reason")
        onConnectionChanged(connections.any { it.isOpen })
    }

    override fun onError(conn: WebSocket?, ex: Exception) {
        Log.e(TAG, "TV WebSocket host error", ex)
        // A null connection identifies a listener/server failure (for example bind failure).
        // Per-client socket errors must not tear down a healthy listening endpoint.
        if (conn == null) onServerError(ex)
    }

    override fun onStart() {
        Log.i(TAG, "TV WebSocket host listening on port 8080")
        onServerStarted()
    }

    companion object {
        private const val TAG = "ElvanoTvHost"
    }
}
