package com.elvano.admin

import android.os.Handler
import android.os.Looper
import android.util.Log
import org.java_websocket.client.WebSocketClient
import org.java_websocket.handshake.ServerHandshake
import org.json.JSONObject
import java.net.URI
import java.util.concurrent.ConcurrentHashMap

/**
 * Direct Admin -> TV WebSocket connections.
 * Each TV is the authoritative host for its own persisted session on port 8080.
 */
class TvDirectConnectionManager(
    private val authToken: String,
    private val onConnectionChanged: (unitId: Int, online: Boolean) -> Unit,
    private val onSessionSync: (unitId: Int, payload: JSONObject) -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private val clients = ConcurrentHashMap<Int, WebSocketClient>()
    private val addresses = ConcurrentHashMap<Int, String>()
    private val retryJobs = ConcurrentHashMap<Int, Runnable>()
    @Volatile private var closed = false

    fun connect(unitId: Int, ipAddress: String) {
        if (closed || unitId !in 1..6) return
        val ip = ipAddress.trim()
        if (ip.isBlank()) {
            disconnect(unitId)
            return
        }
        addresses[unitId] = ip
        retryJobs.remove(unitId)?.let { handler.removeCallbacks(it) }
        try { clients.remove(unitId)?.close() } catch (_: Exception) { }
        onConnectionChanged(unitId, false)
        openSocket(unitId, ip)
    }

    private fun openSocket(unitId: Int, ip: String) {
        if (closed || addresses[unitId] != ip) return
        val uriHost = if (ip.contains(":") && !ip.startsWith("[")) "[$ip]" else ip
        val client = object : WebSocketClient(URI("ws://$uriHost:8080")) {
            override fun onOpen(handshakedata: ServerHandshake?) {
                if (closed || clients[unitId] !== this) {
                    close()
                    return
                }
                onConnectionChanged(unitId, true)
                // First connection pairs the TV host. Subsequent handshakes verify the same token.
                send(JSONObject().apply {
                    put("action", "PAIR")
                    put("unitId", unitId)
                    put("token", authToken)
                }.toString())
                requestSync(unitId)
            }

            override fun onMessage(message: String?) {
                if (message.isNullOrBlank()) return
                try {
                    val payload = JSONObject(message)
                    when (payload.optString("action")) {
                        "SESSION_SYNC" -> {
                            if (payload.optInt("unitId", unitId) == unitId) {
                                onSessionSync(unitId, payload)
                            }
                        }
                        "PAIR_ACK" -> {
                            if (payload.optString("status") != "PAIRED") {
                                Log.w(TAG, "TV $unitId pairing was not accepted")
                            }
                        }
                    }
                } catch (error: Exception) {
                    Log.w(TAG, "Invalid message from TV $unitId", error)
                }
            }

            override fun onClose(code: Int, reason: String?, remote: Boolean) {
                if (clients[unitId] === this) {
                    clients.remove(unitId, this)
                    onConnectionChanged(unitId, false)
                    scheduleReconnect(unitId, ip)
                }
            }

            override fun onError(ex: Exception?) {
                Log.w(TAG, "TV $unitId WebSocket error", ex)
            }
        }
        clients[unitId] = client
        try {
            client.connect()
        } catch (error: Exception) {
            clients.remove(unitId, client)
            onConnectionChanged(unitId, false)
            scheduleReconnect(unitId, ip)
        }
    }

    private fun scheduleReconnect(unitId: Int, ip: String) {
        if (closed || addresses[unitId] != ip) return
        retryJobs.remove(unitId)?.let { handler.removeCallbacks(it) }
        val retry = Runnable {
            retryJobs.remove(unitId)
            if (!closed && addresses[unitId] == ip && clients[unitId] == null) {
                openSocket(unitId, ip)
            }
        }
        retryJobs[unitId] = retry
        handler.postDelayed(retry, 3000L)
    }

    fun disconnect(unitId: Int) {
        addresses.remove(unitId)
        retryJobs.remove(unitId)?.let { handler.removeCallbacks(it) }
        try { clients.remove(unitId)?.close() } catch (_: Exception) { }
        onConnectionChanged(unitId, false)
    }

    fun sendAction(unitId: Int, action: String, customerName: String = "", seconds: Long = 0L): Boolean {
        return send(unitId, JSONObject().apply {
            put("action", action)
            put("unitId", unitId)
            put("customerName", customerName)
            put("seconds", seconds)
        })
    }

    fun sendDisplayMessage(unitId: Int?, payload: JSONObject): Int {
        val targets = if (unitId == null) clients.keys.toList() else listOf(unitId)
        var sent = 0
        targets.forEach { id ->
            if (send(id, JSONObject(payload.toString()))) sent++
        }
        return sent
    }

    fun sendConfigUpdate(unitId: Int?, payload: JSONObject): Int =
        sendDisplayMessage(unitId, payload)

    fun requestSync(unitId: Int): Boolean = send(unitId, JSONObject().apply {
        put("action", "REQUEST_SYNC")
        put("unitId", unitId)
        put("requestId", "direct-sync-$unitId-${System.currentTimeMillis()}")
    })

    private fun send(unitId: Int, payload: JSONObject): Boolean {
        val socket = clients[unitId] ?: return false
        if (!socket.isOpen) return false
        return try {
            payload.put("token", authToken)
            socket.send(payload.toString())
            true
        } catch (error: Exception) {
            Log.w(TAG, "Unable to send command to TV $unitId", error)
            false
        }
    }

    fun isUnitOnline(unitId: Int): Boolean = clients[unitId]?.isOpen == true

    fun close() {
        closed = true
        handler.removeCallbacksAndMessages(null)
        retryJobs.clear()
        clients.values.forEach { try { it.close() } catch (_: Exception) { } }
        clients.clear()
        addresses.clear()
    }

    companion object {
        private const val TAG = "ElvanoDirectTV"
    }
}
