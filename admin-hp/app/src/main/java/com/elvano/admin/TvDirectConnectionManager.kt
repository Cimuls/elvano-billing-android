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

    fun connect(unitId: Int, ipAddress: String) {
        if (closed || unitId !in 1..6) return
        val ip = ipAddress.trim()
        if (ip.isBlank()) { disconnect(unitId); return }
        if (addresses[unitId] == ip && clients[unitId] != null) {
            Log.d(TAG, "TV $unitId already connecting/connected at $ip; skipping duplicate connect")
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
                    when (payload.optString("action")) {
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
                            onDeviceInfo(unitId, payload)
                            send(JSONObject().apply {
                                put("action", "PAIR"); put("unitId", unitId); put("token", authToken)
                            }.toString())
                        }
                        "CONFIG_ACK" -> onConfigAck(unitId, payload)
                        "HDMI_SWITCH_RESULT" -> if (payload.optInt("unitId", unitId) == unitId) onHdmiSwitchResult(unitId, payload)
                        "OTA_STATUS" -> if (payload.optInt("unitId", unitId) == unitId) onOtaStatus(unitId, payload)
                        "PAIR_ACK" -> {
                            if (payload.optString("status") == "PAIRED") {
                                retryAttempts.remove(unitId)
                                onConnectionChanged(unitId, true)
                                requestSync(unitId)
                                Log.i(TAG, "TV $unitId paired successfully; initial sync requested")
                            } else Log.w(TAG, "Pairing rejected for unit $unitId")
                        }
                    }
                } catch (error: Exception) { Log.w(TAG, "Invalid TV message", error) }
            }
            override fun onClose(code: Int, reason: String?, remote: Boolean) {
                if (clients[unitId] === this) {
                    clients.remove(unitId, this)
                    onConnectionChanged(unitId, false)
                    Log.w(TAG, "TV $unitId disconnected ($code): ${reason.orEmpty()}")
                    scheduleReconnect(unitId, ip)
                }
            }
            override fun onError(error: Exception?) {
                Log.w(TAG, "TV $unitId socket error", error)
                // Force the normal onClose path so one failed socket cannot remain
                // registered as the current client and suppress future reconnect attempts.
                handler.post { if (clients[unitId] === this) try { close() } catch (_: Exception) { } }
            }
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

    fun sendOpenTvClient(id: Int, targetScreen: String = "MAIN"): Boolean {
        if (!isUnitOnline(id)) return false
        val command = "OPEN_TV_CLIENT"
        val requestId = "open-tv-" + id + "-" + java.util.UUID.randomUUID()
        val target = if (targetScreen.equals("CONFIG", true)) "CONFIG" else "MAIN"
        val payload = JSONObject().apply {
            put("action", command); put("type", command)
            put("requestId", requestId); put("unitId", id)
            put("targetScreen", target); put("timestampMillis", System.currentTimeMillis())
        }
        val timeout = Runnable {
            commandTimeouts.remove(requestId)
            onCommandAck(id, JSONObject().apply {
                put("action", "COMMAND_ACK"); put("command", command); put("commandType", command)
                put("success", false); put("status", "TIMEOUT"); put("code", "TIMEOUT")
                put("unitId", id); put("requestId", requestId)
                put("message", "TV belum merespons perintah membuka aplikasi dalam 5 detik")
            })
        }
        commandTimeouts[requestId] = timeout
        handler.postDelayed(timeout, 5000L)
        if (!send(id, payload)) {
            commandTimeouts.remove(requestId)
            handler.removeCallbacks(timeout)
            return false
        }
        Log.i(TAG, "TX command=" + command + " unit=" + id + " requestId=" + requestId + " target=" + target)
        return true
    }
    fun sendStandbyImage(id: Int, url: String, sizeBytes: Long, sha256: String, version: Long): Boolean {
        if (!isUnitOnline(id) || !url.startsWith("http://")) return false
        val requestId = "standby-image-$id-" + java.util.UUID.randomUUID()
        val payload = JSONObject().apply {
            put("action", "SET_STANDBY_IMAGE"); put("type", "SET_STANDBY_IMAGE")
            put("requestId", requestId); put("unitId", id); put("url", url)
            put("sizeBytes", sizeBytes); put("sha256", sha256); put("version", version)
        }
        if (!send(id, payload)) return false
        val timeout = Runnable {
            commandTimeouts.remove(requestId)
            onCommandAck(id, JSONObject().apply {
                put("action", "COMMAND_ACK"); put("commandType", "SET_STANDBY_IMAGE")
                put("success", false); put("code", "TIMEOUT"); put("requestId", requestId)
                put("message", "TV belum menyelesaikan pemasangan gambar Standby")
            })
        }
        commandTimeouts[requestId] = timeout
        handler.postDelayed(timeout, 20_000L)
        return true
    }

    fun sendResetStandbyImage(id: Int): Boolean {
        if (!isUnitOnline(id)) return false
        val requestId = "reset-standby-$id-" + java.util.UUID.randomUUID()
        val payload = JSONObject().apply {
            put("action", "RESET_STANDBY_IMAGE"); put("type", "RESET_STANDBY_IMAGE")
            put("requestId", requestId); put("unitId", id)
        }
        if (!send(id, payload)) return false
        val timeout = Runnable {
            commandTimeouts.remove(requestId)
            onCommandAck(id, JSONObject().apply {
                put("action", "COMMAND_ACK"); put("commandType", "RESET_STANDBY_IMAGE")
                put("success", false); put("code", "TIMEOUT"); put("requestId", requestId)
                put("message", "TV belum mengonfirmasi reset gambar Standby")
            })
        }
        commandTimeouts[requestId] = timeout
        handler.postDelayed(timeout, 10_000L)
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
        if (!socket.isOpen) return false
        return try { payload.put("token", authToken); socket.send(payload.toString()); true }
        catch (error: Exception) { Log.w(TAG, "Send failed for unit $id", error); false }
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
        clients.clear(); addresses.clear(); discoveredAddresses.clear(); resolving.clear()
        try { if (multicastLock?.isHeld == true) multicastLock?.release() } catch (_: Exception) { }
        multicastLock = null
    }

    companion object {
        private const val TAG = "ElvanoWS"
        const val SERVICE_TYPE = "_elvano-tv._tcp."
    }
}
