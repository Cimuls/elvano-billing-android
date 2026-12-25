package com.elvano.tvclient

import com.elvano.tvclient.ui.ElvanoTheme
import com.elvano.tvclient.model.TvDisplayConfig
import com.elvano.tvclient.ui.TvUiComponents

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.BitmapFactory
import android.util.Base64
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import org.java_websocket.WebSocket
import org.java_websocket.client.WebSocketClient
import org.java_websocket.handshake.ServerHandshake
import org.json.JSONObject
import java.net.URI
import java.util.Locale
import com.elvano.tvclient.data.ElvanoSessionDatabase
import com.elvano.tvclient.data.SessionEntity
import com.elvano.tvclient.data.SessionRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BillingOverlayService : Service(), TextToSpeech.OnInitListener {

    private lateinit var windowManager: WindowManager
    private var overlayView: LinearLayout? = null
    private var lockView: View? = null
    private var messageView: FrameLayout? = null
    private var messageDismissRunnable: Runnable? = null
    private var tts: TextToSpeech? = null
    private var wsClient: WebSocketClient? = null
    private var hostServer: TvHostWebSocketServer? = null
    private var serverUrl: String? = null
    private var reconnectAttempt = 0
    private var reconnectEnabled = false
    private val reconnectRunnable = Runnable {
        val url = serverUrl
        if (reconnectEnabled && !url.isNullOrBlank() && wsClient?.isOpen != true) {
            connectWebSocket(url)
        }
    }
    private var tone: ToneGenerator? = null

    private lateinit var tvHeader: TextView
    private lateinit var tvStatus: TextView
    private lateinit var tvTimer: TextView
    private val mainHandler = Handler(Looper.getMainLooper())
    private var currentUnitId = 1
    private var remainingSec = 0L
    private var sessionTotalSec = 0L
    private var currentLabel = "Player"
    private var isPaused = false
    private var alarmActive = false
    private lateinit var sessionRepository: SessionRepository
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var sessionStartedAtEpoch = 0L
    private var sessionEndAtEpoch = 0L
    private var pausedRemainingMs = 0L
    private var sessionStatus = "IDLE"
    private var sessionRestoreStarted = false

    private val timerRunnable = object : Runnable {
        override fun run() {
            if (sessionStatus != "RUNNING") return
            val remainingMs = (sessionEndAtEpoch - System.currentTimeMillis()).coerceAtLeast(0L)
            remainingSec = (remainingMs + 999L) / 1000L
            renderTimerValue()
            if (remainingMs <= 0L) {
                serviceScope.launch {
                    val state = sessionRepository.current(currentUnitId)
                    withContext(Dispatchers.Main) { state?.let { applySessionState(it) } }
                }
            } else {
                mainHandler.postDelayed(this, 1000L)
            }
        }
    }

    private val alarmRunnable = object : Runnable {
        override fun run() {
            if (!alarmActive) return
            playDoubleBeep()
            mainHandler.postDelayed({
                if (alarmActive) speak("Perhatian, Unit $currentUnitId sudah habis. Silakan hubungi kasir Elvano Station.")
            }, 900L)
            mainHandler.postDelayed(this, 15_000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        sessionRepository = SessionRepository(ElvanoSessionDatabase.get(this).sessionDao())
        tts = TextToSpeech(this, this)
        tone = ToneGenerator(AudioManager.STREAM_ALARM, 90)
        startForegroundNotification()
        createOverlayView()
        startTvHostServer()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        currentUnitId = intent?.getIntExtra("unit_id", currentUnitId) ?: currentUnitId
        if (intent == null) {
            currentUnitId = getSharedPreferences("elvano_tv", Context.MODE_PRIVATE)
                .getInt("unit_id", currentUnitId)
        }
        if (!sessionRestoreStarted) {
            sessionRestoreStarted = true
            restorePersistedSession()
        }
        refreshConfiguredOverlay()
        when (intent?.action) {
            "CONNECT" -> {
                val ip = intent.getStringExtra("server_ip")
                    ?: getSharedPreferences("elvano_tv", Context.MODE_PRIVATE).getString("server_ip", null)
                if (!ip.isNullOrBlank()) {
                    getSharedPreferences("elvano_tv", Context.MODE_PRIVATE).edit()
                        .putInt("unit_id", currentUnitId).putString("server_ip", ip).apply()
                    connectWebSocket("ws://$ip:8080")
                }
            }
            "TEST" -> {
                val seconds = intent.getLongExtra("seconds", 15L).coerceAtLeast(1L)
                startPersistedSession("Test User", seconds)
            }
            null -> {
                // START_STICKY may recreate the service with a null Intent.
                val prefs = getSharedPreferences("elvano_tv", Context.MODE_PRIVATE)
                currentUnitId = prefs.getInt("unit_id", currentUnitId)
                val ip = prefs.getString("server_ip", null)
                if (!ip.isNullOrBlank()) connectWebSocket("ws://$ip:8080")
            }
        }
        return START_STICKY
    }

    /**
     * Each TV exposes its own command endpoint. The legacy outbound connection to
     * the cashier remains enabled during migration so existing installations keep working.
     */
    private fun startTvHostServer() {
        try {
            val host = TvHostWebSocketServer(
                port = 8080,
                unitIdProvider = { currentUnitId }
            ) { connection, message ->
                mainHandler.post { handleHostCommand(connection, message) }
            }
            hostServer = host
            host.start()
        } catch (error: Exception) {
            hostServer = null
            android.util.Log.e("ElvanoTvHost", "Unable to start TV WebSocket host on port 8080", error)
        }
    }

    private fun handleHostCommand(connection: WebSocket, rawMessage: String) {
        if (rawMessage.startsWith("REGISTER:")) {
            val requestedUnit = rawMessage.removePrefix("REGISTER:").trim().toIntOrNull()
            if (requestedUnit != null && requestedUnit != currentUnitId) {
                connection.close(1008, "Unit ID mismatch")
            }
            return
        }

        val json = try { JSONObject(rawMessage) } catch (_: Exception) { return }
        val hostPrefs = getSharedPreferences("elvano_tv", Context.MODE_PRIVATE)
        val expectedToken = hostPrefs.getString("host_auth_token", "").orEmpty()
        val suppliedToken = json.optString("token")
        val action = json.optString("action").ifBlank { json.optString("type") }

        // First direct connection pairs the TV to this Admin installation.
        // Once paired, only the same token is accepted.
        if (action == "PAIR") {
            if (suppliedToken.length < 32 ||
                (expectedToken.isNotBlank() && !java.security.MessageDigest.isEqual(
                    expectedToken.toByteArray(Charsets.UTF_8),
                    suppliedToken.toByteArray(Charsets.UTF_8)
                ))) {
                connection.close(1008, "Pairing rejected")
                return
            }
            hostPrefs.edit().putString("host_auth_token", suppliedToken).apply()
            try {
                connection.send(JSONObject().apply {
                    put("action", "PAIR_ACK")
                    put("status", "PAIRED")
                    put("unitId", currentUnitId)
                }.toString())
            } catch (_: Exception) { }
            return
        }
        if (expectedToken.isBlank() || !java.security.MessageDigest.isEqual(
                expectedToken.toByteArray(Charsets.UTF_8),
                suppliedToken.toByteArray(Charsets.UTF_8)
            )) {
            connection.close(1008, "Authentication required")
            return
        }

        val requestedUnit = json.optInt("unitId", currentUnitId)
        if (requestedUnit != currentUnitId) {
            connection.close(1008, "Unit ID mismatch")
            return
        }

        if (action == "REQUEST_SYNC") {
            serviceScope.launch {
                val state = sessionRepository.current(currentUnitId)
                val response = JSONObject().apply {
                    put("action", "SESSION_SYNC")
                    put("requestId", json.optString("requestId"))
                    put("unitId", currentUnitId)
                    put("serverTimeEpoch", System.currentTimeMillis())
                    put("session", if (state == null) JSONObject.NULL else JSONObject().apply {
                        put("sessionId", state.sessionId)
                        put("customerName", state.customerName)
                        put("status", state.status)
                        put("startedAtEpoch", state.startedAtEpoch)
                        put("endAtEpoch", state.endAtEpoch)
                        put("pausedRemainingMs", state.pausedRemainingMs)
                        put("totalDurationMs", state.totalDurationMs)
                        put("remainingMs", state.remainingMs())
                        put("updatedAtEpoch", state.updatedAtEpoch)
                        put("revision", state.revision)
                    })
                }
                try { if (connection.isOpen) connection.send(response.toString()) } catch (_: Exception) { }
            }
            return
        }

        handleCommand(rawMessage)
        // REQUEST_SYNC is the authoritative confirmation path after command delivery.
        val ack = JSONObject().apply {
            put("action", "COMMAND_ACK")
            put("command", action)
            put("status", "ACCEPTED")
            put("unitId", currentUnitId)
            put("receivedAtEpoch", System.currentTimeMillis())
        }
        try { if (connection.isOpen) connection.send(ack.toString()) } catch (_: Exception) { }
    }

    private fun startForegroundNotification() {
        val channelId = "elvano_tv_overlay"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId, "Elvano Billing TV", NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Elvano TV Client")
            .setContentText("Overlay billing aktif")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                101,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(101, notification)
        }
    }

    private fun createOverlayView() {
        if (overlayView != null) return
        renderConfiguredOverlay()
        updateHeader("STANDBY")
    }

    private fun renderConfiguredOverlay() {
        val config = TvDisplayConfig.load(this)
        val status = when {
            remainingSec <= 0L && alarmActive -> "EXPIRED"
            remainingSec in 1L..(config.warningStage2Minutes.coerceAtLeast(1) * 60L) -> "WARNING"
            else -> "ACTIVE"
        }
        val timeText = when {
            alarmActive -> "HABIS"
            remainingSec > 0L -> String.format(Locale.US, "%02d:%02d:%02d",
                remainingSec / 3600L, (remainingSec % 3600L) / 60L, remainingSec % 60L)
            else -> "--:--:--"
        }
        val consoleType = when (currentUnitId) {
            in 1..4 -> "PS3"
            5 -> "PS4"
            6 -> "STEAM DECK"
            else -> "GAMING"
        }
        val costText = currentCostText()
        val card = TvUiComponents.createOverlayCard(
            this, config, "UNIT $currentUnitId", consoleType, timeText, costText, status
        )
        val gravity = when (config.overlayPosition.uppercase(Locale.ROOT)) {
            "TOP_LEFT" -> Gravity.TOP or Gravity.START
            "BOTTOM_LEFT" -> Gravity.BOTTOM or Gravity.START
            "BOTTOM_RIGHT" -> Gravity.BOTTOM or Gravity.END
            else -> Gravity.TOP or Gravity.END
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            this.gravity = gravity
            x = TvUiComponents.dpToPx(this@BillingOverlayService, config.offsetXDp.coerceIn(0, 100))
            y = TvUiComponents.dpToPx(this@BillingOverlayService, config.offsetYDp.coerceIn(0, 100))
        }
        overlayView?.let { try { windowManager.removeView(it) } catch (_: Exception) {} }
        overlayView = card
        tvHeader = card.findViewWithTag("tv_header")
        tvStatus = card.findViewWithTag("tv_status")
        tvTimer = card.findViewWithTag("tv_timer")
        windowManager.addView(card, params)
        applyOverlayStyle(loadOverlayStyle(), false)
    }

    private fun refreshConfiguredOverlay() {
        if (overlayView == null) return
        renderConfiguredOverlay()
        updateHeader(lastHeaderStatus)
        if (::tvTimer.isInitialized && remainingSec > 0L) {
            tvTimer.text = String.format(Locale.US, "%02d:%02d:%02d",
                remainingSec / 3600L, (remainingSec % 3600L) / 60L, remainingSec % 60L)
        }
    }

    private fun connectWebSocket(url: String) {
        serverUrl = url
        reconnectEnabled = true
        mainHandler.removeCallbacks(reconnectRunnable)
        try { wsClient?.close() } catch (_: Exception) {}
        wsClient = null

        try {
            val client = object : WebSocketClient(URI(url)) {
                override fun onOpen(handshakedata: ServerHandshake?) {
                    reconnectAttempt = 0
                    mainHandler.removeCallbacks(reconnectRunnable)
                    try {
                        send("REGISTER:$currentUnitId")
                        mainHandler.post { updateHeader("ONLINE") }
                    } catch (_: Exception) {
                        scheduleReconnect()
                    }
                }

                override fun onMessage(message: String?) {
                    if (!message.isNullOrBlank()) {
                        mainHandler.post { handleCommand(message) }
                    }
                }

                override fun onClose(code: Int, reason: String?, remote: Boolean) {
                    mainHandler.post {
                        updateHeader("OFFLINE • MENYAMBUNG ULANG")
                        scheduleReconnect()
                    }
                }

                override fun onError(ex: Exception?) {
                    mainHandler.post {
                        updateHeader("KONEKSI TERGANGGU")
                        scheduleReconnect()
                    }
                }
            }
            wsClient = client
            client.connect()
        } catch (_: Exception) {
            updateHeader("MENCOBA KONEKSI")
            scheduleReconnect()
        }
    }

    private fun scheduleReconnect() {
        if (!reconnectEnabled || serverUrl.isNullOrBlank()) return
        mainHandler.removeCallbacks(reconnectRunnable)
        // Exponential backoff: 2, 4, 8, 16, then max 30 seconds.
        val delaySeconds = (2L shl reconnectAttempt.coerceAtMost(4)).coerceAtMost(30L)
        reconnectAttempt = (reconnectAttempt + 1).coerceAtMost(5)
        mainHandler.postDelayed(reconnectRunnable, delaySeconds * 1000L)
    }

    private fun handleCommand(rawJson: String) {
        try {
            val json = JSONObject(rawJson)
            when (json.optString("action").ifBlank { json.optString("type") }) {
                "HOST_AUTH" -> {
                    val token = json.optString("token")
                    if (token.length >= 32) {
                        getSharedPreferences("elvano_tv", Context.MODE_PRIVATE).edit()
                            .putString("host_auth_token", token).apply()
                    }
                }
                "REQUEST_SYNC" -> sendSessionSync(wsClient, json.optString("requestId"))
                "CONFIG_UPDATE" -> {
                    TvDisplayConfig.save(this, rawJson)
                    refreshConfiguredOverlay()
                    applyOverlayStyle(json, true)
                }
                "START" -> startPersistedSession(
                    json.optString("customerName", "Player"),
                    json.optLong("seconds", 3600L).coerceAtLeast(0L)
                )
                "PAUSE" -> mutateSession { sessionRepository.pause(currentUnitId) }
                "RESUME" -> mutateSession { sessionRepository.resume(currentUnitId) }
                "ADD_TIME" -> mutateSession {
                    sessionRepository.adjust(currentUnitId, json.optLong("seconds", 900L).coerceAtLeast(0L))
                }
                "SUB_TIME" -> mutateSession {
                    sessionRepository.adjust(currentUnitId, -json.optLong("seconds", 900L).coerceAtLeast(0L))
                }
                "STOP" -> {
                    val closing = json.optJSONObject("closingMessage")
                    if (closing != null) showMessageOverlay(closing)
                    stopSession()
                }
                "OPENING_MESSAGE" -> showMessageOverlay(json)
                "CLOSING_MESSAGE" -> showMessageOverlay(json)
                "ALERT" -> showMessageOverlay(json)
                "DISMISS_MESSAGE" -> dismissMessageOverlay()
                "OVERLAY_STYLE" -> applyOverlayStyle(json, true)
            }
        } catch (_: Exception) {
            // Abaikan pesan yang bukan JSON/perintah valid.
        }
    }

    private fun sendSessionSync(connection: WebSocket?, requestId: String = "") {
        if (connection == null || !connection.isOpen) return
        serviceScope.launch {
            val state = sessionRepository.current(currentUnitId)
            val response = JSONObject().apply {
                put("action", "SESSION_SYNC")
                put("requestId", requestId)
                put("unitId", currentUnitId)
                put("serverTimeEpoch", System.currentTimeMillis())
                put("session", if (state == null) JSONObject.NULL else JSONObject().apply {
                    put("sessionId", state.sessionId)
                    put("customerName", state.customerName)
                    put("status", state.status)
                    put("startedAtEpoch", state.startedAtEpoch)
                    put("endAtEpoch", state.endAtEpoch)
                    put("pausedRemainingMs", state.pausedRemainingMs)
                    put("totalDurationMs", state.totalDurationMs)
                    put("remainingMs", state.remainingMs())
                    put("updatedAtEpoch", state.updatedAtEpoch)
                    put("revision", state.revision)
                })
            }
            try { if (connection.isOpen) connection.send(response.toString()) } catch (_: Exception) { }
        }
    }

    private fun restorePersistedSession() {
        serviceScope.launch {
            val state = sessionRepository.current(currentUnitId)
            withContext(Dispatchers.Main) {
                if (state != null) applySessionState(state)
            }
        }
    }

    private fun startPersistedSession(label: String, seconds: Long) {
        serviceScope.launch {
            val state = sessionRepository.start(currentUnitId, label, seconds)
            withContext(Dispatchers.Main) { applySessionState(state, showOpening = true) }
        }
    }

    private fun mutateSession(operation: suspend () -> SessionEntity?) {
        serviceScope.launch {
            val state = operation()
            withContext(Dispatchers.Main) {
                if (state != null) applySessionState(state)
            }
        }
    }

    private fun applySessionState(state: SessionEntity, showOpening: Boolean = false) {
        sessionStartedAtEpoch = state.startedAtEpoch
        sessionEndAtEpoch = state.endAtEpoch
        pausedRemainingMs = state.pausedRemainingMs
        sessionStatus = state.status
        currentLabel = state.customerName
        sessionTotalSec = state.totalDurationMs / 1000L
        isPaused = state.status == "PAUSED"
        remainingSec = (state.remainingMs() + 999L) / 1000L

        mainHandler.removeCallbacks(timerRunnable)
        when (state.status) {
            "RUNNING" -> {
                stopAlarm()
                removeLock()
                if (showOpening) {
                    val opening = getSharedPreferences("elvano_tv", Context.MODE_PRIVATE)
                        .getString("opening_message_json", null)
                    if (!opening.isNullOrBlank()) {
                        try { showMessageOverlay(JSONObject(opening)) } catch (_: Exception) { }
                    }
                }
                updateHeader(currentLabel)
                refreshConfiguredOverlay()
                applyOverlayStyle(loadOverlayStyle(), false)
                mainHandler.post(timerRunnable)
            }
            "PAUSED" -> {
                stopAlarm()
                removeLock()
                updateHeader("PAUSED")
                renderTimerValue()
            }
            "EXPIRED" -> {
                remainingSec = 0L
                renderTimerValue()
                updateHeader("WAKTU HABIS")
                showLockScreen()
                startAlarm()
            }
            else -> {
                remainingSec = 0L
                stopAlarm()
                removeLock()
                updateHeader("STANDBY")
                renderTimerValue()
            }
        }
        overlayView?.findViewWithTag<TextView>("tv_cost")?.text = currentCostText()
    }

    private fun renderTimerValue() {
        if (!::tvTimer.isInitialized) return
        val value = if (sessionStatus == "EXPIRED") 0L else remainingSec
        tvTimer.text = if (sessionStatus == "IDLE") "--:--:--" else String.format(
            Locale.US, "%02d:%02d:%02d",
            value / 3600L, (value % 3600L) / 60L, value % 60L
        )
        overlayView?.findViewWithTag<TextView>("tv_cost")?.text = currentCostText()
        if (remainingSec in 1L..300L && remainingSec % 2L == 0L && ::tvStatus.isInitialized) {
            tvStatus.setTextColor(Color.parseColor("#EF4444"))
        }
    }

    private fun loadOverlayStyle(): JSONObject {
        val raw = getSharedPreferences("elvano_tv", Context.MODE_PRIVATE).getString("overlay_style_json", null)
        return try { if (raw.isNullOrBlank()) JSONObject() else JSONObject(raw) } catch (_: Exception) { JSONObject() }
    }

    private var lastHeaderStatus = "STANDBY"

    private fun updateHeader(status: String) {
        lastHeaderStatus = status
        if (!::tvHeader.isInitialized) return
        val style = loadOverlayStyle()
        val prefix = style.optString("headerText", "ELVANO STATION").trim()
        tvHeader.text = "UNIT $currentUnitId"
        if (::tvStatus.isInitialized) {
            val statusColor = when {
                status.contains("HABIS") -> Color.parseColor("#EF4444")
                status.contains("OFFLINE") || status.contains("TERGANGGU") ||
                    status.contains("MENCOBA") || status.contains("ULANG") ->
                    Color.parseColor("#F59E0B")
                status == "STANDBY" || status == "PAUSED" ||
                    status == "ONLINE" || wsClient?.isOpen == true ->
                    Color.parseColor("#A3E635")
                else -> Color.parseColor("#94A3B8")
            }
            tvStatus.setTextColor(statusColor)
        }
    }

    private fun currentCostText(): String {
        val config = TvDisplayConfig.load(this)
        val rate = when (currentUnitId) {
            in 1..4 -> config.ratePs3PerHour
            5 -> config.ratePs4PerHour
            else -> config.rateSteamDeckPerHour
        }
        val elapsed = (sessionTotalSec - remainingSec).coerceAtLeast(0L)
        val halfHours = kotlin.math.ceil(elapsed / 1800.0).toLong()
        return "Rp${halfHours * (rate / 2)}"
    }

    private fun styledBackgroundColor(): Int {
        val style = loadOverlayStyle()
        val base = safeColor(style.optString("backgroundColor", "#0F172A"), ElvanoTheme.BgPrimary)
        val alpha = style.optInt("backgroundAlpha", 80).coerceIn(20, 100) * 255 / 100
        return Color.argb(alpha, Color.red(base), Color.green(base), Color.blue(base))
    }

    private fun applyOverlayStyle(json: JSONObject, persist: Boolean) {
        if (persist) getSharedPreferences("elvano_tv", Context.MODE_PRIVATE).edit()
            .putString("overlay_style_json", json.toString()).apply()
        if (!::tvHeader.isInitialized || !::tvTimer.isInitialized) return
        val headerColor = safeColor(json.optString("headerTextColor", json.optString("accentColorHex", "#00E5FF")), ElvanoTheme.ElectricBlueGlow)
        val timerColor = safeColor(json.optString("timerTextColor", "#FFFFFF"), Color.WHITE)
        // Warna dan ukuran judul diterapkan ke brand, bukan label unit.
        overlayView?.findViewWithTag<TextView>("tv_brand")?.apply {
            setTextColor(headerColor)
            textSize = json.optDouble("headerTextSize", 16.0).toFloat().coerceIn(12f, 32f)
        }
        tvHeader.setTextColor(headerColor)
        tvTimer.setTextColor(timerColor)
        tvTimer.textSize = json.optDouble("timerTextSize", 24.0).toFloat().coerceIn(18f, 72f)
        updateHeader(lastHeaderStatus)
    }

    private fun showMessageOverlay(json: JSONObject) {
        dismissMessageOverlay()
        val text = json.optString("text", "").trim()
        if (text.isBlank()) return

        val background = safeColor(json.optString("backgroundColor", "#172033"), Color.rgb(23, 32, 51))
        val foreground = safeColor(json.optString("textColor", "#FFFFFF"), Color.WHITE)

        // Pesan dibuat seperti notifikasi kecil, bukan layer yang menutupi permainan.
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(18, 12, 18, 12)
            this.background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.argb(190, Color.red(background), Color.green(background), Color.blue(background)))
                cornerRadius = 14f
                setStroke(1, Color.argb(90, 255, 255, 255))
            }
        }
        card.addView(TextView(this).apply {
            this.text = text
            textSize = json.optDouble("textSize", 18.0).toFloat().coerceIn(14f, 22f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            setTextColor(foreground)
            maxLines = 3
            setPadding(4, 2, 4, 2)
            setShadowLayer(2f, 1f, 1f, Color.BLACK)
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        val params = WindowManager.LayoutParams(
            (resources.displayMetrics.widthPixels * 0.78f).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 76
        }
        messageView = FrameLayout(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            addView(card, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        try { windowManager.addView(messageView, params) } catch (_: Exception) { messageView = null; return }
        val duration = json.optLong("durationMs", 5000L).coerceIn(2000L, 15000L)
        val dismiss = Runnable { dismissMessageOverlay() }
        messageDismissRunnable = dismiss
        mainHandler.postDelayed(dismiss, duration)
    }

    private fun safeColor(value: String, fallback: Int): Int =
        try { Color.parseColor(value) } catch (_: Exception) { fallback }

    private fun dismissMessageOverlay() {
        messageDismissRunnable?.let { mainHandler.removeCallbacks(it) }
        messageDismissRunnable = null
        messageView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) { }
        }
        messageView = null
    }

    private fun startAlarm() {
        if (alarmActive) return
        alarmActive = true
        mainHandler.post(alarmRunnable)
    }

    private fun stopAlarm() {
        alarmActive = false
        mainHandler.removeCallbacks(alarmRunnable)
        tone?.stopTone()
        tts?.stop()
    }

    private fun playDoubleBeep() {
        tone?.startTone(ToneGenerator.TONE_PROP_BEEP2, 220)
        mainHandler.postDelayed({
            if (alarmActive) tone?.startTone(ToneGenerator.TONE_PROP_BEEP2, 220)
        }, 360L)
    }

    private fun stopSession() {
        mutateSession { sessionRepository.stop(currentUnitId) }
        mainHandler.removeCallbacks(timerRunnable)
        stopAlarm()
        remainingSec = 0L
        isPaused = false
        removeLock()
        updateHeader("STANDBY")
        if (::tvTimer.isInitialized) tvTimer.text = "--:--:--"
        overlayView?.setBackgroundColor(styledBackgroundColor())
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun showLockScreen() {
        if (lockView != null) return

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.rgb(5, 10, 19))
            setPadding(32, 24, 32, 24)
        }
        val accentTop = View(this).apply {
            setBackgroundColor(ElvanoTheme.ElectricBlue)
        }
        root.addView(accentTop, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 4, Gravity.TOP
        ))
        val accentBottom = View(this).apply {
            setBackgroundColor(ElvanoTheme.LimeGreen)
        }
        root.addView(accentBottom, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 3, Gravity.BOTTOM
        ))

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(36, 30, 36, 30)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(14, 23, 38))
                setStroke(2, ElvanoTheme.ElectricBlue)
                cornerRadius = 24f
            }
        }
        card.addView(ImageView(this).apply {
            setImageResource(R.drawable.elvano_logo_header)
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = true
            contentDescription = "Maskot rubah Elvano Station"
            setPadding(0, 0, 0, 10)
        }, LinearLayout.LayoutParams(dp(210), dp(140)))
        card.addView(TextView(this).apply {
            text = "WAKTU HABIS"
            textSize = 30f
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(ElvanoTheme.FoxOrange)
            letterSpacing = 0.04f
        })
        val platform = when (currentUnitId) {
            in 1..4 -> "PLAYSTATION 3"
            5 -> "PLAYSTATION 4"
            else -> "STEAM DECK"
        }
        card.addView(TextView(this).apply {
            text = "UNIT ${currentUnitId.toString().padStart(2, '0')}  •  $platform"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(0, 8, 0, 8)
        })
        card.addView(TextView(this).apply {
            text = "Silakan hubungi kasir untuk menambah waktu bermain."
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(173, 188, 208))
            setPadding(0, 4, 0, 18)
        })
        card.addView(TextView(this).apply {
            text = "ELVANO STATION  •  PLAY  •  CONNECT  •  REPEAT"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(ElvanoTheme.ElectricBlueGlow)
            letterSpacing = 0.06f
        })

        val cardParams = FrameLayout.LayoutParams(
            dp(760), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        )
        root.addView(card, cardParams)
        lockView = root
        windowManager.addView(lockView, params)
    }

    private fun removeLock() {
        lockView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
            lockView = null
        }
    }

    private fun speak(message: String) {
        tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "elvano-alert")
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale("id", "ID")
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        mainHandler.removeCallbacks(timerRunnable)
        stopAlarm()
        dismissMessageOverlay()
        reconnectEnabled = false
        mainHandler.removeCallbacks(reconnectRunnable)
        wsClient?.close()
        wsClient = null
        try { hostServer?.stop(1000) } catch (_: Exception) { }
        hostServer = null
        tts?.shutdown()
        tone?.release()
        overlayView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
        }
        removeLock()
        serviceScope.cancel()
        super.onDestroy()
    }
}
