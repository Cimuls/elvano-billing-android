package com.elvano.admin

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.format.Formatter
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.ceil

data class UnitState(
    val id: Int,
    val label: String,
    val hourlyRate: Long,
    var isOnline: Boolean = false,
    var isRunning: Boolean = false,
    var isPaused: Boolean = false,
    var customerName: String = "",
    var remainingSec: Long = 0L,
    var billedSec: Long = 0L,
    var endAtMillis: Long = 0L,
    var sessionId: String = ""
)

class MainActivity : AppCompatActivity() {
    // Unit definitions live in UnitCatalog so device labels and tariffs cannot drift apart.
    private val units = UnitCatalog.defaults.map { definition ->
        UnitState(
            id = definition.id,
            label = definition.displayLabel,
            hourlyRate = definition.hourlyRate
        )
    }

    private lateinit var db: BillingDb
    private lateinit var contentContainer: FrameLayout
    private lateinit var incomeSummaryView: TextView
    private lateinit var activeSummaryView: TextView
    private lateinit var serverStatusView: TextView
    private val handler = Handler(Looper.getMainLooper())
    private val unitViews = mutableMapOf<Int, UnitCardViews>()
    private var serverStarted = false
    private val tvConnectionReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: android.content.Intent?) {
            if (intent?.action != BillingRuntime.ACTION_TV_CONNECTION) return
            val id = intent.getIntExtra(BillingRuntime.EXTRA_UNIT_ID, -1)
            val online = intent.getBooleanExtra(BillingRuntime.EXTRA_ONLINE, false)
            val unit = units.firstOrNull { it.id == id } ?: return
            unit.isOnline = online
            updateUnitUI(unit)
            updateServerStatus()
            if (online) syncTvState(unit)
        }
    }
    private var selectedTab = AdminTab.DASHBOARD

    private enum class AdminTab(val title: String) {
        DASHBOARD("Dashboard"),
        TRANSACTIONS("Transaksi"),
        CUSTOMERS("Pelanggan"),
        REPORTS("Laporan"),
        SETTINGS("Pengaturan")
    }

    private data class UnitCardViews(
        val status: TextView,
        val timer: TextView,
        val info: TextView,
        val price: TextView
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = BillingDb(this)
        restoreSessions()
        ContextCompat.registerReceiver(this, tvConnectionReceiver, android.content.IntentFilter(BillingRuntime.ACTION_TV_CONNECTION), ContextCompat.RECEIVER_NOT_EXPORTED)
        showPinDialog()
    }

    private fun showPinDialog() {
        val input = EditText(this).apply {
            hint = "PIN kasir (default 1234)"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this)
            .setTitle("Login Kasir Elvano Station")
            .setView(input)
            .setCancelable(false)
            .setPositiveButton("MASUK") { _, _ ->
                if (input.text.toString() == getSharedPreferences("admin", MODE_PRIVATE).getString("pin", "1234")) {
                    initDashboard()
                    startBillingServer()
                    startTicker()
                } else {
                    Toast.makeText(this, "PIN salah", Toast.LENGTH_SHORT).show()
                    showPinDialog()
                }
            }
            .setNegativeButton("Keluar") { _, _ -> finish() }
            .show()
    }

    /** Root shell: persistent top bar, page container, and five-item bottom navigation. */
    private fun initDashboard() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ElvanoDesign.background)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(12))
            setBackgroundColor(ElvanoDesign.surface)
        }
        val brandRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val brand = TextView(this).apply {
            text = "ELVANO STATION"
            ElvanoDesign.styleText(this, 18f, ElvanoDesign.textPrimary, true)
            letterSpacing = 0.06f
        }
        val serverState = TextView(this).apply {
            text = "● MENYIAPKAN"
            ElvanoDesign.styleText(this, 10f, ElvanoDesign.textSecondary, true)
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        serverStatusView = serverState
        brandRow.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        brandRow.addView(serverState)
        val subtitle = TextView(this).apply {
            text = "PLAY  •  CONNECT  •  REPEAT"
            ElvanoDesign.styleText(this, 10f, ElvanoDesign.accent, true)
            letterSpacing = 0.12f
            setPadding(0, dp(5), 0, 0)
        }
        header.addView(brandRow)
        header.addView(subtitle)
        root.addView(header)

        contentContainer = FrameLayout(this).apply {
            setPadding(dp(16), dp(14), dp(16), dp(8))
        }
        root.addView(contentContainer, LinearLayout.LayoutParams(-1, 0, 1f))

        val bottomNav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(5), dp(7), dp(5), dp(7))
            setBackgroundColor(ElvanoDesign.surface)
        }
        AdminTab.values().forEach { tab ->
            val item = TextView(this).apply {
                text = tab.title
                gravity = Gravity.CENTER
                textSize = 10f
                setPadding(dp(2), dp(12), dp(2), dp(12))
                isClickable = true
                isFocusable = true
                setOnClickListener { selectTab(tab) }
                tag = "nav_${tab.name}"
            }
            bottomNav.addView(item, LinearLayout.LayoutParams(0, -2, 1f))
        }
        root.addView(bottomNav)
        setContentView(root)
        selectTab(AdminTab.DASHBOARD)
        updateBottomNavigation()
    }

    private fun selectTab(tab: AdminTab) {
        selectedTab = tab
        unitViews.clear()
        when (tab) {
            AdminTab.DASHBOARD -> renderDashboard()
            AdminTab.TRANSACTIONS -> renderTransactions()
            AdminTab.CUSTOMERS -> renderCustomers()
            AdminTab.REPORTS -> renderReports()
            AdminTab.SETTINGS -> renderSettings()
        }
        updateBottomNavigation()
    }

    private fun updateBottomNavigation() {
        val contentRoot = findViewById<FrameLayout>(android.R.id.content)
        val root = contentRoot.getChildAt(0) as? LinearLayout ?: return
        val nav = root.getChildAt(root.childCount - 1) as? LinearLayout ?: return
        AdminTab.values().forEach { tab ->
            val item = nav.findViewWithTag<TextView>("nav_${tab.name}") ?: return@forEach
            val active = selectedTab == tab
            item.setTextColor(if (active) ElvanoDesign.primary else ElvanoDesign.textSecondary)
            item.typeface = Typeface.create("sans-serif", if (active) Typeface.BOLD else Typeface.NORMAL)
            item.background = if (active) ElvanoDesign.rounded(this, ElvanoDesign.elevated, 12)
                else ElvanoDesign.rounded(this, Color.TRANSPARENT, 12)
        }
    }

    private fun renderDashboard() {
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = "Dashboard"
            ElvanoDesign.styleText(this, 23f, ElvanoDesign.textPrimary, true)
        }
        val ip = TextView(this).apply {
            text = "SERVER  ${getLocalIpAddress()}:8080"
            ElvanoDesign.styleText(this, 10f, ElvanoDesign.textSecondary, true)
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        titleRow.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        titleRow.addView(ip)
        page.addView(titleRow)

        val summaryRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, dp(12))
        }
        val incomeCard = summaryCard("PENDAPATAN HARI INI", rupiah(db.todayIncome()), ElvanoDesign.success)
        incomeSummaryView = incomeCard.second
        summaryRow.addView(incomeCard.first, LinearLayout.LayoutParams(0, dp(76), 1f))
        val activeCount = units.count { it.isRunning }
        val activeCard = summaryCard("UNIT BERMAIN", "$activeCount / 6", ElvanoDesign.primary)
        activeSummaryView = activeCard.second
        summaryRow.addView(activeCard.first, LinearLayout.LayoutParams(0, dp(76), 1f).apply {
            marginStart = dp(8)
        })
        page.addView(summaryRow)

        val section = TextView(this).apply {
            text = "STASIUN RENTAL"
            ElvanoDesign.styleText(this, 12f, ElvanoDesign.textSecondary, true)
            letterSpacing = 0.08f
            setPadding(0, dp(3), 0, dp(8))
        }
        page.addView(section)

        val scroll = ScrollView(this).apply { isFillViewport = false }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        units.forEach { unit ->
            list.addView(buildUnitCard(unit), LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(10)
            })
        }
        scroll.addView(list)
        page.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        contentContainer.removeAllViews()
        contentContainer.addView(page)
    }

    private fun summaryCard(label: String, value: String, valueColor: Int): Pair<View, TextView> {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = ElvanoDesign.outlined(this@MainActivity, ElvanoDesign.surface, ElvanoDesign.divider, 14)
        }
        val caption = TextView(this).apply {
            text = label
            ElvanoDesign.styleText(this, 9f, ElvanoDesign.textSecondary, true)
        }
        val amount = TextView(this).apply {
            text = value
            ElvanoDesign.styleText(this, 17f, valueColor, true)
            setPadding(0, dp(5), 0, 0)
        }
        card.addView(caption)
        card.addView(amount)
        return card to amount
    }

    private fun buildUnitCard(unit: UnitState): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(13), dp(14), dp(13))
            ElvanoDesign.applyCard(this@MainActivity, this)
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = unit.label
            ElvanoDesign.styleText(this, 16f, ElvanoDesign.textPrimary, true)
        }
        val status = TextView(this).apply {
            textSize = 10f
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            typeface = Typeface.DEFAULT_BOLD
        }
        top.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(status)
        val timer = TextView(this).apply {
            text = "00:00:00"
            textSize = 29f
            typeface = Typeface.MONOSPACE
            setTextColor(ElvanoDesign.primary)
            setPadding(0, dp(7), 0, dp(2))
        }
        val info = TextView(this).apply {
            textSize = 12f
            setTextColor(ElvanoDesign.textSecondary)
        }
        val price = TextView(this).apply {
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ElvanoDesign.success)
            setPadding(0, dp(5), 0, dp(9))
        }
        card.addView(top)
        card.addView(timer)
        card.addView(info)
        card.addView(price)

        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(actionButton(if (unit.isRunning) "KELOLA" else "MULAI", ElvanoDesign.primary) {
            if (unit.isRunning) showManageDialog(unit) else showStartDialog(unit)
        }, LinearLayout.LayoutParams(0, dp(44), 1f))
        actions.addView(actionButton(if (unit.isPaused) "LANJUT" else "PAUSE", ElvanoDesign.textSecondary) {
            togglePause(unit)
        }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginStart = dp(6) })
        actions.addView(actionButton("+30 MNT", ElvanoDesign.success) {
            addTime(unit, 1_800L)
        }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginStart = dp(6) })
        card.addView(actions)

        unitViews[unit.id] = UnitCardViews(status, timer, info, price)
        updateUnitUI(unit)
        return card
    }

    private fun actionButton(label: String, color: Int, action: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(color)
            background = ElvanoDesign.rounded(this@MainActivity, ElvanoDesign.elevated, 10)
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }

    private fun renderTransactions() {
        val page = pageColumn("Transaksi")
        val rows = db.latestTransactions(100)
        if (rows.isEmpty()) {
            page.addView(emptyState("Belum ada transaksi", "Transaksi rental yang selesai akan muncul di sini."))
        } else {
            rows.forEach { row ->
                val card = simpleInfoCard(row.first, "${row.second} • ${row.third}", rupiah(row.fourth))
                page.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
            }
        }
        contentContainer.removeAllViews()
        val scroll = ScrollView(this)
        scroll.addView(page)
        contentContainer.addView(scroll)
    }

    private fun renderCustomers() {
        val page = pageColumn("Pelanggan")
        val rows = db.latestTransactions(200)
        val customers = rows.map { it.second }.filter { it.isNotBlank() && it != "Player" }.distinct()
        if (customers.isEmpty()) {
            page.addView(emptyState("Belum ada data pelanggan", "Nama pelanggan akan tercatat dari transaksi rental."))
        } else {
            customers.forEach { name ->
                val visits = rows.count { it.second == name }
                page.addView(simpleInfoCard(name, "$visits transaksi tercatat", ""), LinearLayout.LayoutParams(-1, -2).apply {
                    bottomMargin = dp(8)
                })
            }
        }
        contentContainer.removeAllViews()
        val scroll = ScrollView(this)
        scroll.addView(page)
        contentContainer.addView(scroll)
    }

    private fun renderReports() {
        val page = pageColumn("Laporan")
        val today = db.todayIncome()
        val all = db.totalIncome()
        val sessions = db.latestTransactions(10000).size
        page.addView(simpleInfoCard("Pendapatan hari ini", "Akumulasi transaksi tanggal ini", rupiah(today)))
        page.addView(simpleInfoCard("Total pendapatan tersimpan", "Seluruh transaksi dalam database lokal", rupiah(all)),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        page.addView(simpleInfoCard("Transaksi tercatat", "Jumlah transaksi yang tersimpan", sessions.toString()),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        page.addView(TextView(this).apply {
            text = "Laporan berdasarkan database lokal perangkat. Sinkronisasi cloud belum diaktifkan."
            ElvanoDesign.styleText(this, 11f, ElvanoDesign.textSecondary)
            setPadding(0, dp(12), 0, 0)
        })
        contentContainer.removeAllViews()
        val scroll = ScrollView(this)
        scroll.addView(page)
        contentContainer.addView(scroll)
    }

    private fun renderSettings() {
        val page = pageColumn("Pengaturan")
        page.addView(simpleInfoCard("Server WebSocket", "Port 8080 • IP ${getLocalIpAddress()}", if (serverStarted) "AKTIF" else "TIDAK AKTIF"))
        page.addView(simpleInfoCard("Inventaris unit", "PS1–PS4: PS3 • PS5: PS4 • PS6: Steam Deck", "6 UNIT"))
        page.addView(simpleInfoCard("Tarif rental", "PS3 Rp5.000/jam • PS4 & Steam Deck Rp7.000/jam", "Pembulatan 30 menit"))
        val pinButton = actionButton("UBAH PIN KASIR", ElvanoDesign.primary) { changePinDialog() }
        page.addView(pinButton, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(12) })
        contentContainer.removeAllViews()
        val scroll = ScrollView(this)
        scroll.addView(page)
        contentContainer.addView(scroll)
    }

    private fun pageColumn(titleText: String): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val title = TextView(this@MainActivity).apply {
            text = titleText
            ElvanoDesign.styleText(this, 23f, ElvanoDesign.textPrimary, true)
            setPadding(0, 0, 0, dp(14))
        }
        addView(title)
    }

    private fun emptyState(title: String, message: String): View =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(28), dp(18), dp(28))
            background = ElvanoDesign.rounded(this@MainActivity, ElvanoDesign.surface, 14)
            addView(TextView(this@MainActivity).apply {
                text = title
                gravity = Gravity.CENTER
                ElvanoDesign.styleText(this, 15f, ElvanoDesign.textPrimary, true)
            })
            addView(TextView(this@MainActivity).apply {
                text = message
                gravity = Gravity.CENTER
                ElvanoDesign.styleText(this, 12f, ElvanoDesign.textSecondary)
                setPadding(0, dp(6), 0, 0)
            })
        }

    private fun simpleInfoCard(title: String, subtitle: String, value: String): View =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(13), dp(14), dp(13))
            ElvanoDesign.applyCard(this@MainActivity, this)
            addView(TextView(this@MainActivity).apply {
                text = title
                ElvanoDesign.styleText(this, 14f, ElvanoDesign.textPrimary, true)
            })
            if (subtitle.isNotBlank()) addView(TextView(this@MainActivity).apply {
                text = subtitle
                ElvanoDesign.styleText(this, 11f, ElvanoDesign.textSecondary)
                setPadding(0, dp(4), 0, 0)
            })
            if (value.isNotBlank()) addView(TextView(this@MainActivity).apply {
                text = value
                ElvanoDesign.styleText(this, 15f, ElvanoDesign.success, true)
                setPadding(0, dp(7), 0, 0)
            })
        }

    private fun dp(value: Int): Int = ElvanoDesign.dp(this, value)

    private fun startBillingServer() {
        if (serverStarted) return
        try {
            ContextCompat.startForegroundService(this, android.content.Intent(this, BillingForegroundService::class.java))
            serverStarted = true
            updateServerStatus()
            Toast.makeText(this, "Layanan billing aktif di latar belakang", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            serverStarted = false
            updateServerStatus()
            Toast.makeText(this, "Layanan billing gagal dimulai: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
    private fun updateServerStatus() {
        if (!::serverStatusView.isInitialized) return
        val online = units.count { it.isOnline }
        serverStatusView.text = if (serverStarted) "● SERVER AKTIF  $online/6 TV" else "● SERVER OFFLINE"
        serverStatusView.setTextColor(if (serverStarted) ElvanoDesign.success else ElvanoDesign.danger)
    }

    /**
     * Re-send the authoritative Admin session after a TV reconnects.
     * TV clients are displays only; Admin HP owns session and billing state.
     */
    private fun syncTvState(unit: UnitState) {
        if (!unit.isRunning) {
            BillingRuntime.sendAction(unit.id, "STOP")
            return
        }
        val remaining = if (unit.isPaused) unit.remainingSec else
            ((unit.endAtMillis - System.currentTimeMillis()).coerceAtLeast(0L) / 1000L)
        if (remaining <= 0L) {
            finishSession(unit, "Waktu habis")
            return
        }
        BillingRuntime.sendAction(unit.id, "START", unit.customerName, remaining)
        if (unit.isPaused) BillingRuntime.sendAction(unit.id, "PAUSE")
    }

    private fun startTicker() {
        handler.post(object : Runnable {
            override fun run() {
                val now = System.currentTimeMillis()
                units.forEach { unit ->
                    if (unit.isRunning && !unit.isPaused) {
                        unit.remainingSec = ceil(((unit.endAtMillis - now).coerceAtLeast(0L)) / 1000.0).toLong()
                        if (unit.remainingSec == 0L) finishSession(unit, "Waktu habis")
                        updateUnitUI(unit)
                    }
                }
                if (::incomeSummaryView.isInitialized) {
                    incomeSummaryView.text = rupiah(db.todayIncome())
                }
                if (::activeSummaryView.isInitialized) {
                    activeSummaryView.text = "${units.count { it.isRunning }} / 6"
                }
                handler.postDelayed(this, 1000L)
            }
        })
    }

    private fun showStartDialog(unit: UnitState) {
        if (unit.isRunning) {
            Toast.makeText(this, "Unit sedang digunakan", Toast.LENGTH_SHORT).show()
            return
        }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(8))
        }
        val name = EditText(this).apply {
            hint = "Nama pelanggan (opsional)"
            isSingleLine = true
        }
        val minutes = EditText(this).apply {
            hint = "Durasi (menit)"
            setText("60")
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val presets = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val preview = TextView(this).apply {
            ElvanoDesign.styleText(this, 13f, ElvanoDesign.success, true)
            setPadding(0, dp(10), 0, dp(4))
        }
        fun refreshPreview() {
            val mins = minutes.text.toString().toLongOrNull()
            preview.text = if (mins == null || mins <= 0L || mins > 1440L) {
                "Masukkan durasi 1–1440 menit"
            } else {
                val billable = PricingCalculator.roundedDurationSeconds(mins * 60L)
                "Ditagihkan: ${billable / 60L} menit • Estimasi: ${rupiah(PricingCalculator.calculate(unit.hourlyRate, billable))}"
            }
        }
        listOf(30L, 60L, 120L, 180L, 300L).forEach { preset ->
            val label = when (preset) {
                30L -> "30m"
                60L -> "1j"
                120L -> "2j"
                180L -> "3j"
                else -> "5j"
            }
            presets.addView(actionButton(label, ElvanoDesign.primary) {
                minutes.setText(preset.toString())
                minutes.setSelection(minutes.text.length)
                refreshPreview()
            }, LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                if (preset != 30L) marginStart = dp(5)
            })
        }
        minutes.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = refreshPreview()
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })
        layout.addView(TextView(this).apply {
            text = "${unit.label} • Tarif ${rupiah(unit.hourlyRate)}/jam"
            ElvanoDesign.styleText(this, 12f, ElvanoDesign.textSecondary)
        })
        layout.addView(name)
        layout.addView(TextView(this).apply {
            text = "PILIH DURASI"
            ElvanoDesign.styleText(this, 10f, ElvanoDesign.textSecondary, true)
            setPadding(0, dp(12), 0, dp(6))
        })
        layout.addView(presets)
        layout.addView(minutes)
        layout.addView(preview)
        refreshPreview()

        AlertDialog.Builder(this).setTitle("Quick Rental • ${unit.label}")
            .setView(layout)
            .setPositiveButton("MULAI RENTAL") { _, _ ->
                val mins = minutes.text.toString().toLongOrNull()
                if (mins == null || mins <= 0L || mins > 1440L) {
                    Toast.makeText(this, "Durasi harus 1–1440 menit", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                if (unit.isRunning) {
                    Toast.makeText(this, "Unit sudah memiliki sesi aktif", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val seconds = PricingCalculator.roundedDurationSeconds(mins * 60L)
                val customer = name.text.toString().trim().ifBlank { "Player" }
                unit.customerName = customer
                unit.sessionId = UUID.randomUUID().toString()
                unit.billedSec = seconds
                unit.remainingSec = seconds
                unit.endAtMillis = System.currentTimeMillis() + seconds * 1000L
                unit.isRunning = true
                unit.isPaused = false
                persistSessions()
                if (!BillingRuntime.sendAction(unit.id, "START", customer, seconds)) {
                    Toast.makeText(this, "TV ${unit.label} offline. Timer kasir tetap berjalan.", Toast.LENGTH_LONG).show()
                }
                updateUnitUI(unit)
                selectTab(AdminTab.DASHBOARD)
            }
            .setNegativeButton("BATAL", null)
            .show()
    }

    private fun showManageDialog(unit: UnitState) {
        if (!unit.isRunning) return
        val remaining = if (unit.isPaused) unit.remainingSec else
            ((unit.endAtMillis - System.currentTimeMillis()).coerceAtLeast(0L) / 1000L)
        val details = "Pelanggan: ${unit.customerName}\nStatus: ${if (unit.isPaused) "PAUSE" else "BERMAIN"}\nSisa waktu: ${formatDuration(remaining)}\nEstimasi tagihan: ${rupiah(calculatePrice(unit))}"
        val options = arrayOf(
            if (unit.isPaused) "Lanjutkan sesi" else "Pause sesi",
            "Tambah waktu",
            "Akhiri sesi"
        )
        AlertDialog.Builder(this)
            .setTitle(unit.label)
            .setMessage(details)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> togglePause(unit)
                    1 -> showAddTimeDialog(unit)
                    2 -> stopUnit(unit)
                }
            }
            .setNegativeButton("TUTUP", null)
            .show()
    }

    private fun showAddTimeDialog(unit: UnitState) {
        if (!unit.isRunning) return
        val options = arrayOf("+30 menit", "+1 jam", "+2 jam", "Durasi khusus")
        AlertDialog.Builder(this)
            .setTitle("Tambah waktu • ${unit.label}")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> addTime(unit, 30L * 60L)
                    1 -> addTime(unit, 60L * 60L)
                    2 -> addTime(unit, 120L * 60L)
                    3 -> showCustomAddTimeDialog(unit)
                }
            }
            .setNegativeButton("BATAL", null)
            .show()
    }

    private fun showCustomAddTimeDialog(unit: UnitState) {
        val input = EditText(this).apply {
            hint = "Menit tambahan"
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        AlertDialog.Builder(this)
            .setTitle("Durasi tambahan khusus")
            .setView(input)
            .setPositiveButton("LANJUT") { _, _ ->
                val minutes = input.text.toString().toLongOrNull()
                if (minutes == null || minutes <= 0L || minutes > 1440L) {
                    Toast.makeText(this, "Masukkan 1–1440 menit", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                addTime(unit, minutes * 60L)
            }
            .setNegativeButton("BATAL", null)
            .show()
    }

    private fun togglePause(unit: UnitState) {
        if (!unit.isRunning) return
        if (!unit.isPaused) {
            unit.remainingSec = ((unit.endAtMillis - System.currentTimeMillis()).coerceAtLeast(0L) / 1000L)
            if (unit.remainingSec == 0L) {
                finishSession(unit, "Waktu habis")
                return
            }
            unit.isPaused = true
            BillingRuntime.sendAction(unit.id, "PAUSE")
        } else {
            unit.isPaused = false
            unit.endAtMillis = System.currentTimeMillis() + unit.remainingSec * 1000L
            BillingRuntime.sendAction(unit.id, "RESUME")
        }
        persistSessions()
        updateUnitUI(unit)
    }

    private fun addTime(unit: UnitState, requestedSeconds: Long) {
        if (!unit.isRunning || requestedSeconds <= 0L) return
        val seconds = PricingCalculator.roundedDurationSeconds(requestedSeconds)
        val extraPrice = PricingCalculator.calculate(unit.hourlyRate, unit.billedSec + seconds) -
            PricingCalculator.calculate(unit.hourlyRate, unit.billedSec)
        AlertDialog.Builder(this)
            .setTitle("Konfirmasi tambah waktu")
            .setMessage("Tambahan: ${formatDuration(seconds)}\nBiaya tambahan: ${rupiah(extraPrice)}\nSesi ${if (unit.isPaused) "tetap dijeda" else "tetap berjalan"}.")
            .setNegativeButton("BATAL", null)
            .setPositiveButton("TAMBAH") { _, _ -> applyAddedTime(unit, seconds) }
            .show()
    }

    private fun applyAddedTime(unit: UnitState, seconds: Long) {
        if (!unit.isRunning) return
        if (!unit.isPaused) {
            unit.remainingSec = ((unit.endAtMillis - System.currentTimeMillis()).coerceAtLeast(0L) / 1000L)
            if (unit.remainingSec == 0L) {
                finishSession(unit, "Waktu habis")
                return
            }
        }
        unit.remainingSec += seconds
        unit.billedSec += seconds
        if (!unit.isPaused) unit.endAtMillis = System.currentTimeMillis() + unit.remainingSec * 1000L
        BillingRuntime.sendAction(unit.id, "ADD_TIME", seconds = seconds)
        persistSessions()
        updateUnitUI(unit)
        Toast.makeText(this, "Waktu ditambah ${formatDuration(seconds)}", Toast.LENGTH_SHORT).show()
    }

    private fun formatDuration(seconds: Long): String {
        val totalMinutes = (seconds.coerceAtLeast(0L) + 59L) / 60L
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return if (hours > 0L) "${hours} jam ${minutes} menit" else "${minutes} menit"
    }

    private fun stopUnit(unit: UnitState) {
        if (!unit.isRunning) return
        AlertDialog.Builder(this).setTitle("Akhiri sesi?")
            .setMessage("Sesi ${unit.label} • ${unit.customerName} akan dihentikan dan transaksi dicatat satu kali. TV ${if (unit.isOnline) "online" else "offline"}; status kasir tetap akan ditutup.")
            .setNegativeButton("BATAL", null)
            .setPositiveButton("STOP") { _, _ -> finishSession(unit, "Stop kasir") }
            .show()
    }

    private fun finishSession(unit: UnitState, reason: String) {
        if (!unit.isRunning) return
        val price = calculatePrice(unit)
        val inserted = db.insertTransaction(unit.sessionId, unit.id, unit.label, unit.customerName, unit.billedSec, price, reason)
        BillingRuntime.sendAction(unit.id, "STOP")
        unit.isRunning = false
        unit.isPaused = false
        unit.customerName = ""
        unit.sessionId = ""
        unit.remainingSec = 0L
        unit.billedSec = 0L
        unit.endAtMillis = 0L
        persistSessions()
        updateUnitUI(unit)
        Toast.makeText(this, if (inserted) "Transaksi tersimpan: ${rupiah(price)}" else "Sesi sudah tercatat; duplikasi dicegah.", Toast.LENGTH_SHORT).show()
        if (selectedTab == AdminTab.DASHBOARD) renderDashboard()
    }

    private fun calculatePrice(unit: UnitState): Long =
        PricingCalculator.calculate(unit.hourlyRate, unit.billedSec)

    private fun updateUnitUI(unit: UnitState) {
        val views = unitViews[unit.id] ?: return
        val connection = if (unit.isOnline) "TV ONLINE" else "TV OFFLINE"
        val session = when {
            !unit.isRunning -> "TERSEDIA"
            unit.isPaused -> "PAUSE"
            else -> "BERMAIN"
        }
        views.status.text = "● $session  •  $connection"
        views.status.setTextColor(
            when {
                !unit.isOnline -> ElvanoDesign.textSecondary
                unit.isRunning && !unit.isPaused -> ElvanoDesign.primary
                else -> ElvanoDesign.success
            }
        )
        val sec = unit.remainingSec.coerceAtLeast(0L)
        views.timer.text = String.format(Locale.US, "%02d:%02d:%02d", sec / 3600L, (sec % 3600L) / 60L, sec % 60L)
        views.info.text = when {
            !unit.isRunning -> "Siap menerima pelanggan"
            unit.isPaused -> "${unit.customerName}  •  TIMER DIJEDA"
            else -> "Pelanggan: ${unit.customerName}"
        }
        views.price.text = "Biaya berjalan: ${rupiah(calculatePrice(unit))}"
    }

    private fun changePinDialog() {
        val input = EditText(this).apply {
            hint = "PIN baru (minimal 4 angka)"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this).setTitle("Ubah PIN kasir").setView(input)
            .setPositiveButton("SIMPAN") { _, _ ->
                val pin = input.text.toString()
                if (pin.length < 4) {
                    Toast.makeText(this, "PIN minimal 4 angka", Toast.LENGTH_SHORT).show()
                } else {
                    getSharedPreferences("admin", MODE_PRIVATE).edit().putString("pin", pin).apply()
                    Toast.makeText(this, "PIN berhasil diperbarui", Toast.LENGTH_SHORT).show()
                }
            }.setNegativeButton("BATAL", null).show()
    }

    private fun persistSessions() {
        val array = JSONArray()
        units.forEach { unit ->
            array.put(JSONObject().apply {
                put("id", unit.id)
                put("sessionId", unit.sessionId)
                put("running", unit.isRunning)
                put("paused", unit.isPaused)
                put("name", unit.customerName)
                put("remaining", unit.remainingSec)
                put("billed", unit.billedSec)
                put("end", unit.endAtMillis)
            })
        }
        getSharedPreferences("sessions", MODE_PRIVATE).edit().putString("data", array.toString()).apply()
    }

    private fun restoreSessions() {
        val raw = getSharedPreferences("sessions", MODE_PRIVATE).getString("data", null) ?: return
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                val unit = units.firstOrNull { it.id == item.optInt("id") } ?: continue
                unit.isRunning = item.optBoolean("running")
                unit.isPaused = item.optBoolean("paused")
                unit.customerName = item.optString("name")
                unit.sessionId = item.optString("sessionId").ifBlank { if (item.optBoolean("running")) ("legacy-" + unit.id + "-" + item.optLong("end") + "-" + item.optLong("billed")) else "" }
                unit.remainingSec = item.optLong("remaining")
                unit.billedSec = item.optLong("billed")
                unit.endAtMillis = item.optLong("end")
                if (unit.isRunning && !unit.isPaused) {
                    unit.remainingSec = ((unit.endAtMillis - System.currentTimeMillis()).coerceAtLeast(0L) / 1000L)
                    if (unit.remainingSec == 0L) unit.endAtMillis = System.currentTimeMillis()
                }
            }
        } catch (_: Exception) {
            // Keep the app usable if an old/corrupt session snapshot cannot be parsed.
        }
    }

    private fun getLocalIpAddress(): String {
        return try {
            @Suppress("DEPRECATION")
            val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION")
            val ip = wifiManager.connectionInfo.ipAddress
            Formatter.formatIpAddress(ip).takeIf { it != "0.0.0.0" } ?: "Periksa Wi-Fi"
        } catch (_: Exception) {
            "Periksa Wi-Fi"
        }
    }

    private fun rupiah(value: Long): String =
        NumberFormat.getCurrencyInstance(Locale("in", "ID"))
            .apply { maximumFractionDigits = 0 }
            .format(value)

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        try { unregisterReceiver(tvConnectionReceiver) } catch (_: Exception) { }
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
                db.execSQL("UPDATE transactions SET session_id = 'legacy-' || id WHERE session_id IS NULL")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_transactions_session_id ON transactions(session_id)")
            }
        }

        fun insertTransaction(sessionId: String, id: Int, label: String, customer: String, seconds: Long, amount: Long, reason: String): Boolean {
            val values = android.content.ContentValues().apply {
                put("session_id", sessionId.ifBlank { UUID.randomUUID().toString() })
                put("unit_id", id)
                put("unit_label", label)
                put("customer", customer)
                put("billed_seconds", seconds)
                put("amount", amount)
                put("reason", reason)
                put("created_at", System.currentTimeMillis())
            }
            return writableDatabase.insertWithOnConflict("transactions", null, values, android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE) != -1L
        }

        fun totalIncome(): Long = readableDatabase.rawQuery(
            "SELECT COALESCE(SUM(amount),0) FROM transactions", null
        ).use { if (it.moveToFirst()) it.getLong(0) else 0L }

        fun todayIncome(): Long = readableDatabase.rawQuery(
            "SELECT COALESCE(SUM(amount),0) FROM transactions WHERE date(created_at/1000,'unixepoch','localtime')=date('now','localtime')",
            null
        ).use { if (it.moveToFirst()) it.getLong(0) else 0L }

        fun latestTransactions(limit: Int): List<Quad<String, String, String, Long>> {
            val result = mutableListOf<Quad<String, String, String, Long>>()
            readableDatabase.rawQuery(
                "SELECT unit_label,customer,datetime(created_at/1000,'unixepoch','localtime'),amount FROM transactions ORDER BY id DESC LIMIT ?",
                arrayOf(limit.toString())
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    result.add(Quad(cursor.getString(0), cursor.getString(1), cursor.getString(2), cursor.getLong(3)))
                }
            }
            return result
        }
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
