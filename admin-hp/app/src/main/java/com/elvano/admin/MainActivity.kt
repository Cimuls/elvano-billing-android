package com.elvano.admin

import com.elvano.admin.ui.ElvanoTheme

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.graphics.Typeface
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.media.AudioManager
import android.media.AudioAttributes
import android.media.ToneGenerator
import android.speech.tts.TextToSpeech
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.zxing.integration.android.IntentIntegrator
import java.text.SimpleDateFormat
import android.text.InputType
import android.text.format.Formatter
import android.view.Gravity
import android.view.View
import android.widget.*
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONArray
import org.json.JSONObject
import java.text.NumberFormat
import java.util.Locale
import java.util.Calendar
import kotlin.math.ceil

/**
 * Lightweight HUD frame used by the native dashboard. Drawn in code so it
 * scales cleanly across phone densities without adding image assets.
 */
private class HudPanelDrawable(
    private val fill: Int,
    private val stroke: Int,
    private val accent: Int,
    private val density: Float,
    private val showHex: Boolean = false
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val path = Path()

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        val d = density
        val cut = 12f * d
        rect.set(b.left + d, b.top + d, b.right - d, b.bottom - d)
        path.reset()
        path.moveTo(rect.left + cut, rect.top)
        path.lineTo(rect.right - cut, rect.top)
        path.lineTo(rect.right, rect.top + cut)
        path.lineTo(rect.right, rect.bottom - cut)
        path.lineTo(rect.right - cut, rect.bottom)
        path.lineTo(rect.left + cut, rect.bottom)
        path.lineTo(rect.left, rect.bottom - cut)
        path.lineTo(rect.left, rect.top + cut)
        path.close()

        paint.style = Paint.Style.FILL
        paint.color = fill
        canvas.drawPath(path, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.15f * d
        paint.color = stroke
        canvas.drawPath(path, paint)

        // Broken neon rails at the upper and lower edges.
        paint.strokeWidth = 2.2f * d
        paint.color = accent
        canvas.drawLine(rect.left + 15f*d, rect.top + 2f*d, rect.left + 43f*d, rect.top + 2f*d, paint)
        canvas.drawLine(rect.right - 48f*d, rect.bottom - 2f*d, rect.right - 17f*d, rect.bottom - 2f*d, paint)
        paint.strokeWidth = 1f * d
        paint.color = 0x665C7897
        canvas.drawLine(rect.left + 3f*d, rect.top + 20f*d, rect.left + 3f*d, rect.bottom - 20f*d, paint)
        canvas.drawLine(rect.right - 3f*d, rect.top + 20f*d, rect.right - 3f*d, rect.bottom - 20f*d, paint)

        if (showHex) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 0.8f * d
            paint.color = 0x244D7197
            val radius = 10f * d
            val startX = rect.right - 58f*d
            val startY = rect.top + 25f*d
            for (row in 0..2) for (col in 0..2) {
                val cx = startX + col * radius * 1.72f + (row % 2) * radius * 0.86f
                val cy = startY + row * radius * 1.5f
                val hex = Path()
                for (i in 0..5) {
                    val angle = Math.toRadians((60.0 * i) - 30.0)
                    val x = cx + radius * kotlin.math.cos(angle).toFloat()
                    val y = cy + radius * kotlin.math.sin(angle).toFloat()
                    if (i == 0) hex.moveTo(x, y) else hex.lineTo(x, y)
                }
                hex.close()
                canvas.drawPath(hex, paint)
            }
        }
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha; invalidateSelf() }
    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) { paint.colorFilter = colorFilter; invalidateSelf() }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

private const val ENABLE_FNB_TAB = false

private enum class CashierTab(val route: String, val label: String, val icon: String) {
    UNIT("unit", "Unit", "unit"),
    HISTORY("riwayat", "Riwayat", "history"),
    SETTINGS("pengaturan", "Pengaturan", "settings"),
    PACKAGE("paket", "Paket", "package")
}

/** Simple vector-style icons drawn at runtime: active = filled, inactive = outlined. */
private class CashierNavIcon(
    private val kind: String,
    private val active: Boolean,
    private val activeColor: Int,
    private val inactiveColor: Int
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun draw(canvas: Canvas) {
        val b = bounds
        val side = minOf(b.width(), b.height()).toFloat()
        val save = canvas.save()
        canvas.translate(b.left + (b.width()-side)/2f, b.top + (b.height()-side)/2f)
        canvas.scale(side/24f, side/24f)
        paint.color = if (active) activeColor else inactiveColor
        paint.strokeWidth = 1.9f
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.style = if (active) Paint.Style.FILL else Paint.Style.STROKE
        val p = Path()
        when (kind) {
            "unit" -> {
                p.moveTo(3f,11f); p.lineTo(12f,3.5f); p.lineTo(21f,11f)
                p.lineTo(19f,11f); p.lineTo(19f,20f); p.lineTo(5f,20f); p.lineTo(5f,11f); p.close()
                if (active) canvas.drawPath(p,paint) else canvas.drawPath(p,paint)
                paint.style = if(active) Paint.Style.FILL else Paint.Style.STROKE
                paint.color = if(active) 0xFF080B12.toInt() else inactiveColor
                canvas.drawRoundRect(RectF(10f,13f,14f,20f),1f,1f,paint)
            }
            "history" -> {
                canvas.drawCircle(12f,12f,9f,paint)
                paint.style = Paint.Style.STROKE
                paint.color = if(active) 0xFF080B12.toInt() else inactiveColor
                canvas.drawLine(12f,7f,12f,12f,paint)
                canvas.drawLine(12f,12f,16f,14f,paint)
            }
            "settings" -> {
                canvas.drawCircle(12f,12f,8.5f,paint)
                paint.style = Paint.Style.STROKE
                paint.color = if(active) 0xFF080B12.toInt() else inactiveColor
                canvas.drawCircle(12f,12f,3f,paint)
                paint.color = if(active) activeColor else inactiveColor
                paint.strokeWidth = 2.6f
                for (i in 0..7) {
                    val a = Math.toRadians(i*45.0)
                    val x1 = 12f + kotlin.math.cos(a).toFloat()*9f
                    val y1 = 12f + kotlin.math.sin(a).toFloat()*9f
                    val x2 = 12f + kotlin.math.cos(a).toFloat()*11f
                    val y2 = 12f + kotlin.math.sin(a).toFloat()*11f
                    canvas.drawLine(x1,y1,x2,y2,paint)
                }
            }
            else -> {
                canvas.drawRoundRect(RectF(3f,5f,21f,19f),3f,3f,paint)
                paint.style = Paint.Style.STROKE
                paint.color = if(active) 0xFF080B12.toInt() else inactiveColor
                canvas.drawLine(3f,10f,21f,10f,paint)
            }
        }
        canvas.restoreToCount(save)
    }
    override fun setAlpha(alpha: Int) { paint.alpha=alpha; invalidateSelf() }
    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) { paint.colorFilter=colorFilter; invalidateSelf() }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

data class UnitState(
    val id: Int,
    var label: String,
    var hourlyRate: Int,
    var isOnline: Boolean = false,
    var isRunning: Boolean = false,
    var isPaused: Boolean = false,
    var customerName: String = "",
    var remainingSec: Long = 0L,
    var billedSec: Long = 0L,
    var endAtMillis: Long = 0L,
    var hasExpired: Boolean = false,
    var lastPrice: Long = 0L,
    var mode: String = "PAKET",
    var startTimeMillis: Long = 0L,
    var accumulatedPausedMillis: Long = 0L,
    var pausedAtMillis: Long = 0L,
    var configSynced: Boolean = false,
    var configVersion: Int = 0,
    var fnbTotal: Long = 0L,
    var sessionId: String = "",
    var version: Long = 0L,
    var totalReducedMillis: Long = 0L,
    var costAdjustment: Long = 0L,
    var reductionAudit: String = ""
)

class MainActivity : AppCompatActivity() {
    // Six sample stations for the portrait 2 × 3 monitoring layout.
    private val sessionDialogTimerViews = mutableMapOf<Int, TextView>()

    private val units = listOf(
        UnitState(1, "PS3", 5000),
        UnitState(2, "PS3", 5000),
        UnitState(3, "PS3", 5000),
        UnitState(4, "PS3", 5000),
        UnitState(5, "PS4", 7000),
        UnitState(6, "Steam Deck", 7000)
    )
    private val QR_CAMERA_REQUEST = 8201
    private lateinit var tvConnections: TvDirectConnectionManager
    private lateinit var db: BillingDb
    private val handler = Handler(Looper.getMainLooper())
    private val unitViews = mutableMapOf<Int, UnitCardViews>()
    private var totalIncome = 0L
    private var historyPeriod = 0
    private var historyType = "Semua"
    private var historyQuery = ""
    private var historyOffset = 0
    private var historyLoading = false
    private var historyEndReached = false
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private val announcedExpiry = mutableSetOf<Int>()
    private val pendingStopReasons = mutableMapOf<Int, String>()
    private val pendingStartUnits = mutableSetOf<Int>()
    private val pendingReduceUnits = mutableSetOf<Int>()
    private val openUnitDialogs = mutableSetOf<String>()
    private var pendingBrandingKey = ""
    private var dashboardLogoView: ImageView? = null
    private val cloudAutoBackupRunnable = Runnable {
        lifecycleScope.launch {
            val cloud = SupabaseCloudBackup(this@MainActivity)
            if (cloud.isSignedIn()) runCatching { cloud.createBackup(buildCloudBackupPayload()) }
                .onFailure { android.util.Log.w("ElvanoCloudBackup", "Automatic cloud backup failed", it) }
        }
    }

    private data class UnitCardViews(
        val title: TextView,
        val status: TextView,
        val timer: TextView,
        val card: LinearLayout,
        val control: Button,
        val syncStatus: TextView,
        val cost: TextView,
        val reduce: Button,
        val more: Button,
        val hdmi: Button,
        val progress: ProgressBar
    )
    private data class HistoryRow(val first: String, val second: String, val third: String, val fourth: Long, val fifth: Long, val sixth: Int, val reason: String = "")
    private data class HistoryDisplayItem(
        val header: String? = null,
        val row: HistoryRow? = null,
        val emptyMessage: String? = null
    )
    private lateinit var historyAdapter: HistoryAdapter

    private inner class HistoryAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private val items = mutableListOf<HistoryDisplayItem>()
        override fun getItemCount(): Int = items.size
        override fun getItemViewType(position: Int): Int = when {
            items[position].header != null -> 0
            items[position].row != null -> 1
            else -> 2
        }
        override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            if (viewType == 0 || viewType == 2) {
                val text = TextView(parent.context).apply {
                    setPadding(dp(8), dp(12), dp(8), dp(8))
                    textSize = if (viewType == 0) 12f else 15f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(if (viewType == 0) ElvanoTheme.BlueText else ElvanoTheme.TextSecondary)
                }
                return object : RecyclerView.ViewHolder(text) {}
            }
            val row = LinearLayout(parent.context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(8), dp(12), dp(8))
                background = rounded(ElvanoTheme.BgSecondary, 10, ElvanoTheme.Border)
            }
            val detail = TextView(parent.context).apply {
                textSize = 13f
                setTextColor(ElvanoTheme.TextPrimary)
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            val amount = TextView(parent.context).apply {
                textSize = 14f
                typeface = Typeface.create("monospace", Typeface.BOLD)
                if (android.os.Build.VERSION.SDK_INT >= 21) fontFeatureSettings = "tnum"
                gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
                setTextColor(ElvanoTheme.LimeGreen)
            }
            row.addView(detail, LinearLayout.LayoutParams(0, dp(48), 1f))
            row.addView(amount, LinearLayout.LayoutParams(dp(112), dp(48)))
            row.tag = Pair(detail, amount)
            return object : RecyclerView.ViewHolder(row) {}
        }
        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val item = items[position]
            when (holder.itemViewType) {
                0 -> (holder.itemView as TextView).text = item.header
                2 -> (holder.itemView as TextView).text = item.emptyMessage
                else -> {
                    val row = item.row ?: return
                    @Suppress("UNCHECKED_CAST")
                    val views = holder.itemView.tag as Pair<TextView, TextView>
                    val durationHours = row.fifth / 3600L
                    val durationMinutes = (row.fifth % 3600L) / 60L
                    val durationSeconds = row.fifth % 60L
                    val durationText = String.format(Locale.US, "%02d:%02d:%02d", durationHours, durationMinutes, durationSeconds)
                    val audit = row.reason.takeIf { it.contains("Riwayat pengurangan", true) }?.let { " • " + it.take(110) }.orEmpty()
                    views.first.text = "${row.third.substringAfterLast(" ")} • U${row.sixth} ${row.first} • $durationText$audit"
                    views.second.text = rupiah(row.fourth)
                }
            }
        }
        fun clear(message: String? = null) {
            items.clear()
            if (message != null) items.add(HistoryDisplayItem(emptyMessage = message))
            notifyDataSetChanged()
        }
        fun append(rows: List<HistoryRow>) {
            rows.forEach { row ->
                val date = row.third.substringBefore(" ")
                val lastDate = items.lastOrNull { it.row != null }?.row?.third?.substringBefore(" ")
                if (date != lastDate) items.add(HistoryDisplayItem(header = date))
                items.add(HistoryDisplayItem(row = row))
            }
            notifyDataSetChanged()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = BillingDb(this)
        totalIncome = db.totalIncome()
        units.forEach { unit -> unit.hourlyRate = getSharedPreferences("billing_rates", MODE_PRIVATE).getInt("unit_"+unit.id, unit.hourlyRate) }
        restoreSessions()
        lifecycleScope.launch {
            try {
                AdminPinStore.migrateLegacyPin(this@MainActivity)
                if (!isFinishing && !isDestroyed) showPinDialog()
            } catch (error: Exception) {
                Toast.makeText(this@MainActivity, "Gagal menyiapkan keamanan PIN", Toast.LENGTH_LONG).show()
                finish()
            }
        }
    }

    private fun showPinDialog(){
        val panel=settingsPanel()
        val pin=settingsField(panel,"PIN KASIR","Masukkan PIN untuk membuka aplikasi","").apply{inputType=InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD}
        val status=TextView(this).apply { textSize=11f; setTextColor(Color.LTGRAY); visibility=View.GONE }
        panel.addView(status)
        val d=AlertDialog.Builder(this).setTitle("ELVANO • LOGIN KASIR").setView(panel).setCancelable(false).setPositiveButton("MASUK",null).setNegativeButton("KELUAR",null).create()
        d.setOnShowListener {
            styleDialog(d)
            val submit=d.getButton(-1)
            val updateLockout=object:Runnable {
                override fun run() {
                    val left=AdminPinStore.lockoutRemainingMs(this@MainActivity)
                    if(left>0L && d.isShowing) {
                        status.visibility=View.VISIBLE
                        status.text="Terlalu banyak percobaan. Coba lagi dalam ${(left+999L)/1000L} detik."
                        submit.isEnabled=false
                        handler.postDelayed(this,1000L)
                    } else {
                        status.visibility=View.GONE
                        submit.isEnabled=true
                    }
                }
            }
            submit.setOnClickListener {
                submit.isEnabled=false
                lifecycleScope.launch {
                    val result=AdminPinStore.verify(this@MainActivity,pin.text.toString())
                    if(!d.isShowing || isFinishing) return@launch
                    if(result.valid) {
                        handler.removeCallbacks(updateLockout)
                        d.dismiss()
                        initDashboard()
                        startTvConnections()
                        startTicker()
                        scheduleCloudBackup()
                    } else {
                        pin.error=if(result.lockedForMs>0L) "Akses dikunci sementara" else "PIN salah"
                        pin.text?.clear()
                        updateLockout.run()
                    }
                }
            }
            d.getButton(-2).setOnClickListener { handler.removeCallbacks(updateLockout); finish() }
            updateLockout.run()
        }
        d.show()
    }

    private lateinit var navHost: FrameLayout
    private lateinit var navBar: LinearLayout
    private val navScreens = mutableMapOf<CashierTab, View>()
    private val navButtons = mutableMapOf<CashierTab, LinearLayout>()
    private var activeTab = CashierTab.UNIT
    private val visibleTabs: List<CashierTab>
        get() = CashierTab.values().filter { it != CashierTab.PACKAGE || ENABLE_FNB_TAB }

    private fun initDashboard() {
        if (tts == null) tts = TextToSpeech(applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                try {
                    tts?.setAudioAttributes(AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build())
                    val idLanguage = tts?.setLanguage(Locale("id", "ID")) ?: TextToSpeech.LANG_NOT_SUPPORTED
                    if (idLanguage == TextToSpeech.LANG_MISSING_DATA || idLanguage == TextToSpeech.LANG_NOT_SUPPORTED) {
                        val fallback = tts?.setLanguage(Locale.getDefault()) ?: TextToSpeech.LANG_NOT_SUPPORTED
                        ttsReady = fallback != TextToSpeech.LANG_MISSING_DATA && fallback != TextToSpeech.LANG_NOT_SUPPORTED
                    } else {
                        ttsReady = true
                    }
                    tts?.setSpeechRate(0.96f)
                } catch (_: Exception) {
                    ttsReady = false
                }
            } else {
                ttsReady = false
            }
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(8, 11, 18))
        }
        navHost = object : FrameLayout(this@MainActivity) {
            private var downRawX = 0f
            private var downRawY = 0f
            private var horizontalSwipe = false

            // Track the gesture at the container level so swipes that begin on
            // buttons/cards are recognized too. Once a horizontal swipe wins,
            // cancel the child's press stream to prevent accidental unit actions.
            override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
                when (event.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN -> {
                        downRawX = event.rawX
                        downRawY = event.rawY
                        horizontalSwipe = false
                        return super.dispatchTouchEvent(event)
                    }
                    android.view.MotionEvent.ACTION_MOVE -> {
                        if (!horizontalSwipe) {
                            val dx = event.rawX - downRawX
                            val dy = event.rawY - downRawY
                            if (kotlin.math.abs(dx) >= dp(48) &&
                                kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.2f) {
                                horizontalSwipe = true
                                val cancel = android.view.MotionEvent.obtain(event).apply {
                                    action = android.view.MotionEvent.ACTION_CANCEL
                                }
                                super.dispatchTouchEvent(cancel)
                                cancel.recycle()
                                return true
                            }
                        }
                        if (horizontalSwipe) return true
                        return super.dispatchTouchEvent(event)
                    }
                    android.view.MotionEvent.ACTION_UP -> {
                        if (horizontalSwipe) {
                            val dx = event.rawX - downRawX
                            if (dx < 0f && activeTab == CashierTab.UNIT) selectNavTab(CashierTab.HISTORY)
                            else if (dx > 0f && activeTab == CashierTab.HISTORY) selectNavTab(CashierTab.UNIT)
                            horizontalSwipe = false
                            return true
                        }
                        return super.dispatchTouchEvent(event)
                    }
                    android.view.MotionEvent.ACTION_CANCEL -> {
                        val wasSwiping = horizontalSwipe
                        horizontalSwipe = false
                        if (wasSwiping) return true
                        return super.dispatchTouchEvent(event)
                    }
                    else -> return if (horizontalSwipe) true else super.dispatchTouchEvent(event)
                }
            }
        }.apply {
            isClickable = true
            setBackgroundColor(ElvanoTheme.BgPrimary)
        }
        root.addView(navHost, LinearLayout.LayoutParams(-1, 0, 1f))

        visibleTabs.forEach { tab ->
            val screen = when (tab) {
                CashierTab.UNIT -> buildUnitTab()
                CashierTab.HISTORY -> buildHistoryTab()
                CashierTab.SETTINGS -> buildSettingsTab()
                CashierTab.PACKAGE -> buildPackageTab()
            }
            navScreens[tab] = screen
            navHost.addView(screen, FrameLayout.LayoutParams(-1, -1))
        }
        // Attach the complete dashboard before applying visibility/selection state.
        // Previously selectNavTab() ran while Unit was already VISIBLE, returned early,
        // and left every screen layered over one another on the first frame.
        setContentView(root)
        navScreens.values.forEach { it.visibility = View.GONE }
        activeTab = CashierTab.SETTINGS
        selectNavTab(CashierTab.UNIT)
    }

    private fun buildUnitTab(): View {
        // Full-screen station monitor: six cards in a fixed 2 × 3 grid.
        // No branding, revenue summary, section labels, or bottom navigation.
        val grid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(5), dp(5), dp(5), dp(5))
            setBackgroundColor(ElvanoTheme.BgPrimary)
        }
        val rows = units.chunked(2)
        rows.forEachIndexed { rowIndex, rowUnits ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            rowUnits.forEachIndexed { columnIndex, unit ->
                row.addView(buildUnitCard(unit, compact = true), LinearLayout.LayoutParams(0, -1, 1f).apply {
                    if (columnIndex == 0) rightMargin = dp(3) else leftMargin = dp(3)
                })
            }
            grid.addView(row, LinearLayout.LayoutParams(-1, 0, 1f).apply {
                if (rowIndex < rows.lastIndex) bottomMargin = dp(6)
            })
        }
        return grid
    }

    private fun addNavButton(tab: CashierTab) {
        val item = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            isClickable = true; isFocusable = true; minimumWidth = dp(52); minimumHeight = dp(54)
            contentDescription = tab.label; setPadding(dp(3), dp(5), dp(3), dp(4))
            setOnClickListener { selectNavTab(tab) }
        }
        val icon = ImageView(this).apply { tag = "nav_icon"; scaleType = ImageView.ScaleType.CENTER_INSIDE }
        item.addView(icon, LinearLayout.LayoutParams(dp(23), dp(23)))
        val label = TextView(this).apply {
            tag = "nav_label"; text = tab.label.uppercase(Locale("id", "ID")); textSize = 9f
            letterSpacing = 0.035f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
            includeFontPadding = false; maxLines = 1; isSingleLine = true
        }
        item.addView(label, LinearLayout.LayoutParams(-1, dp(18)).apply { topMargin = dp(3) })
        navBar.addView(item, LinearLayout.LayoutParams(0, -1, 1f))
        navButtons[tab] = item
    }

    private fun selectNavTab(tab: CashierTab) {
        if (!navScreens.containsKey(tab)) return
        // SingleTop behavior: never create a second screen; tapping the active tab is a no-op.
        if (activeTab == tab && navScreens[tab]?.visibility == View.VISIBLE) return
        activeTab = tab
        navScreens.forEach { (route, screen) ->
            screen.visibility = if (route == tab) View.VISIBLE else View.GONE
        }
        navButtons.forEach { (route, item) ->
            val selected = route == tab
            val icon = item.findViewWithTag<ImageView>("nav_icon")
            val label = item.findViewWithTag<TextView>("nav_label")
            icon?.setImageDrawable(CashierNavIcon(
                route.icon, selected, Color.rgb(8, 102, 255), Color.rgb(145, 154, 169)
            ))
            label?.setTextColor(if (selected) Color.rgb(8, 102, 255) else Color.rgb(145, 154, 169))
            item.background = if (selected) rounded(Color.rgb(15, 27, 45), 10, Color.TRANSPARENT) else null
        }
        if (tab == CashierTab.HISTORY) refreshHistoryTab()
    }

    override fun onBackPressed() {
        when (activeTab) {
            CashierTab.SETTINGS -> selectNavTab(CashierTab.HISTORY)
            CashierTab.HISTORY -> selectNavTab(CashierTab.UNIT)
            else -> super.onBackPressed()
        }
    }

    private fun buildHistoryTab(): View {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(10))
            setBackgroundColor(ElvanoTheme.BgPrimary)
        }
        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(15), dp(16), dp(14))
            background = HudPanelDrawable(Color.rgb(13, 27, 45), Color.rgb(43, 77, 112), ElvanoTheme.ElectricBlue, resources.displayMetrics.density, showHex = true)
        }
        heading.addView(TextView(this).apply {
            text = "RIWAYAT TRANSAKSI"; textSize = 18f; letterSpacing = 0.045f
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD); setTextColor(ElvanoTheme.TextPrimary)
        })
        heading.addView(TextView(this).apply {
            text = "REKAP PEMBAYARAN • PENCARIAN • FILTER"; textSize = 9f; letterSpacing = 0.06f
            typeface = Typeface.DEFAULT_BOLD; setTextColor(ElvanoTheme.ElectricBlueGlow); setPadding(0, dp(4), 0, 0)
        })
        val historyHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        historyHeader.addView(heading, LinearLayout.LayoutParams(0, -2, 1f))
        historyHeader.addView(TextView(this).apply {
            text = "⚙"
            textSize = 25f
            gravity = Gravity.CENTER
            setTextColor(ElvanoTheme.ElectricBlueGlow)
            contentDescription = "Pengaturan"
            isClickable = true
            isFocusable = true
            setPadding(dp(10), dp(4), dp(4), dp(4))
            setOnClickListener { selectNavTab(CashierTab.SETTINGS) }
        }, LinearLayout.LayoutParams(dp(44), dp(48)))
        panel.addView(historyHeader, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        panel.addView(TextView(this).apply {
            tag = "income_today"; text = "PENDAPATAN HARI INI\n\${rupiah(db.todayIncome())}"
            textSize = 17f; typeface = Typeface.create("sans-serif", Typeface.BOLD); setTextColor(ElvanoTheme.LimeGreen)
            setPadding(dp(15), dp(12), dp(15), dp(12)); background = rounded(ElvanoTheme.BgSecondary, 14, ElvanoTheme.Border)
        }, LinearLayout.LayoutParams(-1, -2))
        val search = EditText(this).apply {
            tag = "history_search"; hint = "Cari nama, unit, konsol, nominal…"; setSingleLine(true)
            textSize = 14f; imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            setTextColor(ElvanoTheme.TextPrimary); setHintTextColor(ElvanoTheme.TextMuted)
            setPadding(dp(14), 0, dp(14), 0); background = rounded(ElvanoTheme.BgSecondary, 12, ElvanoTheme.Border)
        }
        panel.addView(search, LinearLayout.LayoutParams(-1, dp(50)).apply { topMargin = dp(10) })
        panel.addView(sectionTitle("PERIODE TRANSAKSI"), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(13) })
        val periodRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("Hari Ini", "Kemarin", "Semua").forEachIndexed { idx, label ->
            periodRow.addView(actionButton(label, if (historyPeriod == idx) ElvanoTheme.ElectricBlue else ElvanoTheme.BgSecondary) {
                historyPeriod = idx; resetHistoryList()
            }, LinearLayout.LayoutParams(0, dp(42), 1f).apply { rightMargin = dp(5) })
        }
        panel.addView(periodRow, LinearLayout.LayoutParams(-1, -2))
        panel.addView(sectionTitle("JENIS UNIT"), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        val typeScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER }
        val typeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("Semua", "PS3", "PS4", "Steam Deck").forEach { type ->
            typeRow.addView(actionButton(type, if (historyType == type) ElvanoTheme.LimeGreen else ElvanoTheme.BgSecondary) {
                historyType = type; resetHistoryList()
            }.apply { setTextColor(if (historyType == type) ElvanoTheme.OnAccent else ElvanoTheme.TextPrimary); textSize = 11f },
                LinearLayout.LayoutParams(-2, dp(40)).apply { rightMargin = dp(6) })
        }
        typeScroll.addView(typeRow)
        panel.addView(typeScroll, LinearLayout.LayoutParams(-1, dp(42)))
        historyAdapter = HistoryAdapter()
        val recycler = RecyclerView(this).apply {
            tag = "transaction_recycler"; layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = historyAdapter; itemAnimator = null; overScrollMode = View.OVER_SCROLL_NEVER
            clipToPadding = false; setPadding(0, dp(8), 0, dp(8))
        }
        panel.addView(recycler, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(4) })
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                historyQuery = s?.toString().orEmpty(); panel.removeCallbacks(historySearchRunnable); panel.postDelayed(historySearchRunnable, 250L)
            }
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })
        recycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                val manager = recyclerView.layoutManager as? LinearLayoutManager ?: return
                if (manager.findLastVisibleItemPosition() >= historyAdapter.itemCount - 5) loadHistoryPage()
            }
        })
        return panel
    }

    private val historySearchRunnable = Runnable { resetHistoryList() }

    private fun resetHistoryList() {
        historyOffset = 0
        historyEndReached = false
        historyLoading = false
        if (::historyAdapter.isInitialized) historyAdapter.clear()
        loadHistoryPage(true)
    }

    private fun loadHistoryPage(reset: Boolean = false) {
        if (historyLoading || historyEndReached) return
        historyLoading = true
        if (!::historyAdapter.isInitialized) { historyLoading = false; return }
        val rows = db.searchTransactions(historyPeriod, historyType, historyQuery, historyOffset, 40)
        if (reset) historyAdapter.clear()
        if (rows.isEmpty() && historyOffset == 0) {
            historyAdapter.clear(if (historyQuery.isNotBlank()) "Tidak ada transaksi yang cocok" else if (historyPeriod == 0) "Belum ada transaksi hari ini" else "Belum ada transaksi")
            historyEndReached = true
        } else {
            historyAdapter.append(rows)
            historyOffset += rows.size
            if (rows.size < 40) historyEndReached = true
        }
        historyLoading = false
    }

    private fun refreshHistoryTab() {
        val panel = navScreens[CashierTab.HISTORY] as? LinearLayout ?: return
        panel.findViewWithTag<TextView>("income_today")?.text = "PENDAPATAN HARI INI\n" + rupiah(db.todayIncome())
        resetHistoryList()
    }

    private fun buildSettingsTab(): View {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(18))
            setBackgroundColor(ElvanoTheme.BgPrimary)
        }
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(16))
            background = HudPanelDrawable(Color.rgb(13, 27, 45), Color.rgb(43, 77, 112), ElvanoTheme.ElectricBlue, resources.displayMetrics.density, showHex = true)
        }
        hero.addView(TextView(this).apply {
            text = "CONTROL CENTER"; textSize = 19f; letterSpacing = 0.06f
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD); setTextColor(ElvanoTheme.TextPrimary)
        })
        hero.addView(TextView(this).apply {
            text = "KONFIGURASI ELVANO STATION"; textSize = 9f; letterSpacing = 0.08f
            typeface = Typeface.DEFAULT_BOLD; setTextColor(ElvanoTheme.ElectricBlueGlow); setPadding(0, dp(5), 0, 0)
        })
        panel.addView(hero, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        fun section(title: String, subtitle: String) {
            val block = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(2), dp(13), dp(2), dp(7)) }
            block.addView(TextView(this).apply {
                text = title; textSize = 11f; letterSpacing = 0.09f
                typeface = Typeface.create("sans-serif-black", Typeface.BOLD); setTextColor(ElvanoTheme.LimeGreen)
            })
            block.addView(TextView(this).apply {
                text = subtitle; textSize = 10f; setTextColor(ElvanoTheme.TextSecondary); setPadding(0, dp(3), 0, 0)
            })
            panel.addView(block)
        }
        fun row(title: String, subtitle: String, index: String, action: () -> Unit) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(13), dp(12), dp(11), dp(12)); minimumHeight = dp(70)
                background = rounded(ElvanoTheme.BgSecondary, 13, ElvanoTheme.Border)
                isClickable = true; isFocusable = true; setOnClickListener { action() }
            }
            card.addView(TextView(this).apply {
                text = index; textSize = 10f; typeface = Typeface.create("monospace", Typeface.BOLD)
                gravity = Gravity.CENTER; setTextColor(ElvanoTheme.ElectricBlueGlow)
                background = rounded(Color.rgb(16, 39, 65), 9, Color.rgb(40, 83, 128))
            }, LinearLayout.LayoutParams(dp(34), dp(34)).apply { rightMargin = dp(11) })
            val copy = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL }
            copy.addView(TextView(this).apply {
                text = title; textSize = 12f; letterSpacing = 0.02f; typeface = Typeface.DEFAULT_BOLD; setTextColor(ElvanoTheme.TextPrimary)
            })
            copy.addView(TextView(this).apply {
                text = subtitle; textSize = 10f; setTextColor(ElvanoTheme.TextSecondary); setPadding(0, dp(4), 0, 0)
            })
            card.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
            card.addView(TextView(this).apply {
                text = "›"; textSize = 24f; gravity = Gravity.CENTER; setTextColor(ElvanoTheme.ElectricBlueGlow)
            }, LinearLayout.LayoutParams(dp(22), -1))
            panel.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
        section("BILLING & KEAMANAN", "Pengaturan operasional kasir dan data bisnis")
        row("TARIF PER JAM", "Tarif setiap unit • otomatis dikirim ke TV", "01", ::showHourlyRateEditor)
        row("PIN KASIR", "Ubah keamanan akses aplikasi Admin", "02", ::changePinDialog)
        row("BACKUP & PEMULIHAN CLOUD", "Simpan atau pulihkan riwayat dan konfigurasi", "03", ::showCloudBackupDialog)
        section("TAMPILAN HUD TV", "Atur informasi sesi yang terlihat di layar pelanggan")
        row("KUSTOMISASI HUD TIMER", "Ukuran timer dan margin aman 20 dp", "04", ::showHudTimerSettingsDialog)
        section("PERANGKAT & IDENTITAS", "Kelola koneksi dan tampilan TV Client")
        row("BRANDING LAYAR TV", "Logo dan maskot standby / waktu habis", "05", ::showBrandingStudioDialog)
        row("SCAN QR PAIRING TV", "Hubungkan TV Client melalui QR pairing", "06", ::startQrPairingScan)
        row("PAIRING IP", "Kelola alamat TV Client • WebSocket 8080", "07", ::showTvConnectionsDialog)
        return ScrollView(this).apply {
            isFillViewport = true; clipToPadding = false; overScrollMode = View.OVER_SCROLL_NEVER
            addView(panel, FrameLayout.LayoutParams(-1, -2))
        }
    }

    private fun scheduleCloudBackup() {
        handler.removeCallbacks(cloudAutoBackupRunnable)
        handler.postDelayed(cloudAutoBackupRunnable, 5000L)
    }

    private fun showCloudBackupDialog() {
        val cloud = SupabaseCloudBackup(this)
        if (cloud.isSignedIn()) { showCloudBackupActions(cloud); return }
        val panel = settingsPanel()
        val email = settingsField(panel, "EMAIL AKUN SUPABASE", "Email akun cloud", "")
        email.inputType = InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        val password = settingsField(panel, "PASSWORD", "Password akun cloud", "").apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val dialog = AlertDialog.Builder(this).setTitle("LOGIN BACKUP CLOUD").setView(panel)
            .setPositiveButton("MASUK", null).setNegativeButton("BATAL", null).create()
        dialog.setOnShowListener {
            styleDialog(dialog)
            dialog.getButton(-1).setOnClickListener {
                val address = email.text.toString().trim()
                val secret = password.text.toString()
                if (address.isBlank() || secret.isBlank()) { email.error = "Email dan password wajib diisi"; return@setOnClickListener }
                dialog.getButton(-1).isEnabled = false
                lifecycleScope.launch {
                    try {
                        cloud.signIn(address, secret)
                        if (dialog.isShowing) dialog.dismiss()
                        showCloudBackupActions(cloud)
                    } catch (error: Exception) {
                        dialog.getButton(-1).isEnabled = true
                        password.error = error.message ?: "Login gagal"
                    }
                }
            }
        }
        dialog.show()
    }

    private fun showCloudBackupActions(cloud: SupabaseCloudBackup) {
        val options = arrayOf("BUAT BACKUP SEKARANG", "PULIHKAN DARI CLOUD", "KELUAR DARI AKUN CLOUD")
        AlertDialog.Builder(this).setTitle("BACKUP & PEMULIHAN CLOUD")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> lifecycleScope.launch {
                        try {
                            val backup = cloud.createBackup(buildCloudBackupPayload())
                            Toast.makeText(this@MainActivity, "Backup berhasil dibuat (${backup.sizeBytes / 1024} KB)", Toast.LENGTH_LONG).show()
                        } catch (error: Exception) {
                            Toast.makeText(this@MainActivity, "Backup gagal: ${error.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                    1 -> restoreCloudBackup(cloud)
                    2 -> lifecycleScope.launch {
                        cloud.signOut()
                        Toast.makeText(this@MainActivity, "Akun cloud dikeluarkan dari perangkat", Toast.LENGTH_SHORT).show()
                    }
                }
            }.setNegativeButton("TUTUP", null).show()
    }

    private fun buildCloudBackupPayload(): JSONObject {
        val prefs = JSONObject()
        listOf("billing_rates", "branding_assets").forEach { name ->
            val values = getSharedPreferences(name, MODE_PRIVATE).all
            val group = JSONObject()
            values.forEach { (key, value) ->
                when (value) {
                    is String -> group.put(key, value)
                    is Int -> group.put(key, value)
                    is Long -> group.put(key, value)
                    is Boolean -> group.put(key, value)
                    is Float -> group.put(key, value.toDouble())
                }
            }
            prefs.put(name, group)
        }
        return JSONObject().put("schema_version", 1).put("created_at", System.currentTimeMillis())
            .put("transactions", db.exportForCloud()).put("preferences", prefs)
    }

    private fun restoreCloudBackup(cloud: SupabaseCloudBackup) {
        lifecycleScope.launch {
            try {
                val backups = cloud.listBackups()
                if (backups.isEmpty()) {
                    Toast.makeText(this@MainActivity, "Belum ada backup di akun cloud", Toast.LENGTH_SHORT).show()
                    return@launch
                }
                val labels = backups.map { "${it.createdAt} • ${it.sizeBytes / 1024} KB" }.toTypedArray()
                AlertDialog.Builder(this@MainActivity).setTitle("PILIH BACKUP").setItems(labels) { _, index ->
                    val selected = backups[index]
                    AlertDialog.Builder(this@MainActivity).setTitle("KONFIRMASI PEMULIHAN")
                        .setMessage("Data backup akan digabungkan dengan data lokal. Transaksi dengan session ID yang sama tidak digandakan. Sesi billing aktif tidak dipulihkan. Lanjutkan?")
                        .setNegativeButton("BATAL", null).setPositiveButton("PULIHKAN") { _, _ ->
                            lifecycleScope.launch {
                                try {
                                    val payload = cloud.downloadBackup(selected)
                                    require(payload.optInt("schema_version") == 1) { "Versi backup tidak didukung." }
                                    val inserted = db.restoreFromCloud(payload.optJSONArray("transactions") ?: JSONArray())
                                    restoreCloudPreferences(payload.optJSONObject("preferences") ?: JSONObject())
                                    totalIncome = db.totalIncome()
                                    refreshHistoryTabIfReady()
                                    Toast.makeText(this@MainActivity, "Pemulihan selesai. $inserted transaksi baru ditambahkan.", Toast.LENGTH_LONG).show()
                                } catch (error: Exception) {
                                    Toast.makeText(this@MainActivity, "Pemulihan gagal: ${error.message}", Toast.LENGTH_LONG).show()
                                }
                            }
                        }.show()
                }.setNegativeButton("BATAL", null).show()
            } catch (error: Exception) {
                Toast.makeText(this@MainActivity, "Gagal memuat daftar backup: ${error.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun restoreCloudPreferences(data: JSONObject) {
        listOf("billing_rates", "branding_assets").forEach { name ->
            val group = data.optJSONObject(name) ?: return@forEach
            val editor = getSharedPreferences(name, MODE_PRIVATE).edit()
            group.keys().forEach { key ->
                when (val value = group.opt(key)) {
                    is String -> editor.putString(key, value)
                    is Int -> editor.putInt(key, value)
                    is Long -> editor.putLong(key, value)
                    is Boolean -> editor.putBoolean(key, value)
                    is Double -> editor.putFloat(key, value.toFloat())
                }
            }
            editor.apply()
        }
        units.forEach { unit ->
            unit.hourlyRate = getSharedPreferences("billing_rates", MODE_PRIVATE).getInt("unit_${unit.id}", unit.hourlyRate)
        }
        syncTvConfig(bumpVersion = true)
    }

    private fun refreshHistoryTabIfReady() {
        if (::historyAdapter.isInitialized && navScreens[CashierTab.HISTORY]?.visibility == View.VISIBLE) refreshHistoryTab()
    }

    private fun buildPackageTab(): View {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.TOP
            setPadding(dp(16), dp(14), dp(16), dp(18)); setBackgroundColor(ElvanoTheme.BgPrimary)
        }
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(20), dp(18), dp(20))
            background = HudPanelDrawable(Color.rgb(13, 27, 45), Color.rgb(43, 77, 112), ElvanoTheme.FoxOrange, resources.displayMetrics.density, showHex = true)
        }
        hero.addView(TextView(this).apply {
            text = "STATION EXTRAS"; textSize = 10f; letterSpacing = 0.13f
            typeface = Typeface.DEFAULT_BOLD; setTextColor(ElvanoTheme.FoxOrange)
        })
        hero.addView(TextView(this).apply {
            text = "PAKET & F&B"; textSize = 23f; letterSpacing = 0.04f
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD); setTextColor(ElvanoTheme.TextPrimary)
            setPadding(0, dp(7), 0, dp(4))
        })
        hero.addView(TextView(this).apply {
            text = "Kelola layanan tambahan untuk pengalaman bermain yang lebih lengkap."
            textSize = 11f; setTextColor(ElvanoTheme.TextSecondary)
        })
        panel.addView(hero, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })
        val status = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setPadding(dp(20), dp(28), dp(20), dp(28)); background = rounded(ElvanoTheme.BgSecondary, 16, ElvanoTheme.Border)
        }
        status.addView(TextView(this).apply {
            text = "COMING SOON"; textSize = 10f; letterSpacing = 0.12f
            typeface = Typeface.DEFAULT_BOLD; setTextColor(ElvanoTheme.FoxOrange)
        })
        status.addView(TextView(this).apply {
            text = "Pusat Paket & F&B"; textSize = 17f
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD); setTextColor(ElvanoTheme.TextPrimary)
            setPadding(0, dp(8), 0, dp(5))
        })
        status.addView(TextView(this).apply {
            text = "Area ini disiapkan untuk katalog snack, minuman, paket bermain, dan pencatatan pesanan. Fitur transaksi yang belum tersedia tidak ditampilkan sebagai tombol aktif."
            textSize = 11f; gravity = Gravity.CENTER; setTextColor(ElvanoTheme.TextSecondary)
        })
        panel.addView(status, LinearLayout.LayoutParams(-1, -2))
        return ScrollView(this).apply { isFillViewport = true; addView(panel) }
    }

    private fun showHourlyRateEditor() {
        val panel = settingsPanel()
        val fields = linkedMapOf<UnitState, EditText>()
        units.forEach { unit ->
            fields[unit] = settingsField(panel, "UNIT " + unit.id + " · " + unit.label,
                "Tarif per jam", unit.hourlyRate.toString(), true)
        }
        val dialog = AlertDialog.Builder(this).setTitle("TARIF PER JAM")
            .setView(ScrollView(this).apply { addView(panel) })
            .setPositiveButton("SIMPAN", null).setNegativeButton("BATAL", null).create()
        dialog.setOnShowListener {
            styleDialog(dialog)
            dialog.getButton(-1).setOnClickListener {
                if (fields.values.any { (it.text.toString().toIntOrNull() ?: -1) < 0 }) {
                    Toast.makeText(this, "Periksa tarif", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val edit = getSharedPreferences("billing_rates", MODE_PRIVATE).edit()
                fields.forEach { (unit, field) ->
                    unit.hourlyRate = field.text.toString().toInt()
                    edit.putInt("unit_" + unit.id, unit.hourlyRate)
                }
                edit.apply()
                syncTvConfig(bumpVersion = true)
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun showBrandingStudioDialog() {
        val prefs = getSharedPreferences("branding_assets", MODE_PRIVATE)
        val panel = settingsPanel()
        val slots = listOf(
            "brandLogoBase64" to "EMBLEM / LOGO • Layar TV",
            "standbyMascotBase64" to "MASKOT • Layar Siap Dimainkan",
            "expiredMascotBase64" to "MASKOT • Layar Waktu Habis"
        )
        panel.addView(TextView(this).apply {
            text = "GAMBAR BRANDING"
            textSize = 11f; typeface = Typeface.DEFAULT_BOLD; setTextColor(ElvanoTheme.LimeGreen)
            setPadding(0, dp(4), 0, dp(8))
        })
        slots.forEach { (key, title) ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(10), dp(9), dp(10), dp(9))
                background = HudPanelDrawable(ElvanoTheme.BgSecondary, Color.rgb(48,73,100), ElvanoTheme.ElectricBlue, resources.displayMetrics.density)
            }
            val state = TextView(this).apply {
                text = title + if (prefs.getString(key, "").isNullOrBlank()) " • DEFAULT" else " • CUSTOM"
                textSize = 11f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE)
            }
            row.addView(state)
            val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            actions.addView(actionButton("PILIH / GANTI", ElvanoTheme.ElectricBlue) { pickBrandingImage(key) }, LinearLayout.LayoutParams(0, dp(38), 1f).apply { rightMargin = dp(4) })
            actions.addView(actionButton("RESET", Color.rgb(70,35,42)) {
                prefs.edit().remove(key).apply(); state.text = title + " • DEFAULT"; syncBrandingAssets()
            }, LinearLayout.LayoutParams(dp(82), dp(38)))
            row.addView(actions, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(7) })
            panel.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(7) })
        }
        panel.addView(TextView(this).apply {
            text = "TEKS PADA LAYAR TV"
            textSize = 11f; typeface = Typeface.DEFAULT_BOLD; setTextColor(ElvanoTheme.LimeGreen)
            setPadding(0, dp(12), 0, dp(6))
        })
        val expiredTitle = settingsField(panel, "Judul layar waktu habis", "WAKTU HABIS", prefs.getString("expiredTitle", "WAKTU HABIS") ?: "WAKTU HABIS")
        val expiredMessage = settingsField(panel, "Instruksi waktu habis", "Silakan ke kasir...", prefs.getString("expiredMessage", "Silakan ke kasir untuk pembayaran atau perpanjang sesi.") ?: "Silakan ke kasir untuk pembayaran atau perpanjang sesi.", multiline = true)
        val scroll = ScrollView(this).apply { isFillViewport = true; addView(panel) }
        val dialog = AlertDialog.Builder(this).setTitle("ELVANO • BRANDING STUDIO").setView(scroll).setPositiveButton("SIMPAN & TERAPKAN", null).setNegativeButton("TUTUP", null).create()
        dialog.setOnShowListener {
            styleDialog(dialog)
            dialog.getButton(-1).setOnClickListener {
                prefs.edit().putString("expiredTitle", expiredTitle.text.toString().ifBlank { "WAKTU HABIS" })
                    .putString("expiredMessage", expiredMessage.text.toString().ifBlank { "Silakan ke kasir untuk pembayaran atau perpanjang sesi." }).apply()
                val count = syncTvConfig(bumpVersion = true)
                dialog.dismiss()
                Toast.makeText(this, "Branding disimpan dan dikirim ke $count TV online", Toast.LENGTH_LONG).show()
            }
        }
        dialog.show()
    }

    private fun pickBrandingImage(key: String) {
        pendingBrandingKey = key
        startActivityForResult(Intent.createChooser(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), "Pilih gambar branding"), 7102)
    }

    private fun decodeBrandingBitmap(encoded: String?): Bitmap? {
        if (encoded.isNullOrBlank()) return null
        return try {
            val bytes = Base64.decode(encoded, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) { null }
    }

    private fun syncBrandingAssets(): Int {
        val assets = getSharedPreferences("branding_assets", MODE_PRIVATE)
        val customLogo = decodeBrandingBitmap(assets.getString("brandLogoBase64", ""))
        dashboardLogoView?.let { if (customLogo != null) it.setImageBitmap(customLogo) else it.setImageResource(R.drawable.elvano_logo_header) }
        return syncTvConfig(bumpVersion = true)
    }

    private fun startQrPairingScan() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), QR_CAMERA_REQUEST)
            return
        }
        IntentIntegrator(this).setDesiredBarcodeFormats(IntentIntegrator.QR_CODE)
            .setPrompt("Arahkan kamera ke QR TV Elvano").setBeepEnabled(false).setOrientationLocked(false).initiateScan()
    }

    private fun handlePairingQr(raw:String) {
        try {
            val uri=android.net.Uri.parse(raw.trim())
            val ip:String
            val port:Int
            val unitId:Int
            if(uri.scheme=="elvano"){
                ip=uri.getQueryParameter("ip").orEmpty()
                port=uri.getQueryParameter("port")?.toIntOrNull()?:8080
                unitId=uri.getQueryParameter("unit")?.toIntOrNull()?:1
            }else{
                val json=JSONObject(raw)
                ip=json.optString("ip")
                port=json.optInt("port",8080)
                unitId=json.optInt("unitId",1)
            }
            if(!android.util.Patterns.IP_ADDRESS.matcher(ip).matches() || port !in 1..65535 || unitId !in 1..6) throw IllegalArgumentException("QR berisi IP, port, atau nomor unit tidak valid")
            getSharedPreferences("tv_connections",MODE_PRIVATE).edit().putString("unit_"+unitId+"_ip",ip).putInt("unit_"+unitId+"_port",port).apply()
            tvConnections.connect(unitId,ip)
            Toast.makeText(this,"Pairing Unit "+unitId+" • "+ip+":"+port+" sedang dihubungkan",Toast.LENGTH_LONG).show()
        }catch(e:Exception){Toast.makeText(this,"QR pairing tidak valid: "+(e.message?: "format salah"),Toast.LENGTH_LONG).show()}
    }

    override fun onRequestPermissionsResult(requestCode:Int,permissions:Array<out String>,grantResults:IntArray){
        super.onRequestPermissionsResult(requestCode,permissions,grantResults)
        if(requestCode==QR_CAMERA_REQUEST && grantResults.firstOrNull()==PackageManager.PERMISSION_GRANTED) startQrPairingScan()
        else if(requestCode==QR_CAMERA_REQUEST) Toast.makeText(this,"Izin kamera diperlukan untuk scan QR",Toast.LENGTH_SHORT).show()
    }

    private fun showTvConnectionsDialog() {
        val prefs = getSharedPreferences("tv_connections", MODE_PRIVATE)
        val fields = linkedMapOf<Int, EditText>()
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
            setBackgroundColor(ElvanoTheme.BgPrimary)
        }
        units.forEach { unit ->
            val block = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = HudPanelDrawable(ElvanoTheme.BgSecondary, Color.rgb(43, 67, 94), ElvanoTheme.LimeGreen, resources.displayMetrics.density)
            }
            block.addView(TextView(this).apply {
                text = "UNIT ${unit.id} • ${unit.label}"
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(ElvanoTheme.LimeGreen)
            })
            val ip = EditText(this).apply {
                hint = "Contoh: 192.168.1.${100 + unit.id}"
                setSingleLine(true)
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                setText(prefs.getString("unit_${unit.id}_ip", ""))
                setTextColor(ElvanoTheme.TextPrimary)
                setHintTextColor(ElvanoTheme.TextMuted)
                background = HudPanelDrawable(Color.rgb(8, 14, 24), Color.rgb(39, 61, 86), ElvanoTheme.ElectricBlue, resources.displayMetrics.density)
                backgroundTintList = null
                setPadding(dp(10), dp(8), dp(10), dp(8))
                textSize = 13f
                isFocusable = true
                isFocusableInTouchMode = true
            }
            fields[unit.id] = ip
            block.addView(ip)
            panel.addView(block, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(7)
            })
        }
        val scroll = ScrollView(this).apply { addView(panel) }
        val dialog = AlertDialog.Builder(this)
            .setTitle("KONEKSI LANGSUNG KE TV")
            .setMessage("Admin mencari TV otomatis melalui jaringan lokal. IP manual tetap bisa diisi sebagai cadangan. Pastikan HP dan TV berada di Wi-Fi/LAN yang sama.")
            .setView(scroll)
            .setNegativeButton("BATAL", null)
            .setPositiveButton("SIMPAN & HUBUNGKAN", null)
            .create()
        dialog.setOnShowListener {
            styleDialog(dialog)
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val values = fields.mapValues { it.value.text.toString().trim() }
                val invalid = values.entries.firstOrNull { (_, ip) ->
                    ip.isNotBlank() && !android.util.Patterns.IP_ADDRESS.matcher(ip).matches()
                }
                if (invalid != null) {
                    fields[invalid.key]?.error = "Format IP tidak valid"
                    return@setOnClickListener
                }
                prefs.edit().apply {
                    values.forEach { (id, ip) -> putString("unit_${id}_ip", ip) }
                }.apply()
                values.forEach { (id, ip) ->
                    if (ip.isBlank()) {
                        tvConnections.disconnect(id)
                    } else {
                        tvConnections.connect(id, ip)
                    }
                }
                Toast.makeText(this, "Alamat TV disimpan. Menghubungkan perangkat…", Toast.LENGTH_LONG).show()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun buildUnitCard(unit: UnitState, compact: Boolean = false): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(if (compact) 6 else 10), dp(if (compact) 7 else 10), dp(if (compact) 6 else 10), dp(if (compact) 7 else 10))
            background = HudPanelDrawable(Color.rgb(14, 25, 41), Color.rgb(48, 73, 100), if (unit.isRunning) ElvanoTheme.LimeGreen else ElvanoTheme.ElectricBlueGlow, resources.displayMetrics.density)
            clipToPadding = false
            clipChildren = false
            elevation = dp(2).toFloat()
        }
        val title = TextView(this).apply {
            text = "U${unit.id} • ${unit.label}"
            textSize = if (compact) 13f else 16f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setTextColor(ElvanoTheme.TextPrimary)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            includeFontPadding = false
        }
        val syncStatus = TextView(this).apply {
            textSize = 9f
            gravity = Gravity.CENTER
            setTextColor(ElvanoTheme.TextMuted)
            includeFontPadding = false
            maxLines = 1
        }
        val status = TextView(this).apply {
            textSize = 11f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            gravity = Gravity.CENTER
            maxLines = 1
            includeFontPadding = false
            setPadding(dp(7), dp(3), dp(7), dp(3))
            textSize = 10f
        }
        val timer = TextView(this).apply {
            text = "00:00:00"
            textSize = if (compact) 20f else 26f
            typeface = Typeface.create("monospace", Typeface.BOLD)
            if (android.os.Build.VERSION.SDK_INT >= 21) fontFeatureSettings = "tnum"
            setTextColor(ElvanoTheme.TextPrimary)
            gravity = Gravity.CENTER
            includeFontPadding = false
            maxLines = 1
            setPadding(0, dp(5), 0, dp(5))
        }
        val cost = TextView(this).apply {
            textSize = if (compact) 10f else 11f
            gravity = Gravity.CENTER
            setTextColor(ElvanoTheme.LimeGreen)
            includeFontPadding = false
            maxLines = 1
            typeface = Typeface.create("monospace", Typeface.BOLD)
        }
        val progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            progress = 0
            progressTintList = android.content.res.ColorStateList.valueOf(ElvanoTheme.LimeGreen)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Color.rgb(45, 56, 72))
        }
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val control = actionButton(if (unit.isRunning) "+ Waktu" else "+ MULAI", ElvanoTheme.ElectricBlue) {
            when {
                unit.isRunning && unit.mode == "OPEN" -> showSessionActions(unit)
                unit.isRunning -> addTime(unit, 900L)
                !unit.isOnline -> showUnitConnectionOptions(unit)
                unit.hasExpired -> {
                    unit.hasExpired = false
                    unit.lastPrice = 0L
                    persistSessions()
                    updateUnitUI(unit)
                }
                else -> showStartDialog(unit)
            }
        }.apply {
            textSize = if (compact) 9f else 12f
            minHeight = dp(if (compact) 38 else 44); minimumHeight = dp(if (compact) 38 else 44)
            setPadding(dp(5), 0, dp(5), 0)
        }
        val reduce = actionButton("- Waktu", ElvanoTheme.FoxOrange) {
            if (unit.isRunning && unit.mode != "OPEN") showReduceTimeDialog(unit)
        }.apply {
            textSize = if (compact) 8f else 10f
            minHeight = dp(if (compact) 38 else 44); minimumHeight = dp(if (compact) 38 else 44)
            setPadding(dp(2), 0, dp(2), 0)
        }
        val more = actionButton("⋯", ElvanoTheme.BgAlternative) {
            when {
                unit.isRunning && unit.mode != "OPEN" -> showSessionActions(unit)
                !unit.isRunning -> showUnitOptions(unit)
                // OPEN billing uses Kelola Sesi as its only primary action; no duplicate sheet.
            }
        }.apply {
            textSize = 13f
            minHeight = dp(if (compact) 38 else 44); minimumHeight = dp(if (compact) 38 else 44)
            setPadding(dp(4), 0, dp(4), 0)
            isFocusable = false
            isFocusableInTouchMode = false
            background = rounded(ElvanoTheme.BgAlternative, 10, ElvanoTheme.Border)
            backgroundTintList = null
        }
        actions.addView(control, LinearLayout.LayoutParams(0, dp(if (compact) 38 else 46), 1f).apply { rightMargin = dp(3) })
        actions.addView(reduce, LinearLayout.LayoutParams(0, dp(if (compact) 38 else 46), 0.82f).apply { rightMargin = dp(3) })
        actions.addView(more, LinearLayout.LayoutParams(0, dp(if (compact) 38 else 46), 0.32f))
        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(title, LinearLayout.LayoutParams(0, dp(if (compact) 24 else 28), 1f))
            addView(status, LinearLayout.LayoutParams(-2, dp(if (compact) 21 else 23)).apply { leftMargin = dp(4) })
        }
        card.addView(heading, LinearLayout.LayoutParams(-1, dp(if (compact) 25 else 29)))
        card.addView(syncStatus, LinearLayout.LayoutParams(-1, dp(if (compact) 12 else 16)))
        timer.background = rounded(Color.rgb(8, 13, 22), 999, Color.rgb(43, 60, 78))
        card.addView(timer, LinearLayout.LayoutParams(-1, 0, 1f).apply {
            topMargin = dp(if (compact) 3 else 5)
            bottomMargin = dp(2)
        })
        card.addView(progress, LinearLayout.LayoutParams(-1, dp(3)).apply {
            leftMargin = dp(8); rightMargin = dp(8); bottomMargin = dp(3)
        })
        card.addView(cost, LinearLayout.LayoutParams(-1, dp(if (compact) 18 else 20)))
        card.addView(actions, LinearLayout.LayoutParams(-1, dp(if (compact) 38 else 46)).apply { topMargin = dp(if (compact) 4 else 8) })
        val hdmiControl = actionButton("PINDAH HDMI", ElvanoTheme.BgAlternative) {
            if (!unit.isOnline) {
                Toast.makeText(this@MainActivity, "TV Unit " + unit.id + " offline", Toast.LENGTH_SHORT).show()
            } else {
                val sent = tvConnections.sendHdmiSwitch(unit.id)
                Toast.makeText(this@MainActivity,
                    if (sent) "Perintah HDMI dikirim ke Unit " + unit.id else "Gagal mengirim perintah HDMI",
                    Toast.LENGTH_SHORT).show()
            }
        }.apply {
            textSize = 11f
            minHeight = dp(34); minimumHeight = dp(34)
            setPadding(dp(4), 0, dp(4), 0)
            isFocusable = false
            isFocusableInTouchMode = false
            background = rounded(ElvanoTheme.BgAlternative, 10, ElvanoTheme.Border)
            backgroundTintList = null
        }
        // HDMI switching is intentionally available only from the unit's options sheet.
        hdmiControl.visibility = View.GONE
        unitViews[unit.id] = UnitCardViews(title, status, timer, card, control, syncStatus, cost, reduce, more, hdmiControl, progress)
        updateUnitUI(unit)
        return card
    }

    private fun metricCard(label: String, value: String, tagName: String, accent: Int): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Color.rgb(17, 28, 45), 15)
            setPadding(dp(13), dp(12), dp(13), dp(12))
        }
        card.addView(TextView(this).apply {
            text = label
            textSize = 9f
            letterSpacing = 0.04f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(148, 163, 184))
        })
        card.addView(TextView(this).apply {
            text = value
            tag = tagName
            textSize = 17f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setTextColor(accent)
            setPadding(0, dp(5), 0, 0)
        })
        return card
    }

    private fun sectionTitle(value: String): TextView = TextView(this).apply {
        text = value
        textSize = 11f
        letterSpacing = 0.08f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Color.rgb(148, 163, 184))
        setPadding(0, dp(2), 0, dp(6))
    }

    private fun statusPill(label: String, textColor: Int, backgroundColor: Int): TextView =
        TextView(this).apply {
            text = label
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(textColor)
            background = rounded(backgroundColor, 30)
            setPadding(dp(9), dp(6), dp(9), dp(6))
        }

    private fun actionButton(label: String, color: Int, action: () -> Unit): Button =
        Button(this).apply {
            text = label
            textSize = 13f
            isAllCaps = false
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            background = brandedButtonBackground(color)
            backgroundTintList = null
            gravity = Gravity.CENTER
            maxLines = 1
            minHeight = dp(40)
            minimumHeight = dp(40)
            setPadding(dp(4), 0, dp(4), 0)
            stateListAnimator = null
            isFocusable = true
            isFocusableInTouchMode = true
            setOnClickListener { action() }
        }

    private fun brandedButtonBackground(baseColor: Int): android.graphics.drawable.StateListDrawable {
        fun shape(fill: Int, stroke: Int, width: Int = 1) =
            rounded(fill, 10).apply { setStroke(dp(width), stroke) }
        return android.graphics.drawable.StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), shape(Color.rgb(7, 22, 42), ElvanoTheme.LimeGreen, 2))
            addState(intArrayOf(android.R.attr.state_focused), shape(Color.rgb(12, 38, 65), ElvanoTheme.ElectricBlueGlow, 2))
            addState(intArrayOf(android.R.attr.state_hovered), shape(Color.rgb(17, 43, 69), ElvanoTheme.ElectricBlueGlow, 2))
            addState(intArrayOf(-android.R.attr.state_enabled), shape(Color.rgb(30, 41, 59), ElvanoTheme.TextMuted))
            addState(intArrayOf(), shape(baseColor, ElvanoTheme.BgAlternative))
        }
    }

    private fun rounded(color: Int, radiusDp: Int, strokeColor: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
            if (strokeColor != null) setStroke(dp(1), strokeColor)
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun activeUnitCountText(): String = "${units.count { it.isRunning }} / ${units.size}"
    /** Stable per-installation token shared with paired TV clients over the legacy LAN socket. */
    private fun getHostAuthToken(): String {
        val prefs = getSharedPreferences("admin", MODE_PRIVATE)
        val existing = prefs.getString("tv_host_auth_token", null)
        if (!existing.isNullOrBlank()) return existing
        val generated = java.util.UUID.randomUUID().toString().replace("-", "") +
            java.util.UUID.randomUUID().toString().replace("-", "")
        prefs.edit().putString("tv_host_auth_token", generated).apply()
        return generated
    }


    /** Connect directly to each TV host; this phone no longer listens as a server. */
    private fun startTvConnections() {
        val prefs = getSharedPreferences("tv_connections", MODE_PRIVATE)
        tvConnections = TvDirectConnectionManager(
            this,
            getHostAuthToken(),
            { unitId, online ->
                runOnUiThread {
                    val unit = units.firstOrNull { it.id == unitId } ?: return@runOnUiThread
                    unit.isOnline = online
                    unit.configSynced = false
                    updateUnitUI(unit)
                    if (online) sendOverlayStyleToUnit(unitId)
                }
            },
            { unitId, payload ->
                runOnUiThread { applyTvSessionSync(unitId, payload); flushPendingReduceTime(unitId) }
            },
            { unitId, ip ->
                prefs.edit().putString("unit_${unitId}_ip", ip).apply()
                runOnUiThread { Toast.makeText(this, "TV Unit $unitId ditemukan • $ip", Toast.LENGTH_SHORT).show() }
            },
            { unitId, ack ->
                runOnUiThread {
                    val unit = units.firstOrNull { it.id == unitId } ?: return@runOnUiThread
                    unit.configVersion = ack.optInt("configVersion", 0)
                    unit.configSynced = ack.optString("status") == "APPLIED"
                    updateUnitUI(unit)
                }
            },
            { unitId, info ->
                runOnUiThread {
                    val unit = units.firstOrNull { it.id == unitId } ?: return@runOnUiThread
                    val console = info.optString("consoleType", "").trim()
                    if (console in listOf("PS3", "PS4", "Steam Deck")) unit.label = console
                    unit.configVersion = info.optInt("configVersion", 0)
                    val localVersionPrefs = getSharedPreferences("tv_config_sync", MODE_PRIVATE)
                    val localVersion = localVersionPrefs.getInt("version", 0)
                    if (unit.configVersion > localVersion) {
                        localVersionPrefs.edit().putInt("version", unit.configVersion).apply()
                    }
                    updateUnitUI(unit)
                }
            },
            { unitId, payload ->
                runOnUiThread {
                    val status = payload.optString("status")
                    val method = payload.optString("methodUsed", "UNKNOWN")
                    val detail = when (status) {
                        "OK" -> "intent diterima OS • metode " + method + " • " + payload.optString("message")
                        "UNSUPPORTED" -> "tidak didukung • " + payload.optString("message")
                        "FAILED" -> "GAGAL • " + payload.optString("message")
                        else -> "HDMI " + status + " • " + payload.optString("message")
                    }
                    val exception = payload.optString("exception")
                    val diagnostic = if (exception.isBlank()) detail else detail + "\n" + exception.take(500)
                    Toast.makeText(this, "Unit " + unitId + " • " + diagnostic, Toast.LENGTH_LONG).show()
                }
            },
            { unitId, ack ->
                runOnUiThread {
                    val command = ack.optString("command")
                    val status = ack.optString("status")
                    val unit = units.firstOrNull { it.id == unitId } ?: return@runOnUiThread
                    android.util.Log.i("ElvanoAdmin", "TV ACK unit=$unitId command=$command status=$status requestId=${ack.optString("requestId")}")
                    if (command == "REDUCE_TIME") {
                        val pendingPrefs = getSharedPreferences("pending_reduce_time", MODE_PRIVATE)
                        val pendingRaw = pendingPrefs.getString("unit_${unitId}", null)
                        if (status in setOf("SAVED", "DUPLICATE_REQUEST", "TIME_UP")) {
                            try { pendingRaw?.let { recordReduceTimeAudit(unit, JSONObject(it)) } } catch (_: Exception) { }
                            pendingPrefs.edit().remove("unit_${unitId}").apply()
                            pendingReduceUnits.remove(unitId)
                            tvConnections.requestSync(unitId)
                        } else if (status != "TIMEOUT") {
                            pendingPrefs.edit().remove("unit_${unitId}").apply()
                            pendingReduceUnits.remove(unitId)
                        }
                    }
                    val commandSucceeded = status == "SAVED" || (command == "REDUCE_TIME" && status in setOf("DUPLICATE_REQUEST", "TIME_UP"))
                    if (commandSucceeded) {
                        if (command == "STOP") {
                            pendingStopReasons.remove(unitId)?.let { reason -> completeSessionStop(unit, reason) }
                        }
                        if (command == "START") pendingStartUnits.remove(unitId)
                        tvConnections.requestSync(unitId)
                        Toast.makeText(this, "Unit $unitId • $command dikonfirmasi TV", Toast.LENGTH_SHORT).show()
                    } else {
                        if (command == "STOP") pendingStopReasons.remove(unitId)
                        if (command == "REDUCE_TIME") tvConnections.requestSync(unitId)
                        if (command == "START") {
                            pendingStartUnits.remove(unitId)
                            // Roll back the optimistic HP timer if the TV rejected or timed out.
                            unit.isRunning = false
                            unit.isPaused = false
                            unit.hasExpired = false
                            unit.customerName = ""
                            unit.mode = "PAKET"
                            unit.startTimeMillis = 0L
                            unit.accumulatedPausedMillis = 0L
                            unit.pausedAtMillis = 0L
                            unit.billedSec = 0L
                            unit.remainingSec = 0L
                            unit.endAtMillis = 0L
                            updateUnitUI(unit)
                        }
                        Toast.makeText(this, ack.optString("message").ifBlank {
                            "TV belum mengonfirmasi perintah $command"
                        }, Toast.LENGTH_LONG).show()
                    }
                }
            }
        )
        // Saved IPs are a fallback while NSD is discovering the TV hosts.
        units.forEach { unit ->
            val ip = prefs.getString("unit_${unit.id}_ip", "").orEmpty()
            if (ip.isNotBlank()) tvConnections.connect(unit.id, ip)
        }
        tvConnections.startDiscovery()
    }

    /**
     * The TV's Room database is the source of truth for its live session.
     * On reconnect, replace the cashier's cached timer with the persisted TV state.
     */
    private fun snapshotStateFromPayload(unitId: Int, payload: JSONObject): SnapshotState? {
        val session = payload.optJSONObject("session") ?: return null
        val rawSessionId = payload.optString("sessionId").takeIf { it.isNotBlank() && it != "null" }
            ?: session.optString("sessionId").takeIf { it.isNotBlank() && it != "null" }
            ?: return null
        val unitValue = payload.optString("unitId", "U$unitId").let {
            if (it.startsWith("U")) it else "U$it"
        }
        val mode = payload.optString("mode", session.optString("mode", "PAKET"))
        val status = payload.optString("status").ifBlank {
            when (session.optString("status", "IDLE")) {
                "RUNNING" -> "ACTIVE"
                "EXPIRED" -> "TIME_UP"
                "IDLE" -> "COMPLETED"
                else -> session.optString("status", "IDLE")
            }
        }
        val end = if (payload.has("endTimeMillis") && !payload.isNull("endTimeMillis")) {
            payload.optLong("endTimeMillis")
        } else {
            session.optLong("endAtEpoch", 0L).takeIf { it > 0L }
        }
        return SnapshotState(
            sessionId = rawSessionId,
            unitId = unitValue,
            mode = mode,
            status = status,
            startTimeMillis = payload.optLong("startTimeMillis", session.optLong("startedAtEpoch", 0L)),
            endTimeMillis = end,
            version = payload.optLong("version", session.optLong("revision", -1L)),
            updatedAtMillis = payload.optLong("updatedAtMillis", session.optLong("updatedAtEpoch", 0L)),
            tvNowMillis = payload.optLong("tvNowMillis", payload.optLong("serverTimeEpoch", 0L)),
            remainingMillis = payload.optLong("remainingMillis", session.optLong("remainingMs", 0L)),
            accumulatedPausedMillis = payload.optLong("accumulatedPausedMillis", session.optLong("accumulatedPausedMillis", 0L)),
            pausedAtMillis = payload.optLong("pausedAtMillis", session.optLong("pausedAtEpoch", 0L)).takeIf { it > 0L },
            customerName = payload.optString("customerName", session.optString("customerName", ""))
        )
    }

    private fun readSavedSnapshotState(unitId: Int, prefs: android.content.SharedPreferences): SnapshotState? {
        val id = prefs.getString("unit_${unitId}_session_id", "").orEmpty()
        if (id.isBlank()) return null
        val end = prefs.getLong("unit_${unitId}_end", -1L).takeIf { it >= 0L }
        return SnapshotState(
            sessionId = id,
            unitId = "U$unitId",
            mode = prefs.getString("unit_${unitId}_mode", "PAKET").orEmpty(),
            status = prefs.getString("unit_${unitId}_status", "IDLE").orEmpty(),
            startTimeMillis = prefs.getLong("unit_${unitId}_start", 0L),
            endTimeMillis = end,
            version = prefs.getLong("unit_${unitId}_version", -1L),
            updatedAtMillis = prefs.getLong("unit_${unitId}_updated_at", 0L),
            tvNowMillis = prefs.getLong("unit_${unitId}_tv_now", 0L),
            remainingMillis = prefs.getLong("unit_${unitId}_remaining", 0L),
            accumulatedPausedMillis = prefs.getLong("unit_${unitId}_paused_total", 0L),
            pausedAtMillis = prefs.getLong("unit_${unitId}_paused_at", 0L).takeIf { it > 0L },
            customerName = prefs.getString("unit_${unitId}_customer", "").orEmpty()
        )
    }

    private fun persistAcceptedSnapshot(state: SnapshotState, prefs: android.content.SharedPreferences) {
        val id = state.unitId.removePrefix("U").toIntOrNull() ?: return
        prefs.edit()
            .putString("unit_${id}_session_id", state.sessionId)
            .putString("unit_${id}_mode", state.mode)
            .putString("unit_${id}_status", state.status)
            .putLong("unit_${id}_start", state.startTimeMillis)
            .putLong("unit_${id}_end", state.endTimeMillis ?: -1L)
            .putLong("unit_${id}_version", state.version)
            .putLong("unit_${id}_updated_at", state.updatedAtMillis)
            .putLong("unit_${id}_tv_now", state.tvNowMillis)
            .putLong("unit_${id}_remaining", state.remainingMillis)
            .putLong("unit_${id}_paused_total", state.accumulatedPausedMillis)
            .putLong("unit_${id}_paused_at", state.pausedAtMillis ?: 0L)
            .putString("unit_${id}_customer", state.customerName)
            .apply()
    }

    private fun rememberTerminalTombstone(sessionId: String, status: String) {
        if (sessionId.isBlank()) return
        val prefs = getSharedPreferences("tv_snapshot_sync", MODE_PRIVATE)
        val tombstones = (prefs.getStringSet("terminal_tombstones", emptySet()) ?: emptySet()).toMutableSet()
        tombstones.add(sessionId)
        prefs.edit().putStringSet("terminal_tombstones", tombstones).apply()
        android.util.Log.i("ElvanoSnapshotGuard", "Tombstone saved session=$sessionId status=$status")
    }

    private fun applyTvSessionSync(unitId: Int, payload: JSONObject) {
        val unit = units.firstOrNull { it.id == unitId } ?: return
        val snapshotEvent = payload.optString("action") in setOf("ACTIVE_SESSION_SNAPSHOT", "SESSION_SYNC")
        var clampIncomingSessionToTimeUp = false
        var acceptedTerminalSessionId: String? = null
        var acceptedTerminalStatus = ""
        if (snapshotEvent) {
            val syncPrefs = getSharedPreferences("tv_snapshot_sync", MODE_PRIVATE)
            val incoming = snapshotStateFromPayload(unitId, payload) ?: return
            val current = readSavedSnapshotState(unitId, syncPrefs) ?: unit.takeIf {
                it.isRunning && it.sessionId.isNotBlank() && it.startTimeMillis > 0L
            }?.let {
                SnapshotState(
                    sessionId = it.sessionId,
                    unitId = "U$unitId",
                    mode = it.mode,
                    status = if (it.isPaused) "PAUSED" else "ACTIVE",
                    startTimeMillis = it.startTimeMillis,
                    endTimeMillis = it.endAtMillis.takeIf { end -> it.mode != "OPEN" && end > 0L },
                    version = syncPrefs.getLong("unit_${unitId}_version", 0L).coerceAtLeast(0L),
                    tvNowMillis = incoming.tvNowMillis,
                    remainingMillis = it.remainingSec.coerceAtLeast(0L) * 1000L,
                    accumulatedPausedMillis = it.accumulatedPausedMillis,
                    pausedAtMillis = it.pausedAtMillis.takeIf { paused -> paused > 0L },
                    customerName = it.customerName
                )
            }
            // A locally running HP session is an explicit unit claim. A terminal packet
            // for another session must never clear or finalize that newer local session.
            if (unit.isRunning && unit.sessionId.isNotBlank() && unit.sessionId != incoming.sessionId) {
                android.util.Log.w("ElvanoSnapshotGuard", "reject mismatched session for running unit=$unitId")
                return
            }
            val tombstones = syncPrefs.getStringSet("terminal_tombstones", emptySet()) ?: emptySet()
            val decision = SnapshotGuard.evaluate(
                incoming, current, tombstones, trustedNowMillis = System.currentTimeMillis()
            )
            android.util.Log.i(
                "ElvanoSnapshotGuard",
                "unit=$unitId session=${incoming.sessionId} version=${incoming.version} decision=$decision"
            )
            when (decision) {
                SnapshotDecision.ACCEPT_NOOP_DUPLICATE -> return
                SnapshotDecision.ACCEPT -> persistAcceptedSnapshot(incoming, syncPrefs)
                SnapshotDecision.CLAMP_TO_TIME_UP -> {
                    persistAcceptedSnapshot(incoming, syncPrefs)
                    clampIncomingSessionToTimeUp = true
                }
                SnapshotDecision.QUARANTINE_EXPIRED_ORPHAN,
                SnapshotDecision.REJECT_TERMINAL_TOMBSTONE,
                SnapshotDecision.REJECT_STALE_VERSION,
                SnapshotDecision.REJECT_TIE_LOST,
                SnapshotDecision.REJECT_UNIT_SUPERSEDED,
                SnapshotDecision.REJECT_INVALID_PAYLOAD -> return
            }
            unit.version = incoming.version
            if (incoming.status.uppercase() in setOf("COMPLETED", "CANCELLED", "TRANSFERRED")) {
                acceptedTerminalSessionId = incoming.sessionId
                acceptedTerminalStatus = incoming.status.uppercase()
            }
        }
        var session = payload.optJSONObject("session")
        if (snapshotEvent && session != null) {
            val tvNow = payload.optLong("tvNowMillis", payload.optLong("serverTimeEpoch", 0L))
            if (tvNow > 0L) {
                val offset = System.currentTimeMillis() - tvNow
                session = JSONObject(session.toString()).apply {
                    put("startedAtEpoch", optLong("startedAtEpoch", 0L) + offset)
                    if (optLong("endAtEpoch", 0L) > 0L) put("endAtEpoch", optLong("endAtEpoch") + offset)
                    if (optLong("pausedAtEpoch", 0L) > 0L) put("pausedAtEpoch", optLong("pausedAtEpoch") + offset)
                }
            }
            if (clampIncomingSessionToTimeUp) {
                session = JSONObject(session.toString()).put("status", "EXPIRED").put("remainingMs", 0L)
            }
        }
        if (session == null) {
            unit.isRunning = false
            unit.isPaused = false
            unit.hasExpired = false
            unit.customerName = ""
            unit.sessionId = ""
            unit.remainingSec = 0L
            unit.billedSec = 0L
            unit.endAtMillis = 0L
            unit.mode = "PAKET"; unit.startTimeMillis = 0L; unit.accumulatedPausedMillis = 0L; unit.pausedAtMillis = 0L
        unit.version = 0L; unit.totalReducedMillis = 0L; unit.costAdjustment = 0L; unit.reductionAudit = ""
        } else {
            val status = session.optString("status", "IDLE")
            val remainingMs = session.optLong("remainingMs", 0L).coerceAtLeast(0L)
            unit.customerName = session.optString("customerName", "")
            val snapshotSessionId = session.optString("sessionId")
            if (snapshotSessionId.isNotBlank()) unit.sessionId = snapshotSessionId
            if (unit.sessionId.isBlank()) {
                unit.sessionId = "tv-${unitId}-${session.optLong("startedAtEpoch")}-${session.optLong("totalDurationMs")}"
            }
            unit.mode = if (session.optString("mode", "PAKET").equals("OPEN", true)) "OPEN" else "PAKET"
            unit.startTimeMillis = session.optLong("startedAtEpoch", 0L)
            unit.accumulatedPausedMillis = session.optLong("accumulatedPausedMillis", 0L)
            unit.pausedAtMillis = session.optLong("pausedAtEpoch", 0L)
            val elapsedSec = (session.optLong("elapsedMs", 0L).coerceAtLeast(0L) / 1000L)
            unit.billedSec = if (unit.mode == "OPEN") elapsedSec else (session.optLong("totalDurationMs", 0L) / 1000L).coerceAtLeast(0L)
            unit.remainingSec = if (unit.mode == "OPEN") elapsedSec else ceil(remainingMs / 1000.0).toLong()
            when (status) {
                "RUNNING" -> {
                    unit.isRunning = true
                    unit.isPaused = false
                    unit.hasExpired = false
                    unit.endAtMillis = session.optLong("endAtEpoch", System.currentTimeMillis())
                }
                "PAUSED" -> {
                    unit.isRunning = true
                    unit.isPaused = true
                    unit.hasExpired = false
                    unit.endAtMillis = System.currentTimeMillis() + remainingMs
                }
                "EXPIRED" -> {
                    // Finalize an expired TV session once if the cashier missed the expiry event.
                    if (!unit.hasExpired) {
                        unit.isRunning = true
                        unit.isPaused = false
                        unit.remainingSec = 0L
                        unit.endAtMillis = System.currentTimeMillis()
                        finishSession(unit, "Waktu habis")
                        return
                    }
                    tvConnections.sendAction(unitId, "STOP")
                    unit.isRunning = false
                    unit.isPaused = false
                    unit.mode = "PAKET"
                    unit.hasExpired = true
                    unit.remainingSec = 0L
                    unit.endAtMillis = 0L
                }
                else -> {
                    val terminalId = acceptedTerminalSessionId
                    if (terminalId != null) {
                        if (unit.isRunning && unit.sessionId != terminalId) return
                        if (unit.isRunning && unit.sessionId == terminalId) {
                            val reason = pendingStopReasons.remove(unitId) ?: when (acceptedTerminalStatus) {
                                "CANCELLED" -> "Sesi dibatalkan"
                                "TRANSFERRED" -> "Sesi dipindahkan"
                                else -> "Sesi selesai"
                            }
                            completeSessionStop(unit, reason)
                            return
                        }
                        rememberTerminalTombstone(terminalId, acceptedTerminalStatus)
                    }
                    unit.isRunning = false
                    unit.isPaused = false
                    unit.hasExpired = false
                    unit.remainingSec = 0L
                    unit.endAtMillis = 0L
                }
            }
        }
        persistSessions()
        updateUnitUI(unit)
    }

    private fun startTicker() {
        handler.post(object : Runnable {
            override fun run() {
                val now = System.currentTimeMillis()
                units.forEach { unit ->
                    if (unit.isRunning) {
                        if (unit.mode == "OPEN") {
                            val stopAt = if (unit.isPaused && unit.pausedAtMillis > 0L) unit.pausedAtMillis else now
                            unit.billedSec = ((stopAt - unit.startTimeMillis - unit.accumulatedPausedMillis).coerceAtLeast(0L) / 1000L)
                            unit.remainingSec = unit.billedSec
                        } else if (!unit.isPaused) {
                            unit.remainingSec = ceil(((unit.endAtMillis - now).coerceAtLeast(0L)) / 1000.0).toLong()
                            if (unit.remainingSec == 0L) finishSession(unit, "Waktu habis")
                        }
                        updateUnitUI(unit)
                    }
                    sessionDialogTimerViews[unit.id]?.text = if (unit.mode == "OPEN") {
                        "Durasi berjalan: ${unit.billedSec / 60L} menit"
                    } else {
                        "Sisa: " + String.format(Locale.US, "%02d:%02d:%02d",
                            unit.remainingSec / 3600L, (unit.remainingSec % 3600L) / 60L, unit.remainingSec % 60L)
                    }
                }
                findViewById<View>(android.R.id.content)
                    ?.findViewWithTag<TextView>("income_summary")
                    ?.text = rupiah(db.todayIncome())
                findViewById<View>(android.R.id.content)
                    ?.findViewWithTag<TextView>("active_summary")
                    ?.text = activeUnitCountText()
                findViewById<View>(android.R.id.content)
                    ?.findViewWithTag<TextView>("income_today")
                    ?.text = "PENDAPATAN HARI INI\\n" + rupiah(db.todayIncome())
                handler.postDelayed(this, 1000L)
            }
        })
    }

    private fun showUnitConnectionOptions(unit: UnitState) {
        val key = "connect-${unit.id}"
        if (!openUnitDialogs.add(key)) return
        val savedIp = getSharedPreferences("tv_connections", MODE_PRIVATE)
            .getString("unit_${unit.id}_ip", "").orEmpty()
        val choices = mutableListOf("Scan QR Pairing", "Input IP Manual")
        if (savedIp.isNotBlank()) choices.add("Coba Sambungkan Ulang • $savedIp")
        val dialog = AlertDialog.Builder(this)
            .setTitle("HUBUNGKAN TV • U${unit.id}")
            .setItems(choices.toTypedArray()) { d, which ->
                d.dismiss()
                when (choices[which]) {
                    "Scan QR Pairing" -> startQrPairingScan()
                    "Input IP Manual" -> showManualIpDialog(unit)
                    else -> {
                        tvConnections.connect(unit.id, savedIp)
                        Toast.makeText(this, "Mencoba menghubungkan U${unit.id}…", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("BATAL", null)
            .create()
        dialog.setOnDismissListener { openUnitDialogs.remove(key) }
        dialog.setOnShowListener { styleDialog(dialog) }
        dialog.show()
    }

    private fun showManualIpDialog(unit: UnitState) {
        val dialogKey = "manual-ip-${unit.id}"
        if (!openUnitDialogs.add(dialogKey)) return
        val prefs = getSharedPreferences("tv_connections", MODE_PRIVATE)
        val field = EditText(this).apply {
            hint = "Contoh: 192.168.1.101"
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setText(prefs.getString("unit_${unit.id}_ip", ""))
            setTextColor(ElvanoTheme.TextPrimary)
            setHintTextColor(ElvanoTheme.TextMuted)
            background = rounded(ElvanoTheme.BgAlternative, 10, ElvanoTheme.Border)
            backgroundTintList = null
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("IP TV • U${unit.id}")
            .setMessage("Masukkan alamat IP TV pada jaringan Wi-Fi/LAN yang sama.")
            .setView(field)
            .setNegativeButton("BATAL", null)
            .setPositiveButton("SIMPAN & HUBUNGKAN", null)
            .create()
        dialog.setOnDismissListener { openUnitDialogs.remove(dialogKey); sessionDialogTimerViews.remove(unit.id) }
        dialog.setOnShowListener {
            styleDialog(dialog)
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val ip = field.text.toString().trim()
                if (!android.util.Patterns.IP_ADDRESS.matcher(ip).matches()) {
                    field.error = "Format IP tidak valid"
                    return@setOnClickListener
                }
                prefs.edit().putString("unit_${unit.id}_ip", ip)
                    .putInt("unit_${unit.id}_port", 8080).apply()
                tvConnections.connect(unit.id, ip)
                dialog.dismiss()
                Toast.makeText(this, "Menghubungkan U${unit.id} ke $ip…", Toast.LENGTH_SHORT).show()
            }
        }
        dialog.show()
    }

    private fun showUnitOptions(unit: UnitState) {
        if (unit.isRunning) return
        val key = "options-${unit.id}"
        if (!openUnitDialogs.add(key)) return
        val choices = if (!unit.isOnline) {
            mutableListOf("Scan QR Pairing", "Input IP Manual").apply {
                val ip = getSharedPreferences("tv_connections", MODE_PRIVATE)
                    .getString("unit_${unit.id}_ip", "").orEmpty()
                if (ip.isNotBlank()) add("Coba Sambungkan Ulang")
            }
        } else {
            mutableListOf(
                "Konfigurasi Perangkat TV",
                "Pindah HDMI",
                "Kirim Pesan ke TV",
                "Sinkronkan Pengaturan / Refresh Koneksi",
                "Pairing Ulang • Scan QR",
                "Atur IP Manual",
                "Putuskan Koneksi"
            )
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("OPSI UNIT • U${unit.id}")
            .setItems(choices.toTypedArray()) { d, which ->
                val selected = choices[which]
                d.dismiss()
                when (selected) {
                    "Konfigurasi Perangkat TV" -> {
                        val sent = tvConnections.sendAction(unit.id, "OPEN_DEVICE_CONFIG")
                        Toast.makeText(
                            this,
                            if (sent) "Membuka konfigurasi TV Unit " + unit.id + "…" else "Gagal mengirim perintah ke TV Unit " + unit.id,
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    "Pindah HDMI" -> {
                        if (!tvConnections.isUnitOnline(unit.id)) Toast.makeText(this, "TV Unit ${unit.id} offline", Toast.LENGTH_SHORT).show()
                        else {
                            val sent = tvConnections.sendHdmiSwitch(unit.id)
                            Toast.makeText(this, if (sent) "Perintah HDMI dikirim ke Unit ${unit.id}" else "Gagal mengirim perintah HDMI", Toast.LENGTH_SHORT).show()
                        }
                    }
                    "Kirim Pesan ke TV" -> showTvMessageDialog(unit)
                    "Sinkronkan Pengaturan / Refresh Koneksi" -> {
                        tvConnections.requestSync(unit.id)
                        syncTvConfig(unit.id, bumpVersion = true)
                        Toast.makeText(this, "Sinkronisasi U${unit.id} dikirim", Toast.LENGTH_SHORT).show()
                    }
                    "Pairing Ulang • Scan QR", "Scan QR Pairing" -> startQrPairingScan()
                    "Atur IP Manual", "Input IP Manual" -> showManualIpDialog(unit)
                    "Putuskan Koneksi" -> {
                        tvConnections.disconnect(unit.id)
                        Toast.makeText(this, "Koneksi U${unit.id} diputus", Toast.LENGTH_SHORT).show()
                    }
                    "Coba Sambungkan Ulang" -> {
                        val ip = getSharedPreferences("tv_connections", MODE_PRIVATE)
                            .getString("unit_${unit.id}_ip", "").orEmpty()
                        if (ip.isNotBlank()) tvConnections.connect(unit.id, ip)
                        else showManualIpDialog(unit)
                    }
                }
            }
            .setNegativeButton("TUTUP", null)
            .create()
        dialog.setOnDismissListener { openUnitDialogs.remove(key) }
        dialog.setOnShowListener { styleDialog(dialog) }
        dialog.show()
    }

    private fun showStartDialog(unit: UnitState) {
        if (unit.isRunning) {
            Toast.makeText(this, "Unit sedang digunakan", Toast.LENGTH_SHORT).show()
            return
        }
        val dialogKey = "start-${unit.id}"
        if (!openUnitDialogs.add(dialogKey)) return
        val sheet = android.app.Dialog(this)
        sheet.setOnDismissListener { openUnitDialogs.remove(dialogKey) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(20))
            background = rounded(ElvanoTheme.BgSecondary, 20, ElvanoTheme.Border)
        }
        root.addView(TextView(this).apply {
            text = "MULAI SESI • U${unit.id}"
            textSize = 20f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setTextColor(ElvanoTheme.TextPrimary)
        })
        root.addView(TextView(this).apply {
            text = unit.label + " • " + rupiah(unit.hourlyRate.toLong()) + "/jam"
            textSize = 14f
            setTextColor(ElvanoTheme.TextSecondary)
            setPadding(0, dp(4), 0, dp(14))
        })
        val customer = EditText(this).apply {
            hint = "Nama pelanggan (opsional)"
            textSize = 15f
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            setTextColor(ElvanoTheme.TextPrimary)
            setHintTextColor(ElvanoTheme.TextMuted)
            setPadding(dp(14), 0, dp(14), 0)
            background = rounded(ElvanoTheme.BgAlternative, 12, ElvanoTheme.Border)
        }
        root.addView(customer, LinearLayout.LayoutParams(-1, dp(50)).apply { bottomMargin = dp(14) })
        root.addView(TextView(this).apply {
            text = "PILIH DURASI"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ElvanoTheme.TextSecondary)
        })
        var durationMinutes = 60L
        var manualAmount: Long? = null
        var manualDurationSeconds = 0L
        var openTime = false
        var startInFlight = false
        val durationLabel = TextView(this).apply {
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ElvanoTheme.LimeGreen)
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(10))
        }
        val priceLabel = TextView(this).apply {
            textSize = 18f
            typeface = Typeface.create("monospace", Typeface.BOLD)
            if (android.os.Build.VERSION.SDK_INT >= 21) fontFeatureSettings = "tnum"
            setTextColor(ElvanoTheme.TextPrimary)
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(12))
        }
        fun refreshEstimate() {
            durationLabel.text = when {
                openTime -> "OPEN BILLING • TANPA BATAS WAKTU"
                manualAmount != null -> "DURASI DARI NOMINAL • ${manualDurationSeconds / 60L} MENIT"
                else -> "${durationMinutes} MENIT"
            }
            val estimate = manualAmount ?: ceil(durationMinutes / 30.0).toLong() * ((unit.hourlyRate + 1L) / 2L)
            priceLabel.text = if (openTime) "BIAYA BERJALAN  ${rupiah(0L)}" else "NOMINAL  ${rupiah(estimate)}"
        }
        val amountInput = EditText(this).apply {
            hint = "Ketik nominal, contoh: 15000"; inputType = InputType.TYPE_CLASS_NUMBER
            textSize = 16f; setSingleLine(true); setTextColor(ElvanoTheme.TextPrimary); setHintTextColor(ElvanoTheme.TextMuted)
            setPadding(dp(14), 0, dp(14), 0); background = rounded(ElvanoTheme.BgAlternative, 12, ElvanoTheme.Border)
        }
        root.addView(TextView(this).apply {
            text = "ATAU MASUKKAN NOMINAL UANG"; textSize = 11f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(ElvanoTheme.TextSecondary); setPadding(0, dp(3), 0, dp(6))
        })
        root.addView(amountInput, LinearLayout.LayoutParams(-1, dp(50)).apply { bottomMargin = dp(8) })
        amountInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val amount = s?.toString()?.toLongOrNull()?.takeIf { it in 1L..1_000_000_000L }
                manualAmount = amount
                manualDurationSeconds = if (amount != null && unit.hourlyRate > 0) (amount * 3600L / unit.hourlyRate.toLong()).coerceAtLeast(1L) else 0L
                if (amount != null) openTime = false
                refreshEstimate()
            }
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val presets = listOf(30L to "30m", 60L to "1 Jam", 120L to "2 Jam", 180L to "3 Jam")
        presets.forEach { (mins, label) ->
            val chip = Button(this).apply {
                text = label
                textSize = 12f
                isAllCaps = false
                setTextColor(Color.WHITE)
                background = rounded(ElvanoTheme.BgAlternative, 10, ElvanoTheme.Border)
                setPadding(dp(2), 0, dp(2), 0)
                minHeight = dp(46)
                setOnClickListener { amountInput.text?.clear(); manualAmount = null; manualDurationSeconds = 0L; openTime = false; durationMinutes = mins; refreshEstimate() }
            }
            chips.addView(chip, LinearLayout.LayoutParams(0, dp(46), 1f).apply { rightMargin = dp(5) })
        }
        root.addView(chips)
        val openButton = Button(this).apply {
            text = "OPEN TIME"
            textSize = 13f
            isAllCaps = false
            setTextColor(ElvanoTheme.OnAccent)
            background = rounded(ElvanoTheme.LimeGreen, 10)
            minHeight = dp(46)
            setOnClickListener { amountInput.text?.clear(); manualAmount = null; manualDurationSeconds = 0L; openTime = true; refreshEstimate() }
        }
        root.addView(openButton, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(8) })
        val stepper = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        val minus = Button(this).apply {
            text = "−15m"; isAllCaps = false; textSize = 14f
            setOnClickListener { amountInput.text?.clear(); manualAmount = null; manualDurationSeconds = 0L; openTime = false; durationMinutes = (durationMinutes - 15L).coerceAtLeast(15L); refreshEstimate() }
        }
        val plus = Button(this).apply {
            text = "+15m"; isAllCaps = false; textSize = 14f
            setOnClickListener { amountInput.text?.clear(); manualAmount = null; manualDurationSeconds = 0L; openTime = false; durationMinutes = (durationMinutes + 15L).coerceAtMost(1440L); refreshEstimate() }
        }
        listOf(minus, plus).forEach { stepper.addView(it, LinearLayout.LayoutParams(0, dp(46), 1f).apply { rightMargin = dp(5) }) }
        root.addView(stepper, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(8) })
        root.addView(durationLabel)
        root.addView(priceLabel)
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val cancel = Button(this).apply {
            text = "BATAL"; isAllCaps = false; textSize = 14f
            setTextColor(ElvanoTheme.TextPrimary); background = rounded(ElvanoTheme.BgAlternative, 12)
            setOnClickListener { sheet.dismiss() }
        }
        val start = Button(this).apply {
            text = "MULAI SEKARANG"; isAllCaps = false; textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE); background = rounded(ElvanoTheme.ElectricBlue, 12)
            setOnClickListener {
                if (startInFlight || unit.isRunning || pendingStartUnits.contains(unit.id)) return@setOnClickListener
                startInFlight = true
                if (!tvConnections.isUnitOnline(unit.id)) {
                    startInFlight = false
                    Toast.makeText(this@MainActivity, "TV Unit ${unit.id} offline. Hubungkan dulu.", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                if (!openTime && manualAmount != null && manualDurationSeconds <= 0L) {
                    amountInput.error = "Nominal tidak valid atau tarif unit belum diatur"
                    startInFlight = false
                    return@setOnClickListener
                }
                val startAt = System.currentTimeMillis()
                val seconds = if (openTime) 0L else manualAmount?.let { manualDurationSeconds } ?: durationMinutes * 60L
                val customerName = customer.text.toString().trim().ifBlank { "Player" }
                val mode = if (openTime) "OPEN" else "PAKET"
                val newSessionId = java.util.UUID.randomUUID().toString()
                if (!tvConnections.sendAction(unit.id, "START", customerName, seconds, mode, startAt, newSessionId)) {
                    startInFlight = false
                    Toast.makeText(this@MainActivity, "Perintah MULAI gagal dikirim.", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                // Render the HP timer immediately after the command is accepted for sending.
                // The TV's SESSION_SYNC remains authoritative and will reconcile this optimistic state.
                unit.isRunning = true
                unit.isPaused = false
                unit.hasExpired = false
                unit.customerName = customerName
                unit.sessionId = newSessionId
                unit.version = 0L
                unit.totalReducedMillis = 0L
                unit.costAdjustment = 0L
                unit.reductionAudit = ""
                unit.mode = mode
                unit.startTimeMillis = startAt
                unit.accumulatedPausedMillis = 0L
                unit.pausedAtMillis = 0L
                unit.billedSec = 0L
                unit.remainingSec = seconds
                unit.endAtMillis = if (mode == "OPEN") 0L else startAt + seconds * 1000L
                pendingStartUnits.add(unit.id)
                persistSessions()
                updateUnitUI(unit)
                Toast.makeText(this@MainActivity, "Perintah MULAI terkirim • menunggu konfirmasi TV…", Toast.LENGTH_SHORT).show()
                sheet.dismiss()
            }
        }
        actions.addView(cancel, LinearLayout.LayoutParams(0, dp(54), 0.8f).apply { rightMargin = dp(8) })
        actions.addView(start, LinearLayout.LayoutParams(0, dp(54), 1.2f))
        root.addView(actions)
        refreshEstimate()
        sheet.setContentView(root)
        sheet.window?.let { window ->
            window.setBackgroundDrawableResource(android.R.color.transparent)
            window.setLayout(android.view.WindowManager.LayoutParams.MATCH_PARENT, android.view.WindowManager.LayoutParams.WRAP_CONTENT)
            window.setGravity(Gravity.BOTTOM)
            window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        sheet.show()
        sheet.window?.setLayout(android.view.WindowManager.LayoutParams.MATCH_PARENT, android.view.WindowManager.LayoutParams.WRAP_CONTENT)
    }

    private fun togglePause(unit: UnitState) {
        if (!unit.isRunning) return
        if (!tvConnections.isUnitOnline(unit.id)) {
            Toast.makeText(this, "TV offline. Jeda/lanjutkan tidak tersedia.", Toast.LENGTH_SHORT).show()
            return
        }
        if (!unit.isPaused) {
            if (unit.mode == "OPEN") {
                if (!tvConnections.sendAction(unit.id, "PAUSE")) return
                unit.pausedAtMillis = System.currentTimeMillis()
                unit.isPaused = true
            } else {
                val remaining = ((unit.endAtMillis - System.currentTimeMillis()).coerceAtLeast(0L) / 1000L)
                if (remaining == 0L) { finishSession(unit, "Waktu habis"); return }
                if (!tvConnections.sendAction(unit.id, "PAUSE")) return
                unit.remainingSec = remaining
                unit.isPaused = true
            }
        } else {
            if (!tvConnections.sendAction(unit.id, "RESUME")) return
            if (unit.mode == "OPEN" && unit.pausedAtMillis > 0L) {
                unit.accumulatedPausedMillis += (System.currentTimeMillis() - unit.pausedAtMillis).coerceAtLeast(0L)
                unit.pausedAtMillis = 0L
            } else if (unit.mode != "OPEN") {
                unit.endAtMillis = System.currentTimeMillis() + unit.remainingSec * 1000L
            }
            unit.isPaused = false
        }
        persistSessions(); updateUnitUI(unit)
    }

    private fun addTime(unit: UnitState, seconds: Long) {
        if (!unit.isRunning) return
        if (!tvConnections.isUnitOnline(unit.id)) {
            Toast.makeText(this, "TV offline. Tambah waktu tidak tersedia.", Toast.LENGTH_SHORT).show()
            return
        }
        if (!tvConnections.sendAction(unit.id, "ADD_TIME", seconds = seconds)) return
        if (!unit.isPaused) unit.remainingSec =
            ((unit.endAtMillis - System.currentTimeMillis()).coerceAtLeast(0L) / 1000L)
        unit.remainingSec += seconds
        unit.billedSec += seconds
        if (!unit.isPaused) unit.endAtMillis = System.currentTimeMillis() + unit.remainingSec * 1000L
        persistSessions(); updateUnitUI(unit)
    }

    private fun recordReduceTimeAudit(unit: UnitState, request: JSONObject) {
        val removedMs = request.optLong("removedSeconds", 0L).coerceAtLeast(0L) * 1000L
        val removedCost = request.optLong("removedCost", 0L).coerceAtLeast(0L)
        if (removedMs <= 0L) return
        unit.totalReducedMillis += removedMs
        unit.costAdjustment += removedCost
        unit.reductionAudit = (unit.reductionAudit + "; ").trim(';', ' ') +
            "-${removedMs / 60000L} menit (potongan ${rupiah(removedCost)})"
        persistSessions()
    }

    private fun flushPendingReduceTime(unitId: Int) {
        val prefs = getSharedPreferences("pending_reduce_time", MODE_PRIVATE)
        val raw = prefs.getString("unit_${unitId}", null) ?: return
        val unit = units.firstOrNull { it.id == unitId } ?: return
        if (!tvConnections.isUnitOnline(unitId)) return
        try {
            val request = JSONObject(raw)
            val baseVersion = request.optLong("baseVersion", -1L)
            val expectedVersion = request.optLong("newVersion", baseVersion + 1L)
            if (request.optString("sessionId") != unit.sessionId) {
                prefs.edit().remove("unit_${unitId}").apply()
                pendingReduceUnits.remove(unitId)
                Toast.makeText(this, "Pengurangan Unit $unitId dibatalkan: sesi TV sudah berubah.", Toast.LENGTH_LONG).show()
                return
            }
            if (unit.version == expectedVersion) {
                // The TV may have applied the command but lost the ACK. Confirm the snapshot
                // reflects this exact deadline/remaining-time change before recording the audit.
                val expectedRemaining = request.optLong("expectedRemainingSeconds", -1L)
                val snapshotMatches = unit.hasExpired || if (request.optBoolean("wasPaused", false)) {
                    unit.isPaused && expectedRemaining >= 0L && kotlin.math.abs(unit.remainingSec - expectedRemaining) <= 2L
                } else {
                    !unit.isPaused && kotlin.math.abs(unit.endAtMillis - request.optLong("newEndTimeMillis", 0L)) <= 2_000L
                }
                if (snapshotMatches) {
                    recordReduceTimeAudit(unit, request)
                    prefs.edit().remove("unit_${unitId}").apply()
                    pendingReduceUnits.remove(unitId)
                } else {
                    prefs.edit().remove("unit_${unitId}").apply()
                    pendingReduceUnits.remove(unitId)
                    Toast.makeText(this, "Versi TV sudah berubah, tetapi hasil pengurangan belum cocok. Periksa sisa waktu.", Toast.LENGTH_LONG).show()
                }
                return
            }
            if (unit.version != baseVersion) {
                prefs.edit().remove("unit_${unitId}").apply()
                pendingReduceUnits.remove(unitId)
                Toast.makeText(this, "Pengurangan Unit $unitId dibatalkan: versi TV berubah. Periksa sisa waktu.", Toast.LENGTH_LONG).show()
                return
            }
            val sent = tvConnections.sendReduceTime(unitId, request.getString("requestId"), unit.sessionId,
                unit.version, request.getLong("removedSeconds"), request.getLong("newEndTimeMillis"),
                request.getLong("removedCost"), request.getLong("newTotalCost"),
                expectedVersion, request.getLong("updatedAtMillis"))
            if (!sent) Toast.makeText(this, "Antrean pengurangan Unit $unitId masih menunggu TV.", Toast.LENGTH_SHORT).show()
        } catch (error: Exception) {
            prefs.edit().remove("unit_${unitId}").apply()
            pendingReduceUnits.remove(unitId)
            android.util.Log.e("ElvanoAdmin", "Invalid pending REDUCE_TIME payload", error)
        }
    }

    private fun showSessionActions(unit: UnitState) {
        if (!unit.isRunning) return
        val dialogKey = "session-${unit.id}"
        if (!openUnitDialogs.add(dialogKey)) return
        val dialog = android.app.Dialog(this)
        dialog.setOnDismissListener { openUnitDialogs.remove(dialogKey) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(18))
            background = rounded(ElvanoTheme.BgSecondary, 20, ElvanoTheme.Border)
        }
        fun text(value: String, size: Float = 13f, color: Int = ElvanoTheme.TextPrimary, bold: Boolean = false): TextView =
            TextView(this).apply {
                this.text = value; textSize = size; setTextColor(color)
                if (bold) typeface = Typeface.DEFAULT_BOLD
                setPadding(0, dp(3), 0, dp(3))
            }
        root.addView(text("U${unit.id} • ${if (unit.mode == "OPEN") "OPEN BILLING" else unit.label}", 19f, Color.WHITE, true))
        root.addView(text(if (unit.isPaused) "JEDA" else if (unit.mode != "OPEN" && unit.remainingSec <= 300L) "HAMPIR HABIS" else "BERJALAN",
            12f, if (unit.isPaused) ElvanoTheme.TextSecondary else if (unit.remainingSec <= 300L && unit.mode != "OPEN") ElvanoTheme.FoxOrange else ElvanoTheme.LimeGreen, true))
        root.addView(text("Pelanggan: ${unit.customerName.ifBlank { "Player" }}"))
        val sessionTimerView = text(if (unit.mode == "OPEN") "Durasi berjalan: ${unit.billedSec / 60L} menit" else
            "Sisa: " + String.format(Locale.US, "%02d:%02d:%02d", unit.remainingSec / 3600L, (unit.remainingSec % 3600L) / 60L, unit.remainingSec % 60L))
        root.addView(sessionTimerView)
        sessionDialogTimerViews[unit.id] = sessionTimerView
        val rental = calculatePrice(unit)
        root.addView(text("Sewa: ${rupiah(rental)}  •  F&B: ${rupiah(unit.fnbTotal)}  •  Total: ${rupiah(rental + unit.fnbTotal)}",
            12f, ElvanoTheme.LimeGreen, true))
        root.addView(text("TAMBAH WAKTU", 11f, ElvanoTheme.TextSecondary, true))
        val extend = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(900L to "+15m", 1800L to "+30m", 3600L to "+1j").forEach { (seconds, label) ->
            extend.addView(actionButton(label, ElvanoTheme.ElectricBlue) {
                addTime(unit, seconds); dialog.dismiss()
            }, LinearLayout.LayoutParams(0, dp(42), 1f).apply { rightMargin = dp(4) })
        }
        root.addView(extend)
        if (unit.mode != "OPEN") {
            root.addView(actionButton("- Waktu", ElvanoTheme.FoxOrange) {
                showReduceTimeDialog(unit); dialog.dismiss()
            }, LinearLayout.LayoutParams(-1, dp(42)).apply { topMargin = dp(7) })
        }
        root.addView(actionButton(if (unit.isPaused) "LANJUTKAN" else "JEDA", ElvanoTheme.BgAlternative) {
            if (pendingReduceUnits.contains(unit.id)) {
                Toast.makeText(this, "Tunggu pengurangan waktu tersinkron dengan TV.", Toast.LENGTH_SHORT).show()
                return@actionButton
            }
            togglePause(unit); dialog.dismiss()
        }, LinearLayout.LayoutParams(-1, dp(42)).apply { topMargin = dp(7) })
        root.addView(actionButton("CATAT JAJAN / F&B", ElvanoTheme.BgAlternative) {
            showFnbEntry(unit); dialog.dismiss()
        }, LinearLayout.LayoutParams(-1, dp(42)).apply { topMargin = dp(6) })
        root.addView(actionButton("PESAN TV", ElvanoTheme.BgAlternative) {
            showTvMessageDialog(unit); dialog.dismiss()
        }, LinearLayout.LayoutParams(-1, dp(42)).apply { topMargin = dp(6) })
        root.addView(actionButton("STOP & BAYAR", ElvanoTheme.Danger) {
            if (pendingReduceUnits.contains(unit.id)) {
                Toast.makeText(this, "Tunggu pengurangan waktu tersinkron dengan TV sebelum Stop & Bayar.", Toast.LENGTH_LONG).show()
                return@actionButton
            }
            val amount = calculatePrice(unit) + unit.fnbTotal
            val confirm = AlertDialog.Builder(this).setTitle("Konfirmasi Stop & Bayar")
                .setMessage("Durasi: ${unit.billedSec / 60L} menit\nSewa: ${rupiah(calculatePrice(unit))}\nF&B: ${rupiah(unit.fnbTotal)}\nTOTAL: ${rupiah(amount)}")
                .setNegativeButton("KEMBALI", null)
                .setPositiveButton("STOP & SIMPAN") { _, _ -> finishSession(unit, "Stop kasir") }
                .create()
            confirm.setOnShowListener { styleDialog(confirm) }
            confirm.show()
            dialog.dismiss()
        }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(10) })
        root.addView(actionButton("TUTUP", ElvanoTheme.BgAlternative) { dialog.dismiss() },
            LinearLayout.LayoutParams(-1, dp(40)).apply { topMargin = dp(5) })
        dialog.setContentView(ScrollView(this).apply { addView(root) })
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
        dialog.window?.setLayout(-1, (resources.displayMetrics.heightPixels * 0.82f).toInt())
        dialog.window?.setGravity(Gravity.BOTTOM)
    }

    private fun showReduceTimeDialog(unit: UnitState) {
        if (!unit.isRunning || unit.mode == "OPEN" || pendingReduceUnits.contains(unit.id)) return
        val panel = settingsPanel()
        val quick = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val minutes = settingsField(panel, "KURANGI DURASI (MENIT)", "Contoh: 15", "15", true)
        val preview = TextView(this).apply { textSize = 12f; setTextColor(ElvanoTheme.TextPrimary); setPadding(0, dp(10), 0, dp(8)) }
        val warning = TextView(this).apply { textSize = 11f; setTextColor(ElvanoTheme.Danger); visibility = View.GONE }
        listOf(15 to "-15 Menit", 30 to "-30 Menit", 60 to "-1 Jam").forEach { (value, label) ->
            quick.addView(actionButton(label, ElvanoTheme.BgAlternative) { minutes.setText(value.toString()) },
                LinearLayout.LayoutParams(0, dp(40), 1f).apply { rightMargin = dp(4) })
        }
        panel.addView(quick)
        panel.addView(preview)
        panel.addView(warning)

        fun actualRemaining(): Long = if (unit.isPaused) unit.remainingSec.coerceAtLeast(0L)
            else ((unit.endAtMillis - System.currentTimeMillis()).coerceAtLeast(0L) / 1000L)
        fun newBilled(seconds: Long): Long = (unit.billedSec - seconds).coerceAtLeast(0L)
        fun priceFor(seconds: Long): Long = if (seconds <= 0L) 0L else
            ceil(seconds / 1800.0).toLong() * ((unit.hourlyRate.toLong() + 1L) / 2L)
        var confirmButton: Button? = null
        fun updatePreview(): Pair<Long, Long> {
            val removeSeconds = (minutes.text.toString().toLongOrNull() ?: 0L).coerceAtLeast(0L) * 60L
            val oldRemaining = actualRemaining()
            val newRemaining = oldRemaining - removeSeconds
            val oldEnd = if (unit.isPaused) System.currentTimeMillis() + oldRemaining * 1000L else unit.endAtMillis
            val newEnd = oldEnd - removeSeconds * 1000L
            val oldPrice = calculatePrice(unit).coerceAtLeast(0L)
            val newPrice = priceFor(newBilled(removeSeconds)).coerceAtLeast(0L)
            val removedCost = (oldPrice - newPrice).coerceAtLeast(0L)
            val newTotal = (newPrice + unit.fnbTotal).coerceAtLeast(0L)
            val fmt = java.text.SimpleDateFormat("HH:mm", Locale("id", "ID"))
            preview.text = "Sisa waktu: ${oldRemaining / 60} menit → ${newRemaining.coerceAtLeast(0L) / 60} menit\n" +
                "Jam selesai: ${fmt.format(java.util.Date(oldEnd))} → ${fmt.format(java.util.Date(newEnd))}\n" +
                "Potongan biaya: ${rupiah(removedCost)}\nTotal tagihan baru: ${rupiah(newTotal)}"
            val valid = removeSeconds > 0L && newRemaining >= 60L && unit.sessionId.isNotBlank() &&
                unit.version > 0L && !pendingReduceUnits.contains(unit.id)
            warning.visibility = if (valid) View.GONE else View.VISIBLE
            confirmButton?.isEnabled = valid
            warning.text = if (newRemaining < 60L) "Sisa waktu tidak mencukupi. Gunakan Stop & Bayar untuk mengakhiri sesi."
                else if (removeSeconds <= 0L) "Masukkan durasi pengurangan yang valid."
                else "Sesi belum memiliki versi sinkron yang valid."
            return removeSeconds to newEnd
        }
        minutes.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { updatePreview() }
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })
        val dialog = AlertDialog.Builder(this).setTitle("KURANGI WAKTU • U${unit.id}")
            .setView(panel).setNegativeButton("BATAL", null).setPositiveButton("KONFIRMASI", null).create()
        dialog.setOnShowListener {
            styleDialog(dialog)
            val confirm = dialog.getButton(-1)
            confirmButton = confirm
            updatePreview()
            confirm.setOnClickListener {
                val (removeSeconds, newEnd) = updatePreview()
                val remaining = actualRemaining()
                if (removeSeconds <= 0L || remaining - removeSeconds < 60L) {
                    warning.visibility = View.VISIBLE
                    warning.text = "Sisa waktu tidak mencukupi. Gunakan Stop & Bayar untuk mengakhiri sesi."
                    return@setOnClickListener
                }
                if (pendingReduceUnits.contains(unit.id)) return@setOnClickListener
                val oldPrice = calculatePrice(unit)
                val newPrice = priceFor(newBilled(removeSeconds))
                val removedCost = (oldPrice - newPrice).coerceAtLeast(0L)
                val newTotal = (newPrice + unit.fnbTotal).coerceAtLeast(0L)
                val requestId = "reduce-${unit.id}-${unit.sessionId}-${java.util.UUID.randomUUID()}"
                val baseVersion = unit.version
                val newVersion = baseVersion + 1L
                val now = System.currentTimeMillis()
                val request = JSONObject().apply {
                    put("requestId", requestId); put("sessionId", unit.sessionId); put("baseVersion", baseVersion)
                    put("removedSeconds", removeSeconds); put("newEndTimeMillis", newEnd)
                    put("wasPaused", unit.isPaused); put("expectedRemainingSeconds", (remaining - removeSeconds).coerceAtLeast(0L))
                    put("removedCost", removedCost); put("newTotalCost", newTotal)
                    put("newVersion", newVersion); put("updatedAtMillis", now)
                }
                pendingReduceUnits.add(unit.id)
                getSharedPreferences("pending_reduce_time", MODE_PRIVATE).edit()
                    .putString("unit_${unit.id}", request.toString()).apply()
                confirm.isEnabled = false
                if (tvConnections.isUnitOnline(unit.id)) {
                    flushPendingReduceTime(unit.id)
                    Toast.makeText(this, "Pengurangan waktu dikirim • menunggu konfirmasi TV…", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Menunggu TV sinkron. Pengurangan disimpan di antrean lokal.", Toast.LENGTH_LONG).show()
                }
                dialog.dismiss()
            }
        }
        dialog.show()
        updatePreview()
    }

    private fun showFnbEntry(unit: UnitState) {
        val panel = settingsPanel()
        val item = settingsField(panel, "NAMA ITEM", "Contoh: Es teh", "")
        val price = settingsField(panel, "HARGA", "Contoh: 5000", "", true)
        val qty = settingsField(panel, "QTY", "1", "1", true)
        val d = AlertDialog.Builder(this).setTitle("CATAT F&B • U${unit.id}").setView(panel)
            .setNegativeButton("BATAL", null).setPositiveButton("SIMPAN", null).create()
        d.setOnShowListener {
            styleDialog(d)
            d.getButton(-1).setOnClickListener {
                val p = price.text.toString().toLongOrNull() ?: 0L
                val q = qty.text.toString().toLongOrNull() ?: 0L
                if (item.text.isBlank() || p <= 0L || q <= 0L || p > 100000000L || q > 10000L) {
                    Toast.makeText(this, "Nama, harga, dan qty harus valid", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                unit.fnbTotal += p * q
                persistSessions(); updateUnitUI(unit); d.dismiss()
                Toast.makeText(this, "F&B ditambahkan: ${rupiah(p * q)}", Toast.LENGTH_SHORT).show()
            }
        }
        d.show()
    }

    private fun showTvMessageDialog(unit: UnitState) {
        val field = EditText(this).apply {
            hint = "Pesan singkat untuk layar TV"
            setTextColor(Color.WHITE); setHintTextColor(ElvanoTheme.TextMuted)
            background = rounded(ElvanoTheme.BgAlternative, 10, ElvanoTheme.Border)
            setPadding(dp(12), dp(10), dp(12), dp(10)); maxLines = 2
        }
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(8), dp(14), dp(8)); addView(field) }
        listOf("Pesanan siap diambil", "Ada yang mencari di kasir", "Waktu sisa sebentar").forEach { preset ->
            panel.addView(actionButton(preset, ElvanoTheme.BgAlternative) { field.setText(preset) },
                LinearLayout.LayoutParams(-1, dp(38)).apply { topMargin = dp(5) })
        }
        val d = AlertDialog.Builder(this).setTitle("PESAN TV • U${unit.id}").setView(panel)
            .setNegativeButton("BATAL", null).setPositiveButton("KIRIM", null).create()
        d.setOnShowListener {
            styleDialog(d)
            d.getButton(-1).setOnClickListener {
                val message = field.text.toString().trim().take(100)
                if (message.isBlank()) { field.error = "Pesan wajib diisi"; return@setOnClickListener }
                val payload = JSONObject().apply {
                    put("action", "TV_MESSAGE"); put("unitId", unit.id); put("text", message)
                    put("durationMs", 9000L); put("timestampEpoch", System.currentTimeMillis())
                }
                if (tvConnections.sendDisplayMessage(unit.id, payload) <= 0) {
                    Toast.makeText(this, "TV offline atau pesan gagal dikirim", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                d.dismiss()
            }
        }
        d.show()
    }

    private fun stopUnit(unit: UnitState) {
        if (!unit.isRunning) return
        val dialog = AlertDialog.Builder(this).setTitle("Akhiri sesi?")
            .setMessage("Transaksi ${unit.customerName} akan dicatat.")
            .setNegativeButton("BATAL", null)
            .setPositiveButton("STOP") { _, _ -> finishSession(unit, "Stop kasir") }
            .create()
        dialog.setOnShowListener { styleDialog(dialog) }
        dialog.show()
    }

    private fun finishSession(unit: UnitState, reason: String) {
        if (!unit.isRunning || pendingStopReasons.containsKey(unit.id)) return
        if (pendingReduceUnits.contains(unit.id)) {
            if (reason == "Waktu habis") tvConnections.requestSync(unit.id)
            else Toast.makeText(this, "Tunggu pengurangan waktu tersinkron dengan TV sebelum Stop & Bayar.", Toast.LENGTH_LONG).show()
            return
        }
        if (reason == "Waktu habis" && announcedExpiry.add(unit.id)) triggerExpiryFeedback(unit)
        if (unit.mode == "OPEN") {
            val stopAt = if (unit.isPaused && unit.pausedAtMillis > 0L) unit.pausedAtMillis else System.currentTimeMillis()
            unit.billedSec = ((stopAt - unit.startTimeMillis - unit.accumulatedPausedMillis).coerceAtLeast(0L) / 1000L)
        }
        if (!tvConnections.isUnitOnline(unit.id)) {
            if (reason == "Waktu habis") {
                // Expiry is already determined by the local deadline; preserve the existing offline finalization path.
                completeSessionStop(unit, reason)
            } else {
                Toast.makeText(this, "TV offline. Sesi belum dapat dihentikan di TV.", Toast.LENGTH_LONG).show()
            }
            return
        }
        pendingStopReasons[unit.id] = reason
        Toast.makeText(this, "STOP terkirim • menunggu konfirmasi TV…", Toast.LENGTH_SHORT).show()
        if (!tvConnections.sendAction(unit.id, "STOP")) {
            pendingStopReasons.remove(unit.id)
            Toast.makeText(this, "Perintah STOP gagal dikirim ke TV.", Toast.LENGTH_LONG).show()
        }
    }

    private fun completeSessionStop(unit: UnitState, reason: String) {
        if (!unit.isRunning) return
        val finalReason = if (unit.reductionAudit.isBlank()) reason else "$reason • Riwayat pengurangan: ${unit.reductionAudit}"
        val price = calculatePrice(unit) + unit.fnbTotal
        if (unit.sessionId.isNotBlank()) rememberTerminalTombstone(unit.sessionId, if (reason == "Waktu habis") "COMPLETED" else "COMPLETED")
        if (unit.sessionId.isBlank()) {
            unit.sessionId = "legacy-${unit.id}-${unit.startTimeMillis}-${unit.endAtMillis}-${unit.billedSec}"
        }
        db.insertTransaction(unit.sessionId, unit.id, if (unit.mode == "OPEN") "OPEN" else unit.label, unit.customerName, unit.billedSec, price, finalReason)
        scheduleCloudBackup()
        totalIncome = db.totalIncome()
        unit.hasExpired = reason == "Waktu habis"
        unit.lastPrice = price
        unit.isRunning = false; unit.isPaused = false
        unit.customerName = ""; unit.remainingSec = 0L; unit.billedSec = 0L; unit.endAtMillis = 0L; unit.fnbTotal = 0L; unit.sessionId = ""
        unit.mode = "PAKET"; unit.startTimeMillis = 0L; unit.accumulatedPausedMillis = 0L; unit.pausedAtMillis = 0L
        persistSessions(); updateUnitUI(unit)
        Toast.makeText(this, "Transaksi tersimpan: ${rupiah(price)}", Toast.LENGTH_SHORT).show()
    }

    private fun triggerExpiryFeedback(unit: UnitState) {
        try {
            val vibrator = getSystemService(VIBRATOR_SERVICE) as Vibrator
            if (android.os.Build.VERSION.SDK_INT >= 26) vibrator.vibrate(VibrationEffect.createOneShot(220, VibrationEffect.DEFAULT_AMPLITUDE))
            else vibrator.vibrate(220)
        } catch (_: Exception) { }
        try { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80).apply { startTone(ToneGenerator.TONE_PROP_BEEP, 180); handler.postDelayed({ release() }, 300) } } catch (_: Exception) { }
        try { Toast.makeText(this, "WAKTU HABIS • UNIT " + unit.id, Toast.LENGTH_LONG).show() } catch (_: Exception) { }
        if (ttsReady) try { tts?.speak("Unit " + unit.id + " sudah habis", TextToSpeech.QUEUE_ADD, null, "expiry-unit-" + unit.id) } catch (_: Exception) { }
    }

    private fun calculatePrice(unit: UnitState): Long {
        if (unit.billedSec <= 0L) return 0L
        val halfHours = ceil(unit.billedSec / 1800.0).toLong()
        return halfHours * ((unit.hourlyRate.toLong() + 1L) / 2L)
    }

    private fun updateUnitUI(unit: UnitState) {
        val v = unitViews[unit.id] ?: return
        val seconds = unit.remainingSec.coerceAtLeast(0L)
        val statusLabel: String
        val statusText: Int
        val statusFill: Int
        val border: Int
        val actionLabel: String
        val actionFill: Int
        when {
            !unit.isOnline -> {
                statusLabel = "● OFFLINE"
                statusText = Color.rgb(166, 178, 195)
                statusFill = Color.rgb(39, 48, 62)
                border = Color.rgb(53, 65, 82)
                actionLabel = "Hubungkan"
                actionFill = ElvanoTheme.ElectricBlue
            }
            unit.hasExpired -> {
                statusLabel = "● HABIS!"
                statusText = Color.WHITE
                statusFill = ElvanoTheme.Danger
                border = ElvanoTheme.Danger
                actionLabel = "Reset"
                actionFill = ElvanoTheme.Danger
            }
            unit.isPaused -> {
                statusLabel = "● JEDA"
                statusText = ElvanoTheme.TextSecondary
                statusFill = Color.rgb(42, 55, 73)
                border = ElvanoTheme.ElectricBlue
                actionLabel = "Lanjutkan"
                actionFill = ElvanoTheme.ElectricBlue
            }
            unit.isRunning && unit.mode != "OPEN" && seconds <= 300L -> {
                statusLabel = "● SEGERA HABIS"
                statusText = ElvanoTheme.OnAccent
                statusFill = ElvanoTheme.FoxOrange
                border = ElvanoTheme.FoxOrange
                actionLabel = "+30m"
                actionFill = ElvanoTheme.FoxOrange
            }
            unit.isRunning -> {
                statusLabel = "● BERJALAN"
                statusText = ElvanoTheme.LimeGreen
                statusFill = Color.rgb(31, 61, 57)
                border = ElvanoTheme.ElectricBlue
                actionLabel = "Stop"
                actionFill = ElvanoTheme.Danger
            }
            else -> {
                statusLabel = "● KOSONG"
                statusText = ElvanoTheme.TextSecondary
                statusFill = Color.rgb(39, 48, 62)
                border = ElvanoTheme.Border
                actionLabel = "+ MULAI"
                actionFill = ElvanoTheme.ElectricBlue
            }
        }
        v.title.text = "U${unit.id} • " + if (unit.mode == "OPEN" && unit.isRunning) "OPEN" else unit.label
        // Offline is already communicated by the compact status badge. Show secondary
        // connection detail only while an online TV is syncing its configuration.
        v.syncStatus.visibility = if (unit.isOnline && !unit.configSynced) View.VISIBLE else View.GONE
        v.syncStatus.text = if (unit.isOnline && !unit.configSynced) "Sinkronisasi menunggu ACK" else ""
        v.syncStatus.setTextColor(ElvanoTheme.TextMuted)
        v.title.setTextColor(ElvanoTheme.TextPrimary)
        v.status.text = statusLabel
        v.status.setTextColor(statusText)
        v.status.background = rounded(statusFill, 999)
        v.timer.text = when {
            unit.hasExpired -> "00:00:00"
            unit.isRunning -> String.format(Locale.US, "%02d:%02d:%02d",
                seconds / 3600L, (seconds % 3600L) / 60L, seconds % 60L)
            else -> "--:--:--"
        }
        v.timer.setTextColor(if (unit.isRunning && unit.mode != "OPEN" && seconds <= 300L) ElvanoTheme.FoxOrange else ElvanoTheme.TextPrimary)
        v.cost.text = if (unit.isRunning) "SEMENTARA  ${rupiah(calculatePrice(unit) + unit.fnbTotal)}" else "TARIF  ${rupiah(unit.hourlyRate.toLong())}/JAM"
        val sessionTotal = (unit.endAtMillis - unit.startTimeMillis).coerceAtLeast(1L)
        val elapsed = (System.currentTimeMillis() - unit.startTimeMillis - unit.accumulatedPausedMillis).coerceAtLeast(0L)
        val progressValue = if (unit.isRunning && unit.mode != "OPEN" && unit.startTimeMillis > 0L) {
            ((elapsed.toDouble() / sessionTotal.toDouble()) * 1000.0).toInt().coerceIn(0, 1000)
        } else if (unit.hasExpired) 1000 else 0
        v.progress.progress = progressValue
        v.progress.progressTintList = android.content.res.ColorStateList.valueOf(
            if (unit.hasExpired) ElvanoTheme.Danger else if (unit.isRunning && seconds <= 300L && unit.mode != "OPEN") ElvanoTheme.FoxOrange else ElvanoTheme.LimeGreen
        )
        v.progress.visibility = if (unit.isRunning && unit.mode != "OPEN" || unit.hasExpired) View.VISIBLE else View.INVISIBLE
        v.card.background = rounded(
            if (unit.hasExpired) ElvanoTheme.DangerSurface else ElvanoTheme.BgSecondary,
            14, border
        )
        v.control.text = when {
            unit.isRunning && unit.mode == "OPEN" -> "Kelola Sesi"
            unit.isRunning -> "+ Waktu"
            else -> actionLabel
        }
        v.reduce.visibility = if (unit.isRunning && unit.mode != "OPEN") View.VISIBLE else View.GONE
        v.reduce.isEnabled = unit.isOnline && !pendingReduceUnits.contains(unit.id)
        v.control.isEnabled = !(unit.isRunning && pendingReduceUnits.contains(unit.id))
        v.reduce.alpha = if (v.reduce.isEnabled) 1f else 0.4f
        v.more.text = if (unit.isRunning) "•••" else "⋯"
        // OPEN billing's primary action is already "Kelola Sesi"; hide the duplicate menu entry.
        v.more.visibility = if (unit.isRunning && unit.mode == "OPEN") View.GONE else View.VISIBLE
        v.control.setTextColor(when (actionFill) {
            ElvanoTheme.LimeGreen, ElvanoTheme.FoxOrange -> ElvanoTheme.OnAccent
            else -> Color.WHITE
        })
        v.control.background = brandedButtonBackground(actionFill)
        v.control.backgroundTintList = null
        v.hdmi.visibility = View.GONE
        v.hdmi.isEnabled = unit.isOnline
        v.hdmi.alpha = 1f
        v.hdmi.background = rounded(
            if (unit.isOnline) ElvanoTheme.BgAlternative else ElvanoTheme.BgPrimary,
            10,
            if (unit.isOnline) ElvanoTheme.Border else ElvanoTheme.BgAlternative
        )
        v.hdmi.backgroundTintList = null
    }

    private fun sendOverlayStyleToUnit(unitId: Int) {
        syncTvConfig(unitId = unitId, bumpVersion = false)
    }

    private fun showHudTimerSettingsDialog() {
        val prefs = getSharedPreferences("hud_timer_settings", MODE_PRIVATE)
        // One proportional scale controls the complete HUD. Keep legacy width preference
        // untouched for downgrade compatibility, but do not apply it independently.
        val scale = prefs.getInt("timer_scale_percent", 100).coerceIn(60, 140)
        val horizontal = prefs.getInt("safe_margin_horizontal_dp", 0).coerceIn(0, 100)
        val vertical = prefs.getInt("safe_margin_vertical_dp", 0).coerceIn(0, 100)
        val panel = settingsPanel()

        fun addSlider(title: String, minimum: Int, maximum: Int, initial: Int, suffix: String): SeekBar {
            val group = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(9), dp(12), dp(7))
                background = HudPanelDrawable(ElvanoTheme.BgSecondary, ElvanoTheme.Border, ElvanoTheme.ElectricBlueGlow, resources.displayMetrics.density)
            }
            val header = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val label = TextView(this).apply {
                text = title
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(ElvanoTheme.TextPrimary)
            }
            val value = TextView(this).apply {
                text = "$initial$suffix"
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(ElvanoTheme.LimeGreen)
                gravity = Gravity.RIGHT
            }
            header.addView(label, LinearLayout.LayoutParams(0, -2, 1f))
            header.addView(value, LinearLayout.LayoutParams(-2, -2))
            group.addView(header)
            val seek = SeekBar(this).apply {
                max = maximum - minimum
                progress = (initial - minimum).coerceIn(0, maximum - minimum)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                        value.text = "${minimum + progress}$suffix"
                    }
                    override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                    override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
                })
            }
            group.addView(seek, LinearLayout.LayoutParams(-1, -2))
            panel.addView(group, LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(5)
                bottomMargin = dp(5)
            })
            return seek
        }

        val scaleSeek = addSlider("SKALA KESELURUHAN HUD", 60, 140, scale, "%")
        val horizontalSeek = addSlider("MARGIN AMAN HORIZONTAL", 0, 100, horizontal, " dp")
        val verticalSeek = addSlider("MARGIN AMAN VERTIKAL", 0, 100, vertical, " dp")
        panel.addView(TextView(this).apply {
            text = "Perubahan dikirim ke TV yang sedang online. Default margin aman horizontal dan vertikal adalah 20 dp."
            textSize = 10f
            setTextColor(ElvanoTheme.TextSecondary)
            setPadding(dp(3), dp(7), dp(3), dp(3))
        })

        val dialog = AlertDialog.Builder(this)
            .setTitle("KUSTOMISASI HUD TIMER")
            .setView(ScrollView(this).apply { addView(panel) })
            .setPositiveButton("SIMPAN", null)
            .setNegativeButton("BATAL", null)
            .create()
        dialog.setOnShowListener {
            styleDialog(dialog)
            dialog.getButton(-1).setOnClickListener {
                prefs.edit()
                    .putInt("timer_scale_percent", 60 + scaleSeek.progress)
                    .putInt("safe_margin_horizontal_dp", horizontalSeek.progress)
                    .putInt("safe_margin_vertical_dp", verticalSeek.progress)
                    .apply()
                syncTvConfig(bumpVersion = true)
                dialog.dismiss()
                Toast.makeText(this, "Pengaturan HUD Timer disimpan dan disinkronkan", Toast.LENGTH_LONG).show()
            }
        }
        dialog.show()
    }

    /** Only fields consumed by the real TV UI/services are sent over port 8080. */
    private fun syncTvConfig(unitId: Int? = null, bumpVersion: Boolean): Int {
        val versionPrefs = getSharedPreferences("tv_config_sync", MODE_PRIVATE)
        val oldVersion = versionPrefs.getInt("version", 0)
        // TV units can have a newer config version than this Admin installation
        // (for example after another Admin phone or a restored TV configuration).
        // Always advance from the highest version among the target TVs so they
        // cannot silently reject a freshly saved HUD scale as stale.
        val targetUnits = if (unitId == null) units else units.filter { it.id == unitId }
        val highestTvVersion = targetUnits.maxOfOrNull { it.configVersion } ?: 0
        val baseVersion = maxOf(oldVersion, highestTvVersion)
        val version = if (bumpVersion) baseVersion + 1 else baseVersion.coerceAtLeast(1)
        val updatedAt = System.currentTimeMillis()
        if (bumpVersion || version != oldVersion || oldVersion == 0) versionPrefs.edit()
            .putInt("version", version).putLong("updatedAtEpoch", updatedAt).apply()
        val assets = getSharedPreferences("branding_assets", MODE_PRIVATE)
        val config = JSONObject().apply {
            put("ratePs3PerHour", units.firstOrNull { it.id == 1 }?.hourlyRate ?: 5000)
            put("ratePs4PerHour", units.firstOrNull { it.id == 5 }?.hourlyRate ?: 7000)
            put("rateSteamDeckPerHour", units.firstOrNull { it.id == 6 }?.hourlyRate ?: 7000)
            units.forEach { unit -> put("rateUnit${unit.id}PerHour", unit.hourlyRate) }
            val hudPrefs = getSharedPreferences("hud_timer_settings", MODE_PRIVATE)
            val hudScale = hudPrefs.getInt("timer_scale_percent", 100).coerceIn(60, 140)
            put("timerScalePercent", hudScale)
            // Retain the legacy field for older TV clients; new clients use uniform scale only.
            put("timerWidthPercent", hudScale)
            put("offsetXDp", hudPrefs.getInt("safe_margin_horizontal_dp", 0).coerceIn(0, 160))
            put("offsetYDp", hudPrefs.getInt("safe_margin_vertical_dp", 0).coerceIn(0, 160))
            put("brandLogoBase64", assets.getString("brandLogoBase64", "") ?: "")
            put("standbyMascotBase64", assets.getString("standbyMascotBase64", "") ?: "")
            put("expiredMascotBase64", assets.getString("expiredMascotBase64", "") ?: "")
            put("expiredTitle", assets.getString("expiredTitle", "WAKTU HABIS") ?: "WAKTU HABIS")
            put("expiredMessage", assets.getString("expiredMessage", "Silakan ke kasir untuk pembayaran atau perpanjang sesi.") ?: "Silakan ke kasir untuk pembayaran atau perpanjang sesi.")
        }
        val payload = JSONObject().apply {
            put("action", "SYNC_CONFIG")
            put("configVersion", version)
            put("updatedAtEpoch", updatedAt)
            put("config", config)
        }
        val targets = targetUnits
        targets.filter { it.isOnline }.forEach { unit ->
            unit.configSynced = false
            updateUnitUI(unit)
        }
        return tvConnections.sendConfigUpdate(unitId, payload)
    }

    private fun settingsPanel() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(18), dp(10), dp(18), dp(10))
        setBackgroundColor(ElvanoTheme.BgPrimary)
    }

    private fun settingsField(
        panel: LinearLayout, label: String, hint: String, value: String,
        numeric: Boolean = false, multiline: Boolean = false
    ): EditText {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = HudPanelDrawable(ElvanoTheme.BgSecondary, Color.rgb(48, 73, 100), ElvanoTheme.LimeGreen, resources.displayMetrics.density)
        }
        box.addView(TextView(this).apply {
            text = label
            textSize = 10f
            letterSpacing = 0.04f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ElvanoTheme.LimeGreen)
            setPadding(dp(2), 0, 0, dp(4))
        })
        val edit = EditText(this).apply {
            this.hint = hint
            setText(value)
            textSize = 14f
            setTextColor(ElvanoTheme.TextPrimary)
            setHintTextColor(ElvanoTheme.TextMuted)
            // Consistent inset HUD input, with no default underline collision.
            background = HudPanelDrawable(Color.rgb(8, 14, 24), Color.rgb(48, 73, 100), ElvanoTheme.ElectricBlue, resources.displayMetrics.density)
            backgroundTintList = null
            setPadding(dp(10), dp(8), dp(10), dp(8))
            minHeight = dp(if (multiline) 72 else 44)
            inputType = if (numeric) InputType.TYPE_CLASS_NUMBER else InputType.TYPE_CLASS_TEXT
            if (multiline) { minLines = 2; maxLines = 4; gravity = Gravity.TOP }
            else { setSingleLine(true); gravity = Gravity.CENTER_VERTICAL }
            includeFontPadding = true
            isFocusable = true
            isFocusableInTouchMode = true
        }
        box.addView(edit)
        panel.addView(box, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(5); bottomMargin = dp(5)
        })
        return edit
    }

    private fun styleDialog(dialog: AlertDialog) {
        dialog.window?.setBackgroundDrawable(
            HudPanelDrawable(ElvanoTheme.BgPrimary, Color.rgb(48, 73, 100), ElvanoTheme.ElectricBlueGlow, resources.displayMetrics.density)
        )
        dialog.findViewById<TextView>(androidx.appcompat.R.id.alertTitle)?.apply {
            setTextColor(ElvanoTheme.TextPrimary)
            textSize = 16f
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
        }
        dialog.findViewById<TextView>(androidx.appcompat.R.id.message)?.apply {
            setTextColor(ElvanoTheme.TextSecondary)
            textSize = 12f
        }
        dialog.getButton(-1)?.apply {
            setTextColor(ElvanoTheme.LimeGreen)
            background = brandedButtonBackground(Color.rgb(20, 55, 42))
            backgroundTintList = null
        }
        dialog.getButton(-2)?.apply {
            setTextColor(ElvanoTheme.ElectricBlueGlow)
            background = brandedButtonBackground(Color.rgb(18, 35, 56))
            backgroundTintList = null
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val scan = IntentIntegrator.parseActivityResult(requestCode, resultCode, data)
        if (scan != null) { if (!scan.contents.isNullOrBlank()) handlePairingQr(scan.contents); return }
        if (resultCode != RESULT_OK || data?.data == null) return
        if (requestCode == 7102) {
            try {
                val bitmap = contentResolver.openInputStream(data.data!!)?.use { BitmapFactory.decodeStream(it) }
                    ?: throw IllegalArgumentException("Gambar tidak dapat dibaca")
                val scale = minOf(1f, 1280f / maxOf(bitmap.width, bitmap.height))
                val resized = if (scale < 1f) Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true) else bitmap
                val output = java.io.ByteArrayOutputStream()
                @Suppress("DEPRECATION")
                resized.compress(Bitmap.CompressFormat.WEBP, 80, output)
                val encoded = Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
                getSharedPreferences("branding_assets", MODE_PRIVATE).edit().putString(pendingBrandingKey, encoded).apply()
                val count = syncBrandingAssets()
                Toast.makeText(this, "Gambar branding diperbarui untuk $count TV online", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(this, "Gagal memuat gambar: ${e.message}", Toast.LENGTH_LONG).show()
            }
            return
        }
        return
    }

    private fun showHistoryDialog(){
        val rows=db.latestTransactions(100);val panel=settingsPanel()
        val total=TextView(this).apply{text="TOTAL PENDAPATAN\n"+rupiah(db.totalIncome());textSize=19f;typeface=Typeface.DEFAULT_BOLD;setTextColor(ElvanoTheme.LimeGreen);setPadding(dp(10),dp(12),dp(10),dp(12));background=HudPanelDrawable(Color.rgb(13,35,44),Color.rgb(54,83,112),ElvanoTheme.LimeGreen,resources.displayMetrics.density)}
        panel.addView(total)
        if(rows.isEmpty())panel.addView(TextView(this).apply{text="Belum ada transaksi.";setTextColor(ElvanoTheme.TextSecondary);setPadding(dp(8),dp(18),dp(8),dp(18))})
        else rows.forEach{row->val card=LinearLayout(this).apply{orientation=1;setPadding(dp(12),dp(9),dp(12),dp(9));background=HudPanelDrawable(Color.rgb(15,25,40),Color.rgb(48,73,100),ElvanoTheme.ElectricBlueGlow,resources.displayMetrics.density)}
            card.addView(TextView(this).apply{text=row.first+"     "+rupiah(row.fourth);textSize=12f;typeface=Typeface.DEFAULT_BOLD;setTextColor(ElvanoTheme.LimeGreen)})
            card.addView(TextView(this).apply{text=row.second+" • "+row.third;textSize=10f;setTextColor(Color.WHITE)})
            panel.addView(card,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(6)})}
        val d=AlertDialog.Builder(this).setTitle("RIWAYAT TRANSAKSI").setView(ScrollView(this).apply{addView(panel)}).setPositiveButton("TUTUP",null).create()
        d.setOnShowListener{styleDialog(d)};d.show()
    }

    private fun changePinDialog(){
        val panel=settingsPanel()
        val old=settingsField(panel,"PIN LAMA","Masukkan PIN saat ini","").apply{inputType=InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD}
        val fresh=settingsField(panel,"PIN BARU","Minimal 4 angka","").apply{inputType=InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD}
        val confirm=settingsField(panel,"KONFIRMASI PIN BARU","Ulangi PIN baru","").apply{inputType=InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD}
        val d=AlertDialog.Builder(this).setTitle("KEAMANAN • PIN KASIR").setView(panel).setPositiveButton("SIMPAN PIN",null).setNegativeButton("BATAL",null).create()
        d.setOnShowListener {
            styleDialog(d)
            val save=d.getButton(-1)
            save.setOnClickListener {
                val value=fresh.text.toString()
                if(value.length<4||!value.all{it.isDigit()}){fresh.error="Minimal 4 angka";return@setOnClickListener}
                if(value!=confirm.text.toString()){confirm.error="PIN tidak sama";return@setOnClickListener}
                save.isEnabled=false
                lifecycleScope.launch {
                    val verified=AdminPinStore.verify(this@MainActivity,old.text.toString())
                    if(!verified.valid) {
                        old.error=if(verified.lockedForMs>0L) "Akses dikunci sementara" else "PIN lama salah"
                        save.isEnabled=true
                        return@launch
                    }
                    try {
                        AdminPinStore.setPin(this@MainActivity,value)
                        if(d.isShowing) d.dismiss()
                        Toast.makeText(this@MainActivity,"PIN berhasil diperbarui",Toast.LENGTH_SHORT).show()
                    } catch (_: Exception) {
                        save.isEnabled=true
                        Toast.makeText(this@MainActivity,"Gagal menyimpan PIN",Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
        d.show()
    }

    private fun persistSessions() {
        val array = JSONArray()
        units.forEach { u ->
            array.put(JSONObject().apply {
                put("id", u.id); put("running", u.isRunning); put("paused", u.isPaused)
                put("sessionId", u.sessionId)
                put("name", u.customerName); put("remaining", u.remainingSec)
                put("billed", u.billedSec); put("end", u.endAtMillis)
                put("mode", u.mode); put("startTimeMillis", u.startTimeMillis)
                put("accumulatedPausedMillis", u.accumulatedPausedMillis); put("pausedAtMillis", u.pausedAtMillis)
                put("expired", u.hasExpired); put("lastPrice", u.lastPrice); put("fnbTotal", u.fnbTotal)
                put("version", u.version); put("totalReducedMillis", u.totalReducedMillis)
                put("costAdjustment", u.costAdjustment); put("reductionAudit", u.reductionAudit)
            })
        }
        getSharedPreferences("sessions", MODE_PRIVATE).edit().putString("data", array.toString()).apply()
    }

    private fun restoreSessions() {
        val raw = getSharedPreferences("sessions", MODE_PRIVATE).getString("data", null) ?: return
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val item = arr.getJSONObject(i)
                val u = units.firstOrNull { it.id == item.optInt("id") } ?: continue
                u.isRunning = item.optBoolean("running")
                u.isPaused = item.optBoolean("paused")
                u.sessionId = item.optString("sessionId").takeIf { it.isNotBlank() } ?: if (u.isRunning) {
                    "legacy-${u.id}-${item.optLong("startTimeMillis")}-${item.optLong("end")}-${item.optLong("billed")}"
                } else ""
                u.customerName = item.optString("name")
                u.remainingSec = item.optLong("remaining")
                u.billedSec = item.optLong("billed")
                u.endAtMillis = item.optLong("end")
                val savedMode = item.optString("mode", "").uppercase(Locale.US)
                val legacyOpen24h = savedMode.isBlank() && item.optBoolean("running") && item.optLong("billed") == 86400L
                u.mode = if (savedMode == "OPEN" || legacyOpen24h) "OPEN" else "PAKET"
                u.startTimeMillis = item.optLong("startTimeMillis", if (legacyOpen24h) u.endAtMillis - 86400000L else 0L)
                if (legacyOpen24h) u.endAtMillis = 0L
                u.accumulatedPausedMillis = item.optLong("accumulatedPausedMillis", 0L)
                u.pausedAtMillis = item.optLong("pausedAtMillis", if (legacyOpen24h && item.optBoolean("paused")) System.currentTimeMillis() else 0L)
                u.hasExpired = item.optBoolean("expired")
                u.lastPrice = item.optLong("lastPrice")
                u.fnbTotal = item.optLong("fnbTotal", 0L).coerceAtLeast(0L)
                u.version = item.optLong("version", 0L).coerceAtLeast(0L)
                u.totalReducedMillis = item.optLong("totalReducedMillis", 0L).coerceAtLeast(0L)
                u.costAdjustment = item.optLong("costAdjustment", 0L).coerceAtLeast(0L)
                u.reductionAudit = item.optString("reductionAudit", "")
                if (getSharedPreferences("pending_reduce_time", MODE_PRIVATE).getString("unit_${u.id}", null) != null) pendingReduceUnits.add(u.id)
                if (u.isRunning && u.mode == "OPEN" && u.startTimeMillis > 0L) {
                    val stopAt = if (u.isPaused && u.pausedAtMillis > 0L) u.pausedAtMillis else System.currentTimeMillis()
                    u.billedSec = ((stopAt - u.startTimeMillis - u.accumulatedPausedMillis).coerceAtLeast(0L) / 1000L)
                    u.remainingSec = u.billedSec
                } else if (u.isRunning && !u.isPaused) {
                    u.remainingSec = ((u.endAtMillis - System.currentTimeMillis()).coerceAtLeast(0L) / 1000L)
                    if (u.remainingSec == 0L) {
                        // Expired while app was closed: record once after login.
                        // Keep it active here; ticker finalizes it after the dashboard appears.
                        u.endAtMillis = System.currentTimeMillis()
                    }
                }
            }
        } catch (_: Exception) { }
    }

    private fun getLocalIpAddress(): String {
        return try {
            @Suppress("DEPRECATION")
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION")
            val ip = wm.connectionInfo.ipAddress
            Formatter.formatIpAddress(ip).takeIf { it != "0.0.0.0" } ?: "Periksa Wi-Fi"
        } catch (_: Exception) { "Periksa Wi-Fi" }
    }

    private fun rupiah(value: Long): String =
        NumberFormat.getCurrencyInstance(Locale("in", "ID")).apply { maximumFractionDigits = 0 }.format(value)

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (::tvConnections.isInitialized) tvConnections.close()
        try { tts?.stop(); tts?.shutdown() } catch (_: Exception) { }
        tts = null
        ttsReady = false
        super.onDestroy()
    }

    private inner class BillingDb(context: Context) :
        android.database.sqlite.SQLiteOpenHelper(context, "elvano_billing.db", null, 2) {
        override fun onCreate(db: android.database.sqlite.SQLiteDatabase) {
            db.execSQL("""CREATE TABLE transactions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                session_id TEXT NOT NULL UNIQUE,
                unit_id INTEGER NOT NULL, unit_label TEXT NOT NULL,
                customer TEXT NOT NULL, billed_seconds INTEGER NOT NULL,
                amount INTEGER NOT NULL, reason TEXT NOT NULL, created_at INTEGER NOT NULL
            )""")
        }
        override fun onUpgrade(db: android.database.sqlite.SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            if (oldVersion < 2) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN session_id TEXT")
                db.execSQL("UPDATE transactions SET session_id = 'legacy-' || id WHERE session_id IS NULL OR session_id = ''")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_transactions_session_id ON transactions(session_id)")
            }
        }


        fun exportForCloud(): JSONArray {
            val rows = JSONArray()
            readableDatabase.rawQuery("SELECT session_id, unit_id, unit_label, customer, billed_seconds, amount, reason, created_at FROM transactions ORDER BY created_at ASC", null).use { cursor ->
                while (cursor.moveToNext()) rows.put(JSONObject()
                    .put("session_id", cursor.getString(0)).put("unit_id", cursor.getInt(1))
                    .put("unit_label", cursor.getString(2)).put("customer", cursor.getString(3))
                    .put("billed_seconds", cursor.getLong(4)).put("amount", cursor.getLong(5))
                    .put("reason", cursor.getString(6)).put("created_at", cursor.getLong(7)))
            }
            return rows
        }

        fun restoreFromCloud(rows: JSONArray): Int {
            require(rows.length() <= 250000) { "Jumlah transaksi backup tidak wajar." }
            val database = writableDatabase
            var inserted = 0
            database.beginTransaction()
            try {
                for (i in 0 until rows.length()) {
                    val row = rows.getJSONObject(i)
                    val sessionId = row.optString("session_id")
                    require(sessionId.isNotBlank() && sessionId.length <= 200) { "Session ID backup tidak valid." }
                    val values = android.content.ContentValues().apply {
                        put("session_id", sessionId); put("unit_id", row.getInt("unit_id"))
                        put("unit_label", row.getString("unit_label").take(100))
                        put("customer", row.getString("customer").take(200))
                        put("billed_seconds", row.getLong("billed_seconds").coerceAtLeast(0L))
                        put("amount", row.getLong("amount").coerceAtLeast(0L))
                        put("reason", row.getString("reason").take(200))
                        put("created_at", row.getLong("created_at").coerceAtLeast(0L))
                    }
                    if (database.insertWithOnConflict("transactions", null, values,
                        android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE) != -1L) inserted++
                }
                database.setTransactionSuccessful()
            } finally { database.endTransaction() }
            return inserted
        }

        fun insertTransaction(sessionId: String, id: Int, label: String, customer: String, seconds: Long, amount: Long, reason: String) {
            val values = android.content.ContentValues().apply {
                put("session_id", sessionId); put("unit_id", id); put("unit_label", label); put("customer", customer)
                put("billed_seconds", seconds); put("amount", amount); put("reason", reason)
                put("created_at", System.currentTimeMillis())
            }
            writableDatabase.insertWithOnConflict("transactions", null, values, android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE)
        }
        fun totalIncome(): Long = readableDatabase.rawQuery("SELECT COALESCE(SUM(amount),0) FROM transactions", null).use {
            if (it.moveToFirst()) it.getLong(0) else 0L
        }
        fun todayIncome(): Long = readableDatabase.rawQuery(
            "SELECT COALESCE(SUM(amount),0) FROM transactions WHERE date(created_at/1000,'unixepoch','localtime')=date('now','localtime')", null
        ).use { if (it.moveToFirst()) it.getLong(0) else 0L }
        fun transactionsForDate(date:String,unitFilter:Int):List<Quad<String,String,String,Long>> {
            val out=mutableListOf<Quad<String,String,String,Long>>()
            val extra=if(unitFilter>0) " AND unit_id = ?" else ""
            val args=if(unitFilter>0) arrayOf(date,unitFilter.toString()) else arrayOf(date)
            readableDatabase.rawQuery("SELECT unit_label,customer,datetime(created_at/1000,'unixepoch','localtime'),amount FROM transactions WHERE date(created_at/1000,'unixepoch','localtime')=?"+extra+" ORDER BY id DESC",args).use { c -> while(c.moveToNext()) out.add(Quad(c.getString(0),c.getString(1),c.getString(2),c.getLong(3))) }
            return out
        }
        fun searchTransactions(period:Int,type:String,query:String,offset:Int,limit:Int):List<HistoryRow>{
            val clauses=mutableListOf<String>(); val args=mutableListOf<String>()
            if(period==0) clauses.add("date(created_at/1000,'unixepoch','localtime')=date('now','localtime')")
            if(period==1) clauses.add("date(created_at/1000,'unixepoch','localtime')=date('now','localtime','-1 day')")
            if(type!="Semua"){clauses.add("unit_label LIKE ?");args.add("%"+type+"%")}
            if(query.isNotBlank()){clauses.add("(customer LIKE ? OR unit_label LIKE ? OR CAST(unit_id AS TEXT) LIKE ? OR CAST(amount AS TEXT) LIKE ?)");repeat(4){args.add("%"+query.trim()+"%")}}
            val where=if(clauses.isEmpty())"" else " WHERE "+clauses.joinToString(" AND ")
            val result=mutableListOf<HistoryRow>()
            readableDatabase.rawQuery("SELECT unit_label,customer,datetime(created_at/1000,'unixepoch','localtime'),amount,billed_seconds,unit_id,reason FROM transactions"+where+" ORDER BY created_at DESC LIMIT ? OFFSET ?",(args+listOf(limit.toString(),offset.toString())).toTypedArray()).use{c->while(c.moveToNext())result.add(HistoryRow(c.getString(0),c.getString(1),c.getString(2),c.getLong(3),c.getLong(4),c.getInt(5),c.getString(6)))}
            return result
        }
        fun latestTransactions(limit: Int): List<Quad<String, String, String, Long>> {
            val result = mutableListOf<Quad<String, String, String, Long>>()
            readableDatabase.rawQuery(
                "SELECT unit_label,customer,datetime(created_at/1000,'unixepoch','localtime'),amount FROM transactions ORDER BY id DESC LIMIT ?",
                arrayOf(limit.toString())
            ).use { c ->
                while (c.moveToNext()) result.add(Quad(c.getString(0), c.getString(1), c.getString(2), c.getLong(3)))
            }
            return result
        }
    }
    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
