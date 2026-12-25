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
    private var lockView: View? = null
    private var messageView: FrameLayout? = null
    private var messageDismissRunnable: Runnable? = null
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
    private lateinit var tvStatus: TextView
    private lateinit var tvTimer: TextView
    private val mainHandler = Handler(Looper.getMainLooper())
    private var currentUnitId = 1
    private var remainingSec = 0L
    private var sessionTotalSec = 0L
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
                sessionTotalSec = seconds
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
                "CONFIG_UPDATE" -> {
                    TvDisplayConfig.save(this, rawJson)
                    refreshConfiguredOverlay()
                    applyOverlayStyle(json, true)
                }
                "START" -> {
                    // Switch the TV to the configured console HDMI input immediately.
                    // This runs independently from the billing timer so a switch failure
                    // never blocks or cancels the rental session.
                    sendBroadcast(Intent(ElvanoStandbyActivity.ACTION_CLOSE_STANDBY).setPackage(packageName))
                    if (overlayView == null) createOverlayView()
                    TclHdmiSwitcher.switchToConfiguredInput(this)
                    currentLabel = json.optString("customerName", "Player")
                    sessionTotalSec = json.optLong("seconds", 3600L).coerceAtLeast(0L)
                    startCountdown(currentLabel, sessionTotalSec)
                }
                "PAUSE" -> {
                    isPaused = true
                    timer?.cancel()
                    updateHeader("PAUSED")
                }
                "RESUME" -> {
                    if (isPaused && remainingSec > 0L) {
                        isPaused = false
                        startCountdown(currentLabel, remainingSec)
                    }
                }
                "ADD_TIME" -> {
                    val extra = json.optLong("seconds", 900L).coerceAtLeast(0L)
                    sessionTotalSec += extra
                    startCountdown(currentLabel, remainingSec + extra)
                }
                "SUB_TIME" -> startCountdown(currentLabel, (remainingSec - json.optLong("seconds", 900L)).coerceAtLeast(0L))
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

    private fun startCountdown(label: String, seconds: Long) {
        stopAlarm()
        val opening = getSharedPreferences("elvano_tv", Context.MODE_PRIVATE)
            .getString("opening_message_json", null)
        if (!opening.isNullOrBlank()) {
            try { showMessageOverlay(JSONObject(opening)) } catch (_: Exception) { }
        }
        removeLock()
        timer?.cancel()
        currentLabel = label
        isPaused = false
        remainingSec = seconds.coerceAtLeast(0L)
        updateHeader(currentLabel)
        refreshConfiguredOverlay()
        applyOverlayStyle(loadOverlayStyle(), false)

        timer = object : CountDownTimer(remainingSec * 1000L, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                remainingSec = millisUntilFinished / 1000L
                val h = remainingSec / 3600L
                val m = (remainingSec % 3600L) / 60L
                val s = remainingSec % 60L
                if (::tvTimer.isInitialized) tvTimer.text = String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
                overlayView?.findViewWithTag<TextView>("tv_cost")?.text = currentCostText()

                if (remainingSec in 1L..300L) {
                    val blink = remainingSec % 2L == 0L
                    if (::tvStatus.isInitialized) {
                        tvStatus.setTextColor(
                            if (blink) Color.parseColor("#EF4444")
                            else Color.parseColor("#FFC400")
                        )
                    }
                    if (remainingSec == 300L) {
                        speak("Perhatian, waktu Unit $currentUnitId tersisa lima menit")
                    }
                }
            }

            override fun onFinish() {
                remainingSec = 0L
                if (::tvTimer.isInitialized) tvTimer.text = "HABIS"
                refreshConfiguredOverlay()
                updateHeader("WAKTU HABIS")

                // Lock the console immediately, then return the TV to Elvano's
                // Android standby screen. The session remains expired until a
                // new START command arrives.
                showLockScreen()
                returnToElvanoStandby()
                startAlarm()
            }
        }.start()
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
        tvHeader.text = prefix.ifBlank { "ELVANO STATION" }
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
        overlayView?.findViewWithTag<TextView>("tv_header")?.apply {
            setTextColor(headerColor)
            textSize = json.optDouble("headerTextSize", 11.0).toFloat().coerceIn(9f, 24f)
        }
        tvHeader.setTextColor(headerColor)
        tvTimer.setTextColor(timerColor)
        tvTimer.textSize = json.optDouble("timerTextSize", 22.0).toFloat().coerceIn(18f, 56f)
        updateHeader(lastHeaderStatus)
    }

    private fun showMessageOverlay(json: JSONObject) {
        dismissMessageOverlay()
        val text = json.optString("text", "").trim()
        if (text.isBlank()) return

        val background = safeColor(json.optString("backgroundColor", "#080B12"), Color.rgb(8, 11, 18))
        val foreground = safeColor(json.optString("textColor", "#F8FAFC"), Color.rgb(248, 250, 252))
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(22), dp(14), dp(22), dp(14))
            this.background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.argb(246, Color.red(background), Color.green(background), Color.blue(background)))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(2), ElvanoTheme.ElectricBlue)
            }
        }
        card.addView(TextView(this).apply {
            this.text = "ELVANO STATION"
            gravity = Gravity.CENTER
            textSize = 12f
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            letterSpacing = 0.10f
            setTextColor(ElvanoTheme.LimeGreen)
        })
        card.addView(View(this).apply {
            setBackgroundColor(ElvanoTheme.ElectricBlue)
        }, LinearLayout.LayoutParams(dp(48), dp(3)).apply {
            topMargin = dp(8); bottomMargin = dp(10)
        })
        val imageData = json.optString("imageBase64", "")
        if (imageData.isNotBlank()) {
            try {
                val bytes = Base64.decode(imageData, Base64.DEFAULT)
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                if (bitmap != null) {
                    card.addView(ImageView(this).apply {
                        setImageBitmap(bitmap)
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        adjustViewBounds = true
                    }, LinearLayout.LayoutParams(dp(260), dp(130)).apply {
                        bottomMargin = dp(10)
                    })
                }
            } catch (_: Exception) { }
        }
        card.addView(TextView(this).apply {
            this.text = text
            textSize = json.optDouble("textSize", 20.0).toFloat().coerceIn(16f, 28f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            setTextColor(foreground)
            maxLines = 3
            setPadding(dp(4), dp(2), dp(4), dp(2))
            setShadowLayer(2f, 1f, 1f, Color.BLACK)
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        card.addView(TextView(this).apply {
            this.text = "PLAY  •  CONNECT  •  REPEAT"
            gravity = Gravity.CENTER
            textSize = 9f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.08f
            setTextColor(ElvanoTheme.ElectricBlueGlow)
            setPadding(0, dp(10), 0, 0)
        })

        val params = WindowManager.LayoutParams(
            (resources.displayMetrics.widthPixels * 0.62f).toInt(),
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
            y = dp(42)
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
        timer?.cancel()
        stopAlarm()
        remainingSec = 0L
        isPaused = false
        removeLock()
        updateHeader("STANDBY")
        tvTimer.text = "--:--:--"
        overlayView?.setBackgroundColor(styledBackgroundColor())
        returnToElvanoStandby()
    }

    private fun returnToElvanoStandby() {
        // Remove billing overlays so the full-screen standby/promotional activity
        // is visible and the expired console cannot remain playable underneath.
        removeLock()
        overlayView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) { }
        }
        overlayView = null
        try {
            val intent = Intent(this, ElvanoStandbyActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            startActivity(intent)
        } catch (error: Exception) {
            android.util.Log.e("ElvanoStandby", "Unable to open standby screen", error)
        }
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
        ).apply { gravity = Gravity.CENTER }

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.rgb(5, 9, 17))
            setPadding(dp(28), dp(20), dp(28), dp(20))
        }
        root.addView(View(this).apply {
            setBackgroundColor(ElvanoTheme.ElectricBlue)
        }, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(3), Gravity.TOP
        ))
        root.addView(View(this).apply {
            setBackgroundColor(ElvanoTheme.LimeGreen)
        }, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(3), Gravity.BOTTOM
        ))

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(34), dp(28), dp(34), dp(28))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(13, 20, 33))
                setStroke(dp(2), ElvanoTheme.ElectricBlue)
                cornerRadius = dp(22).toFloat()
            }
        }
        card.addView(ImageView(this).apply {
            setImageResource(R.drawable.elvano_logo_header)
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = true
            contentDescription = "Elvano Station"
        }, LinearLayout.LayoutParams(dp(190), dp(118)).apply {
            bottomMargin = dp(12)
        })
        card.addView(TextView(this).apply {
            text = "WAKTU HABIS"
            textSize = 28f
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(ElvanoTheme.LimeGreen)
            letterSpacing = 0.06f
        })
        card.addView(View(this).apply {
            setBackgroundColor(ElvanoTheme.ElectricBlue)
        }, LinearLayout.LayoutParams(dp(72), dp(3)).apply {
            topMargin = dp(14); bottomMargin = dp(14)
        })
        card.addView(TextView(this).apply {
            text = "Silakan hubungi kasir"
            textSize = 17f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(226, 232, 240))
        })
        card.addView(TextView(this).apply {
            text = "ELVANO STATION"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(ElvanoTheme.ElectricBlueGlow)
            letterSpacing = 0.12f
            setPadding(0, dp(20), 0, 0)
        })

        val cardParams = FrameLayout.LayoutParams(
            dp(620), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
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
        timer?.cancel()
        stopAlarm()
        dismissMessageOverlay()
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
