package com.elvano.tvclient

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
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
import org.java_websocket.client.WebSocketClient
import org.java_websocket.handshake.ServerHandshake
import org.json.JSONObject
import java.net.URI
import java.util.Locale
import kotlin.math.ceil

class BillingOverlayService : Service(), TextToSpeech.OnInitListener {
    private lateinit var windowManager: WindowManager
    private var overlayView: LinearLayout? = null
    private var lockView: TextView? = null
    private var tts: TextToSpeech? = null
    private var wsClient: WebSocketClient? = null
    private var tone: ToneGenerator? = null
    private lateinit var tvHeader: TextView
    private lateinit var tvTimer: TextView
    private val mainHandler = Handler(Looper.getMainLooper())

    private var currentUnitId = 1
    private var currentUnitLabel = "PS1"
    private var serverIp = ""
    private var currentCustomer = "Player"
    private var remainingSec = 0L
    private var endAtMillis = 0L
    private var sessionActive = false
    private var isPaused = false
    private var alarmActive = false
    private var fiveMinuteWarningSent = false
    private var connecting = false
    private var reconnectAttempts = 0
    private var shouldReconnect = true

    private val tickRunnable = object : Runnable {
        override fun run() {
            if (!sessionActive || isPaused) return
            remainingSec = ceil((endAtMillis - System.currentTimeMillis()).coerceAtLeast(0L) / 1000.0).toLong()
            if (remainingSec <= 0L) {
                onTimeExpired()
                return
            }
            renderTimer()
            if (remainingSec == 300L && !fiveMinuteWarningSent) {
                fiveMinuteWarningSent = true
                speak("Perhatian, waktu $currentUnitLabel tersisa lima menit.")
            }
            mainHandler.postDelayed(this, 1000L)
        }
    }
    private val reconnectRunnable = Runnable { connectWebSocket() }
    private val alarmRunnable = object : Runnable {
        override fun run() {
            if (!alarmActive) return
            playDoubleBeep()
            mainHandler.postDelayed({
                if (alarmActive) speak("Perhatian, $currentUnitLabel sudah habis. Silakan hubungi kasir Elvano Station.")
            }, 900L)
            mainHandler.postDelayed(this, 15_000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        tts = TextToSpeech(this, this)
        tone = ToneGenerator(AudioManager.STREAM_ALARM, 90)
        restorePreferences()
        startForegroundNotification()
        createOverlayView()
        restoreSession()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            restorePreferences()
            shouldReconnect = true
            connectWebSocket()
            return START_STICKY
        }
        currentUnitId = intent.getIntExtra("unit_id", currentUnitId).coerceIn(1, 6)
        currentUnitLabel = intent.getStringExtra("unit_label")?.takeIf { it.isNotBlank() } ?: "PS$currentUnitId"
        when (intent.action) {
            "CONNECT" -> {
                serverIp = intent.getStringExtra("server_ip")?.trim().orEmpty()
                getSharedPreferences("elvano_tv", MODE_PRIVATE).edit()
                    .putInt("unit_id", currentUnitId).putString("unit_label", currentUnitLabel)
                    .putString("server_ip", serverIp).apply()
                shouldReconnect = true
                connectWebSocket()
            }
            "TEST" -> startSession("Tes Overlay", intent.getLongExtra("seconds", 15L).coerceAtLeast(1L))
        }
        return START_STICKY
    }

    private fun restorePreferences() {
        val prefs = getSharedPreferences("elvano_tv", MODE_PRIVATE)
        currentUnitId = prefs.getInt("unit_id", currentUnitId).coerceIn(1, 6)
        currentUnitLabel = prefs.getString("unit_label", "PS$currentUnitId") ?: "PS$currentUnitId"
        serverIp = prefs.getString("server_ip", "") ?: ""
    }

    private fun startForegroundNotification() {
        val channelId = "elvano_tv_overlay"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "Elvano Billing TV", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Elvano TV Client • $currentUnitLabel")
            .setContentText("Overlay billing aktif • koneksi otomatis")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(101, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else startForeground(101, notification)
    }

    private fun createOverlayView() {
        if (overlayView != null) return
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.END; x = 24; y = 24 }
        overlayView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 14, 24, 14)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.parseColor("#D9080D18"))
                cornerRadius = 18f
                setStroke(2, Color.parseColor("#3838BDF8"))
            }
        }
        tvHeader = TextView(this).apply {
            text = "$currentUnitLabel • MENYIAPKAN"
            setTextColor(Color.parseColor("#38BDF8")); textSize = 13f; typeface = Typeface.DEFAULT_BOLD
        }
        tvTimer = TextView(this).apply {
            text = "--:--:--"; setTextColor(Color.WHITE); textSize = 25f; typeface = Typeface.MONOSPACE
        }
        overlayView?.addView(tvHeader); overlayView?.addView(tvTimer)
        try { windowManager.addView(overlayView, params) } catch (_: Exception) { overlayView = null }
    }

    private fun setConnectionStatus(value: String) {
        if (::tvHeader.isInitialized) tvHeader.text = "$currentUnitLabel • $value"
    }

    private fun connectWebSocket() {
        if (!shouldReconnect || serverIp.isBlank()) {
            setConnectionStatus("BELUM DIPASANG")
            return
        }
        if (wsClient?.isOpen == true || connecting) return
        val socket = object : WebSocketClient(URI("ws://$serverIp:8080")) {
            override fun onOpen(handshakedata: ServerHandshake?) {
                if (wsClient !== this) return
                connecting = false
                reconnectAttempts = 0
                try {
                    send("REGISTER:$currentUnitId")
                    mainHandler.post { setConnectionStatus("ONLINE") }
                } catch (_: Exception) {
                    mainHandler.post { setConnectionStatus("GAGAL REGISTRASI") }
                }
            }
            override fun onMessage(message: String?) {
                if (wsClient !== this || message.isNullOrBlank()) return
                mainHandler.post { handleCommand(message) }
            }
            override fun onClose(code: Int, reason: String?, remote: Boolean) {
                if (wsClient !== this) return
                connecting = false
                mainHandler.post { setConnectionStatus("OFFLINE • MENYAMBUNG ULANG"); scheduleReconnect() }
            }
            override fun onError(ex: Exception?) {
                if (wsClient !== this) return
                connecting = false
                mainHandler.post { setConnectionStatus("KONEKSI TERGANGGU"); scheduleReconnect() }
            }
        }
        wsClient = socket
        connecting = true
        try { socket.connect() } catch (_: Exception) {
            connecting = false
            setConnectionStatus("GAGAL KONEKSI")
            scheduleReconnect()
        }
    }

    private fun scheduleReconnect() {
        if (!shouldReconnect || serverIp.isBlank()) return
        mainHandler.removeCallbacks(reconnectRunnable)
        val delay = (2_000L * (1L shl reconnectAttempts.coerceAtMost(4))).coerceAtMost(30_000L)
        reconnectAttempts++
        mainHandler.postDelayed(reconnectRunnable, delay)
    }

    private fun handleCommand(rawJson: String) {
        try {
            val json = JSONObject(rawJson)
            when (json.optString("action")) {
                "PING" -> {
                    try {
                        wsClient?.takeIf { it.isOpen }?.send(
                            JSONObject().put("action", "PONG")
                                .put("sentAt", json.optLong("sentAt"))
                                .put("unitId", currentUnitId).toString()
                        )
                    } catch (_: Exception) { /* Next heartbeat retries naturally. */ }
                }
                "PONG" -> Unit
                "START" -> {
                    currentCustomer = json.optString("customerName", "Player").ifBlank { "Player" }
                    startSession(currentCustomer, json.optLong("seconds", 3600L))
                }
                "PAUSE" -> pauseSession()
                "RESUME" -> resumeSession()
                "ADD_TIME" -> addTime(json.optLong("seconds", 1800L))
                "SUB_TIME" -> subtractTime(json.optLong("seconds", 900L))
                "STOP" -> stopSession()
            }
        } catch (_: Exception) { /* Abaikan payload invalid. */ }
    }

    private fun startSession(customer: String, seconds: Long) {
        stopAlarm(); removeLock(); mainHandler.removeCallbacks(tickRunnable)
        currentCustomer = customer.ifBlank { "Player" }
        remainingSec = seconds.coerceAtLeast(0L)
        sessionActive = remainingSec > 0L; isPaused = false; fiveMinuteWarningSent = false
        endAtMillis = System.currentTimeMillis() + remainingSec * 1000L
        persistSession()
        if (sessionActive) {
            setConnectionStatus("BERMAIN • $currentCustomer")
            mainHandler.post(tickRunnable)
        } else onTimeExpired()
    }

    private fun pauseSession() {
        if (!sessionActive || isPaused) return
        remainingSec = ceil((endAtMillis - System.currentTimeMillis()).coerceAtLeast(0L) / 1000.0).toLong()
        if (remainingSec <= 0L) { onTimeExpired(); return }
        isPaused = true; mainHandler.removeCallbacks(tickRunnable); persistSession()
        setConnectionStatus("PAUSED"); renderTimer()
    }

    private fun resumeSession() {
        if (!sessionActive || !isPaused || remainingSec <= 0L) return
        isPaused = false; endAtMillis = System.currentTimeMillis() + remainingSec * 1000L
        persistSession(); setConnectionStatus("BERMAIN • $currentCustomer")
        mainHandler.removeCallbacks(tickRunnable); mainHandler.post(tickRunnable)
    }

    private fun addTime(seconds: Long) {
        if (!sessionActive || seconds <= 0L) return
        if (isPaused) remainingSec += seconds else {
            endAtMillis += seconds * 1000L
            remainingSec = ceil((endAtMillis - System.currentTimeMillis()).coerceAtLeast(0L) / 1000.0).toLong()
        }
        persistSession(); renderTimer()
    }

    private fun subtractTime(seconds: Long) {
        if (!sessionActive || seconds <= 0L) return
        if (!isPaused) remainingSec =
            ceil((endAtMillis - System.currentTimeMillis()).coerceAtLeast(0L) / 1000.0).toLong()
        remainingSec = (remainingSec - seconds).coerceAtLeast(0L)
        if (remainingSec == 0L) onTimeExpired() else {
            if (!isPaused) endAtMillis = System.currentTimeMillis() + remainingSec * 1000L
            persistSession(); renderTimer()
        }
    }

    private fun renderTimer() {
        val sec = remainingSec.coerceAtLeast(0L)
        tvTimer.text = String.format(Locale.US, "%02d:%02d:%02d", sec / 3600L, (sec % 3600L) / 60L, sec % 60L)
    }

    private fun onTimeExpired() {
        mainHandler.removeCallbacks(tickRunnable)
        remainingSec = 0L; endAtMillis = 0L; sessionActive = false; isPaused = false
        persistSession(); tvTimer.text = "HABIS"; setConnectionStatus("WAKTU HABIS")
        showLockScreen(); startAlarm()
    }

    private fun startAlarm() {
        if (alarmActive) return
        alarmActive = true; mainHandler.removeCallbacks(alarmRunnable); mainHandler.post(alarmRunnable)
    }

    private fun stopAlarm() {
        alarmActive = false; mainHandler.removeCallbacks(alarmRunnable)
        tone?.stopTone(); tts?.stop()
    }

    private fun playDoubleBeep() {
        tone?.startTone(ToneGenerator.TONE_PROP_BEEP2, 220)
        mainHandler.postDelayed({ if (alarmActive) tone?.startTone(ToneGenerator.TONE_PROP_BEEP2, 220) }, 360L)
    }

    private fun stopSession() {
        mainHandler.removeCallbacks(tickRunnable); stopAlarm()
        remainingSec = 0L; endAtMillis = 0L; sessionActive = false; isPaused = false
        currentCustomer = "Player"; persistSession(); removeLock()
        setConnectionStatus(if (wsClient?.isOpen == true) "ONLINE • STANDBY" else "OFFLINE")
        tvTimer.text = "--:--:--"
    }

    private fun persistSession() {
        getSharedPreferences("elvano_tv_session", MODE_PRIVATE).edit()
            .putBoolean("active", sessionActive).putBoolean("paused", isPaused)
            .putString("customer", currentCustomer).putLong("remaining", remainingSec)
            .putLong("end_at", endAtMillis).apply()
    }

    private fun restoreSession() {
        val prefs = getSharedPreferences("elvano_tv_session", MODE_PRIVATE)
        if (!prefs.getBoolean("active", false)) return
        sessionActive = true; isPaused = prefs.getBoolean("paused", false)
        currentCustomer = prefs.getString("customer", "Player") ?: "Player"
        remainingSec = prefs.getLong("remaining", 0L); endAtMillis = prefs.getLong("end_at", 0L)
        if (!isPaused) {
            remainingSec = ceil((endAtMillis - System.currentTimeMillis()).coerceAtLeast(0L) / 1000.0).toLong()
            if (remainingSec <= 0L) { onTimeExpired(); return }
            mainHandler.post(tickRunnable)
        }
        setConnectionStatus(if (isPaused) "PAUSED" else "BERMAIN • $currentCustomer")
        renderTimer()
    }

    private fun showLockScreen() {
        if (lockView != null) return
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.OPAQUE
        )
        lockView = TextView(this).apply {
            text = "WAKTU HABIS\n$currentUnitLabel\n\nSilakan hubungi kasir Elvano Station."
            textSize = 30f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            setBackgroundColor(Color.BLACK); typeface = Typeface.DEFAULT_BOLD
        }
        try { windowManager.addView(lockView, params) } catch (_: Exception) { lockView = null }
    }

    private fun removeLock() {
        lockView?.let { try { windowManager.removeView(it) } catch (_: Exception) {}; lockView = null }
    }

    private fun speak(message: String) {
        tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "elvano-alert")
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) tts?.language = Locale("id", "ID")
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        shouldReconnect = false; mainHandler.removeCallbacksAndMessages(null)
        wsClient?.let { wsClient = null; try { it.close() } catch (_: Exception) {} }
        stopAlarm(); tts?.shutdown(); tone?.release()
        overlayView?.let { try { windowManager.removeView(it) } catch (_: Exception) {} }
        removeLock(); super.onDestroy()
    }
}
