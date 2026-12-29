package com.elvano.tvclient

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.elvano.tvclient.model.TvDisplayConfig
import com.elvano.tvclient.ui.TvFocusStyle
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

class MainActivity : AppCompatActivity() {
    private val prefs by lazy { getSharedPreferences("elvano_tv", Context.MODE_PRIVATE) }
    private lateinit var unitInput: EditText
    private lateinit var consoleSpinner: Spinner
    private lateinit var ipValue: TextView
    private lateinit var portPill: TextView
    private lateinit var serverPill: TextView
    private lateinit var footerStatus: TextView
    private lateinit var qrView: ImageView
    private var pairingStatusView: TextView? = null
    private var pairingUnitView: TextView? = null
    private val readinessRows = mutableListOf<Pair<TextView, TextView>>()
    private val readinessHandler = Handler(Looper.getMainLooper())
    private var isActivityResumed = false
    private var waitingForOverlayPermission = false
    // True only when the explicit 15-second preview button initiated the Activity exit.
    private var closingForTimerTest = false
    private val readinessRefresh = object : Runnable {
        override fun run() {
            updateReadiness()
            if (isActivityResumed) readinessHandler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        applyImmersiveMode()
        setContentView(createScreen())
        if (prefs.getBoolean("configured", false) && checkOverlayPermission()) {
            startHostService(prefs.getInt("unit_id", 1))
        }
        enterKioskMode()
    }


    /**
     * Pairing-first landing screen. The original configuration UI is retained
     * unchanged in createLegacyScreen() and remains one click away.
     */
    private fun createScreen(): View {
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.rgb(5, 9, 17))
            addView(HudBackdrop(this@MainActivity), FrameLayout.LayoutParams(-1, -1))
        }
        val safe = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(28), dp(18), dp(28), dp(18))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val logoId = resources.getIdentifier("wordmark_elvano", "drawable", packageName)
            .takeIf { it != 0 } ?: resources.getIdentifier("elvano_logo_header", "drawable", packageName)
        header.addView(ImageView(this).apply {
            if (logoId != 0) setImageResource(logoId) else contentDescription = "ELVANO STATION"
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(dp(190), dp(52)))
        header.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        val unit = prefs.getInt("unit_id", 1)
        val console = prefs.getString("console_type", "").orEmpty().ifBlank {
            when (unit) { in 1..4 -> "PS3"; 5 -> "PS4"; else -> "STEAM DECK" }
        }
        pairingUnitView = label("U$unit  •  $console", 19f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(8), dp(20), dp(8))
            background = rounded(0xFF101A2B.toInt(), C.BLUE, 4)
        }
        header.addView(pairingUnitView, LinearLayout.LayoutParams(-2, dp(42)))
        safe.addView(header, LinearLayout.LayoutParams(-1, dp(56)).apply { bottomMargin = dp(12) })

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(22), dp(18), dp(22), dp(16))
            background = rounded(0xFF121826.toInt(), C.BLUE, 16)
        }
        val title = label("HUBUNGKAN TV CLIENT", 30f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.025f
        }
        hero.addView(title, LinearLayout.LayoutParams(-1, dp(48)))
        pairingStatusView = label("●  MENUNGGU KONEKSI ADMIN", 16f, C.SECONDARY, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(9), dp(16), dp(9))
            background = rounded(0xFF1A2233.toInt(), C.BORDER, 9)
            alpha = 0.92f
        }
        hero.addView(pairingStatusView, LinearLayout.LayoutParams(-2, dp(40)).apply { topMargin = dp(4); bottomMargin = dp(18) })
        pairingStatusView?.let { view ->
            android.animation.ObjectAnimator.ofFloat(view, View.ALPHA, 0.72f, 1f).apply {
                duration = 1100L
                repeatCount = android.animation.ValueAnimator.INFINITE
                repeatMode = android.animation.ValueAnimator.REVERSE
                start()
            }
        }

        val pairingRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val qrFrame = FrameLayout(this).apply {
            setBackgroundColor(Color.WHITE)
            setPadding(dp(13), dp(13), dp(13), dp(13))
        }
        qrView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "QR pairing Admin HP"
            setImageBitmap(createPairingQr())
        }
        qrFrame.addView(qrView, FrameLayout.LayoutParams(-1, -1))
        pairingRow.addView(qrFrame, LinearLayout.LayoutParams(dp(190), dp(190)).apply { rightMargin = dp(18) })

        val details = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = rounded(0xFF080D17.toInt(), C.BORDER, 12)
        }
        details.addView(label("SCAN QR DARI ADMIN HP", 13f, C.BLUE_GLOW, true).apply {
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(-1, dp(30)))
        details.addView(label("BUKA ELVANO ADMIN", 18f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(-1, dp(38)))
        details.addView(label("Pilih unit lalu hubungkan", 13f, C.SECONDARY).apply {
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(-1, dp(28)))
        portPill = label(connectionAddress(), 15f, C.BLUE_GLOW, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = rounded(0xFF101A2B.toInt(), C.BLUE, 8)
        }
        details.addView(portPill, LinearLayout.LayoutParams(-1, dp(42)).apply { topMargin = dp(10) })
        pairingRow.addView(details, LinearLayout.LayoutParams(0, dp(190), 1f))
        hero.addView(pairingRow, LinearLayout.LayoutParams(-1, dp(190)))

        val footerBar = label("BUKA ELVANO ADMIN   •   PILIH UNIT   •   HUBUNGKAN", 14f, C.SECONDARY, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = rounded(0xFF1A2233.toInt(), C.BORDER, 7)
        }
        hero.addView(footerBar, LinearLayout.LayoutParams(-1, dp(42)).apply { topMargin = dp(16) })
        content.addView(hero, LinearLayout.LayoutParams(0, -1, 0.64f).apply { rightMargin = dp(16) })

        val right = FrameLayout(this)
        val mascotId = resources.getIdentifier("elvan_ready_fu", "drawable", packageName)
            .takeIf { it != 0 } ?: resources.getIdentifier("elvano_mascot_headset", "drawable", packageName)
        val mascot = ImageView(this).apply {
            if (mascotId != 0) setImageResource(mascotId)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Maskot Elvano Station"
        }
        right.addView(mascot, FrameLayout.LayoutParams(-1, -1, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        val configButton = actionButton("KONFIGURASI PERANGKAT", C.PANEL, Color.WHITE, C.LIME).apply {
            setOnClickListener { setContentView(createLegacyScreen()) }
        }
        right.addView(configButton, FrameLayout.LayoutParams(-1, dp(48), Gravity.BOTTOM))
        content.addView(right, LinearLayout.LayoutParams(0, -1, 0.36f))
        safe.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(safe, FrameLayout.LayoutParams(-1, -1))
        return root
    }

    private fun createLegacyScreen(): View {
        val root = FrameLayout(this).apply {
            setBackgroundColor(C.OBSIDIAN)
            addView(HudBackdrop(this@MainActivity), FrameLayout.LayoutParams(-1, -1))
        }
        val safe = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(28), dp(20), dp(28), dp(20))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(ImageView(this).apply {
            setImageResource(R.drawable.elvano_logo_header)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Logo Elvano Station"
        }, LinearLayout.LayoutParams(dp(150), dp(48)))
        header.addView(View(this).apply { setBackgroundColor(C.BORDER) },
            LinearLayout.LayoutParams(dp(1), dp(32)).apply { leftMargin = dp(14); rightMargin = dp(14) })
        header.addView(label("TV CLIENT", 20f, Color.WHITE, true))
        header.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        header.addView(actionButton("LAYAR PAIRING", C.PANEL, Color.WHITE, C.BLUE).apply {
            setOnClickListener { setContentView(createScreen()) }
        }, LinearLayout.LayoutParams(-2, dp(38)))
        header.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        serverPill = label("●  PORT 8080 AKTIF", 13f, C.LIME, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(9), dp(16), dp(9))
            background = rounded(C.PANEL, C.LIME, 18)
        }
        header.addView(serverPill, LinearLayout.LayoutParams(-2, dp(38)))
        safe.addView(header, LinearLayout.LayoutParams(-1, dp(52)).apply { bottomMargin = dp(12) })

        val columns = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        columns.addView(createSystemColumn(), LinearLayout.LayoutParams(0, -1, 0.26f).apply { rightMargin = dp(10) })
        columns.addView(createConfigColumn(), LinearLayout.LayoutParams(0, -1, 0.44f).apply { leftMargin = dp(4); rightMargin = dp(10) })
        columns.addView(createPairingColumn(), LinearLayout.LayoutParams(0, -1, 0.30f).apply { leftMargin = dp(4) })
        safe.addView(columns, LinearLayout.LayoutParams(-1, 0, 1f))

        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(9), dp(2), 0)
            background = null
        }
        footer.addView(View(this).apply { setBackgroundColor(C.BORDER) },
            LinearLayout.LayoutParams(-1, dp(1)))
        val footerLine = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        footerLine.addView(label("GAMING  •  CONNECT  •  PLAY", 11f, C.MUTED, true))
        footerLine.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        footerStatus = label("●  UNIT 1 AKTIF • MENUNGGU KONEKSI DARI ADMIN", 12f, C.ORANGE, true)
        footerLine.addView(footerStatus)
        footer.addView(footerLine, LinearLayout.LayoutParams(-1, dp(28)))
        safe.addView(footer, LinearLayout.LayoutParams(-1, dp(30)).apply { topMargin = dp(8) })
        root.addView(safe, FrameLayout.LayoutParams(-1, -1))
        return root
    }

    private fun createSystemColumn(): View {
        val box = panel()
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER
        val mascotFrame = FrameLayout(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(0x440047AB, C.OBSIDIAN)).apply { cornerRadius = dp(18).toFloat() }
        }
        val mascot = ImageView(this).apply {
            setImageResource(R.drawable.elvano_mascot_headset)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Maskot rubah Elvano Station"
        }
        mascotFrame.addView(mascot, FrameLayout.LayoutParams(-1, -1).apply {
            setMargins(dp(8), dp(4), dp(8), dp(4))
        })
        box.addView(mascotFrame, LinearLayout.LayoutParams(-1, 0, 0.52f).apply { bottomMargin = dp(10) })
        val readiness = panel()
        readiness.orientation = LinearLayout.VERTICAL
        readiness.setPadding(dp(12), dp(12), dp(12), dp(8))
        readiness.addView(label("KESIAPAN SISTEM", 14f, C.BLUE_GLOW, true),
            LinearLayout.LayoutParams(-1, dp(28)))
        val items = listOf("Izin Overlay", "Foreground Service", "Baterai Bebas", "Auto-Start TV")
        items.forEachIndexed { index, title ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isFocusable = true
                isFocusableInTouchMode = false
                setPadding(dp(7), dp(5), dp(7), dp(5))
                background = rounded(C.PANEL, C.BORDER, 6)
            }
            val name = label(title, 12f, C.SECONDARY, true)
            row.addView(name, LinearLayout.LayoutParams(0, -2, 1f))
            val state = label("●", 15f, C.ORANGE, true)
            row.addView(state)
            row.setOnClickListener { openReadinessSetting(index) }
            TvFocusStyle.apply(row, this@MainActivity, C.PANEL, 6)
            readinessRows.add(name to state)
            readiness.addView(row, LinearLayout.LayoutParams(-1, 0, 1f).apply {
                topMargin = if (index == 0) 0 else dp(5)
            })
        }
        readiness.addView(label(
            "Catatan: TV box/OEM seperti Hisilicon atau Laiwan mungkin perlu whitelist Autostart dan izin berjalan di latar belakang dari Pengaturan Pabrik.",
            9f, C.MUTED, false
        ), LinearLayout.LayoutParams(-1, dp(34)).apply { topMargin = dp(4) })
        box.addView(readiness, LinearLayout.LayoutParams(-1, 0, 0.48f))
        return box
    }

    private fun createConfigColumn(): View {
        val box = panel()
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(18), dp(16), dp(18), dp(14))
        box.addView(label("KONFIGURASI PERANGKAT", 18f, C.BLUE_GLOW, true),
            LinearLayout.LayoutParams(-1, dp(32)))
        box.addView(fieldLabel("PILIH UNIT"))
        val unitPicker = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val selectedUnit = prefs.getInt("unit_id", 1).coerceIn(1, 6)
        unitInput = EditText(this).apply {
            visibility = View.GONE
            setText(selectedUnit.toString())
        }
        val unitButtons = mutableListOf<TextView>()
        fun selectUnit(unit: Int) {
            unitInput.setText(unit.toString())
            unitButtons.forEachIndexed { index, button ->
                val active = index + 1 == unit
                button.background = rounded(if (active) C.BLUE else C.OBSIDIAN, if (active) C.BLUE_GLOW else C.BORDER, 7)
                button.setTextColor(if (active) Color.WHITE else C.SECONDARY)
            }
        }
        (1..6).forEach { unit ->
            val button = actionButton(unit.toString(), C.OBSIDIAN, C.SECONDARY, C.BORDER).apply {
                setOnClickListener { selectUnit(unit) }
            }
            unitButtons.add(button)
            unitPicker.addView(button, LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                if (unit > 1) leftMargin = dp(6)
            })
        }
        box.addView(unitPicker, LinearLayout.LayoutParams(-1, dp(48)))
        selectUnit(selectedUnit)
        box.addView(fieldLabel("TIPE KONSOL"))
        consoleSpinner = Spinner(this).apply {
            id = View.generateViewId()
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("PS3", "PS4", "Steam Deck"))
            val saved = prefs.getString("console_type", "").orEmpty()
            val defaultType = if (saved.isNotBlank()) saved else when (prefs.getInt("unit_id", 1)) {
                in 1..4 -> "PS3"; 5 -> "PS4"; else -> "Steam Deck"
            }
            setSelection(listOf("PS3", "PS4", "Steam Deck").indexOf(defaultType).coerceAtLeast(0))
            background = rounded(C.OBSIDIAN, C.BORDER, 7)
            isFocusable = true
            isFocusableInTouchMode = false
            TvFocusStyle.apply(this, this@MainActivity, C.OBSIDIAN, 7)
        }
        box.addView(consoleSpinner, LinearLayout.LayoutParams(-1, dp(44)))
        // TV host address is already displayed below the pairing QR code.
        val save = actionButton(if (prefs.getBoolean("admin_connected", false)) "PUTUSKAN" else "HUBUNGKAN", C.PANEL, Color.WHITE, C.LIME).apply {
            setOnClickListener {
                if (prefs.getBoolean("admin_connected", false)) disconnectAdmin() else saveAndConnect()
            }
        }
        val test = actionButton("TEST TIMER 15 DETIK", C.PANEL, Color.WHITE, C.BLUE).apply {
            setOnClickListener { runTimerTest() }
        }
        val hdmi = actionButton("PENGATURAN HDMI", C.PANEL, Color.WHITE, C.BLUE_GLOW).apply {
            setOnClickListener { startActivity(Intent(this@MainActivity, HdmiSettingsActivity::class.java)) }
        }
        val close = actionButton("TUTUP", C.PANEL, C.SECONDARY, C.BORDER).apply {
            setOnClickListener { finish() }
        }
        box.addView(save, LinearLayout.LayoutParams(-1, dp(45)).apply { topMargin = dp(5) })
        box.addView(test, LinearLayout.LayoutParams(-1, dp(45)).apply { topMargin = dp(8) })
        box.addView(hdmi, LinearLayout.LayoutParams(-1, dp(42)).apply { topMargin = dp(8) })
        box.addView(close, LinearLayout.LayoutParams(-1, dp(42)).apply { topMargin = dp(8) })
        unitInput.nextFocusDownId = consoleSpinner.id
        consoleSpinner.nextFocusUpId = unitInput.id
        consoleSpinner.nextFocusDownId = save.id
        save.nextFocusUpId = consoleSpinner.id
        save.nextFocusDownId = test.id
        test.nextFocusUpId = save.id
        test.nextFocusDownId = hdmi.id
        hdmi.nextFocusUpId = test.id
        hdmi.nextFocusDownId = close.id
        close.nextFocusUpId = hdmi.id
        unitInput.nextFocusRightId = unitInput.id
        return box
    }

    private fun createPairingColumn(): View {
        val box = panel()
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER
        box.setPadding(dp(12), dp(15), dp(12), dp(14))
        box.addView(label("PAIRING ADMIN HP", 16f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(-1, dp(32)))
        val qrFrame = FrameLayout(this).apply {
            setBackgroundColor(Color.WHITE)
            setPadding(dp(13), dp(13), dp(13), dp(13))
        }
        qrView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "QR pairing Admin HP"
            setImageBitmap(createPairingQr())
        }
        qrFrame.addView(qrView, FrameLayout.LayoutParams(-1, -1))
        box.addView(qrFrame, LinearLayout.LayoutParams(dp(218), dp(218)).apply {
            topMargin = dp(4); bottomMargin = dp(12)
        })
        box.addView(label("SCAN DARI ADMIN HP", 13f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
        })
        portPill = label(connectionAddress(), 12f, C.BLUE_GLOW, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(9), dp(12), dp(9))
            background = rounded(C.OBSIDIAN, C.BLUE_GLOW, 18)
        }
        box.addView(portPill, LinearLayout.LayoutParams(-1, dp(38)).apply { topMargin = dp(12) })
        return box
    }

    private fun panel() = LinearLayout(this).apply {
        background = rounded(C.PANEL, C.BORDER, 12)
        setPadding(dp(12), dp(12), dp(12), dp(12))
    }

    private fun fieldLabel(value: String) = label(value, 11f, C.SECONDARY, true).apply {
        setPadding(dp(3), dp(10), 0, dp(5))
    }

    private fun label(value: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = value; textSize = size; setTextColor(color); includeFontPadding = false
            if (bold) typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
        }

    private fun actionButton(text: String, fill: Int, textColor: Int, focusColor: Int) = Button(this).apply {
        id = View.generateViewId()
        this.text = text; textSize = 13f; setTextColor(textColor)
        typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
        isAllCaps = false
        TvFocusStyle.apply(this, this@MainActivity, fill, 8, C.LIME)
        setPadding(dp(10), 0, dp(10), 0)
    }

    private fun attachFieldFocus(view: View) {
        TvFocusStyle.apply(view, this, C.OBSIDIAN, 7)
    }

    private fun rounded(fill: Int, stroke: Int, radius: Int) = GradientDrawable().apply {
        setColor(fill); setStroke(dp(1), stroke); cornerRadius = dp(radius).toFloat()
    }

    private fun createPairingQr(): Bitmap? {
        return try {
            val ip = getLocalIpv4()
            if (ip == "IP Tidak Ditemukan") null else {
                val unit = prefs.getInt("unit_id", 1)
                // Keep this legacy URI exactly compatible with Elvano-Admin-HP pairing.
                val payload = "elvano://pair?ip=" + ip + "&port=8080&unit=" + unit
                val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 320, 320)
                Bitmap.createBitmap(320, 320, Bitmap.Config.RGB_565).also { bitmap ->
                    for (x in 0 until 320) for (y in 0 until 320) {
                        bitmap.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
                    }
                }
            }
        } catch (_: Exception) { null }
    }

    private fun disconnectAdmin() {
        // Restart the local host listener to close the current Admin socket without
        // stopping the billing foreground service or touching the persisted session.
        val unit = prefs.getInt("unit_id", 1)
        val intent = Intent(this, BillingOverlayService::class.java).apply {
            action = "DISCONNECT_ADMIN"
            putExtra("unit_id", unit)
        }
        startOverlayService(intent)
        prefs.edit().putBoolean("admin_connected", false).apply()
        updateStatus()
        Toast.makeText(this, "Koneksi Admin diputuskan", Toast.LENGTH_SHORT).show()
    }

    private fun saveAndConnect() {
        val unit = unitInput.text.toString().toIntOrNull()
        if (unit == null || unit !in 1..6) {
            unitInput.error = "Masukkan Unit 1 sampai 6"; return
        }
        val console = consoleSpinner.selectedItem?.toString() ?: "PS3"
        prefs.edit().putInt("unit_id", unit).putString("console_type", console)
            .putBoolean("configured", true).apply()
        if (::qrView.isInitialized) qrView.setImageBitmap(createPairingQr())
        if (::portPill.isInitialized) portPill.text = connectionAddress()
        if (!checkOverlayPermission()) return
        startHostService(unit)
        updateStatus()
        Toast.makeText(this, "Pengaturan tersimpan • Unit $unit", Toast.LENGTH_SHORT).show()
        enterKioskMode()
    }

    private fun runTimerTest() {
        val unit = unitInput.text.toString().toIntOrNull()
        if (unit == null || unit !in 1..6) { unitInput.error = "Masukkan Unit 1 sampai 6"; return }
        if (!checkOverlayPermission()) return
        Toast.makeText(this, "TES LOKAL • Overlay 15 detik", Toast.LENGTH_SHORT).show()
        val intent = Intent(this, BillingOverlayService::class.java).apply {
            action = "TEST"; putExtra("unit_id", unit); putExtra("seconds", 15L)
        }
        startOverlayService(intent)
        // Mark this as an intentional preview exit; ordinary app exit must never launch a test.
        closingForTimerTest = true
        finish()
    }

    private fun startHostService(unit: Int) {
        // MainActivity is the device-configuration screen. Start the host while
        // explicitly suppressing TV overlays; onPause sends SHOW when setup closes.
        val intent = Intent(this, BillingOverlayService::class.java).apply {
            action = "HIDE_TIMER_OVERLAY"; putExtra("unit_id", unit)
        }
        startOverlayService(intent)
    }

    private fun startOverlayService(intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
    }

    private fun setConfigOverlaySuppressed(hidden: Boolean, actionOverride: String? = null) {
        // The visible TV Client must always be able to suppress stale HUD windows,
        // even when the service's in-process running flag is stale after recreation.
        if (!prefs.getBoolean("configured", false)) return
        // Do not resurrect a stopped service merely because the Activity is leaving.
        if (!hidden && !isServiceRunning()) return
        val intent = Intent(this, BillingOverlayService::class.java).apply {
            action = actionOverride ?: if (hidden) "HIDE_TIMER_OVERLAY" else "SHOW_TIMER_OVERLAY"
            putExtra("unit_id", prefs.getInt("unit_id", 1))
        }
        try {
            if (hidden) startOverlayService(intent) else startService(intent)
        } catch (error: Exception) {
            android.util.Log.w("ElvanoOverlay", "Unable to update HUD visibility (hidden=$hidden)", error)
        }
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveMode()
        // Suppress overlays before any service command can redraw standby on resume.
        setConfigOverlaySuppressed(true)
        if (prefs.getBoolean("configured", false)) {
            try { startService(Intent(this, BillingOverlayService::class.java).setAction("RESUME_OTA_INSTALL")) } catch (_: Exception) { }
        }
        if (waitingForOverlayPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && Settings.canDrawOverlays(this)) {
            waitingForOverlayPermission = false
            if (prefs.getBoolean("configured", false)) {
                try {
                    startHostService(prefs.getInt("unit_id", 1))
                    android.util.Log.i("ElvanoOverlay", "Overlay permission granted; host service started")
                } catch (error: RuntimeException) {
                    android.util.Log.e("ElvanoOverlay", "Unable to start host service after overlay permission grant", error)
                    Toast.makeText(this, "Gagal mengaktifkan layanan TV: ${error.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
        if (::ipValue.isInitialized) ipValue.text = getLocalIpv4()
        if (::portPill.isInitialized) portPill.text = connectionAddress()
        if (::qrView.isInitialized) qrView.setImageBitmap(createPairingQr())
        updateStatus()
        isActivityResumed = true
        updateReadiness()
        readinessHandler.removeCallbacks(readinessRefresh)
        readinessHandler.post(readinessRefresh)
    }

    override fun onPause() {
        isActivityResumed = false
        readinessHandler.removeCallbacks(readinessRefresh)
        // onPause can happen while this configuration screen is still visible
        // (system dialogs, kiosk transitions, or temporary focus changes).
        // Keep overlays hidden until the Activity is actually no longer visible.
        super.onPause()
    }

    override fun onStop() {
        // Normal exit restores only the real billing state. The TEST action is allowed
        // to show its preview only when the dedicated test button explicitly requested it.
        val action = if (closingForTimerTest) "SHOW_TIMER_OVERLAY" else "CLOSE_CONFIG"
        closingForTimerTest = false
        setConfigOverlaySuppressed(false, action)
        super.onStop()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyImmersiveMode()
    }

    private fun updateStatus() {
        val unit = prefs.getInt("unit_id", 1)
        val console = prefs.getString("console_type", "").orEmpty().ifBlank { "PS3" }
        pairingUnitView?.text = "U$unit  •  $console"
        pairingStatusView?.let { status ->
            val connected = prefs.getBoolean("admin_connected", false)
            status.text = if (connected) "●  TERHUBUNG KE ADMIN HP" else "●  MENUNGGU KONEKSI ADMIN"
            status.setTextColor(if (connected) C.LIME else C.SECONDARY)
        }
        if (!::serverPill.isInitialized) return
        val listening = prefs.getBoolean("websocket_listening", false)
        val failed = prefs.getBoolean("websocket_failed", false)
        val connected = prefs.getBoolean("admin_connected", false)
        serverPill.text = when {
            listening -> "●  PORT 8080 AKTIF"
            failed -> "●  PORT 8080 GAGAL"
            else -> "●  PORT 8080 NONAKTIF"
        }
        val color = when {
            listening -> C.LIME
            failed -> Color.RED
            else -> C.ORANGE
        }
        serverPill.setTextColor(color)
        serverPill.background = rounded(C.PANEL, color, 18)
        footerStatus.text = if (connected) "●  UNIT $unit AKTIF • TERHUBUNG KE ADMIN HP"
            else "●  UNIT $unit AKTIF • MENUNGGU KONEKSI DARI ADMIN"
        footerStatus.setTextColor(if (connected) C.LIME else C.ORANGE)
    }

    private fun updateReadiness() {
        if (readinessRows.size != 4) return
        val overlay = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this)
        val service = isServiceRunning()
        val power = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            (getSystemService(Context.POWER_SERVICE) as PowerManager)
                .isIgnoringBatteryOptimizations(packageName)
        } else true
        val receiver = ComponentName(this, BootReceiver::class.java)
        val setting = packageManager.getComponentEnabledSetting(receiver)
        val receiverEnabled = setting != PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        val currentBootCount = if (Build.VERSION.SDK_INT >= 24) {
            android.provider.Settings.Global.getInt(contentResolver, android.provider.Settings.Global.BOOT_COUNT, -1)
        } else -1
        val recordedBootCount = prefs.getInt("last_boot_count", -2)
        val bootAction = prefs.getString("last_boot_event_action", "").orEmpty()
        val bootDetected = prefs.getLong("last_boot_event_at", 0L) > 0L &&
            bootAction in setOf(Intent.ACTION_BOOT_COMPLETED, "android.intent.action.QUICKBOOT_POWERON", "com.htc.intent.action.QUICKBOOT_POWERON") &&
            prefs.getString("last_boot_service_result", "") == "RUNNING" &&
            (currentBootCount < 0 || recordedBootCount == currentBootCount)
        val boot = receiverEnabled && bootDetected
        val values = listOf(overlay, service, power, boot)
        readinessRows.forEachIndexed { index, pair ->
            pair.second.text = if (values[index]) "✓" else "!"
            pair.second.setTextColor(if (values[index]) C.LIME else C.ORANGE)
        }
    }

    private fun isServiceRunning(): Boolean = BillingOverlayService.isRunning

    private fun openReadinessSetting(index: Int) {
        val intent = when (index) {
            0 -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            2 -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
                else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
            else -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
        }
        try { startActivity(intent) } catch (_: Exception) {
            Toast.makeText(this, "Pengaturan tidak tersedia pada perangkat ini", Toast.LENGTH_SHORT).show()
        }
    }

    private fun connectionAddress(): String = "${getLocalIpv4()}:8080"

    private fun getLocalIpv4(): String = try {
        java.util.Collections.list(java.net.NetworkInterface.getNetworkInterfaces())
            .asSequence().filter { it.isUp && !it.isLoopback }
            .flatMap { java.util.Collections.list(it.inetAddresses).asSequence() }
            .filterIsInstance<java.net.Inet4Address>()
            .firstOrNull { !it.isLoopbackAddress }?.hostAddress ?: "IP Tidak Ditemukan"
    } catch (_: Exception) { "IP Tidak Ditemukan" }

    private fun checkOverlayPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this)) {
            waitingForOverlayPermission = false
            return true
        }
        waitingForOverlayPermission = true
        Toast.makeText(this, "Izinkan Elvano TV tampil di atas aplikasi lain", Toast.LENGTH_LONG).show()
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        } catch (error: RuntimeException) {
            android.util.Log.w("ElvanoOverlay", "Per-app overlay settings unavailable; opening app details", error)
            try {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            } catch (fallbackError: RuntimeException) {
                waitingForOverlayPermission = false
                android.util.Log.e("ElvanoOverlay", "Unable to open overlay permission settings", fallbackError)
                Toast.makeText(this, "Buka Pengaturan Android TV > Aplikasi > Elvano TV Client > Tampil di atas aplikasi lain.", Toast.LENGTH_LONG).show()
            }
        }
        return false
    }

    private fun applyImmersiveMode() {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
    }

    private fun enterKioskMode() {
        try { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) startLockTask() } catch (_: Exception) { }
    }

    override fun onBackPressed() {
        if (!prefs.getBoolean("configured", false)) super.onBackPressed()
    }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    private object C {
        val OBSIDIAN = 0xFF050911.toInt()
        val PANEL = 0xFF121826.toInt()
        val BORDER = 0xFF2A364F.toInt()
        val BLUE = 0xFF1E88FF.toInt()
        val BLUE_GLOW = 0xFF2998FF.toInt()
        val LIME = 0xFF8EFF00.toInt()
        val LIME_RING = 0xFFD4FF66.toInt()
        val ORANGE = 0xFFFF7518.toInt()
        val SECONDARY = 0xFFC8D3E3.toInt()
        val MUTED = 0xFF94A3B8.toInt()
    }
}

private class HudBackdrop(context: Context) : View(context) {
    private val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF252D3A.toInt(); alpha = 75; style = Paint.Style.STROKE; strokeWidth = 1f
    }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF0047AB.toInt(); alpha = 65; style = Paint.Style.STROKE; strokeWidth = 2f
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val r = 28f; val dx = r * 1.72f; val dy = r * 1.5f
        var y = -r; var row = 0
        while (y < height + r) {
            var x = -r + if (row % 2 == 0) 0f else dx / 2f
            while (x < width + r) {
                val p = Path()
                for (i in 0..6) {
                    val a = Math.PI / 3.0 * i
                    val px = x + r * kotlin.math.cos(a).toFloat()
                    val py = y + r * kotlin.math.sin(a).toFloat()
                    if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
                }
                canvas.drawPath(p, grid); x += dx
            }
            y += dy; row++
        }
        canvas.drawCircle(width * .13f, height * .43f, height * .19f, glow)
        canvas.drawCircle(width * .13f, height * .43f, height * .22f, grid)
        val accents = Path().apply {
            moveTo(0f, height * .12f); lineTo(width * .08f, height * .12f); lineTo(width * .12f, 0f)
            moveTo(width * .88f, height.toFloat()); lineTo(width * .94f, height * .90f); lineTo(width.toFloat(), height * .90f)
        }
        canvas.drawPath(accents, glow)
    }
}

 
/** Lightweight fallback mascot retained for standby and expired screens. */
class FoxMascotView(context: Context) : View(context) {
    private val orange = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 119, 24) }
    private val cream = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 229, 205) }
    private val dark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(14, 22, 34) }
    private val blue = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(0, 126, 255); style = Paint.Style.STROKE; strokeWidth = 10f
    }
    private val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = kotlin.math.min(width * .82f, height * .82f)
        canvas.save()
        canvas.translate(width / 2f - size / 2f, height * .49f - size / 2f)
        canvas.scale(size / 300f, size / 300f)
        canvas.drawArc(35f, 25f, 265f, 270f, 180f, 180f, false, blue)
        canvas.drawRoundRect(23f, 125f, 58f, 205f, 15f, 15f, dark)
        canvas.drawRoundRect(242f, 125f, 277f, 205f, 15f, 15f, dark)
        val ears = Path().apply {
            moveTo(48f,130f); lineTo(34f,8f); lineTo(126f,70f); lineTo(174f,70f)
            lineTo(266f,8f); lineTo(252f,130f); lineTo(230f,235f); lineTo(70f,235f); close()
        }
        canvas.drawPath(ears, orange)
        val inner = Path().apply {
            moveTo(57f,93f); lineTo(48f,30f); lineTo(105f,78f); close()
            moveTo(243f,93f); lineTo(252f,30f); lineTo(195f,78f); close()
        }
        canvas.drawPath(inner, cream)
        canvas.drawOval(48f,65f,252f,260f,orange)
        canvas.drawOval(65f,164f,151f,242f,cream)
        canvas.drawOval(149f,164f,235f,242f,cream)
        canvas.drawOval(108f,185f,192f,249f,cream)
        canvas.drawOval(84f,132f,126f,184f,white)
        canvas.drawOval(174f,132f,216f,184f,white)
        canvas.drawOval(99f,145f,118f,178f,dark)
        canvas.drawOval(183f,145f,202f,178f,dark)
        canvas.drawCircle(106f,154f,5f,white); canvas.drawCircle(190f,154f,5f,white)
        canvas.drawOval(136f,190f,164f,211f,dark)
        val smile = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dark.color; style = Paint.Style.STROKE; strokeWidth = 4f }
        val mouth = Path().apply {
            moveTo(150f,209f); cubicTo(143f,231f,125f,232f,116f,220f)
            moveTo(150f,209f); cubicTo(157f,231f,175f,232f,184f,220f)
        }
        canvas.drawPath(mouth, smile)
        canvas.restore()
    }
}
