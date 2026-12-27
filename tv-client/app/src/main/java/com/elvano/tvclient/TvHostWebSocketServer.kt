package com.elvano.tvclient

import android.util.Log
import org.java_websocket.WebSocket
import org.java_websocket.handshake.ClientHandshake
import org.java_websocket.server.WebSocketServer
import org.json.JSONObject
import java.net.InetSocketAddress
import android.util.Base64
import java.security.SecureRandom
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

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
    private val versionNameProvider: () -> String = { "unknown" },
    private val versionCodeProvider: () -> Long = { 0L },
    private val onCommand: (WebSocket, String) -> Unit,
    private val onConnectionChanged: (Boolean) -> Unit = {},
    private val pairedProvider: () -> Boolean = { false }
) : WebSocketServer(InetSocketAddress("0.0.0.0", port)) {

    private val challenges = ConcurrentHashMap<WebSocket, String>()
    private val authenticated = ConcurrentHashMap.newKeySet<WebSocket>()
    private val consumedRequestIds = ConcurrentHashMap<WebSocket, MutableSet<String>>()

    fun challengeFor(connection: WebSocket): String? = challenges[connection]
    fun markAuthenticated(connection: WebSocket) {
        if (authenticated.add(connection)) onConnectionChanged(true)
    }
    fun isAuthenticated(connection: WebSocket): Boolean = authenticated.contains(connection)
    fun authenticatedConnections(): List<WebSocket> = authenticated.filter { it.isOpen }

    /** Prevents replay of a signed request on the same live socket. */
    fun consumeRequestId(connection: WebSocket, requestId: String): Boolean {
        if (requestId.isBlank()) return false
        val ids = consumedRequestIds.computeIfAbsent(connection) {
            Collections.synchronizedSet(LinkedHashSet())
        }
        synchronized(ids) {
            if (!ids.add(requestId)) return false
            while (ids.size > 256) ids.remove(ids.first())
        }
        return true
    }

    init {
        // Java-WebSocket exchanges ping/pong frames to detect half-open LAN sockets.
        setConnectionLostTimeout(30)
    }

    override fun onOpen(conn: WebSocket, handshake: ClientHandshake) {
        val nonceBytes = ByteArray(32).also(SecureRandom()::nextBytes)
        val challenge = Base64.encodeToString(nonceBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        challenges[conn] = challenge
        try {
            conn.send(JSONObject().apply {
                put("action", "TV_HOST_READY")
                put("unitId", unitIdProvider())
                put("port", 8080)
                put("consoleType", consoleTypeProvider())
                put("configVersion", configVersionProvider())
                put("versionName", versionNameProvider())
                put("versionCode", versionCodeProvider())
                put("challenge", challenge)
                put("paired", pairedProvider())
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
        challenges.remove(conn)
        authenticated.remove(conn)
        consumedRequestIds.remove(conn)
        onConnectionChanged(authenticated.isNotEmpty())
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
