package com.elvano.tvclient

import com.elvano.tvclient.ui.ElvanoTheme
import com.elvano.tvclient.model.TvDisplayConfig
import com.elvano.tvclient.ui.TvUiComponents

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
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
import org.json.JSONObject
import java.util.Locale
import com.elvano.tvclient.data.ElvanoSessionDatabase
import com.elvano.tvclient.data.SessionEntity
import com.elvano.tvclient.data.SessionRepository
import com.elvano.tvclient.data.ActiveSessionSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BillingOverlayService : Service(), TextToSpeech.OnInitListener {

    companion object {
        @Volatile
        var isRunning: Boolean = false
            private set
        const val ACTION_UI_VISIBILITY = "com.elvano.tvclient.ACTION_UI_VISIBILITY"
    }

    private lateinit var windowManager: WindowManager
    private val serviceHash: Int get() = System.identityHashCode(this)
    private val overlayView: View? get() = HudOverlayRegistry.currentView()
    private var timerOverlaySuppressed = false
    @Volatile private var clientInForeground = false
    private var uiVisibilityReceiver: android.content.BroadcastReceiver? = null
    private var screenOnReceiver: android.content.BroadcastReceiver? = null
    // One owner for every full-screen surface: standby OR expired lock, never both.
    private enum class FullScreenSurface { STANDBY, LOCK }
    private enum class TvUiState { STANDBY_DISCONNECTED, STANDBY_RECONNECTING, STANDBY_READY, SESSION_ACTIVE, SESSION_TIME_UP }
    private var fullScreenView: View? = null
    private var fullScreenSurface: FullScreenSurface? = null
    // Retain every full-screen window attached by this service, even if its active marker is lost.
    private val ownedFullScreenViews = LinkedHashSet<View>()
    private var uiState = TvUiState.STANDBY_DISCONNECTED
    private var lastOverlayState = ""
    private var lastHudAssetState = ""
    private var messageView: FrameLayout? = null
    private var messageDismissRunnable: Runnable? = null
    private var tts: TextToSpeech? = null
    private var hostServer: TvHostWebSocketServer? = null
    private val adminConnectionTracker = AdminConnectionTracker()
    private var nsdManager: NsdManager? = null
    private var nsdRegistrationListener: NsdManager.RegistrationListener? = null
    private var tone: ToneGenerator? = null
    private var hudBlinkAnimator: android.animation.ValueAnimator? = null
    private var isTimerTest = false
    private val localTimerTestLabel = "Test User"
    private var hudBlinkCritical = false
    private var lastLoggedHudThreshold = ""
    private var sessionMode = "PAKET"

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
    private var sessionAccumulatedPausedMillis = 0L
    private var pausedRemainingMs = 0L
    private var sessionStatus = "IDLE"
    private var sessionRestoreStarted = false
    private var sessionRestoreCompleted = false
    // Invalidates timer/restore callbacks that started before a newer session command.
    @Volatile private var sessionCommandGeneration = 0L
    private val hdmiController by lazy { HdmiController(this) }
    private val otaUpdater by lazy {
        TvOtaUpdater(this, isIdle = {
            val state = sessionRepository.current(currentUnitId)
            state == null || state.status == "IDLE"
        }) { state, detail ->
            try {
                hostServer?.broadcast(JSONObject().apply {
                    put("action", "OTA_STATUS")
                    put("unitId", currentUnitId)
                    put("state", state)
                    put("detail", detail.take(240))
                    put("timestampEpoch", System.currentTimeMillis())
                }.toString())
            } catch (error: Exception) {
                android.util.Log.w("ElvanoOTA", "Unable to report OTA state", error)
            }
        }
    }

    private val timerRunnable = object : Runnable {
        override fun run() {
            if (sessionStatus != "RUNNING") return
            if (sessionMode == "OPEN") {
                remainingSec = ((System.currentTimeMillis() - sessionStartedAtEpoch - sessionAccumulatedPausedMillis).coerceAtLeast(0L) / 1000L)
                renderTimerValue()
                mainHandler.postDelayed(this, 1000L)
                return
            }
            val remainingMs = (sessionEndAtEpoch - System.currentTimeMillis()).coerceAtLeast(0L)
            remainingSec = (remainingMs + 999L) / 1000L
            renderTimerValue()
            if (remainingMs <= 0L) {
                val timerGeneration = sessionCommandGeneration
                serviceScope.launch {
                    val state = sessionRepository.current(currentUnitId)
                    withContext(Dispatchers.Main) {
                        if (timerGeneration == sessionCommandGeneration && state != null) {
                            if (isTimerTest && state.status == "EXPIRED") {
                                // A local preview is not a billable session: stop it and return
                                // directly to the normal standby surface instead of showing the
                                // expired lock screen or leaving a frozen preview HUD attached.
                                android.util.Log.i("ElvanoSession", "15-second HUD preview finished; clearing preview session")
                                stopSession()
                            } else {
                                applySessionState(state)
                            }
                        } else {
                            android.util.Log.d("ElvanoSession", "Discard stale timer expiry callback generation=$timerGeneration")
                        }
                    }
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
        isRunning = true
        clientInForeground = ElvanoTvApplication.startedActivityCount > 0
        uiVisibilityReceiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val count = intent?.getIntExtra("startedActivityCount", 0) ?: 0
                clientInForeground = count > 0
                mainHandler.post {
                    if (clientInForeground) {
                        hideTimerOverlay()
                        dismissMessageOverlay()
                    }
                    if (sessionRestoreCompleted) renderCurrentFullScreenState()
                }
            }
        }
        val visibilityFilter = android.content.IntentFilter(ACTION_UI_VISIBILITY)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(uiVisibilityReceiver, visibilityFilter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(uiVisibilityReceiver, visibilityFilter)
        }
        screenOnReceiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_SCREEN_ON) mainHandler.post {
                    if (hostServer == null) startTvHostServer()
                    if (sessionRestoreCompleted) renderCurrentFullScreenState()
                }
            }
        }
        val screenOnFilter = android.content.IntentFilter(Intent.ACTION_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenOnReceiver, screenOnFilter, Context.RECEIVER_NOT_EXPORTED)
        else {
            @Suppress("DEPRECATION")
            registerReceiver(screenOnReceiver, screenOnFilter)
        }
        // Promote immediately so Room/TTS/WindowManager initialization cannot delay FGS status.
        startForegroundNotification()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        sessionRepository = SessionRepository(
            ElvanoSessionDatabase.get(this).sessionDao(),
            terminalTombstones = {
                getSharedPreferences("session_snapshot_guard", Context.MODE_PRIVATE)
                    .getStringSet("terminal_tombstones", emptySet()) ?: emptySet()
            },
            onTerminalSession = { sessionId ->
                val prefs = getSharedPreferences("session_snapshot_guard", Context.MODE_PRIVATE)
                val saved = (prefs.getStringSet("terminal_tombstones", emptySet()) ?: emptySet()).toMutableSet()
                saved.add(sessionId)
                prefs.edit().putStringSet("terminal_tombstones", saved).apply()
            }
        )
        tts = TextToSpeech(this, this)
        tone = ToneGenerator(AudioManager.STREAM_ALARM, 90)
        // Do not attach standby in onCreate: the caller may be opening device configuration.
        // onStartCommand decides visibility after reading HIDE/SHOW_TIMER_OVERLAY.
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        isRunning = true
        if (intent?.action == "HOST") {
            getSharedPreferences("elvano_tv", Context.MODE_PRIVATE).edit()
                .putString("last_boot_service_result", "RUNNING")
                .putLong("last_boot_service_started_at", System.currentTimeMillis()).apply()
        }
        currentUnitId = intent?.getIntExtra("unit_id", currentUnitId) ?: currentUnitId
        if (intent == null) {
            currentUnitId = getSharedPreferences("elvano_tv", Context.MODE_PRIVATE)
                .getInt("unit_id", currentUnitId)
        }
        // Set visibility state before the normal refresh path to avoid a one-frame flash.
        when (intent?.action) {
            "HIDE_TIMER_OVERLAY" -> timerOverlaySuppressed = true
            "SHOW_TIMER_OVERLAY" -> timerOverlaySuppressed = false
        }
        if (intent?.action == "HOST" && hostServer != null) {
            try { hostServer?.stop(500) } catch (_: Exception) { }
            hostServer = null
            unregisterNsdService()
        }
        if (hostServer == null) startTvHostServer()
        if (intent?.action == "RESUME_OTA_INSTALL") otaUpdater.resumePendingInstall()
        if (!sessionRestoreStarted) {
            // Never render an idle screen until Room has told us whether a session is active.
            sessionRestoreStarted = true
            restorePersistedSession()
        } else if (sessionRestoreCompleted) {
            renderCurrentFullScreenState()
        }
        refreshConfiguredOverlay()
        when (intent?.action) {
            "HOST" -> {
                getSharedPreferences("elvano_tv", Context.MODE_PRIVATE).edit()
                    .putInt("unit_id", currentUnitId)
                    .putBoolean("configured", true)
                    .apply()
            }
            "HIDE_TIMER_OVERLAY" -> {
                timerOverlaySuppressed = true
                // The standby/expired surfaces are also app-owned overlays and must not cover setup.
                hideTimerOverlay()
                removeStandbyScreen()
                removeLock()
            }
            "SHOW_TIMER_OVERLAY" -> {
                timerOverlaySuppressed = false
                if (sessionRestoreCompleted) renderCurrentFullScreenState()
            }
            "CLOSE_CONFIG" -> {
                timerOverlaySuppressed = false
                // Check Room as well as the in-memory flag: the service may have been recreated
                // while a preview session was still persisted.
                serviceScope.launch {
                    val persisted = sessionRepository.current(currentUnitId)
                    withContext(Dispatchers.Main) {
                        if (isTimerTest || persisted?.customerName == localTimerTestLabel) {
                            isTimerTest = true
                            android.util.Log.i("ElvanoSession", "Cancel stale local timer preview on configuration exit")
                            stopSession()
                        } else if (sessionRestoreCompleted) {
                            renderCurrentFullScreenState()
                        }
                    }
                }
            }
            "TEST" -> {
                // Keep setup clear during the preview; onPause() restores the HUD.
                isTimerTest = true
                sessionMode = "PAKET"
                val seconds = intent.getLongExtra("seconds", 15L).coerceAtLeast(1L)
                startPersistedSession(localTimerTestLabel, seconds)
            }
            null -> {
                // START_STICKY restores the TV host using the saved unit identity.
                currentUnitId = getSharedPreferences("elvano_tv", Context.MODE_PRIVATE)
                    .getInt("unit_id", currentUnitId)
            }
        }
        return START_STICKY
    }

    /**
     * Each TV exposes its own command endpoint. Admin connects directly to this host.
     */
    private fun startTvHostServer() {
        try {
            adminConnectionTracker.reset()
            getSharedPreferences("elvano_tv", Context.MODE_PRIVATE).edit()
                .putBoolean("websocket_listening", false)
                .putBoolean("websocket_failed", false)
                .putBoolean("admin_connected", false)
                .putBoolean("admin_connecting", false)
                .apply()
            val host = TvHostWebSocketServer(
                port = 8080,
                unitIdProvider = { currentUnitId },
                consoleTypeProvider = { getSharedPreferences("elvano_tv", Context.MODE_PRIVATE).getString("console_type", "").orEmpty() },
                configVersionProvider = { getSharedPreferences("elvano_tv_config", Context.MODE_PRIVATE).getInt("config_version", 0) },
                versionNameProvider = { packageManager.getPackageInfo(packageName, 0).versionName ?: "unknown" },
                versionCodeProvider = {
                    val info = packageManager.getPackageInfo(packageName, 0)
                    if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
                },
                onCommand = { connection, message ->
                    mainHandler.post { handleHostCommand(connection, message) }
                },
                onSocketOpened = { socket ->
                    adminConnectionTracker.onOpened(socket)
                    mainHandler.post { applyAdminConnectionState(adminConnectionTracker.state()) }
                },
                onSocketClosed = { socket ->
                    adminConnectionTracker.onClosed(socket)
                    mainHandler.post { applyAdminConnectionState(adminConnectionTracker.state()) }
                }
            )
            hostServer = host
            host.start()
            getSharedPreferences("elvano_tv", Context.MODE_PRIVATE).edit()
                .putBoolean("websocket_listening", true)
                .putBoolean("websocket_failed", false)
                .apply()
            registerNsdService()
        } catch (error: Exception) {
            hostServer = null
            getSharedPreferences("elvano_tv", Context.MODE_PRIVATE).edit()
                .putBoolean("websocket_listening", false)
                .putBoolean("websocket_failed", true)
                .apply()
            android.util.Log.e("ElvanoTvHost", "Unable to start TV WebSocket host on port 8080", error)
        }
    }

    /** Advertise this TV host so Admin can discover it without a manually entered IP. */
    private fun registerNsdService() {
        if (nsdRegistrationListener != null) return
        try {
            val manager = getSystemService(Context.NSD_SERVICE) as NsdManager
            nsdManager = manager
            val info = NsdServiceInfo().apply {
                serviceName = "Elvano-TV-Unit-$currentUnitId"
                serviceType = "_elvano-tv._tcp."
                port = 8080
                setAttribute("unitId", currentUnitId.toString())
                setAttribute("protocol", "elvano-billing-v1")
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                    android.util.Log.i("ElvanoTvHost", "NSD registered: " + serviceInfo.serviceName)
                }
                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    android.util.Log.e("ElvanoTvHost", "NSD registration failed: $errorCode")
                    nsdRegistrationListener = null
                }
                override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {
                    android.util.Log.i("ElvanoTvHost", "NSD unregistered")
                }
                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    android.util.Log.w("ElvanoTvHost", "NSD unregistration failed: $errorCode")
                }
            }
            nsdRegistrationListener = listener
            manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (error: Exception) {
            nsdRegistrationListener = null
            android.util.Log.e("ElvanoTvHost", "Unable to advertise TV host via NSD", error)
        }
    }

    private fun unregisterNsdService() {
        val listener = nsdRegistrationListener ?: return
        try { nsdManager?.unregisterService(listener) } catch (_: Exception) { }
        nsdRegistrationListener = null
        nsdManager = null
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
        val requestedUnit = json.optInt("unitId", currentUnitId)
        if (requestedUnit != currentUnitId) {
            connection.close(1008, "Unit ID mismatch")
            return
        }

        // First direct connection pairs the TV to this Admin installation.
        // Once paired, only the same token is accepted.
        if (action == "PAIR") {
            // First-time pairing is accepted only while the TV's physical device
            // configuration screen is open (HIDE_TIMER_OVERLAY). This prevents a
            // silent first-connection takeover from another LAN client.
            if ((expectedToken.isBlank() && !timerOverlaySuppressed) ||
                suppliedToken.length < 32 ||
                (expectedToken.isNotBlank() && !java.security.MessageDigest.isEqual(
                    expectedToken.toByteArray(Charsets.UTF_8),
                    suppliedToken.toByteArray(Charsets.UTF_8)
                ))) {
                connection.close(1008, "Pairing requires TV setup screen and valid token")
                return
            }
            hostPrefs.edit().putString("host_auth_token", suppliedToken).apply()
            applyAdminConnectionState(adminConnectionTracker.onAuthenticated(connection))
            try {
                connection.send(JSONObject().apply {
                    put("action", "PAIR_ACK")
                    put("status", "PAIRED")
                    put("unitId", currentUnitId)
                }.toString())
            } catch (_: Exception) { }
            serviceScope.launch {
                sendActiveSessionSnapshot(connection, sessionRepository.current(currentUnitId), "pair-$currentUnitId")
            }
            return
        }
        if (expectedToken.isBlank() || !java.security.MessageDigest.isEqual(
                expectedToken.toByteArray(Charsets.UTF_8),
                suppliedToken.toByteArray(Charsets.UTF_8)
            )) {
            connection.close(1008, "Authentication required")
            return
        }

        applyAdminConnectionState(adminConnectionTracker.onAuthenticated(connection))

        if (action == "OPEN_DEVICE_CONFIG") {
            mainHandler.post {
                // Remove app-owned TV surfaces before opening the existing local
                // configuration Activity. The foreground service and WebSocket
                // host remain alive; billing/session state is untouched.
                removeStandbyScreen()
                removeLock()
                try {
                    val intent = Intent(this, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    }
                    startActivity(intent)
                    if (connection.isOpen) {
                        connection.send(JSONObject().apply {
                            put("action", "COMMAND_ACK")
                            put("command", "OPEN_DEVICE_CONFIG")
                            put("status", "OPENED")
                            put("unitId", currentUnitId)
                            put("requestId", json.optString("requestId"))
                        }.toString())
                    }
                } catch (error: Exception) {
                    android.util.Log.e("ElvanoDeviceConfig", "Unable to open TV configuration", error)
                    if (connection.isOpen) {
                        connection.send(JSONObject().apply {
                            put("action", "COMMAND_ACK")
                            put("command", "OPEN_DEVICE_CONFIG")
                            put("status", "FAILED")
                            put("unitId", currentUnitId)
                            put("requestId", json.optString("requestId"))
                            put("message", error.message ?: "Gagal membuka konfigurasi perangkat")
                        }.toString())
                    }
                }
            }
            return
        }

        if (action == "HDMI_SWITCH") {
            // Clear only full-screen app-owned surfaces. Keep this ForegroundService,
            // WebSocket host, Room session and timer runnable alive.
            mainHandler.post {
                removeStandbyScreen()
                removeLock()
                val result = try {
                    hdmiController.switchSelectedInput(fromBackground = true)
                } catch (error: Exception) {
                    android.util.Log.e("ElvanoHDMI", "HDMI command failed unexpectedly", error)
                    HdmiResult("FAILED", "Unhandled HDMI exception: ${error.message}", methodUsed = "SERVICE", exception = error.stackTraceToString())
                }
                sendHdmiResult(connection, result, json.optString("requestId"))
            }
            return
        }

        if (action == "SYNC_CONFIG") {
            val version = json.optInt("configVersion", 0)
            val config = json.optJSONObject("config") ?: JSONObject()
            val prefs = getSharedPreferences("elvano_tv_config", Context.MODE_PRIVATE)
            val currentVersion = prefs.getInt("config_version", 0)
            if (version >= currentVersion && config.length() > 0) {
                val previousConfig = TvDisplayConfig.load(this)
                val previousScale = previousConfig.timerScalePercent.coerceIn(60, 140)
                val incomingScale = config.optInt("timerScalePercent", 100).coerceIn(60, 140)
                val incomingOffsetX = config.optInt("offsetXDp", 20).coerceIn(0, 160)
                val incomingOffsetY = config.optInt("offsetYDp", 20).coerceIn(0, 160)
                val hudGeometryChanged = previousScale != incomingScale ||
                    previousConfig.offsetXDp != incomingOffsetX ||
                    previousConfig.offsetYDp != incomingOffsetY
                TvDisplayConfig.save(this, config.toString())
                getSharedPreferences("elvano_tv", Context.MODE_PRIVATE).edit().apply {
                    val opening = config.optString("openingMessageJson", "")
                    val closing = config.optString("closingMessageJson", "")
                    if (opening.isBlank()) remove("opening_message_json") else putString("opening_message_json", opening)
                    if (closing.isBlank()) remove("closing_message_json") else putString("closing_message_json", closing)
                }.apply()
                prefs.edit().putInt("config_version", version)
                    .putLong("config_updated_at", json.optLong("updatedAtEpoch", System.currentTimeMillis())).apply()
                mainHandler.post {
                    // HUD dimensions are calculated when the card is created. Rebuild the
                    // existing card when its scale changes; updateViewLayout alone cannot
                    // resize child views or text already measured at the previous scale.
                    if (hudGeometryChanged || previousScale != incomingScale) {
                        // Do not rebuild over an attached old window. Some TV WindowManagers
                        // complete removal asynchronously or reject the first immediate removal.
                        android.util.Log.i(
                            "ELVANO_HUD",
                            "HUD geometry changed; rebuilding after old window detaches " +
                                "scale=$previousScale->$incomingScale"
                        )
                        rebuildHudAfterGeometryChange()
                        return@post
                    }
                    refreshConfiguredOverlay()
                    // SYNC_CONFIG may arrive while MainActivity is still visible.
                    // Configuration suppression always wins over an idle/expired redraw.
                    if (sessionRestoreCompleted && !timerOverlaySuppressed) {
                        renderCurrentFullScreenState()
                    }
                }
            }
            try { connection.send(JSONObject().apply {
                put("action", "CONFIG_ACK")
                put("unitId", currentUnitId)
                put("configVersion", version)
                put("status", if (version >= currentVersion && config.length() > 0) "APPLIED" else "IGNORED")
                put("updatedAtEpoch", System.currentTimeMillis())
            }.toString()) } catch (_: Exception) { }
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
                        put("mode", state.mode)
                        put("accumulatedPausedMillis", state.accumulatedPausedMillis)
                        put("pausedAtEpoch", state.pausedAtEpoch)
                        put("elapsedMs", state.elapsedMs())
                        put("updatedAtEpoch", state.updatedAtEpoch)
                        put("revision", state.revision)
                    })
                }
                try { if (connection.isOpen) connection.send(response.toString()) } catch (_: Exception) { }
                sendActiveSessionSnapshot(connection, state, json.optString("requestId"))
            }
            return
        }

        val sessionCommand = action in setOf("START", "PAUSE", "RESUME", "ADD_TIME", "SUB_TIME", "REDUCE_TIME", "STOP")
        if (sessionCommand) {
            val commandGeneration = ++sessionCommandGeneration
            android.util.Log.i("ElvanoSession", "WS RX action=$action unit=$currentUnitId requestId=${json.optString("requestId")} generation=$commandGeneration")
            // Remove the full-screen surface synchronously on the main thread as soon as START is valid.
            if (action == "START") {
                // Session state is persisted while setup is open, but UI arbitration
                // keeps every TV-owned surface hidden until the last Activity stops.
                uiState = TvUiState.SESSION_ACTIVE
                mainHandler.removeCallbacks(timerRunnable)
                removeExistingStandbyIfAny()
                if (clientInForeground || timerOverlaySuppressed) hideTimerOverlay() else removeOverlayCard()
                sessionStatus = "IDLE"
                remainingSec = 0L
                android.util.Log.i("ElvanoSession", "START accepted: suppression cleared; standby removed before persistence/HDMI")
            } else if (action == "STOP") {
                mainHandler.removeCallbacks(timerRunnable)
                mainHandler.removeCallbacks(alarmRunnable)
                stopHudBlink()
                stopAlarm()
                removeOverlayCard()
                removeExistingStandbyIfAny()
                sessionStatus = "IDLE"
                remainingSec = 0L
                android.util.Log.i("ElvanoSession", "STOP accepted: timer callbacks cancelled and HUD removed")
            }
            serviceScope.launch {
                try {
                    var reduceOutcome: com.elvano.tvclient.data.ReduceTimeOutcome? = null
                    val state = when (action) {
                        "START" -> sessionRepository.start(
                            currentUnitId,
                            json.optString("customerName", "Player"),
                            json.optLong("seconds", 3600L).coerceAtLeast(0L),
                            json.optString("mode", "PAKET"),
                            json.optLong("startTimeMillis", 0L),
                            json.optString("sessionId", "")
                        )
                        "PAUSE" -> sessionRepository.pause(currentUnitId)
                        "RESUME" -> sessionRepository.resume(currentUnitId)
                        "ADD_TIME" -> sessionRepository.adjust(
                            currentUnitId, json.optLong("seconds", 900L).coerceAtLeast(0L)
                        )
                        "SUB_TIME" -> sessionRepository.adjust(
                            currentUnitId, -json.optLong("seconds", 900L).coerceAtLeast(0L)
                        )
                        "REDUCE_TIME" -> {
                            val requestId = json.optString("requestId")
                            val requestPrefs = getSharedPreferences("reduce_time_requests", Context.MODE_PRIVATE)
                            val processed = (requestPrefs.getStringSet("processed", emptySet()) ?: emptySet()).toMutableSet()
                            if (com.elvano.tvclient.data.ReduceTimeRules.isDuplicateRequest(requestId, processed)) {
                                reduceOutcome = com.elvano.tvclient.data.ReduceTimeOutcome("DUPLICATE_REQUEST", sessionRepository.current(currentUnitId))
                            } else {
                                reduceOutcome = sessionRepository.reduceTime(
                                    currentUnitId, json.optString("sessionId"), json.optLong("baseVersion", -1L),
                                    json.optLong("removedSeconds", json.optLong("removedMinutes", 0L) * 60L), requestId
                                )
                                if (reduceOutcome?.status in setOf("SAVED", "TIME_UP")) {
                                    processed.add(requestId)
                                    while (processed.size > 100) processed.remove(processed.first())
                                    requestPrefs.edit().putStringSet("processed", processed).apply()
                                }
                            }
                            reduceOutcome?.state
                        }
                        "STOP" -> sessionRepository.stop(currentUnitId)
                        else -> null
                    }
                    withContext(Dispatchers.Main) {
                        if (commandGeneration != sessionCommandGeneration) {
                            android.util.Log.w("ElvanoSession", "Discard stale $action result generation=$commandGeneration current=$sessionCommandGeneration")
                            return@withContext
                        }
                        if (state != null) {
                            if (action == "START") {
                                isTimerTest = false
                                sessionMode = json.optString("mode", "PAKET").uppercase(Locale.US)
                            }
                            applySessionState(state, showOpening = action == "START")
                        }
                        if (action == "STOP") {
                            val closing = try {
                                getSharedPreferences("elvano_tv", Context.MODE_PRIVATE)
                                    .getString("closing_message_json", null)?.let { JSONObject(it) }
                            } catch (_: Exception) { null }
                            if (closing != null) mainHandler.postDelayed({ showMessageOverlay(closing) }, 180L)
                        }
                        val reduceStatus = reduceOutcome?.status
                        val commandStatus = reduceStatus ?: if (state != null) "SAVED" else "FAILED"
                        val ack = JSONObject().apply {
                            put("action", "COMMAND_ACK")
                            put("command", action)
                            put("success", commandStatus in setOf("SAVED", "DUPLICATE_REQUEST", "TIME_UP"))
                            put("status", commandStatus)
                            put("state", if (action == "STOP") "STANDBY" else state?.status ?: "UNKNOWN")
                            put("remainingMs", if (action == "STOP") 0L else state?.remainingMs() ?: 0L)
                            put("endTimeEpoch", if (action == "STOP") 0L else state?.endAtEpoch ?: 0L)
                            put("unitId", currentUnitId)
                            put("requestId", json.optString("requestId"))
                            put("revision", state?.revision ?: 0L)
                            put("newVersion", state?.revision ?: 0L)
                            put("newEndTimeMillis", state?.endAtEpoch ?: 0L)
                            put("receivedAtEpoch", System.currentTimeMillis())
                        }
                        try { if (connection.isOpen) connection.send(ack.toString()) } catch (sendError: Exception) {
                            android.util.Log.e("ElvanoSession", "Unable to send $action acknowledgement", sendError)
                        }
                        sendSessionSnapshot(connection, json.optString("requestId"))
                        serviceScope.launch {
                            sendActiveSessionSnapshot(connection, sessionRepository.current(currentUnitId), json.optString("requestId"))
                        }
                        if (action == "START") {
                            // Do not let an OEM HDMI launch delay the state ACK or overlay transition.
                            mainHandler.post {
                                try {
                                    val hdmiResult = hdmiController.switchOnSessionStart()
                                    sendHdmiResult(connection, hdmiResult, json.optString("requestId"))
                                } catch (error: Exception) {
                                    android.util.Log.e("ElvanoHDMI", "Auto HDMI switch failed after START; session remains active", error)
                                    sendHdmiFailure(connection, json.optString("requestId"), error)
                                }
                            }
                        }
                    }
                } catch (error: Exception) {
                    android.util.Log.e("ElvanoTvHost", "Unable to persist $action", error)
                    if (action == "START") mainHandler.post {
                        sessionStatus = "IDLE"
                        val connected = getSharedPreferences("elvano_tv", Context.MODE_PRIVATE)
                            .getBoolean("admin_connected", false)
                        uiState = if (connected) TvUiState.STANDBY_READY else TvUiState.STANDBY_DISCONNECTED
                        removeOverlayCard()
                        removeLock()
                        showStandbyScreen()
                        android.util.Log.e("ElvanoSession", "START persistence failed; restored standby")
                    }
                    val ack = JSONObject().apply {
                        put("action", "COMMAND_ACK")
                        put("command", action)
                        put("status", "FAILED")
                        put("unitId", currentUnitId)
                        put("message", error.message ?: "Session write failed")
                    }
                    try { if (connection.isOpen) connection.send(ack.toString()) } catch (_: Exception) { }
                }
            }
        } else {
            mainHandler.post { handleCommand(rawMessage) }
            val ack = JSONObject().apply {
                put("action", "COMMAND_ACK")
                put("command", action)
                put("status", "ACCEPTED")
                put("unitId", currentUnitId)
                put("receivedAtEpoch", System.currentTimeMillis())
            }
            try { if (connection.isOpen) connection.send(ack.toString()) } catch (_: Exception) { }
        }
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

    private fun attachOverlaySafely(view: View, params: WindowManager.LayoutParams, surface: String): Boolean {
        if (view.isAttachedToWindow) {
            android.util.Log.d("ElvanoOverlay", "$surface already attached; skipping duplicate addView")
            return true
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !android.provider.Settings.canDrawOverlays(this)) {
            android.util.Log.e("ElvanoOverlay", "$surface not attached: overlay permission is missing")
            return false
        }
        return try {
            windowManager.addView(view, params)
            android.util.Log.i("ElvanoOverlay", "$surface attached")
            true
        } catch (error: WindowManager.BadTokenException) {
            android.util.Log.e("ElvanoOverlay", "$surface rejected by WindowManager", error)
            false
        } catch (error: SecurityException) {
            android.util.Log.e("ElvanoOverlay", "$surface permission denied", error)
            false
        } catch (error: IllegalArgumentException) {
            android.util.Log.e("ElvanoOverlay", "$surface has invalid window parameters", error)
            false
        } catch (error: RuntimeException) {
            android.util.Log.e("ElvanoOverlay", "Unexpected $surface attach failure", error)
            false
        }
    }

    private fun detachOverlaySafely(view: View?, surface: String) {
        if (view == null) return
        try {
            if (view.isAttachedToWindow) windowManager.removeViewImmediate(view)
        } catch (error: IllegalArgumentException) {
            android.util.Log.w("ElvanoOverlay", "$surface was already detached", error)
        } catch (error: RuntimeException) {
            android.util.Log.e("ElvanoOverlay", "Unable to remove $surface", error)
            // Best-effort fallback for OEM WindowManager implementations.
            try {
                if (view.isAttachedToWindow) windowManager.removeView(view)
            } catch (_: Exception) { }
        }
    }

    private fun renderCurrentFullScreenState() {
        if (!sessionRestoreCompleted || (uiState == TvUiState.SESSION_ACTIVE && sessionStatus == "IDLE")) {
            hideTimerOverlay()
            removeExistingStandbyIfAny()
            return
        }
        when (TvDisplayCoordinator.resolve(sessionStatus, ElvanoTvApplication.activeScreen, timerOverlaySuppressed)) {
            TvDisplayCoordinator.Surface.NONE -> {
                hideTimerOverlay()
                removeExistingStandbyIfAny()
            }
            TvDisplayCoordinator.Surface.HUD -> {
                removeExistingStandbyIfAny()
                refreshConfiguredOverlay()
            }
            TvDisplayCoordinator.Surface.TIME_UP -> {
                removeOverlayCard()
                showLockScreen()
                if (!clientInForeground && !timerOverlaySuppressed) startAlarm()
            }
            TvDisplayCoordinator.Surface.STANDBY -> {
                removeOverlayCard()
                showStandbyScreen()
            }
        }
    }

    private fun applyAdminConnectionState(state: AdminConnectionTracker.State) {
        getSharedPreferences("elvano_tv", Context.MODE_PRIVATE).edit()
            .putBoolean("admin_connected", state == AdminConnectionTracker.State.CONNECTED)
            .putBoolean("admin_connecting", state == AdminConnectionTracker.State.RECONNECTING)
            .apply()
        refreshStandbyConnectionState()

        // A socket reconnect can outlive the previous in-memory UI state (for example,
        // after the TV process was interrupted). Reconcile the display against Room,
        // which remains the source of truth for whether this unit is idle or in-session.
        if (state == AdminConnectionTracker.State.CONNECTED && sessionRestoreCompleted) {
            val reconcileGeneration = sessionCommandGeneration
            serviceScope.launch {
                val persisted = try {
                    sessionRepository.current(currentUnitId)
                } catch (error: Exception) {
                    android.util.Log.e("ElvanoSession", "Unable to reconcile TV UI after Admin reconnect", error)
                    return@launch
                }
                withContext(Dispatchers.Main) {
                    if (reconcileGeneration != sessionCommandGeneration ||
                        !sessionRestoreCompleted || timerOverlaySuppressed) return@withContext
                    if (persisted != null) {
                        applySessionState(persisted)
                    } else {
                        sessionStatus = "IDLE"
                        remainingSec = 0L
                        uiState = TvUiState.STANDBY_READY
                        stopAlarm()
                        removeLock()
                        removeOverlayCard()
                        renderCurrentFullScreenState()
                    }
                    android.util.Log.i(
                        "ElvanoSession",
                        "Reconciled TV display after Admin reconnect: status=${sessionStatus} unit=$currentUnitId"
                    )
                }
            }
        }
    }

    private fun refreshStandbyConnectionState() {
        if (!sessionRestoreCompleted || sessionStatus != "IDLE" ||
            uiState == TvUiState.SESSION_ACTIVE || uiState == TvUiState.SESSION_TIME_UP ||
            timerOverlaySuppressed) return
        showStandbyScreen()
    }

    private fun showStandbyScreen() {
        // One guarded entry point for the new standby surface.
        if (timerOverlaySuppressed || !sessionRestoreCompleted ||
            TvDisplayCoordinator.resolve(sessionStatus, ElvanoTvApplication.activeScreen, timerOverlaySuppressed) != TvDisplayCoordinator.Surface.STANDBY) return
        if (uiState == TvUiState.SESSION_ACTIVE || uiState == TvUiState.SESSION_TIME_UP ||
            sessionStatus == "RUNNING" || sessionStatus == "PAUSED" || sessionStatus == "EXPIRED") return
        val prefs = getSharedPreferences("elvano_tv", Context.MODE_PRIVATE)
        val connected = prefs.getBoolean("admin_connected", false)
        val connecting = !connected && prefs.getBoolean("admin_connecting", false)
        val connectionState = when {
            connected -> "CONNECTED"
            connecting -> "RECONNECTING"
            else -> "OFFLINE"
        }
        uiState = when (connectionState) {
            "CONNECTED" -> TvUiState.STANDBY_READY
            "RECONNECTING" -> TvUiState.STANDBY_RECONNECTING
            else -> TvUiState.STANDBY_DISCONNECTED
        }
        if (fullScreenSurface == FullScreenSurface.STANDBY &&
            fullScreenView?.isAttachedToWindow == true) {
            // Rebuild only when the connection state changes; this also refreshes its status label.
            val previousState = fullScreenView?.tag as? String
            if (previousState == connectionState) return
        }
        removeExistingStandbyIfAny()
        removeOverlayCard()
        val view = TvUiComponents.createStandbyScreen(this, currentUnitId, connectionState, TvDisplayConfig.load(this))
        view.tag = connectionState
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.CENTER }
        fullScreenView = view
        fullScreenSurface = FullScreenSurface.STANDBY
        if (attachOverlaySafely(view, params, "Standby overlay")) {
            ownedFullScreenViews.add(view)
        } else {
            fullScreenView = null
            fullScreenSurface = null
        }
    }

    /** Remove whichever full-screen standby/lock surface is currently owned. */
    private fun removeExistingStandbyIfAny() {
        val active = fullScreenView
        val surface = fullScreenSurface
        val candidates = LinkedHashSet<View>().apply {
            addAll(ownedFullScreenViews)
            active?.let { add(it) }
        }
        fullScreenView = null
        fullScreenSurface = null
        val label = if (surface == FullScreenSurface.LOCK) "Expired-session lock screen" else "Standby overlay"
        candidates.forEach { view ->
            detachOverlaySafely(view, if (view === active && surface == FullScreenSurface.LOCK) label else "Standby overlay")
            if (!view.isAttachedToWindow) ownedFullScreenViews.remove(view)
            else retryFullScreenDetach(view, label, 0)
        }
    }

    private fun retryFullScreenDetach(view: View, label: String, attempt: Int) {
        if (!view.isAttachedToWindow) {
            ownedFullScreenViews.remove(view)
            return
        }
        if (attempt >= 12) {
            android.util.Log.e("ElvanoOverlay", "$label remains attached after removal retries")
            return
        }
        mainHandler.postDelayed({
            detachOverlaySafely(view, label)
            if (!view.isAttachedToWindow) ownedFullScreenViews.remove(view)
            else retryFullScreenDetach(view, label, attempt + 1)
        }, 120L)
    }

    private fun removeStandbyScreen() {
        // START/PAUSE/HDMI/config transitions must clear any full-screen surface,
        // even if a stale surface-kind marker no longer matches the attached view.
        removeExistingStandbyIfAny()
    }

    private fun hideTimerOverlay() {
        if (Looper.myLooper() != Looper.getMainLooper()) { mainHandler.post { hideTimerOverlay() }; return }
        stopHudBlink()
        val subtitle = overlayView?.findViewWithTag<TextView>("tv_status")?.text?.toString().orEmpty()
        val time = overlayView?.findViewWithTag<TextView>("tv_timer")?.text?.toString().orEmpty()
        HudOverlayRegistry.hide(serviceHash, subtitle, time, inApp = clientInForeground)
    }

    private fun removeOverlayCard() {
        if (Looper.myLooper() != Looper.getMainLooper()) { mainHandler.post { removeOverlayCard() }; return }
        stopHudBlink()
        val subtitle = overlayView?.findViewWithTag<TextView>("tv_status")?.text?.toString().orEmpty()
        val time = overlayView?.findViewWithTag<TextView>("tv_timer")?.text?.toString().orEmpty()
        HudOverlayRegistry.detachAllOverlaysImmediately(serviceHash, "terminal-session-or-service", subtitle, time)
    }

    private fun rebuildHudAfterGeometryChange(attempt: Int = 0) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { rebuildHudAfterGeometryChange(attempt) }
            return
        }
        removeOverlayCard()
        if (HudOverlayRegistry.attachedCount() > 0) {
            if (attempt < 12) {
                mainHandler.postDelayed({ rebuildHudAfterGeometryChange(attempt + 1) }, 120L)
            } else {
                android.util.Log.e("ELVANO_HUD", "HUD rebuild aborted: old window remained attached after retries")
            }
            return
        }
        refreshConfiguredOverlay()
        updateHeader(lastHeaderStatus)
    }

    private fun updateHudBlink() {
        if (overlayView == null || clientInForeground || timerOverlaySuppressed || sessionStatus != "RUNNING") {
            stopHudBlink()
            return
        }
        val warning = isTimerTest || (sessionMode != "OPEN" && remainingSec in 1L..300L)
        val threshold = when {
            sessionStatus == "EXPIRED" || remainingSec <= 0L -> "TIME_UP"
            sessionMode != "OPEN" && remainingSec <= 60L -> "CRITICAL_1M"
            sessionMode != "OPEN" && remainingSec <= 300L -> "WARNING_5M"
            else -> "NORMAL"
        }
        if (threshold != lastLoggedHudThreshold) {
            lastLoggedHudThreshold = threshold
            val subtitle = overlayView?.findViewWithTag<TextView>("tv_status")?.text?.toString().orEmpty()
            val formatted = overlayView?.findViewWithTag<TextView>("tv_timer")?.text?.toString().orEmpty()
            android.util.Log.d("ELVANO_HUD", "threshold=$threshold serviceHash=$serviceHash viewHash=${overlayView?.hashCode()} addViewCount=${HudOverlayRegistry.addCount()} attachedCount=${HudOverlayRegistry.attachedCount()} inApp=$clientInForeground subtitle=$subtitle formattedTime=$formatted")
        }
        if (!warning) {
            stopHudBlink()
            return
        }
        val interval = com.elvano.tvclient.data.ReduceTimeRules.blinkIntervalMillis(remainingSec * 1000L)
        val critical = isTimerTest || interval == 500L
        if (hudBlinkAnimator?.isStarted == true && hudBlinkCritical == critical) return
        stopHudBlink()
        hudBlinkCritical = critical
        val lowAlpha = if (critical) 0.25f else 0.35f
        val period = if (isTimerTest) 500L else interval.takeIf { it > 0L } ?: 1000L
        val targets = listOfNotNull(
            overlayView?.findViewWithTag<View>("tv_timer"),
            overlayView?.findViewWithTag<View>("tv_accent_strip"),
            overlayView?.findViewWithTag<View>("tv_status_dot"),
            overlayView?.findViewWithTag<View>("tv_border")
        )
        hudBlinkAnimator = android.animation.ValueAnimator.ofFloat(1f, lowAlpha).apply {
            duration = period / 2L
            repeatCount = android.animation.ValueAnimator.INFINITE
            repeatMode = android.animation.ValueAnimator.REVERSE
            addUpdateListener { animator ->
                val alpha = animator.animatedValue as Float
                targets.forEach { it.alpha = alpha }
                overlayView?.foreground?.alpha = (alpha * 255f).toInt()
            }
            start()
        }
    }

    private fun stopHudBlink() {
        hudBlinkAnimator?.cancel()
        hudBlinkAnimator = null
        hudBlinkCritical = false
        listOf("tv_timer", "tv_accent_strip", "tv_status_dot", "tv_border").forEach { tag ->
            overlayView?.findViewWithTag<View>(tag)?.alpha = 1f
        }
        overlayView?.foreground?.alpha = 255
        overlayView?.alpha = 1f
    }

    private fun renderConfiguredOverlay() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { renderConfiguredOverlay() }
            return
        }
        try {
            renderConfiguredOverlaySafely()
        } catch (error: Exception) {
            // A visual HUD failure must never terminate the billing service or TV client.
            stopHudBlink()
            android.util.Log.e("ELVANO_HUD", "HUD render failed; keeping billing session alive", error)
            hideTimerOverlay()
        }
    }

    private fun renderConfiguredOverlaySafely() {
        if (clientInForeground || timerOverlaySuppressed) {
            hideTimerOverlay()
            return
        }
        val config = TvDisplayConfig.load(this)
        val warningThreshold = 5L * 60L
        val status = when {
            sessionStatus == "EXPIRED" || alarmActive -> "EXPIRED"
            isTimerTest || (sessionMode != "OPEN" && remainingSec in 1L..warningThreshold) -> "WARNING"
            else -> "ACTIVE"
        }
        lastOverlayState = status
        lastHudAssetState = when {
            sessionStatus == "STARTING_SOON" -> "STARTING_SOON"
            sessionStatus == "PAUSED" -> "PAUSED"
            sessionMode == "OPEN" -> "ACTIVE_RUNNING"
            sessionStatus == "EXPIRED" || remainingSec <= 0L -> "TIME_UP"
            remainingSec <= 60L -> "CRITICAL_1M"
            remainingSec <= 600L -> "WARNING_10M"
            else -> "ACTIVE_RUNNING"
        }
        val timeText = String.format(Locale.US, "%02d:%02d:%02d", remainingSec / 3600L, (remainingSec % 3600L) / 60L, remainingSec % 60L)
        val endTimeText = if (sessionMode != "OPEN" && sessionEndAtEpoch > 0L) {
            "Selesai " + java.text.SimpleDateFormat("HH:mm", Locale.US).format(java.util.Date(sessionEndAtEpoch))
        } else ""
        val subtitle = when {
            sessionStatus == "PAUSED" -> "Waktu jeda"
            status == "WARNING" -> "Tambah waktu"
            sessionMode == "OPEN" -> "Waktu jalan"
            else -> endTimeText.ifBlank { "Waktu tersisa" }
        }
        var view = overlayView
        if (view == null || !view.isAttachedToWindow) {
            val consoleType = when (currentUnitId) { in 1..4 -> "PS3"; 5 -> "PS4"; 6 -> "STEAM DECK"; else -> "GAMING" }
            val candidate = TvUiComponents.createOverlayCard(
                applicationContext, config, "UNIT $currentUnitId", consoleType, timeText, currentCostText(), status,
                paused = sessionStatus == "PAUSED",
                openBilling = sessionMode == "OPEN",
                endTimeText = endTimeText,
                remainingSeconds = remainingSec,
                totalSeconds = sessionTotalSec,
                sessionState = sessionStatus
            )
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                val position = config.overlayPosition.uppercase(Locale.US)
                gravity = when (position) {
                    "TOP_LEFT" -> Gravity.TOP or Gravity.START
                    "TOP_CENTER" -> Gravity.TOP or Gravity.CENTER_HORIZONTAL
                    "BOTTOM_LEFT" -> Gravity.BOTTOM or Gravity.START
                    "BOTTOM_CENTER" -> Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                    "BOTTOM_RIGHT" -> Gravity.BOTTOM or Gravity.END
                    else -> Gravity.TOP or Gravity.END
                }
                val safeX = dp(config.offsetXDp.coerceIn(0, 160))
                val safeY = dp(config.offsetYDp.coerceIn(0, 160))
                x = if (position.endsWith("CENTER")) 0 else safeX
                y = safeY
            }
            view = HudOverlayRegistry.attachOnce(this, candidate, params, serviceHash, subtitle, timeText)
                ?: return
        }
        tvHeader = view.findViewWithTag("tv_header")
            ?: throw IllegalStateException("Gameplay overlay is missing tv_header")
        tvStatus = view.findViewWithTag("tv_status")
            ?: throw IllegalStateException("Gameplay overlay is missing tv_status")
        tvTimer = view.findViewWithTag("tv_timer")
            ?: throw IllegalStateException("Gameplay overlay is missing tv_timer")
        val consoleType = when (currentUnitId) { in 1..4 -> "PS3"; 5 -> "PS4"; 6 -> "STEAM DECK"; else -> "GAMING" }
        TvUiComponents.updateOverlayCard(view, config, "UNIT $currentUnitId", consoleType, timeText,
            currentCostText(), status, paused = sessionStatus == "PAUSED",
            openBilling = sessionMode == "OPEN", endTimeText = endTimeText,
            remainingSeconds = remainingSec, totalSeconds = sessionTotalSec, sessionState = sessionStatus)
        // Keep the horizontal resize anchored to the configured screen edge, not the center.
        view.post {
            if (view.isAttachedToWindow) {
                val position = config.overlayPosition.uppercase(Locale.US)
                view.pivotX = when {
                    position.endsWith("LEFT") -> 0f
                    position.endsWith("CENTER") -> view.width / 2f
                    else -> view.width.toFloat()
                }
                view.scaleX = 1f
                view.scaleY = 1f
            }
        }
        val params = view.layoutParams as? WindowManager.LayoutParams
        if (params != null) {
            // Existing window is retained; update its placement without creating a second one.
            val position = config.overlayPosition.uppercase(Locale.US)
            params.gravity = when (position) {
                "TOP_LEFT" -> Gravity.TOP or Gravity.START
                "TOP_CENTER" -> Gravity.TOP or Gravity.CENTER_HORIZONTAL
                "BOTTOM_LEFT" -> Gravity.BOTTOM or Gravity.START
                "BOTTOM_CENTER" -> Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                "BOTTOM_RIGHT" -> Gravity.BOTTOM or Gravity.END
                else -> Gravity.TOP or Gravity.END
            }
            params.x = if (position.endsWith("CENTER")) 0 else dp(config.offsetXDp.coerceIn(0, 160))
            params.y = dp(config.offsetYDp.coerceIn(0, 160))
            HudOverlayRegistry.updateLayout(params)
        }
        if (view.visibility != View.VISIBLE) HudOverlayRegistry.show(serviceHash, subtitle, timeText, inApp = false)
        // The short local preview is intentionally static: avoid starting an animator
        // while the overlay is first attached on TV devices with fragile WindowManager/GPU drivers.
        if (isTimerTest) stopHudBlink() else updateHudBlink()
    }
    private fun refreshConfiguredOverlay() {
        if (sessionStatus != "RUNNING" && sessionStatus != "PAUSED") return
        renderConfiguredOverlay()
        updateHeader(lastHeaderStatus)
        if (::tvTimer.isInitialized && remainingSec > 0L) {
            tvTimer.text = String.format(Locale.US, "%02d:%02d:%02d",
                remainingSec / 3600L, (remainingSec % 3600L) / 60L, remainingSec % 60L)
        }
    }

    private fun sendHdmiResult(connection: WebSocket, result: HdmiResult, requestId: String = "") {
        val response = JSONObject().apply {
            put("action", "HDMI_SWITCH_RESULT")
            put("command", "HDMI_SWITCH")
            put("status", result.status)
            put("message", result.message)
            put("inputId", result.inputId)
            put("methodUsed", result.methodUsed)
            put("exception", result.exception)
            put("unitId", currentUnitId)
            put("requestId", requestId)
            put("timestamp", System.currentTimeMillis())
        }
        try {
            if (connection.isOpen) connection.send(response.toString())
        } catch (error: Exception) {
            android.util.Log.e("ElvanoHDMI", "Unable to send HDMI result", error)
        }
    }

    private fun sendHdmiFailure(connection: WebSocket, requestId: String, error: Exception) {
        try {
            if (connection.isOpen) connection.send(JSONObject().apply {
                put("action", "HDMI_SWITCH_RESULT")
                put("command", "HDMI_SWITCH")
                put("status", "FAILED")
                put("message", error.message ?: "HDMI switch failed")
                put("unitId", currentUnitId)
                put("requestId", requestId)
                put("timestamp", System.currentTimeMillis())
            }.toString())
        } catch (sendError: Exception) {
            android.util.Log.e("ElvanoHDMI", "Unable to send HDMI failure result", sendError)
        }
    }

    private fun sendSessionSnapshot(connection: WebSocket, requestId: String = "") {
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
                    put("mode", state.mode)
                    put("accumulatedPausedMillis", state.accumulatedPausedMillis)
                    put("pausedAtEpoch", state.pausedAtEpoch)
                    put("elapsedMs", state.elapsedMs())
                    put("updatedAtEpoch", state.updatedAtEpoch)
                    put("revision", state.revision)
                })
            }
            try { if (connection.isOpen) connection.send(response.toString()) } catch (_: Exception) { }
        }
    }

    private fun sendActiveSessionSnapshot(connection: WebSocket?, state: SessionEntity?, requestId: String = "") {
        val now = System.currentTimeMillis()
        val elapsed = state?.elapsedMs(now) ?: 0L
        val remaining = state?.remainingMs(now) ?: 0L
        val legacy = state?.let {
            JSONObject().apply {
                put("sessionId", it.sessionId); put("customerName", it.customerName); put("status", it.status)
                put("startedAtEpoch", it.startedAtEpoch); put("endAtEpoch", it.endAtEpoch)
                put("pausedRemainingMs", it.pausedRemainingMs); put("totalDurationMs", it.totalDurationMs)
                put("remainingMs", remaining); put("mode", it.mode)
                put("accumulatedPausedMillis", it.accumulatedPausedMillis); put("pausedAtEpoch", it.pausedAtEpoch)
                put("elapsedMs", elapsed); put("updatedAtEpoch", it.updatedAtEpoch); put("revision", it.revision)
            }
        }
        val snapshot = ActiveSessionSnapshot(
            sessionId = state?.sessionId,
            unitId = "U$currentUnitId",
            mode = state?.mode ?: "PAKET",
            status = when (state?.status) {
                "RUNNING" -> "ACTIVE"
                "PAUSED" -> "PAUSED"
                "EXPIRED" -> "TIME_UP"
                else -> "COMPLETED"
            },
            startTimeMillis = state?.startedAtEpoch ?: 0L,
            endTimeMillis = state?.takeIf { it.mode != "OPEN" }?.endAtEpoch,
            isPaused = state?.status == "PAUSED",
            pausedAtMillis = state?.pausedAtEpoch?.takeIf { it > 0L },
            accumulatedPausedMillis = state?.accumulatedPausedMillis ?: 0L,
            baseCost = 0L,
            extendCost = 0L,
            fnbCost = 0L,
            totalExtendMillis = 0L,
            version = state?.revision ?: 0L,
            updatedAtMillis = state?.updatedAtEpoch ?: now,
            tvNowMillis = now
        ).toJson(legacy).apply {
            put("requestId", requestId)
            put("customerName", state?.customerName ?: "")
            put("totalDurationMillis", state?.totalDurationMs ?: 0L)
            put("remainingMillis", remaining)
            put("elapsedMillis", elapsed)
        }
        try {
            if (connection != null && connection.isOpen) connection.send(snapshot.toString())
            else hostServer?.broadcast(snapshot.toString())
        } catch (_: Exception) { }
    }

    private fun handleCommand(rawJson: String) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { handleCommand(rawJson) }
            return
        }
        try {
            val json = JSONObject(rawJson)
            when (json.optString("action").ifBlank { json.optString("type") }) {
                "CONFIG_UPDATE" -> {
                    TvDisplayConfig.save(this, rawJson)
                    refreshConfiguredOverlay()
                    if (sessionRestoreCompleted && !timerOverlaySuppressed) {
                        renderCurrentFullScreenState()
                    }
                    applyOverlayStyle(json, true)
                }
                "START" -> {
                    isTimerTest = false
                    sessionMode = json.optString("mode", "PAKET").uppercase(Locale.US)
                    startPersistedSession(
                        json.optString("customerName", "Player"),
                        json.optLong("seconds", 3600L).coerceAtLeast(0L),
                        sessionMode,
                        json.optLong("startTimeMillis", 0L)
                    )
                }
                "PAUSE" -> { stopHudBlink(); mutateSession { sessionRepository.pause(currentUnitId) } }
                "RESUME" -> mutateSession { sessionRepository.resume(currentUnitId) }
                "ADD_TIME" -> mutateSession {
                    sessionRepository.adjust(currentUnitId, json.optLong("seconds", 900L).coerceAtLeast(0L))
                }
                "SUB_TIME" -> mutateSession {
                    sessionRepository.adjust(currentUnitId, -json.optLong("seconds", 900L).coerceAtLeast(0L))
                }
                "STOP" -> {
                    isTimerTest = false
                    sessionMode = "PAKET"
                    val closing = json.optJSONObject("closingMessage") ?: try {
                        getSharedPreferences("elvano_tv", Context.MODE_PRIVATE).getString("closing_message_json", null)?.let { JSONObject(it) }
                    } catch (_: Exception) { null }
                    stopSession()
                    if (closing != null) mainHandler.postDelayed({ showMessageOverlay(closing) }, 180L)
                }
                "OPENING_MESSAGE" -> showMessageOverlay(json)
                "CLOSING_MESSAGE" -> showMessageOverlay(json)
                "TV_MESSAGE" -> showMessageOverlay(JSONObject(json.toString()).put("textSize", 16).put("durationMs", json.optLong("durationMs", 9000L).coerceIn(3000L, 10000L)))
                "ALERT" -> showMessageOverlay(json)
                "DISMISS_MESSAGE" -> dismissMessageOverlay()
                "OVERLAY_STYLE" -> applyOverlayStyle(json, true)
                "OTA_UPDATE" -> otaUpdater.update(json.optString("manifestUrl", TvOtaUpdater.DEFAULT_MANIFEST_URL))
            }
        } catch (_: Exception) {
            // Abaikan pesan yang bukan JSON/perintah valid.
        }
    }

    private fun restorePersistedSession() {
        val restoreGeneration = sessionCommandGeneration
        serviceScope.launch {
            try {
                val state = sessionRepository.current(currentUnitId)
                withContext(Dispatchers.Main) {
                    // A START/STOP received during the Room read is newer than this snapshot.
                    if (restoreGeneration != sessionCommandGeneration) {
                        sessionRestoreCompleted = true
                        return@withContext
                    }
                    sessionRestoreCompleted = true
                    if (state != null) {
                        applySessionState(state)
                    } else {
                        sessionStatus = "IDLE"
                        remainingSec = 0L
                        renderCurrentFullScreenState()
                    }
                }
            } catch (error: Exception) {
                android.util.Log.e("ElvanoSession", "Unable to restore persisted session; standby remains hidden", error)
                withContext(Dispatchers.Main) {
                    // Fail closed. An unknown persisted state must never be shown as idle/ready.
                    sessionRestoreStarted = false
                    sessionRestoreCompleted = false
                    removeOverlayCard()
                    removeExistingStandbyIfAny()
                }
            }
        }
    }

    private fun startPersistedSession(label: String, seconds: Long, mode: String = "PAKET", startTimeMillis: Long = 0L) {
        uiState = TvUiState.SESSION_ACTIVE
        mainHandler.removeCallbacks(timerRunnable)
        removeExistingStandbyIfAny()
        removeOverlayCard()
        serviceScope.launch {
            val state = sessionRepository.start(currentUnitId, label, seconds, mode, startTimeMillis)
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
        sessionRestoreCompleted = true
        sendActiveSessionSnapshot(null, state)
        sessionStartedAtEpoch = state.startedAtEpoch
        sessionEndAtEpoch = state.endAtEpoch
        sessionMode = if (state.mode.equals("OPEN", true)) "OPEN" else "PAKET"
        sessionAccumulatedPausedMillis = state.accumulatedPausedMillis
        pausedRemainingMs = state.pausedRemainingMs
        sessionStatus = state.status
        currentLabel = state.customerName
        sessionTotalSec = state.totalDurationMs / 1000L
        isPaused = state.status == "PAUSED"
        remainingSec = if (sessionMode == "OPEN") state.elapsedMs() / 1000L else (state.remainingMs() + 999L) / 1000L

        mainHandler.removeCallbacks(timerRunnable)
        android.util.Log.i("ElvanoSession", "STATE ${sessionStatus} -> ${state.status} unit=$currentUnitId revision=${state.revision} remainingSec=$remainingSec")
        when (state.status) {
            "RUNNING" -> {
                uiState = TvUiState.SESSION_ACTIVE
                stopAlarm()
                removeStandbyScreen()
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
                uiState = TvUiState.SESSION_ACTIVE
                stopHudBlink()
                stopAlarm()
                removeStandbyScreen()
                removeLock()
                updateHeader("PAUSED")
                refreshConfiguredOverlay()
                renderTimerValue()
            }
            "EXPIRED" -> {
                uiState = TvUiState.SESSION_TIME_UP
                remainingSec = 0L
                removeStandbyScreen()
                removeOverlayCard()
                updateHeader("WAKTU HABIS")
                showLockScreen()
                if (!clientInForeground && !timerOverlaySuppressed) startAlarm()
            }
            else -> {
                remainingSec = 0L
                val connected = getSharedPreferences("elvano_tv", Context.MODE_PRIVATE)
                    .getBoolean("admin_connected", false)
                uiState = if (connected) TvUiState.STANDBY_READY else TvUiState.STANDBY_DISCONNECTED
                stopAlarm()
                removeLock()
                removeOverlayCard()
                updateHeader("STANDBY")
                // HDMI policy is best-effort; it must not decide whether the idle surface is removed.
                val shouldShowStandby = try { hdmiController.shouldReturnToStandby() } catch (error: Exception) {
                    android.util.Log.e("ElvanoSession", "Standby HDMI policy failed; showing idle surface safely", error)
                    true
                }
                if (timerOverlaySuppressed || !sessionRestoreCompleted || !shouldShowStandby) {
                    removeStandbyScreen()
                } else {
                    showStandbyScreen()
                }
            }
        }
        overlayView?.findViewWithTag<TextView>("tv_cost")?.text = currentCostText()
    }

    private fun renderTimerValue() {
        if (sessionStatus == "IDLE" || sessionStatus == "EXPIRED") return
        val assetState = when {
            sessionStatus == "STARTING_SOON" -> "STARTING_SOON"
            sessionStatus == "PAUSED" -> "PAUSED"
            remainingSec <= 0L -> "TIME_UP"
            remainingSec <= 60L -> "CRITICAL_1M"
            remainingSec <= 600L -> "WARNING_10M"
            else -> "ACTIVE_RUNNING"
        }
        if (overlayView == null || assetState != lastHudAssetState) {
            refreshConfiguredOverlay()
        } else {
            val value = String.format(Locale.US, "%02d:%02d:%02d", remainingSec / 3600L, (remainingSec % 3600L) / 60L, remainingSec % 60L)
            overlayView?.findViewWithTag<TextView>("tv_timer")?.text = value
            overlayView?.findViewWithTag<android.widget.ProgressBar>("tv_session_progress")?.apply {
                progress = if (sessionTotalSec > 0L && sessionMode != "OPEN") ((remainingSec.toDouble() / sessionTotalSec.toDouble()) * 1000.0).toInt().coerceIn(0, 1000) else 0
                visibility = if (sessionTotalSec > 0L && sessionMode != "OPEN") View.VISIBLE else View.GONE
            }
            updateHudBlink()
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
        tvHeader.text = if (sessionStatus == "PAUSED") "U$currentUnitId • JEDA" else if (sessionMode == "OPEN") "U$currentUnitId • OPEN" else if (remainingSec in 1L..300L) "U$currentUnitId • HAMPIR HABIS" else "U$currentUnitId • PAKET"
    }

    private fun currentCostText(): String {
        val config = TvDisplayConfig.load(this)
        val rate = when (currentUnitId) {
            1 -> config.rateUnit1PerHour
            2 -> config.rateUnit2PerHour
            3 -> config.rateUnit3PerHour
            4 -> config.rateUnit4PerHour
            5 -> config.rateUnit5PerHour
            else -> config.rateUnit6PerHour
        }
        val elapsed = if (sessionMode == "OPEN") remainingSec else (sessionTotalSec - remainingSec).coerceAtLeast(0L)
        val halfHours = kotlin.math.ceil(elapsed / 1800.0).toLong()
        return "Rp${halfHours * ((rate.toLong() + 1L) / 2L)}"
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
        // Keep the HUD compact and state-driven; legacy custom sizes/colors must not enlarge it.
        tvHeader.setTextColor(Color.WHITE)
        tvTimer.setTextColor(when {
            sessionStatus == "PAUSED" -> 0xFF94A3B8.toInt()
            sessionMode != "OPEN" && (isTimerTest || remainingSec in 1L..300L) -> ElvanoTheme.FoxOrange
            else -> Color.WHITE
        })
        updateHeader(lastHeaderStatus)
    }

    private fun showMessageOverlay(json: JSONObject) {
        dismissMessageOverlay()
        val messageText = json.optString("text", "").trim()
        if (messageText.isBlank()) return

        val isAlert = json.optString("action") == "ALERT"
        val backgroundColor = safeColor(json.optString("backgroundColor", "#172033"), ElvanoTheme.BgSecondary)
        val foreground = safeColor(json.optString("textColor", if (isAlert) "#D4FF66" else "#FFFFFF"),
            if (isAlert) ElvanoTheme.LimeGreenLight else Color.WHITE)
        val accent = if (isAlert) ElvanoTheme.FoxOrange else ElvanoTheme.ElectricBlueGlow

        // Pesan tampil sebagai kartu notifikasi ringkas dengan aksen brand.
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(12), dp(24), dp(12))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.argb(238, Color.red(backgroundColor), Color.green(backgroundColor), Color.blue(backgroundColor)))
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), accent)
            }
        }
        if (isAlert) {
            card.addView(TextView(this).apply {
                text = "PERHATIAN"
                textSize = 9f
                letterSpacing = 0.08f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(accent)
                gravity = Gravity.CENTER
                textAlignment = View.TEXT_ALIGNMENT_CENTER
                setPadding(0, 0, 0, dp(6))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        card.addView(TextView(this).apply {
            this.text = messageText
            textSize = json.optDouble("textSize", 18.0).toFloat().coerceIn(14f, 20f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            setTextColor(foreground)
            maxLines = 3
            setLineSpacing(dp(3).toFloat(), 1.0f)
            setPadding(0, 1, 0, 1)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val params = WindowManager.LayoutParams(
            (resources.displayMetrics.widthPixels * 0.46f).toInt().coerceAtLeast(dp(280)).coerceAtMost(dp(560)),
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
            y = dp(54)
        }
        messageView = FrameLayout(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            addView(card, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        if (!attachOverlaySafely(messageView!!, params, "TV message overlay")) { messageView = null; return }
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
        val view = messageView
        messageView = null
        detachOverlaySafely(view, "TV message overlay")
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
        isTimerTest = false
        sessionMode = "PAKET"
        stopHudBlink()
        mainHandler.removeCallbacks(timerRunnable)
        stopAlarm()
        remainingSec = 0L
        isPaused = false
        removeOverlayCard()
        removeExistingStandbyIfAny()
        // The persisted IDLE result is the only event allowed to bring standby back.
        mutateSession { sessionRepository.stop(currentUnitId) }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun showLockScreen() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { showLockScreen() }
            return
        }
        if (timerOverlaySuppressed || !sessionRestoreCompleted ||
            TvDisplayCoordinator.resolve(sessionStatus, ElvanoTvApplication.activeScreen, timerOverlaySuppressed) != TvDisplayCoordinator.Surface.TIME_UP) return

        // Expiry is a terminal visual transition. Clear the process-wide HUD here as well
        // as at callers, so every entry path (restore, timer callback, foreground refresh)
        // guarantees that the lock screen is the only visible overlay.
        removeOverlayCard()
        uiState = TvUiState.SESSION_TIME_UP
        if (fullScreenSurface == FullScreenSurface.LOCK &&
            fullScreenView?.isAttachedToWindow == true) return
        removeExistingStandbyIfAny()
        val totalHours = sessionTotalSec / 3600L
        val totalMinutes = (sessionTotalSec % 3600L) / 60L
        val durationText = if (totalHours > 0L) totalHours.toString() + " Jam" + (if (totalMinutes > 0L) " " + totalMinutes + " Menit" else "") else totalMinutes.toString() + " Menit"
        val summary = if (sessionTotalSec > 0L) "Total: " + durationText + " • " + currentCostText() else ""
        val view = TvUiComponents.createLockScreen(this, currentUnitId, summary, TvDisplayConfig.load(this))
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.CENTER }
        fullScreenView = view
        fullScreenSurface = FullScreenSurface.LOCK
        if (attachOverlaySafely(view, params, "Expired-session lock screen")) {
            ownedFullScreenViews.add(view)
        } else {
            fullScreenView = null
            fullScreenSurface = null
        }
    }

    private fun removeLock() {
        if (fullScreenSurface == FullScreenSurface.LOCK) removeExistingStandbyIfAny()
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

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Leaving the TV app for HDMI/Home must not stop the timer engine or WebSocket host.
        android.util.Log.i("ElvanoSession", "Task removed; keeping sticky billing foreground service alive")
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(timerRunnable)
        stopAlarm()
        dismissMessageOverlay()
        unregisterNsdService()
        uiVisibilityReceiver?.let { try { unregisterReceiver(it) } catch (_: Exception) { } }
        uiVisibilityReceiver = null
        screenOnReceiver?.let { try { unregisterReceiver(it) } catch (_: Exception) { } }
        screenOnReceiver = null
        try { hostServer?.stop(1000) } catch (_: Exception) { }
        hostServer = null
        stopHudBlink()
        tts?.shutdown()
        tone?.release()
        removeOverlayCard()
        removeExistingStandbyIfAny()
        serviceScope.cancel()
        isRunning = false
        super.onDestroy()
    }
}
