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
import org.json.JSONArray
import org.json.JSONObject
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.ceil

data class UnitState(
    val id: Int,
    val label: String,
    val hourlyRate: Int,
    var isOnline: Boolean = false,
    var isRunning: Boolean = false,
    var isPaused: Boolean = false,
    var customerName: String = "",
    var remainingSec: Long = 0L,
    var billedSec: Long = 0L,
    var endAtMillis: Long = 0L
)

class MainActivity : AppCompatActivity() {
    private val units = listOf(
        UnitState(1, "Unit 1 • PS3", 5000),
        UnitState(2, "Unit 2 • PS3", 5000),
        UnitState(3, "Unit 3 • PS3", 5000),
        UnitState(4, "Unit 4 • PS4", 7000),
        UnitState(5, "Unit 5 • PS4", 7000),
        UnitState(6, "Unit 6 • Steam Deck", 7000)
    )
    private lateinit var server: BillingServer
    private lateinit var db: BillingDb
    private val handler = Handler(Looper.getMainLooper())
    private val unitViews = mutableMapOf<Int, UnitCardViews>()
    private var serverStarted = false
    private var totalIncome = 0L

    private data class UnitCardViews(
        val status: TextView, val timer: TextView, val info: TextView, val price: TextView
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = BillingDb(this)
        totalIncome = db.totalIncome()
        restoreSessions()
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

    private fun initDashboard() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(10, 15, 28))
            setPadding(16, 16, 16, 12)
        }
        val header = TextView(this).apply {
            text = "ELVANO STATION • KASIR\nWebSocket: ${getLocalIpAddress()}:8080"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(56, 189, 248))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 8)
        }
        root.addView(header)
        val summary = TextView(this).apply {
            text = "PENDAPATAN HARI INI: ${rupiah(db.todayIncome())}"
            tag = "income_summary"
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(74, 222, 128))
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 12)
        }
        root.addView(summary)
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(Button(this).apply {
            text = "RIWAYAT"; setOnClickListener { showHistoryDialog() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(Button(this).apply {
            text = "UBAH PIN"; setOnClickListener { changePinDialog() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(actions)

        val scroll = ScrollView(this)
        val grid = GridLayout(this).apply { columnCount = 2 }
        units.forEach { unit ->
            val card = buildUnitCard(unit)
            val params = GridLayout.LayoutParams().apply {
                width = 0
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(5, 5, 5, 5)
            }
            grid.addView(card, params)
        }
        scroll.addView(grid)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun buildUnitCard(unit: UnitState): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(30, 41, 59))
            setPadding(10, 10, 10, 10)
        }
        val title = TextView(this).apply {
            text = unit.label; textSize = 14f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        }
        val status = TextView(this).apply { textSize = 11f }
        val timer = TextView(this).apply {
            text = "00:00:00"; textSize = 21f; typeface = Typeface.MONOSPACE
            setTextColor(Color.rgb(56, 189, 248))
        }
        val info = TextView(this).apply { textSize = 12f; setTextColor(Color.LTGRAY) }
        val price = TextView(this).apply {
            textSize = 13f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(74, 222, 128))
        }
        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row1.addView(Button(this).apply {
            text = "START"; setOnClickListener { showStartDialog(unit) }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        row1.addView(Button(this).apply {
            text = "PAUSE / LANJUT"; setOnClickListener { togglePause(unit) }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row2.addView(Button(this).apply {
            text = "+15 MENIT"; setOnClickListener { addTime(unit, 900L) }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        row2.addView(Button(this).apply {
            text = "STOP"; setOnClickListener { stopUnit(unit) }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        card.addView(title); card.addView(status); card.addView(timer)
        card.addView(info); card.addView(price); card.addView(row1); card.addView(row2)
        unitViews[unit.id] = UnitCardViews(status, timer, info, price)
        updateUnitUI(unit)
        return card
    }

    private fun startBillingServer() {
        if (serverStarted) return
        server = BillingServer(8080) { unitId, online ->
            runOnUiThread {
                val unit = units.firstOrNull { it.id == unitId } ?: return@runOnUiThread
                unit.isOnline = online
                updateUnitUI(unit)
            }
        }
        try {
            server.start()
            serverStarted = true
            Toast.makeText(this, "Server TV aktif di port 8080", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Server gagal aktif: ${e.message}", Toast.LENGTH_LONG).show()
        }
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
                (findViewById<View>(android.R.id.content) as? LinearLayout)
                    ?.findViewWithTag<TextView>("income_summary")
                    ?.text = "PENDAPATAN HARI INI: ${rupiah(db.todayIncome())}"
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
            orientation = LinearLayout.VERTICAL; setPadding(28, 12, 28, 8)
        }
        val name = EditText(this).apply { hint = "Nama pelanggan" }
        val minutes = EditText(this).apply {
            hint = "Durasi menit"; setText("60"); inputType = InputType.TYPE_CLASS_NUMBER
        }
        layout.addView(name); layout.addView(minutes)
        AlertDialog.Builder(this).setTitle("Mulai ${unit.label}").setView(layout)
            .setPositiveButton("MULAI") { _, _ ->
                val mins = minutes.text.toString().toLongOrNull()
                if (mins == null || mins <= 0L || mins > 1440L) {
                    Toast.makeText(this, "Durasi harus 1–1440 menit", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val customer = name.text.toString().trim().ifBlank { "Player" }
                val seconds = mins * 60L
                unit.customerName = customer
                unit.billedSec = seconds
                unit.remainingSec = seconds
                unit.endAtMillis = System.currentTimeMillis() + seconds * 1000L
                unit.isRunning = true; unit.isPaused = false
                persistSessions()
                if (!server.sendAction(unit.id, "START", customer, seconds)) {
                    Toast.makeText(this, "TV Unit ${unit.id} offline. Timer kasir tetap berjalan.", Toast.LENGTH_LONG).show()
                }
                updateUnitUI(unit)
            }.setNegativeButton("BATAL", null).show()
    }

    private fun togglePause(unit: UnitState) {
        if (!unit.isRunning) return
        if (!unit.isPaused) {
            unit.remainingSec = ((unit.endAtMillis - System.currentTimeMillis()).coerceAtLeast(0L) / 1000L)
            if (unit.remainingSec == 0L) { finishSession(unit, "Waktu habis"); return }
            unit.isPaused = true
            server.sendAction(unit.id, "PAUSE")
        } else {
            unit.isPaused = false
            unit.endAtMillis = System.currentTimeMillis() + unit.remainingSec * 1000L
            server.sendAction(unit.id, "RESUME")
        }
        persistSessions(); updateUnitUI(unit)
    }

    private fun addTime(unit: UnitState, seconds: Long) {
        if (!unit.isRunning) return
        if (!unit.isPaused) unit.remainingSec =
            ((unit.endAtMillis - System.currentTimeMillis()).coerceAtLeast(0L) / 1000L)
        unit.remainingSec += seconds
        unit.billedSec += seconds
        if (!unit.isPaused) unit.endAtMillis = System.currentTimeMillis() + unit.remainingSec * 1000L
        server.sendAction(unit.id, "ADD_TIME", seconds = seconds)
        persistSessions(); updateUnitUI(unit)
    }

    private fun stopUnit(unit: UnitState) {
        if (!unit.isRunning) return
        AlertDialog.Builder(this).setTitle("Akhiri sesi?")
            .setMessage("Transaksi ${unit.customerName} akan dicatat.")
            .setNegativeButton("BATAL", null)
            .setPositiveButton("STOP") { _, _ -> finishSession(unit, "Stop kasir") }
            .show()
    }

    private fun finishSession(unit: UnitState, reason: String) {
        if (!unit.isRunning) return
        val price = calculatePrice(unit)
        db.insertTransaction(unit.id, unit.label, unit.customerName, unit.billedSec, price, reason)
        totalIncome = db.totalIncome()
        server.sendAction(unit.id, "STOP")
        unit.isRunning = false; unit.isPaused = false
        unit.customerName = ""; unit.remainingSec = 0L; unit.billedSec = 0L; unit.endAtMillis = 0L
        persistSessions(); updateUnitUI(unit)
        Toast.makeText(this, "Transaksi tersimpan: ${rupiah(price)}", Toast.LENGTH_SHORT).show()
    }

    private fun calculatePrice(unit: UnitState): Long {
        if (unit.billedSec <= 0L) return 0L
        val halfHours = ceil(unit.billedSec / 1800.0).toLong()
        return halfHours * (unit.hourlyRate / 2L)
    }

    private fun updateUnitUI(unit: UnitState) {
        val v = unitViews[unit.id] ?: return
        v.status.text = if (unit.isOnline) "● ONLINE" else "● OFFLINE"
        v.status.setTextColor(if (unit.isOnline) Color.rgb(74, 222, 128) else Color.rgb(248, 113, 113))
        val sec = unit.remainingSec.coerceAtLeast(0L)
        v.timer.text = String.format(Locale.US, "%02d:%02d:%02d", sec / 3600L, (sec % 3600L) / 60L, sec % 60L)
        v.info.text = when {
            !unit.isRunning -> "Standby"
            unit.isPaused -> "${unit.customerName} • PAUSE"
            else -> unit.customerName
        }
        v.price.text = "Biaya: ${rupiah(calculatePrice(unit))}"
    }

    private fun showHistoryDialog() {
        val rows = db.latestTransactions(100)
        val content = if (rows.isEmpty()) "Belum ada transaksi." else rows.joinToString("\n\n") {
            "${it.first}\n${it.second} • ${it.third}\n${rupiah(it.fourth)}"
        }
        AlertDialog.Builder(this)
            .setTitle("Riwayat • Total pendapatan: ${rupiah(db.totalIncome())}")
            .setMessage(content).setPositiveButton("TUTUP", null).show()
    }

    private fun changePinDialog() {
        val input = EditText(this).apply {
            hint = "PIN baru (minimal 4 angka)"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this).setTitle("Ubah PIN kasir").setView(input)
            .setPositiveButton("SIMPAN") { _, _ ->
                val pin = input.text.toString()
                if (pin.length < 4) Toast.makeText(this, "PIN minimal 4 angka", Toast.LENGTH_SHORT).show()
                else {
                    getSharedPreferences("admin", MODE_PRIVATE).edit().putString("pin", pin).apply()
                    Toast.makeText(this, "PIN berhasil diperbarui", Toast.LENGTH_SHORT).show()
                }
            }.setNegativeButton("BATAL", null).show()
    }

    private fun persistSessions() {
        val array = JSONArray()
        units.forEach { u ->
            array.put(JSONObject().apply {
                put("id", u.id); put("running", u.isRunning); put("paused", u.isPaused)
                put("name", u.customerName); put("remaining", u.remainingSec)
                put("billed", u.billedSec); put("end", u.endAtMillis)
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
                u.customerName = item.optString("name")
                u.remainingSec = item.optLong("remaining")
                u.billedSec = item.optLong("billed")
                u.endAtMillis = item.optLong("end")
                if (u.isRunning && !u.isPaused) {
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
        if (serverStarted) {
            try { server.closeServer() } catch (_: Exception) {}
            serverStarted = false
        }
        super.onDestroy()
    }

    private inner class BillingDb(context: Context) :
        android.database.sqlite.SQLiteOpenHelper(context, "elvano_billing.db", null, 1) {
        override fun onCreate(db: android.database.sqlite.SQLiteDatabase) {
            db.execSQL("""CREATE TABLE transactions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                unit_id INTEGER NOT NULL, unit_label TEXT NOT NULL,
                customer TEXT NOT NULL, billed_seconds INTEGER NOT NULL,
                amount INTEGER NOT NULL, reason TEXT NOT NULL, created_at INTEGER NOT NULL
            )""")
        }
        override fun onUpgrade(db: android.database.sqlite.SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

        fun insertTransaction(id: Int, label: String, customer: String, seconds: Long, amount: Long, reason: String) {
            val values = android.content.ContentValues().apply {
                put("unit_id", id); put("unit_label", label); put("customer", customer)
                put("billed_seconds", seconds); put("amount", amount); put("reason", reason)
                put("created_at", System.currentTimeMillis())
            }
            writableDatabase.insert("transactions", null, values)
        }
        fun totalIncome(): Long = readableDatabase.rawQuery("SELECT COALESCE(SUM(amount),0) FROM transactions", null).use {
            if (it.moveToFirst()) it.getLong(0) else 0L
        }
        fun todayIncome(): Long = readableDatabase.rawQuery(
            "SELECT COALESCE(SUM(amount),0) FROM transactions WHERE date(created_at/1000,'unixepoch','localtime')=date('now','localtime')", null
        ).use { if (it.moveToFirst()) it.getLong(0) else 0L }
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
