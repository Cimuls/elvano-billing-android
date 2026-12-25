package com.elvano.admin

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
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
        UnitState(1, "Unit 1", 5000),
        UnitState(2, "Unit 2", 5000),
        UnitState(3, "Unit 3", 5000),
        UnitState(4, "Unit 4", 7000),
        UnitState(5, "Unit 5", 7000),
        UnitState(6, "Unit 6", 7000)
    )
    private lateinit var server: BillingServer
    private lateinit var db: BillingDb
    private val handler = Handler(Looper.getMainLooper())
    private val unitViews = mutableMapOf<Int, UnitCardViews>()
    private var serverStarted = false
    private var totalIncome = 0L
    private var pendingMessageType = "opening"
    private var pendingImageBase64 = ""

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

        val messageActions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        messageActions.addView(Button(this).apply {
            text = "PESAN BUKA"; setOnClickListener { showMessageEditor("opening") }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        messageActions.addView(Button(this).apply {
            text = "PESAN TUTUP"; setOnClickListener { showMessageEditor("closing") }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        messageActions.addView(Button(this).apply {
            text = "PERINGATAN"; setOnClickListener { showAlertComposer() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(messageActions)

        root.addView(Button(this).apply {
            text = "ATUR OVERLAY TV"
            setOnClickListener { showOverlayStyleDialog() }
        }, LinearLayout.LayoutParams(-1, -2))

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
                if (online) sendOverlayStyleToUnit(unitId)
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
                } else {
                    sendSavedDisplayMessage(unit.id, "opening", "OPENING_MESSAGE")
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
        sendSavedDisplayMessage(unit.id, "closing", "CLOSING_MESSAGE")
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

    private fun showOverlayStyleDialog() {
        val prefs = getSharedPreferences("overlay_style", MODE_PRIVATE)
        val saved = try { JSONObject(prefs.getString("style", "{}") ?: "{}") } catch (_: Exception) { JSONObject() }
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(28, 12, 28, 8) }
        fun field(hintText: String, value: String, numeric: Boolean = false): EditText =
            EditText(this).apply {
                hint = hintText
                setText(value)
                if (numeric) inputType = InputType.TYPE_CLASS_NUMBER
            }
        val title = field("Judul overlay", saved.optString("headerText", "ELVANO STATION"))
        val headerColor = field("Warna judul (#38BDF8)", saved.optString("headerTextColor", "#38BDF8"))
        val headerSize = field("Ukuran judul (10–40)", saved.optInt("headerTextSize", 13).toString(), true)
        val timerColor = field("Warna angka timer (#FFFFFF)", saved.optString("timerTextColor", "#FFFFFF"))
        val timerSize = field("Ukuran angka timer (18–72)", saved.optInt("timerTextSize", 24).toString(), true)
        val bgColor = field("Warna latar overlay (#0F172A)", saved.optString("backgroundColor", "#0F172A"))
        val alpha = field("Transparansi latar (20–100)", saved.optInt("backgroundAlpha", 80).toString(), true)
        listOf(title, headerColor, headerSize, timerColor, timerSize, bgColor, alpha).forEach { layout.addView(it) }
        AlertDialog.Builder(this).setTitle("Kustomisasi Overlay TV")
            .setView(ScrollView(this).apply { addView(layout) })
            .setPositiveButton("SIMPAN & TERAPKAN") { _, _ ->
                val hc = headerColor.text.toString().trim().ifBlank { "#38BDF8" }
                val tc = timerColor.text.toString().trim().ifBlank { "#FFFFFF" }
                val bc = bgColor.text.toString().trim().ifBlank { "#0F172A" }
                try { Color.parseColor(hc); Color.parseColor(tc); Color.parseColor(bc) }
                catch (_: Exception) {
                    Toast.makeText(this, "Format warna harus seperti #RRGGBB", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                val json = JSONObject().apply {
                    put("action", "OVERLAY_STYLE")
                    put("headerText", title.text.toString().trim().ifBlank { "ELVANO STATION" })
                    put("headerTextColor", hc)
                    put("headerTextSize", (headerSize.text.toString().toIntOrNull() ?: 13).coerceIn(10, 40))
                    put("timerTextColor", tc)
                    put("timerTextSize", (timerSize.text.toString().toIntOrNull() ?: 24).coerceIn(18, 72))
                    put("backgroundColor", bc)
                    put("backgroundAlpha", (alpha.text.toString().toIntOrNull() ?: 80).coerceIn(20, 100))
                }
                prefs.edit().putString("style", json.toString()).apply()
                val count = server.sendDisplayMessage(null, json)
                Toast.makeText(this, "Pengaturan tersimpan dan dikirim ke $count TV online", Toast.LENGTH_LONG).show()
            }.setNegativeButton("BATAL", null).show()
    }

    private fun sendOverlayStyleToUnit(unitId: Int) {
        val raw = getSharedPreferences("overlay_style", MODE_PRIVATE).getString("style", null) ?: return
        try { server.sendDisplayMessage(unitId, JSONObject(raw).apply { put("action", "OVERLAY_STYLE") }) }
        catch (_: Exception) { }
    }

    private fun showMessageEditor(type: String) {
        pendingMessageType = type
        val prefs = getSharedPreferences("display_messages", MODE_PRIVATE)
        val raw = prefs.getString(type, null)
        val saved = try { if (raw.isNullOrBlank()) JSONObject() else JSONObject(raw) } catch (_: Exception) { JSONObject() }
        pendingImageBase64 = saved.optString("imageBase64", "")
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 12, 28, 8)
        }
        val message = EditText(this).apply {
            hint = if (type == "opening") "Contoh: Selamat bermain di Elvano Station!" else "Contoh: Terima kasih sudah bermain!"
            setText(saved.optString("text", ""))
            minLines = 2
        }
        val background = EditText(this).apply {
            hint = "Warna latar (#0F172A)"
            setText(saved.optString("backgroundColor", "#0F172A"))
        }
        val foreground = EditText(this).apply {
            hint = "Warna tulisan (#FFFFFF)"
            setText(saved.optString("textColor", "#FFFFFF"))
        }
        val size = EditText(this).apply {
            hint = "Ukuran tulisan (18–64)"
            setText(saved.optInt("textSize", 34).toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val imageStatus = TextView(this).apply {
            text = if (pendingImageBase64.isNotBlank()) "Gambar sudah dipilih" else "Belum ada gambar"
            setTextColor(Color.LTGRAY)
        }
        val pickImage = Button(this).apply {
            text = "PILIH / GANTI GAMBAR"
            setOnClickListener {
                val intent = Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }
                startActivityForResult(Intent.createChooser(intent, "Pilih gambar pesan"), 7101)
            }
        }
        val clearImage = Button(this).apply {
            text = "HAPUS GAMBAR"
            setOnClickListener {
                pendingImageBase64 = ""
                imageStatus.text = "Gambar dihapus"
                imageStatus.tag = "cleared"
            }
        }
        layout.addView(message); layout.addView(background); layout.addView(foreground)
        layout.addView(size); layout.addView(imageStatus); layout.addView(pickImage); layout.addView(clearImage)
        AlertDialog.Builder(this)
            .setTitle(if (type == "opening") "Atur Pesan Pembuka" else "Atur Pesan Penutup")
            .setView(layout)
            .setPositiveButton("SIMPAN") { _, _ ->
                val bg = background.text.toString().trim().ifBlank { "#0F172A" }
                val fg = foreground.text.toString().trim().ifBlank { "#FFFFFF" }
                try { Color.parseColor(bg); Color.parseColor(fg) } catch (_: Exception) {
                    Toast.makeText(this, "Format warna harus seperti #RRGGBB", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                val json = JSONObject().apply {
                    put("action", if (type == "opening") "OPENING_MESSAGE" else "CLOSING_MESSAGE")
                    put("text", message.text.toString())
                    put("backgroundColor", bg); put("textColor", fg)
                    put("textSize", (size.text.toString().toIntOrNull() ?: 34).coerceIn(18, 64))
                    if (imageStatus.tag != "cleared") {
                        if (pendingImageBase64.isNotBlank()) put("imageBase64", pendingImageBase64)
                    }
                    put("durationMs", 8000L)
                }
                prefs.edit().putString(type, json.toString()).apply()
                Toast.makeText(this, "Pesan berhasil disimpan", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("BATAL", null)
            .show()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 7101 || resultCode != RESULT_OK || data?.data == null) return
        try {
            val bitmap = contentResolver.openInputStream(data.data!!)?.use { BitmapFactory.decodeStream(it) }
                ?: throw IllegalArgumentException("Gambar tidak dapat dibaca")
            val maxSide = 1280
            val scale = minOf(1f, maxSide.toFloat() / maxOf(bitmap.width, bitmap.height))
            val resized = if (scale < 1f) Bitmap.createScaledBitmap(
                bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1), true
            ) else bitmap
            val output = java.io.ByteArrayOutputStream()
            resized.compress(Bitmap.CompressFormat.JPEG, 78, output)
            val encoded = Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
            val prefs = getSharedPreferences("display_messages", MODE_PRIVATE)
            val old = try { JSONObject(prefs.getString(pendingMessageType, "{}") ?: "{}") } catch (_: Exception) { JSONObject() }
            pendingImageBase64 = encoded
            old.put("imageBase64", encoded)
            prefs.edit().putString(pendingMessageType, old.toString()).apply()
            Toast.makeText(this, "Gambar dipilih. Buka kembali pengaturan pesan lalu simpan.", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Gagal memuat gambar: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun sendSavedDisplayMessage(unitId: Int, type: String, action: String) {
        val raw = getSharedPreferences("display_messages", MODE_PRIVATE).getString(type, null) ?: return
        try {
            val json = JSONObject(raw).apply { put("action", action) }
            server.sendDisplayMessage(unitId, json)
        } catch (_: Exception) { }
    }

    private fun showAlertComposer() {
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(28, 12, 28, 8) }
        val message = EditText(this).apply { hint = "Tulis peringatan untuk pelanggan"; minLines = 2 }
        val target = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("Semua unit", "Unit 1", "Unit 2", "Unit 3", "Unit 4", "Unit 5", "Unit 6"))
        }
        val background = EditText(this).apply { hint = "Warna latar (#B91C1C)"; setText("#B91C1C") }
        val foreground = EditText(this).apply { hint = "Warna tulisan (#FFFFFF)"; setText("#FFFFFF") }
        layout.addView(message); layout.addView(target); layout.addView(background); layout.addView(foreground)
        AlertDialog.Builder(this).setTitle("Kirim Peringatan")
            .setView(layout)
            .setPositiveButton("KIRIM") { _, _ ->
                if (message.text.isBlank()) {
                    Toast.makeText(this, "Isi pesan peringatan terlebih dahulu", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val bg = background.text.toString().trim()
                val fg = foreground.text.toString().trim()
                try { Color.parseColor(bg); Color.parseColor(fg) } catch (_: Exception) {
                    Toast.makeText(this, "Format warna harus seperti #RRGGBB", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                val json = JSONObject().apply {
                    put("action", "ALERT"); put("text", message.text.toString())
                    put("backgroundColor", bg); put("textColor", fg)
                    put("textSize", 34); put("durationMs", 10000L)
                }
                val selected = target.selectedItemPosition
                val count = server.sendDisplayMessage(if (selected == 0) null else selected, json)
                Toast.makeText(this, "Peringatan dikirim ke $count TV", Toast.LENGTH_SHORT).show()
            }.setNegativeButton("BATAL", null).show()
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
