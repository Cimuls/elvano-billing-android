package com.elvano.admin

import org.java_websocket.WebSocket
import org.java_websocket.handshake.ClientHandshake
import org.java_websocket.server.WebSocketServer
import org.json.JSONObject
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Local WebSocket bridge for TV clients. TV protocol: REGISTER:<1..6>, then JSON actions. */
class BillingServer(
    port: Int = 8080,
    private val onConnectionChanged: (unitId: Int, isOnline: Boolean) -> Unit
) : WebSocketServer(InetSocketAddress("0.0.0.0", port)) {

    private val connectedTvs = ConcurrentHashMap<Int, WebSocket>()
    private val lastPongAt = ConcurrentHashMap<Int, Long>()
    private val heartbeat = Executors.newSingleThreadScheduledExecutor()

    override fun onOpen(conn: WebSocket, handshake: ClientHandshake) = Unit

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
        lastPongAt[unitId] = System.currentTimeMillis()
        onConnectionChanged(unitId, true)
        return
        }
        try {
            val json = JSONObject(message)
            if (json.optString("action") == "PONG") {
                val entry = connectedTvs.entries.firstOrNull { it.value === conn } ?: return
                lastPongAt[entry.key] = System.currentTimeMillis()
            }
        } catch (_: Exception) { /* Ignore malformed heartbeat payloads. */ }
    }

    override fun onClose(conn: WebSocket, code: Int, reason: String, remote: Boolean) {
        val entry = connectedTvs.entries.firstOrNull { it.value === conn } ?: return
        // Remove only this exact socket; an older socket closing must not mark a new TV offline.
        if (connectedTvs.remove(entry.key, conn)) {
            lastPongAt.remove(entry.key)
            onConnectionChanged(entry.key, false)
        }
    }

    override fun onError(conn: WebSocket?, ex: Exception) {
        // The app remains usable if a TV drops; connection status is updated by onClose.
    }

    override fun onStart() {
        heartbeat.scheduleAtFixedRate({
            val now = System.currentTimeMillis()
            connectedTvs.forEach { (unitId, socket) ->
                val lastSeen = lastPongAt[unitId] ?: now
                if (now - lastSeen > 35_000L) {
                    try { socket.close(1001, "Heartbeat timeout") } catch (_: Exception) { }
                } else if (socket.isOpen) {
                    try { socket.send(JSONObject().put("action", "PING").put("sentAt", now).toString()) }
                    catch (_: Exception) { try { socket.close() } catch (_: Exception) { } }
                }
            }
        }, 10L, 10L, TimeUnit.SECONDS)
    }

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

    fun isUnitOnline(unitId: Int): Boolean = connectedTvs[unitId]?.isOpen == true

    fun closeServer() {
        connectedTvs.values.forEach { try { it.close() } catch (_: Exception) {} }
        connectedTvs.clear()
        lastPongAt.clear()
        heartbeat.shutdownNow()
        try { stop(1000) } catch (_: Exception) {}
    }
}
