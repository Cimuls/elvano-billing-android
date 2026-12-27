package com.elvano.admin

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.java_websocket.client.WebSocketClient
import org.java_websocket.handshake.ServerHandshake
import org.json.JSONObject
import java.net.URI
import java.util.concurrent.ConcurrentHashMap

/** Discovers Elvano TV hosts via NSD/mDNS and keeps one direct socket per unit. */
class TvDirectConnectionManager(
    context: Context,
    private val authToken: String,
    private val onConnectionChanged: (Int, Boolean) -> Unit,
    private val onSessionSync: (Int, JSONObject) -> Unit,
    private val onTvDiscovered: (Int, String) -> Unit = { _, _ -> },
    private val onConfigAck: (Int, JSONObject) -> Unit = { _, _ -> },
    private val onDeviceInfo: (Int, JSONObject) -> Unit = { _, _ -> },
    private val onHdmiSwitchResult: (Int, JSONObject) -> Unit = { _, _ -> },
    private val onOtaStatus: (Int, JSONObject) -> Unit = { _, _ -> },
    private val onCommandAck: (Int, JSONObject) -> Unit = { _, _ -> }
) {
    private val appContext = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val clients = ConcurrentHashMap<Int, WebSocketClient>()
    private val challenges = ConcurrentHashMap<Int, String>()
    private val pairedUnits = ConcurrentHashMap<Int, Boolean>()
    private val authorizedPairingUnits = ConcurrentHashMap.newKeySet<Int>()
    private val addresses = ConcurrentHashMap<Int, String>()
    private val discoveredAddresses = ConcurrentHashMap<Int, String>()
    private val retryJobs = ConcurrentHashMap<Int, Runnable>()
    private val retryAttempts = ConcurrentHashMap<Int, Int>()
    private val commandTimeouts = ConcurrentHashMap<String, Runnable>()
    private val resolving = ConcurrentHashMap.newKeySet<String>()
    private val nsdManager = appContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private var multicastLock: WifiManager.MulticastLock? = null
    @Volatile private var discoveryStarted = false
    @Volatile private var closed = false

    private val discoveryListener = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(type: String) { discoveryStarted = true }
        override fun onServiceFound(service: NsdServiceInfo) {
            if (!service.serviceType.trimEnd('.').equals(SERVICE_TYPE.trimEnd('.'), true)) return
            if (!resolving.add(service.serviceName)) return
            try {
                nsdManager.resolveService(service, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                        resolving.remove(info.serviceName)
                        Log.w(TAG, "Resolve failed: $errorCode")
                    }
                    override fun onServiceResolved(info: NsdServiceInfo) {
                        resolving.remove(info.serviceName)
                        val id = info.attributes["unitId"]?.toString(Charsets.UTF_8)?.toIntOrNull()
                        val ip = info.host?.hostAddress?.substringBefore('%')
                        if (id == null || id !in 1..6 || ip.isNullOrBlank()) return
                        discoveredAddresses[id] = ip
                        handler.post {
                            if (!closed) {
                                onTvDiscovered(id, ip)
                                connect(id, ip)
                            }
                        }
                    }
                })
            } catch (error: Exception) {
                resolving.remove(service.serviceName)
                Log.w(TAG, "Unable to resolve service", error)
            }
        }
        override fun onServiceLost(service: NsdServiceInfo) {
            resolving.remove(service.serviceName)
            val id = service.attributes["unitId"]?.toString(Charsets.UTF_8)?.toIntOrNull()
            if (id != null && id in 1..6) {
                val lostIp = discoveredAddresses.remove(id)
                if (lostIp != null && addresses[id] == lostIp) {
                    // mDNS advertisement loss alone does not prove the direct socket is dead.
                    Log.w(TAG, "TV $id advertisement lost at $lostIp; retaining saved address/socket")
                }
            }
        }
        override fun onStartDiscoveryFailed(type: String, errorCode: Int) {
            discoveryStarted = false
            Log.w(TAG, "NSD start failed: $errorCode")
            try { nsdManager.stopServiceDiscovery(this) } catch (_: Exception) { }
            scheduleDiscoveryRetry()
        }
        override fun onStopDiscoveryFailed(type: String, errorCode: Int) {
            discoveryStarted = false
            Log.w(TAG, "NSD stop failed: $errorCode")
        }
        override fun onDiscoveryStopped(type: String) { discoveryStarted = false }
    }

    fun startDiscovery() {
        if (closed || discoveryStarted) return
        try {
            if (multicastLock == null) multicastLock = wifiManager.createMulticastLock("ElvanoAdminNsd").apply {
                setReferenceCounted(false)
            }
            if (multicastLock?.isHeld != true) multicastLock?.acquire()
            nsdManager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discoveryListener)
        } catch (error: Exception) {
            Log.e(TAG, "Unable to start NSD discovery", error)
            scheduleDiscoveryRetry()
        }
    }

    private fun scheduleDiscoveryRetry() {
        if (!closed) handler.postDelayed({ if (!closed && !discoveryStarted) startDiscovery() }, 5000L)
    }

    /** First-time pairing is opt-in: Admin must scan the physical TV setup QR first. */
    fun authorizePairing(unitId: Int) {
        if (unitId !in 1..6 || closed) return
        authorizedPairingUnits.add(unitId)
        val challenge = challenges[unitId]
        val socket = clients[unitId]
        if (challenge != null && pairedUnits[unitId] == false && socket?.isOpen == true) {
            sendPairHandshake(unitId, socket, challenge, paired = false)
        }
    }

    private fun sendPairHandshake(
        unitId: Int,
        socket: WebSocketClient,
        challenge: String,
        paired: Boolean
    ) {
        if (!socket.isOpen) return
        val pair = JSONObject().apply {
            put("action", "PAIR")
            put("unitId", unitId)
            put("requestId", "pair-$unitId-" + java.util.UUID.randomUUID())
        }
        if (paired) {
            authorizedPairingUnits.remove(unitId)
            pair.put("proof", TvSocketAuth.sign(authToken, challenge, pair))
        } else {
            if (!authorizedPairingUnits.remove(unitId)) {
                Log.w(TAG, "TV $unitId is unpaired; scan its setup QR before sending pairing credential")
                return
            }
            // One-time token transfer is gated by an explicit physical QR scan.
            pair.put("token", authToken)
        }
        socket.send(pair.toString())
    }

    fun connect(unitId: Int, ipAddress: String) {
        if (closed || unitId !in 1..6) return
        val ip = ipAddress.trim()
        if (ip.isBlank()) { disconnect(unitId); return }
        if (addresses[unitId] == ip && clients[unitId] != null) {
            Log.d(TAG, "TV $unitId already connecting/connected at $ip; skipping duplicate connect")
            return
        }
        addresses[unitId] = ip
        challenges.remove(unitId)
        retryJobs.remove(unitId)?.let { handler.removeCallbacks(it) }
        try { clients.remove(unitId)?.close() } catch (_: Exception) { }
        onConnectionChanged(unitId, false)
        openSocket(unitId, ip)
    }

    private fun openSocket(unitId: Int, ip: String) {
        if (closed || addresses[unitId] != ip) return
        val host = if (ip.contains(":") && !ip.startsWith("[")) "[$ip]" else ip
        val client = object : WebSocketClient(URI("ws://$host:8080")) {
            override fun onOpen(handshake: ServerHandshake?) {
                if (closed || clients[unitId] !== this) { close(); return }
                Log.i(TAG, "TCP connected to TV $unitId at $ip; waiting for TV_HOST_READY")
            }
            override fun onMessage(message: String?) {
                if (message.isNullOrBlank()) return
                try {
                    val payload = JSONObject(message)
                    val incomingAction = payload.optString("action")
                    if (incomingAction != "TV_HOST_READY") {
                        val challenge = challenges[unitId]
                        if (challenge.isNullOrBlank() || !TvSocketAuth.verify(authToken, challenge, payload)) {
                            Log.w(TAG, "Rejected unauthenticated TV response from unit $unitId")
                            return
                        }
                    }
                    when (incomingAction) {
                        "SESSION_SYNC", "ACTIVE_SESSION_SNAPSHOT" -> {
                            val n = payload.optInt("unitId", unitId)
                            if (n == unitId || payload.optString("unitId") == "U$unitId") onSessionSync(unitId, payload)
                        }
                        "COMMAND_ACK" -> {
                            val requestId = payload.optString("requestId")
                            commandTimeouts.remove(requestId)?.let { handler.removeCallbacks(it) }
                            Log.i(TAG, "TV $unitId COMMAND_ACK received: " + payload.optString("command") + " / " + payload.optString("status"))
                            onCommandAck(unitId, payload)
                        }
                        "TV_HOST_READY" -> {
                            val advertisedUnit = payload.optInt("unitId", unitId)
                            if (advertisedUnit !in 1..6) { close(1008, "Invalid TV unit ID"); return }
                            if (advertisedUnit != unitId) {
                                clients.remove(unitId, this)
                                addresses.remove(unitId, ip)
                                onConnectionChanged(unitId, false)
                                close()
                                onTvDiscovered(advertisedUnit, ip)
                                connect(advertisedUnit, ip)
                                return
                            }
                            val challenge = payload.optString("challenge")
                            if (challenge.isBlank()) {
                                close(1008, "TV did not provide an authentication challenge")
                                return
                            }
                            val paired = payload.optBoolean("paired", false)
                            challenges[unitId] = challenge
                            pairedUnits[unitId] = paired
                            onDeviceInfo(unitId, payload)
                            sendPairHandshake(unitId, this, challenge, paired)
                        }
                        "CONFIG_ACK" -> onConfigAck(unitId, payload)
                        "HDMI_SWITCH_RESULT" -> if (payload.optInt("unitId", unitId) == unitId) onHdmiSwitchResult(unitId, payload)
                        "OTA_STATUS" -> if (payload.optInt("unitId", unitId) == unitId) onOtaStatus(unitId, payload)
                        "PAIR_ACK" -> {
                            if (payload.optString("status") == "PAIRED") {
                                retryAttempts.remove(unitId)
                                onConnectionChanged(unitId, true)
                                Log.i(TAG, "TV $unitId paired successfully")
                                requestSync(unitId)
                            } else Log.w(TAG, "Pairing rejected for unit $unitId")
                        }
                    }
                } catch (error: Exception) { Log.w(TAG, "Invalid TV message", error) }
            }
            override fun onClose(code: Int, reason: String?, remote: Boolean) {
                if (clients[unitId] === this) {
                    clients.remove(unitId, this)
                    challenges.remove(unitId)
                    pairedUnits.remove(unitId)
                    onConnectionChanged(unitId, false)
                    Log.w(TAG, "TV $unitId disconnected ($code): ${reason.orEmpty()}")
                    scheduleReconnect(unitId, ip)
                }
            }
            override fun onError(error: Exception?) { Log.w(TAG, "TV $unitId socket error", error) }
        }
        client.setConnectionLostTimeout(20)
        clients[unitId] = client
        try { client.connect() } catch (error: Exception) {
            clients.remove(unitId, client)
            onConnectionChanged(unitId, false)
            scheduleReconnect(unitId, ip)
        }
    }

    private fun scheduleReconnect(id: Int, ip: String) {
        if (closed || addresses[id] != ip) return
        retryJobs.remove(id)?.let { handler.removeCallbacks(it) }
        val attempt = (retryAttempts[id] ?: 0).coerceAtMost(5)
        val delayMs = (1000L shl attempt).coerceAtMost(30_000L)
        retryAttempts[id] = (attempt + 1).coerceAtMost(5)
        val job = Runnable {
            retryJobs.remove(id)
            if (!closed && addresses[id] == ip && clients[id] == null) {
                Log.i(TAG, "Reconnect TV $id attempt ${attempt + 1} after ${delayMs}ms")
                openSocket(id, ip)
            }
        }
        retryJobs[id] = job
        handler.postDelayed(job, delayMs)
    }

    fun disconnect(id: Int) {
        addresses.remove(id)
        retryAttempts.remove(id)
        authorizedPairingUnits.remove(id)
        pairedUnits.remove(id)
        challenges.remove(id)
        retryJobs.remove(id)?.let { handler.removeCallbacks(it) }
        try { clients.remove(id)?.close() } catch (_: Exception) { }
        onConnectionChanged(id, false)
    }

    fun sendAction(
        id: Int, action: String, customerName: String = "", seconds: Long = 0L,
        mode: String = "PAKET", startTimeMillis: Long = 0L, sessionId: String = ""
    ): Boolean {
        // Keep the wire command aligned with BillingOverlayService.handleHostCommand().
        val command = action
        val requestId = "admin-$id-${System.currentTimeMillis()}-${java.util.UUID.randomUUID()}"
        val payload = JSONObject().apply {
            put("action", command); put("type", command); put("protocolVersion", 2)
            put("unitId", id); put("customerName", customerName); put("seconds", seconds)
            put("timestampEpoch", System.currentTimeMillis())
            put("requestId", requestId)
            if (action == "START") {
                put("mode", if (mode.equals("OPEN", true)) "OPEN" else "PAKET")
                if (mode.equals("OPEN", true)) put("startTimeMillis", startTimeMillis.takeIf { it > 0L } ?: System.currentTimeMillis())
                if (sessionId.isNotBlank()) put("sessionId", sessionId)
            }
        }
        if (!send(id, payload)) return false
        val timeout = Runnable {
            commandTimeouts.remove(requestId)
            onCommandAck(id, JSONObject().apply {
                put("action", "COMMAND_ACK"); put("command", command); put("status", "TIMEOUT")
                put("unitId", id); put("requestId", requestId)
                put("message", "TV belum merespons perintah $command dalam 5 detik")
            })
        }
        commandTimeouts[requestId] = timeout
        handler.postDelayed(timeout, 5000L)
        Log.i(TAG, "TX command=$command unit=$id requestId=$requestId")
        return true
    }

    fun sendReduceTime(
        id: Int, requestId: String, sessionId: String, baseVersion: Long,
        removedSeconds: Long, newEndTimeMillis: Long, removedCost: Long,
        newTotalCost: Long, newVersion: Long, updatedAtMillis: Long
    ): Boolean = send(id, JSONObject().apply {
        put("action", "REDUCE_TIME"); put("type", "REDUCE_TIME"); put("protocolVersion", 2)
        put("unitId", id); put("requestId", requestId); put("sessionId", sessionId)
        put("baseVersion", baseVersion); put("removedSeconds", removedSeconds)
        put("newEndTimeMillis", newEndTimeMillis); put("removedCost", removedCost.coerceAtLeast(0L))
        put("newTotalCost", newTotalCost.coerceAtLeast(0L)); put("newVersion", newVersion)
        put("updatedAtMillis", updatedAtMillis)
    })

    fun sendOtaUpdate(id: Int, manifestUrl: String): Boolean {
        if (!manifestUrl.startsWith("https://github.com/")) return false
        return send(id, JSONObject().apply {
            put("action", "OTA_UPDATE")
            put("unitId", id)
            put("manifestUrl", manifestUrl)
            put("requestId", "ota-" + id + "-" + System.currentTimeMillis())
        })
    }

    fun sendHdmiSwitch(id: Int): Boolean = send(id, JSONObject().apply {
        put("action", "HDMI_SWITCH")
        put("unitId", id)
        put("requestId", "hdmi-" + id + "-" + System.currentTimeMillis())
    })

    fun sendDisplayMessage(id: Int?, payload: JSONObject): Int {
        val targets = if (id == null) clients.keys.toList() else listOf(id)
        var count = 0
        targets.forEach { if (send(it, JSONObject(payload.toString()))) count++ }
        return count
    }

    fun sendConfigUpdate(id: Int?, payload: JSONObject): Int = sendDisplayMessage(id, payload)

    fun requestSync(id: Int): Boolean = send(id, JSONObject().apply {
        put("action", "REQUEST_SYNC"); put("unitId", id)
        put("requestId", "direct-sync-" + id + "-" + System.currentTimeMillis())
    })

    private fun send(id: Int, payload: JSONObject): Boolean {
        val socket = clients[id] ?: return false
        val challenge = challenges[id] ?: return false
        if (!socket.isOpen) return false
        return try {
            payload.put("unitId", id)
            if (payload.optString("requestId").isBlank()) {
                payload.put("requestId", "admin-$id-" + java.util.UUID.randomUUID())
            }
            payload.put("timestampEpoch", System.currentTimeMillis())
            payload.remove("token")
            payload.remove("proof")
            payload.put("proof", TvSocketAuth.sign(authToken, challenge, payload))
            socket.send(payload.toString())
            true
        } catch (error: Exception) {
            Log.w(TAG, "Authenticated send failed for unit $id", error)
            false
        }
    }

    fun isUnitOnline(id: Int): Boolean = clients[id]?.isOpen == true

    fun close() {
        closed = true
        handler.removeCallbacksAndMessages(null)
        commandTimeouts.clear()
        if (discoveryStarted) try { nsdManager.stopServiceDiscovery(discoveryListener) } catch (_: Exception) { }
        discoveryStarted = false
        retryJobs.clear()
        retryAttempts.clear()
        clients.values.forEach { try { it.close() } catch (error: Exception) { Log.w(TAG, "Socket close failed", error) } }
        clients.clear(); challenges.clear(); pairedUnits.clear(); authorizedPairingUnits.clear(); addresses.clear(); discoveredAddresses.clear(); resolving.clear()
        try { if (multicastLock?.isHeld == true) multicastLock?.release() } catch (_: Exception) { }
        multicastLock = null
    }

    companion object {
        private const val TAG = "ElvanoWS"
        const val SERVICE_TYPE = "_elvano-tv._tcp."
    }
}
