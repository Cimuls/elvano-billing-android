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
import android.os.CountDownTimer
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

class BillingOverlayService : Service(), TextToSpeech.OnInitListener {

    private lateinit var windowManager: WindowManager
    private var overlayView: LinearLayout? = null
    private var lockView: TextView? = null
    private var timer: CountDownTimer? = null
    private var tts: TextToSpeech? = null
    private var wsClient: WebSocketClient? = null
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
    private lateinit var tvTimer: TextView
    private val mainHandler = Handler(Looper.getMainLooper())
    private var currentUnitId = 1
    private var remainingSec = 0L
    private var currentLabel = "Player"
    private var isPaused = false
    private var alarmActive = false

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
        tts = TextToSpeech(this, this)
        tone = ToneGenerator(AudioManager.STREAM_ALARM, 90)
        startForegroundNotification()
        createOverlayView()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        currentUnitId = intent?.getIntExtra("unit_id", currentUnitId) ?: currentUnitId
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
                startCountdown("Test User", seconds)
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
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 24
            y = 24
        }

        overlayView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 16, 28, 16)
            setBackgroundColor(Color.parseColor("#CC0F172A"))
        }
        tvHeader = TextView(this).apply {
            text = "UNIT $currentUnitId • STANDBY"
            setTextColor(Color.parseColor("#38BDF8"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
        }
        tvTimer = TextView(this).apply {
            text = "--:--:--"
            setTextColor(Color.WHITE)
            textSize = 24f
            typeface = Typeface.MONOSPACE
        }
        overlayView?.addView(tvHeader)
        overlayView?.addView(tvTimer)
        windowManager.addView(overlayView, params)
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
                        mainHandler.post { tvHeader.text = "UNIT $currentUnitId • ONLINE" }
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
                        tvHeader.text = "UNIT $currentUnitId • OFFLINE • MENYAMBUNG ULANG"
                        scheduleReconnect()
                    }
                }

                override fun onError(ex: Exception?) {
                    mainHandler.post {
                        tvHeader.text = "UNIT $currentUnitId • KONEKSI TERGANGGU"
                        scheduleReconnect()
                    }
                }
            }
            wsClient = client
            client.connect()
        } catch (_: Exception) {
            tvHeader.text = "UNIT $currentUnitId • MENCOBA KONEKSI"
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
            when (json.optString("action")) {
                "START" -> {
                    currentLabel = json.optString("customerName", "Player")
                    startCountdown(currentLabel, json.optLong("seconds", 3600L))
                }
                "PAUSE" -> {
                    isPaused = true
                    timer?.cancel()
                    tvHeader.text = "UNIT $currentUnitId • PAUSED"
                }
                "RESUME" -> {
                    if (isPaused && remainingSec > 0L) {
                        isPaused = false
                        startCountdown(currentLabel, remainingSec)
                    }
                }
                "ADD_TIME" -> startCountdown(currentLabel, remainingSec + json.optLong("seconds", 900L))
                "SUB_TIME" -> startCountdown(currentLabel, (remainingSec - json.optLong("seconds", 900L)).coerceAtLeast(0L))
                "STOP" -> stopSession()
            }
        } catch (_: Exception) {
            // Abaikan pesan yang bukan JSON/perintah valid.
        }
    }

    private fun startCountdown(label: String, seconds: Long) {
        stopAlarm()
        removeLock()
        timer?.cancel()
        currentLabel = label
        isPaused = false
        remainingSec = seconds.coerceAtLeast(0L)
        tvHeader.text = "UNIT $currentUnitId • $currentLabel"
        overlayView?.setBackgroundColor(Color.parseColor("#CC0F172A"))

        timer = object : CountDownTimer(remainingSec * 1000L, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                remainingSec = millisUntilFinished / 1000L
                val h = remainingSec / 3600L
                val m = (remainingSec % 3600L) / 60L
                val s = remainingSec % 60L
                tvTimer.text = String.format(Locale.US, "%02d:%02d:%02d", h, m, s)

                if (remainingSec in 1L..300L) {
                    val blink = remainingSec % 2L == 0L
                    overlayView?.setBackgroundColor(
                        if (blink) Color.parseColor("#DDDC2626")
                        else Color.parseColor("#CC0F172A")
                    )
                    if (remainingSec == 300L) {
                        speak("Perhatian, waktu Unit $currentUnitId tersisa lima menit")
                    }
                }
            }

            override fun onFinish() {
                remainingSec = 0L
                tvTimer.text = "HABIS"
                tvHeader.text = "UNIT $currentUnitId • WAKTU HABIS"
                showLockScreen()
                startAlarm()
            }
        }.start()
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
        timer?.cancel()
        stopAlarm()
        remainingSec = 0L
        isPaused = false
        removeLock()
        tvHeader.text = "UNIT $currentUnitId • STANDBY"
        tvTimer.text = "--:--:--"
        overlayView?.setBackgroundColor(Color.parseColor("#CC0F172A"))
    }

    private fun showLockScreen() {
        if (lockView != null) return
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE
        )
        lockView = TextView(this).apply {
            text = "WAKTU HABIS\nUNIT $currentUnitId\n\nSilakan hubungi kasir Elvano Station."
            textSize = 32f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.BLACK)
        }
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
        timer?.cancel()
        stopAlarm()
        reconnectEnabled = false
        mainHandler.removeCallbacks(reconnectRunnable)
        wsClient?.close()
        wsClient = null
        tts?.shutdown()
        tone?.release()
        overlayView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
        }
        removeLock()
        super.onDestroy()
    }
}
