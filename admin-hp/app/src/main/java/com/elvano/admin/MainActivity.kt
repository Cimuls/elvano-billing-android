package com.elvano.admin

import com.elvano.admin.ui.ElvanoTheme
import com.elvano.admin.model.TvDisplayConfig

import android.app.AlertDialog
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
    var endAtMillis: Long = 0L,
    var hasExpired: Boolean = false,
    var lastPrice: Long = 0L
)

class MainActivity : AppCompatActivity() {
    private val units = listOf(
        UnitState(1, "PS1", 5000),
        UnitState(2, "PS2", 5000),
        UnitState(3, "PS3", 5000),
        UnitState(4, "PS4", 5000),
        UnitState(5, "PS5", 7000),
        UnitState(6, "PS6", 7000)
    )
    private lateinit var tvConnections: TvDirectConnectionManager
    private lateinit var db: BillingDb
    private val handler = Handler(Looper.getMainLooper())
    private val unitViews = mutableMapOf<Int, UnitCardViews>()
    private var totalIncome = 0L
    private var pendingMessageType = "opening"
    private var pendingImageBase64 = ""
    private var pendingBrandingKey = ""
    private var pendingAlertImageBase64 = ""
    private var dashboardLogoView: ImageView? = null

    private data class UnitCardViews(
        val status: TextView,
        val timer: TextView,
        val info: TextView,
        val price: TextView,
        val card: LinearLayout,
        val control: Button
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = BillingDb(this)
        totalIncome = db.totalIncome()
        restoreSessions()
        showPinDialog()
    }

    private fun showPinDialog(){
        val panel=settingsPanel()
        val pin=settingsField(panel,"PIN KASIR","Masukkan PIN untuk membuka aplikasi","").apply{inputType=InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD}
        val d=AlertDialog.Builder(this).setTitle("ELVANO • LOGIN KASIR").setView(panel).setCancelable(false).setPositiveButton("MASUK",null).setNegativeButton("KELUAR",null).create()
        d.setOnShowListener{styleDialog(d);d.getButton(-1).setOnClickListener{
            val saved=getSharedPreferences("admin",MODE_PRIVATE).getString("pin","1234")
            if(pin.text.toString()==saved){d.dismiss();initDashboard();startTvConnections();startTicker()}
            else{pin.error="PIN salah";pin.text?.clear()}
        };d.getButton(-2).setOnClickListener{finish()}}
        d.show()
    }

    private fun initDashboard() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ElvanoTheme.BgPrimary)
            setPadding(dp(12), dp(10), dp(12), dp(8))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(ElvanoTheme.BgSecondary, 15, ElvanoTheme.BgAlternative)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        val brand = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        brand.addView(TextView(this).apply {
            text = "ELVANO"
            textSize = 19f
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            setTextColor(ElvanoTheme.TextPrimary)
            letterSpacing = 0.04f
        })
        brand.addView(TextView(this).apply {
            text = "PLAY  •  CONNECT  •  REPEAT"
            textSize = 8f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ElvanoTheme.LimeGreen)
            letterSpacing = 0.05f
        })
        val dashboardLogo = ImageView(this).apply {
            val custom = decodeBrandingBitmap(getSharedPreferences("branding_assets", MODE_PRIVATE).getString("brandLogoBase64", ""))
            if (custom != null) setImageBitmap(custom) else setImageResource(R.drawable.elvano_logo_header)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Logo Elvano Station"
        }
        dashboardLogoView = dashboardLogo
        header.addView(dashboardLogo, LinearLayout.LayoutParams(dp(72), dp(48)).apply { rightMargin = dp(8) })
        header.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(statusPill("TV DIRECT", ElvanoTheme.LimeGreen, Color.rgb(24, 42, 29)))
        root.addView(header, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })

        val metrics = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = HudPanelDrawable(Color.rgb(13, 23, 37), Color.rgb(54, 83, 112), ElvanoTheme.ElectricBlue, resources.displayMetrics.density)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        metrics.addView(TextView(this).apply {
            text = "${activeUnitCountText()}"
            tag = "active_summary"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ElvanoTheme.ElectricBlueGlow)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        metrics.addView(TextView(this).apply {
            text = "${rupiah(db.todayIncome())}"
            tag = "income_summary"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ElvanoTheme.LimeGreen)
            gravity = Gravity.END
        })
        root.addView(metrics, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(7) })

        val unitHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        unitHeader.addView(sectionTitle("STATUS UNIT"), LinearLayout.LayoutParams(0, -2, 1f))
        unitHeader.addView(TextView(this).apply {
            text = "6 STASIUN"
            textSize = 9f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ElvanoTheme.TextMuted)
        })
        root.addView(unitHeader)

        val scroll = ScrollView(this).apply { isFillViewport = false }
        val grid = GridLayout(this).apply { columnCount = 2; useDefaultMargins = false }
        units.forEach { unit ->
            val card = buildUnitCard(unit)
            val params = GridLayout.LayoutParams().apply {
                width = 0
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(dp(3), dp(3), dp(3), dp(3))
            }
            grid.addView(card, params)
        }
        scroll.addView(grid)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = HudPanelDrawable(Color.rgb(10, 16, 27), Color.rgb(48, 70, 94), ElvanoTheme.LimeGreen, resources.displayMetrics.density)
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        nav.addView(actionButton("▦  UNIT", Color.rgb(8, 91, 190)) {
            scroll.smoothScrollTo(0, 0)
        }.apply { background = HudPanelDrawable(Color.rgb(8, 72, 145), ElvanoTheme.ElectricBlueGlow, ElvanoTheme.ElectricBlueGlow, resources.displayMetrics.density) }, LinearLayout.LayoutParams(0, dp(42), 1f).apply { rightMargin = dp(3) })
        nav.addView(actionButton("◷  RIWAYAT", Color.rgb(24, 34, 49)) {
            showHistoryDialog()
        }.apply { background = HudPanelDrawable(Color.rgb(22, 34, 50), Color.rgb(67, 88, 111), Color.rgb(67, 88, 111), resources.displayMetrics.density) }, LinearLayout.LayoutParams(0, dp(42), 1f).apply { leftMargin = dp(3); rightMargin = dp(3) })
        nav.addView(actionButton("⚙  SETTING", Color.rgb(24, 34, 49)) {
            showSettingsMenu()
        }.apply { background = HudPanelDrawable(Color.rgb(22, 34, 50), Color.rgb(67, 88, 111), ElvanoTheme.LimeGreen, resources.displayMetrics.density) }, LinearLayout.LayoutParams(0, dp(42), 1f).apply { leftMargin = dp(3) })
        root.addView(nav, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(7) })
        setContentView(root)
    }

    private fun showSettingsMenu() {
        val items = listOf(
            Triple("01", "PIN KASIR", "Ubah keamanan akses aplikasi"),
            Triple("02", "OVERLAY TV", "Atur identitas dan tampilan di layar TV"),
            Triple("03", "PESAN PEMBUKA", "Pesan saat sesi permainan dimulai"),
            Triple("04", "PESAN PENUTUP", "Pesan setelah sesi selesai"),
            Triple("05", "KIRIM PERINGATAN", "Tampilkan pengumuman di TV"),
            Triple("06", "KONEKSI TV", "Atur IP lokal masing-masing TV"),
            Triple("07", "BRANDING STUDIO", "Kustomisasi semua logo, maskot, latar, dan pesan TV")
        )
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(4), dp(18), dp(4))
            setBackgroundColor(Color.rgb(8, 14, 24))
        }
        items.forEachIndexed { index, item ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(12), dp(12), dp(12))
                background = HudPanelDrawable(Color.rgb(16, 27, 43), Color.rgb(48, 73, 100), ElvanoTheme.ElectricBlueGlow, resources.displayMetrics.density)
                isClickable = true
                isFocusable = true
            }
            row.addView(TextView(this).apply {
                text = item.first
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(ElvanoTheme.LimeGreen)
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(dp(34), dp(34)))
            val copy = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            copy.addView(TextView(this).apply {
                text = item.second
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
            })
            copy.addView(TextView(this).apply {
                text = item.third
                textSize = 10f
                setTextColor(Color.rgb(148, 163, 184))
                setPadding(0, dp(3), 0, 0)
            })
            row.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(TextView(this).apply {
                text = "›"
                textSize = 24f
                setTextColor(ElvanoTheme.ElectricBlueGlow)
            })
            row.setOnClickListener {
                when (index) {
                    0 -> changePinDialog()
                    1 -> showOverlayStyleDialog()
                    2 -> showMessageEditor("opening")
                    3 -> showMessageEditor("closing")
                    4 -> showAlertComposer()
                    5 -> showTvConnectionsDialog()
                    6 -> showBrandingStudioDialog()
                }
            }
            panel.addView(row, LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(5); bottomMargin = dp(5)
            })
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("PENGATURAN ELVANO")
            .setView(panel)
            .setNegativeButton("TUTUP", null)
            .create()
        dialog.setOnShowListener {
            styleDialog(dialog)
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(ElvanoTheme.LimeGreen)
        }
        dialog.show()
    }

    private fun showBrandingStudioDialog() {
        val prefs = getSharedPreferences("branding_assets", MODE_PRIVATE)
        val panel = settingsPanel()
        val slots = listOf(
            "brandLogoBase64" to "LOGO ELVANO • Admin & TV",
            "standbyMascotBase64" to "MASKOT • Layar Siap Dimainkan",
            "expiredMascotBase64" to "MASKOT • Layar Waktu Habis",
            "standbyBackgroundBase64" to "BACKGROUND • Layar Standby",
            "expiredBackgroundBase64" to "BACKGROUND • Layar Waktu Habis"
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
        val standby = settingsField(panel, "Tulisan layar standby", "SIAP DIMAINKAN", prefs.getString("standbyMessage", "SIAP DIMAINKAN") ?: "SIAP DIMAINKAN")
        val expiredTitle = settingsField(panel, "Judul layar waktu habis", "WAKTU HABIS", prefs.getString("expiredTitle", "WAKTU HABIS") ?: "WAKTU HABIS")
        val expiredMessage = settingsField(panel, "Instruksi waktu habis", "Silakan ke kasir...", prefs.getString("expiredMessage", "Silakan ke kasir untuk pembayaran atau perpanjang sesi.") ?: "Silakan ke kasir untuk pembayaran atau perpanjang sesi.", multiline = true)
        val scroll = ScrollView(this).apply { isFillViewport = true; addView(panel) }
        val dialog = AlertDialog.Builder(this).setTitle("ELVANO • BRANDING STUDIO").setView(scroll).setPositiveButton("SIMPAN & TERAPKAN", null).setNegativeButton("TUTUP", null).create()
        dialog.setOnShowListener {
            styleDialog(dialog)
            dialog.getButton(-1).setOnClickListener {
                prefs.edit().putString("standbyMessage", standby.text.toString().ifBlank { "SIAP DIMAINKAN" })
                    .putString("expiredTitle", expiredTitle.text.toString().ifBlank { "WAKTU HABIS" })
                    .putString("expiredMessage", expiredMessage.text.toString().ifBlank { "Silakan ke kasir untuk pembayaran atau perpanjang sesi." }).apply()
                val count = syncBrandingAssets()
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
        val style = try { JSONObject(getSharedPreferences("overlay_style", MODE_PRIVATE).getString("style", "{}") ?: "{}") } catch (_: Exception) { JSONObject() }
        val customLogo = decodeBrandingBitmap(assets.getString("brandLogoBase64", ""))
        dashboardLogoView?.let { if (customLogo != null) it.setImageBitmap(customLogo) else it.setImageResource(R.drawable.elvano_logo_header) }
        val config = TvDisplayConfig(
            overlayPosition = style.optString("overlayPosition", "TOP_RIGHT"),
            offsetXDp = style.optInt("offsetXDp", 48).coerceIn(0, 100),
            offsetYDp = style.optInt("offsetYDp", 27).coerceIn(0, 100),
            timerScalePercent = style.optInt("timerScalePercent", 100).coerceIn(80, 150),
            bgOpacityPercent = style.optInt("backgroundAlpha", 80).coerceIn(40, 100),
            brandName = style.optString("headerText", "ELVANO STATION"),
            accentColorHex = style.optString("headerTextColor", "#0866FF"),
            brandLogoBase64 = assets.getString("brandLogoBase64", "") ?: "",
            standbyMascotBase64 = assets.getString("standbyMascotBase64", "") ?: "",
            expiredMascotBase64 = assets.getString("expiredMascotBase64", "") ?: "",
            standbyBackgroundBase64 = assets.getString("standbyBackgroundBase64", "") ?: "",
            expiredBackgroundBase64 = assets.getString("expiredBackgroundBase64", "") ?: "",
            standbyMessage = assets.getString("standbyMessage", "SIAP DIMAINKAN") ?: "SIAP DIMAINKAN",
            expiredTitle = assets.getString("expiredTitle", "WAKTU HABIS") ?: "WAKTU HABIS",
            expiredMessage = assets.getString("expiredMessage", "Silakan ke kasir untuk pembayaran atau perpanjang sesi.") ?: "Silakan ke kasir untuk pembayaran atau perpanjang sesi."
        )
        return tvConnections.sendConfigUpdate(null, JSONObject(config.toJson()))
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

    private fun buildUnitCard(unit: UnitState): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            minimumHeight = dp(146)
            background = HudPanelDrawable(Color.rgb(15, 25, 41), Color.rgb(57, 83, 111), ElvanoTheme.ElectricBlueGlow, resources.displayMetrics.density, showHex = true)
            setPadding(dp(10), dp(10), dp(10), dp(9))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(this).apply {
            text = "UNIT ${unit.id.toString().padStart(2, '0')}"
            textSize = 11f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(ElvanoTheme.TextPrimary)
            setPadding(dp(2), dp(5), 0, dp(5))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        val status = TextView(this).apply {
            textSize = 8f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            maxLines = 1
            setPadding(dp(6), dp(4), dp(6), dp(4))
            background = HudPanelDrawable(Color.rgb(9, 16, 26), Color.rgb(54, 83, 112), ElvanoTheme.LimeGreen, resources.displayMetrics.density)
        }
        header.addView(status)

        val timer = TextView(this).apply {
            text = "00:00:00"
            textSize = 21f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(ElvanoTheme.TextPrimary)
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, dp(3))
            includeFontPadding = false
            maxLines = 1
        }
        val info = TextView(this).apply {
            textSize = 9f
            gravity = Gravity.CENTER
            setTextColor(ElvanoTheme.TextSecondary)
            setPadding(0, dp(2), 0, dp(2))
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        val price = TextView(this).apply {
            textSize = 10f
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ElvanoTheme.TextPrimary)
            setPadding(0, dp(3), 0, dp(8))
        }
        val control = actionButton("＋ MULAI", ElvanoTheme.ElectricBlue) {
            if (!unit.isRunning) showStartDialog(unit)
        }.apply {
            textSize = 11f
            minHeight = dp(36)
            minimumHeight = dp(36)
            setPadding(dp(3), 0, dp(3), 0)
        }
        control.setOnClickListener {
            if (!unit.isRunning) {
                showStartDialog(unit)
            } else {
                PopupMenu(this, control).apply {
                    menu.add(if (unit.isPaused) "Lanjutkan" else "Jeda")
                    menu.add("+15 menit")
                    menu.add("Akhiri sesi")
                    setOnMenuItemClickListener { item ->
                        when (item.title.toString()) {
                            "Jeda" -> togglePause(unit)
                            "Lanjutkan" -> togglePause(unit)
                            "+15 menit" -> addTime(unit, 900L)
                            "Akhiri sesi" -> stopUnit(unit)
                        }
                        true
                    }
                    show()
                }
            }
        }

        card.addView(header)
        card.addView(timer)
        card.addView(info)
        card.addView(price)
        card.addView(control, LinearLayout.LayoutParams(-1, dp(36)))
        unitViews[unit.id] = UnitCardViews(status, timer, info, price, card, control)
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
            textSize = 9f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(textColor)
            background = rounded(backgroundColor, 30)
            setPadding(dp(9), dp(6), dp(9), dp(6))
        }

    private fun actionButton(label: String, color: Int, action: () -> Unit): Button =
        Button(this).apply {
            text = label
            textSize = 10f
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
                    updateUnitUI(unit)
                    if (online) sendOverlayStyleToUnit(unitId)
                }
            },
            { unitId, payload ->
                runOnUiThread { applyTvSessionSync(unitId, payload) }
            },
            { unitId, ip ->
                prefs.edit().putString("unit_${unitId}_ip", ip).apply()
                runOnUiThread {
                    Toast.makeText(this, "TV Unit $unitId ditemukan • $ip", Toast.LENGTH_SHORT).show()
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
    private fun applyTvSessionSync(unitId: Int, payload: JSONObject) {
        val unit = units.firstOrNull { it.id == unitId } ?: return
        val session = payload.optJSONObject("session")
        if (session == null) {
            unit.isRunning = false
            unit.isPaused = false
            unit.hasExpired = false
            unit.customerName = ""
            unit.remainingSec = 0L
            unit.billedSec = 0L
            unit.endAtMillis = 0L
        } else {
            val status = session.optString("status", "IDLE")
            val remainingMs = session.optLong("remainingMs", 0L).coerceAtLeast(0L)
            unit.customerName = session.optString("customerName", "")
            unit.billedSec = (session.optLong("totalDurationMs", 0L) / 1000L).coerceAtLeast(0L)
            unit.remainingSec = ceil(remainingMs / 1000.0).toLong()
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
                    unit.hasExpired = true
                    unit.remainingSec = 0L
                    unit.endAtMillis = 0L
                }
                else -> {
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
                    if (unit.isRunning && !unit.isPaused) {
                        unit.remainingSec = ceil(((unit.endAtMillis - now).coerceAtLeast(0L)) / 1000.0).toLong()
                        if (unit.remainingSec == 0L) finishSession(unit, "Waktu habis")
                        updateUnitUI(unit)
                    }
                }
                findViewById<View>(android.R.id.content)
                    ?.findViewWithTag<TextView>("income_summary")
                    ?.text = rupiah(db.todayIncome())
                findViewById<View>(android.R.id.content)
                    ?.findViewWithTag<TextView>("active_summary")
                    ?.text = activeUnitCountText()
                handler.postDelayed(this, 1000L)
            }
        })
    }

    private fun showStartDialog(unit: UnitState) {
        if (unit.isRunning) {
            Toast.makeText(this, "Unit sedang digunakan", Toast.LENGTH_SHORT).show()
            return
        }
        val layout = settingsPanel()
        val name = settingsField(layout, "NAMA PELANGGAN", "Masukkan nama pelanggan", "")
        val minutes = settingsField(layout, "DURASI BERMAIN", "Dalam menit", "60", numeric = true)
        val dialog = AlertDialog.Builder(this).setTitle("MULAI • ${unit.label}").setView(layout)
            .setPositiveButton("MULAI") { _, _ ->
                val mins = minutes.text.toString().toLongOrNull()
                if (mins == null || mins <= 0L || mins > 1440L) {
                    Toast.makeText(this, "Durasi harus 1–1440 menit", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                if (!tvConnections.isUnitOnline(unit.id)) {
                    Toast.makeText(this, "TV Unit ${unit.id} offline. Periksa IP dan koneksi TV.", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                val customer = name.text.toString().trim().ifBlank { "Player" }
                val seconds = mins * 60L
                if (!tvConnections.sendAction(unit.id, "START", customer, seconds)) {
                    Toast.makeText(this, "Perintah START gagal dikirim ke TV.", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                unit.customerName = customer
                unit.hasExpired = false
                unit.lastPrice = 0L
                unit.billedSec = seconds
                unit.remainingSec = seconds
                unit.endAtMillis = System.currentTimeMillis() + seconds * 1000L
                unit.isRunning = true; unit.isPaused = false
                persistSessions()
                sendSavedDisplayMessage(unit.id, "opening", "OPENING_MESSAGE")
                updateUnitUI(unit)
            }.setNegativeButton("BATAL", null).create()
        dialog.setOnShowListener { styleDialog(dialog) }
        dialog.show()
    }

    private fun togglePause(unit: UnitState) {
        if (!unit.isRunning) return
        if (!tvConnections.isUnitOnline(unit.id)) {
            Toast.makeText(this, "TV offline. Jeda/lanjutkan tidak tersedia.", Toast.LENGTH_SHORT).show()
            return
        }
        if (!unit.isPaused) {
            val remaining = ((unit.endAtMillis - System.currentTimeMillis()).coerceAtLeast(0L) / 1000L)
            if (remaining == 0L) { finishSession(unit, "Waktu habis"); return }
            if (!tvConnections.sendAction(unit.id, "PAUSE")) return
            unit.remainingSec = remaining
            unit.isPaused = true
        } else {
            if (!tvConnections.sendAction(unit.id, "RESUME")) return
            unit.isPaused = false
            unit.endAtMillis = System.currentTimeMillis() + unit.remainingSec * 1000L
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
        if (!unit.isRunning) return
        if (reason != "Waktu habis" && !tvConnections.isUnitOnline(unit.id)) {
            Toast.makeText(this, "TV offline. Hubungkan kembali sebelum mengakhiri sesi.", Toast.LENGTH_LONG).show()
            return
        }
        if (reason != "Waktu habis" && !tvConnections.sendAction(unit.id, "STOP")) {
            Toast.makeText(this, "Perintah STOP gagal dikirim ke TV.", Toast.LENGTH_LONG).show()
            return
        }
        val price = calculatePrice(unit)
        db.insertTransaction(unit.id, unit.label, unit.customerName, unit.billedSec, price, reason)
        totalIncome = db.totalIncome()
        unit.hasExpired = reason == "Waktu habis"
        unit.lastPrice = price
        if (reason == "Waktu habis" && tvConnections.isUnitOnline(unit.id)) {
            tvConnections.sendAction(unit.id, "STOP")
        }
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
        val sec = unit.remainingSec.coerceAtLeast(0L)
        val statusColor = when {
            unit.hasExpired -> ElvanoTheme.FoxOrangeDark
            unit.isRunning && sec <= 300L -> ElvanoTheme.FoxOrange
            unit.isRunning && unit.isPaused -> ElvanoTheme.FoxOrange
            unit.isRunning -> ElvanoTheme.LimeGreen
            else -> ElvanoTheme.TextMuted
        }
        val borderColor = when {
            unit.hasExpired -> ElvanoTheme.FoxOrangeDark
            unit.isRunning && sec <= 300L -> ElvanoTheme.FoxOrange
            unit.isRunning && unit.isPaused -> ElvanoTheme.FoxOrange
            unit.isRunning -> ElvanoTheme.ElectricBlue
            else -> ElvanoTheme.BgAlternative
        }
        v.status.text = when {
            unit.hasExpired -> "HABIS"
            unit.isRunning && sec <= 300L -> "<5 MENIT"
            unit.isRunning && unit.isPaused -> "DIJEDA"
            unit.isRunning -> "BERJALAN"
            else -> "KOSONG"
        }
        v.status.setTextColor(statusColor)
        v.status.background = rounded(Color.rgb(9, 16, 26), 30, statusColor)
        v.card.background = HudPanelDrawable(Color.rgb(15, 25, 41), borderColor, statusColor, resources.displayMetrics.density, showHex = true)
        v.timer.text = when {
            unit.hasExpired -> "HABIS"
            unit.isRunning -> String.format(Locale.US, "%02d:%02d:%02d", sec / 3600L, (sec % 3600L) / 60L, sec % 60L)
            else -> "KOSONG"
        }
        v.timer.setTextColor(
            if (unit.hasExpired || (unit.isRunning && sec <= 300L)) ElvanoTheme.FoxOrange
            else if (unit.isRunning) ElvanoTheme.TextPrimary else ElvanoTheme.TextSecondary
        )
        v.info.text = when {
            unit.hasExpired -> "SESI SELESAI"
            !unit.isRunning -> ""
            unit.isPaused -> "DIJEDA  •  ${unit.customerName}"
            else -> unit.customerName.ifBlank { "PLAYER" }
        }
        v.info.setTextColor(if (unit.isRunning && !unit.isPaused) ElvanoTheme.TextSecondary else ElvanoTheme.TextMuted)
        v.price.text = when {
            unit.isRunning -> rupiah(calculatePrice(unit))
            unit.hasExpired -> rupiah(unit.lastPrice)
            else -> ""
        }
        v.control.text = if (unit.isRunning) "KONTROL  ⋯" else "＋ MULAI"
        v.control.background = HudPanelDrawable(if (unit.isRunning) Color.rgb(23, 45, 68) else ElvanoTheme.ElectricBlueDark, if (unit.isRunning) ElvanoTheme.LimeGreen else ElvanoTheme.ElectricBlueGlow, if (unit.isRunning) ElvanoTheme.LimeGreen else ElvanoTheme.ElectricBlueGlow, resources.displayMetrics.density)
        v.control.setTextColor(Color.WHITE)
    }

    private fun showOverlayStyleDialog() {
        val prefs = getSharedPreferences("overlay_style", MODE_PRIVATE)
        val saved = try { JSONObject(prefs.getString("style", "{}") ?: "{}") } catch (_: Exception) { JSONObject() }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
            setBackgroundColor(Color.rgb(8, 14, 24))
        }
        fun section(label: String) {
            panel.addView(TextView(this).apply {
                text = label
                textSize = 10f
                letterSpacing = 0.10f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(ElvanoTheme.LimeGreen)
                setPadding(0, dp(12), 0, dp(5))
            })
        }
        fun field(label: String, value: String, hint: String, numeric: Boolean = false): EditText {
            val wrap = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(10), dp(6), dp(10), dp(4))
                background = HudPanelDrawable(Color.rgb(15, 25, 40), Color.rgb(42, 64, 88), ElvanoTheme.ElectricBlueGlow, resources.displayMetrics.density)
            }
            wrap.addView(TextView(this).apply {
                text = label
                textSize = 11f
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
                // Remove the Material underline: it crossed the text baseline
                // on compact screens. The field now has its own HUD frame.
                background = HudPanelDrawable(Color.rgb(8, 14, 24), Color.rgb(48, 73, 100), ElvanoTheme.ElectricBlue, resources.displayMetrics.density)
                backgroundTintList = null
                if (numeric) inputType = InputType.TYPE_CLASS_NUMBER
                setPadding(dp(10), dp(8), dp(10), dp(8))
                minHeight = dp(44)
                gravity = Gravity.CENTER_VERTICAL
                includeFontPadding = true
                setSingleLine(true)
            }
            wrap.addView(edit)
            panel.addView(wrap, LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(4); bottomMargin = dp(4)
            })
            return edit
        }
        section("IDENTITAS ELVANO")
        val title = field("Nama brand yang tampil di TV", saved.optString("headerText", "ELVANO STATION"), "ELVANO STATION")
        section("WARNA & TIPOGRAFI")
        val headerColor = field("Warna aksen / judul", saved.optString("headerTextColor", "#38BDF8"), "#38BDF8")
        val headerSize = field("Ukuran judul (10–40)", saved.optInt("headerTextSize", 13).toString(), "13", true)
        val timerColor = field("Warna angka timer", saved.optString("timerTextColor", "#FFFFFF"), "#FFFFFF")
        val timerSize = field("Ukuran angka timer (18–72)", saved.optInt("timerTextSize", 24).toString(), "24", true)
        section("PANEL OVERLAY")
        val bgColor = field("Warna latar", saved.optString("backgroundColor", "#0F172A"), "#0F172A")
        val alpha = field("Transparansi latar (40–100%)", saved.optInt("backgroundAlpha", 80).toString(), "80", true)

        val scroll = ScrollView(this).apply { isFillViewport = true; addView(panel) }
        val dialog = AlertDialog.Builder(this)
            .setTitle("KUSTOMISASI OVERLAY TV")
            .setView(scroll)
            .setPositiveButton("SIMPAN & TERAPKAN", null)
            .setNegativeButton("BATAL", null)
            .create()
        dialog.setOnShowListener {
            styleDialog(dialog)
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(ElvanoTheme.LimeGreen)
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(Color.rgb(148, 163, 184))
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
                val brand = title.text.toString().trim().ifBlank { "ELVANO STATION" }
                val hc = headerColor.text.toString().trim().ifBlank { "#38BDF8" }
                val tc = timerColor.text.toString().trim().ifBlank { "#FFFFFF" }
                val bc = bgColor.text.toString().trim().ifBlank { "#0F172A" }
                try { Color.parseColor(hc); Color.parseColor(tc); Color.parseColor(bc) }
                catch (_: Exception) {
                    Toast.makeText(this, "Format warna harus #RRGGBB", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                val config = TvDisplayConfig(
                    overlayPosition = saved.optString("overlayPosition", "TOP_RIGHT"),
                    offsetXDp = saved.optInt("offsetXDp", 48).coerceIn(0, 100),
                    offsetYDp = saved.optInt("offsetYDp", 27).coerceIn(0, 100),
                    timerScalePercent = saved.optInt("timerScalePercent", 100).coerceIn(80, 150),
                    bgOpacityPercent = (alpha.text.toString().toIntOrNull() ?: 80).coerceIn(40, 100),
                    accentColorHex = hc,
                    brandName = brand,
                    brandTagline = "PLAY • CONNECT • REPEAT",
                    brandLogoBase64 = getSharedPreferences("branding_assets", MODE_PRIVATE).getString("brandLogoBase64", "") ?: "",
                    standbyMascotBase64 = getSharedPreferences("branding_assets", MODE_PRIVATE).getString("standbyMascotBase64", "") ?: "",
                    expiredMascotBase64 = getSharedPreferences("branding_assets", MODE_PRIVATE).getString("expiredMascotBase64", "") ?: "",
                    standbyBackgroundBase64 = getSharedPreferences("branding_assets", MODE_PRIVATE).getString("standbyBackgroundBase64", "") ?: "",
                    expiredBackgroundBase64 = getSharedPreferences("branding_assets", MODE_PRIVATE).getString("expiredBackgroundBase64", "") ?: "",
                    standbyMessage = getSharedPreferences("branding_assets", MODE_PRIVATE).getString("standbyMessage", "SIAP DIMAINKAN") ?: "SIAP DIMAINKAN",
                    expiredTitle = getSharedPreferences("branding_assets", MODE_PRIVATE).getString("expiredTitle", "WAKTU HABIS") ?: "WAKTU HABIS",
                    expiredMessage = getSharedPreferences("branding_assets", MODE_PRIVATE).getString("expiredMessage", "Silakan ke kasir untuk pembayaran atau perpanjang sesi.") ?: "Silakan ke kasir untuk pembayaran atau perpanjang sesi."
                )
                val legacyStyle = JSONObject().apply {
                    put("action", "OVERLAY_STYLE")
                    put("headerText", brand)
                    put("headerTextColor", hc)
                    put("headerTextSize", (headerSize.text.toString().toIntOrNull() ?: 13).coerceIn(10, 40))
                    put("timerTextColor", tc)
                    put("timerTextSize", (timerSize.text.toString().toIntOrNull() ?: 24).coerceIn(18, 72))
                    put("backgroundColor", bc)
                    put("backgroundAlpha", config.bgOpacityPercent)
                }
                prefs.edit().putString("style", legacyStyle.toString()).apply()
                val count = tvConnections.sendConfigUpdate(null, JSONObject(config.toJson()))
                tvConnections.sendDisplayMessage(null, legacyStyle)
                dialog.dismiss()
                Toast.makeText(this, "Overlay Elvano diterapkan ke $count TV online", Toast.LENGTH_LONG).show()
            }
        }
        dialog.show()
    }

    private fun sendOverlayStyleToUnit(unitId: Int) {
        try {
            val saved = getSharedPreferences("overlay_style", MODE_PRIVATE).getString("style", null)
            val legacy = if (saved.isNullOrBlank()) JSONObject() else JSONObject(saved)
            val config = TvDisplayConfig(
                overlayPosition = legacy.optString("overlayPosition", "TOP_RIGHT"),
                offsetXDp = legacy.optInt("offsetXDp", 48),
                offsetYDp = legacy.optInt("offsetYDp", 27),
                bgOpacityPercent = legacy.optInt("backgroundAlpha", 80).coerceIn(40, 100),
                timerScalePercent = legacy.optInt("timerScalePercent", 100).coerceIn(80, 150),
                accentColorHex = legacy.optString("headerTextColor", "#38BDF8"),
                brandLogoBase64 = getSharedPreferences("branding_assets", MODE_PRIVATE).getString("brandLogoBase64", "") ?: "",
                standbyMascotBase64 = getSharedPreferences("branding_assets", MODE_PRIVATE).getString("standbyMascotBase64", "") ?: "",
                expiredMascotBase64 = getSharedPreferences("branding_assets", MODE_PRIVATE).getString("expiredMascotBase64", "") ?: "",
                standbyBackgroundBase64 = getSharedPreferences("branding_assets", MODE_PRIVATE).getString("standbyBackgroundBase64", "") ?: "",
                expiredBackgroundBase64 = getSharedPreferences("branding_assets", MODE_PRIVATE).getString("expiredBackgroundBase64", "") ?: "",
                standbyMessage = getSharedPreferences("branding_assets", MODE_PRIVATE).getString("standbyMessage", "SIAP DIMAINKAN") ?: "SIAP DIMAINKAN",
                expiredTitle = getSharedPreferences("branding_assets", MODE_PRIVATE).getString("expiredTitle", "WAKTU HABIS") ?: "WAKTU HABIS",
                expiredMessage = getSharedPreferences("branding_assets", MODE_PRIVATE).getString("expiredMessage", "Silakan ke kasir untuk pembayaran atau perpanjang sesi.") ?: "Silakan ke kasir untuk pembayaran atau perpanjang sesi."
            )
            tvConnections.sendConfigUpdate(unitId, JSONObject(config.toJson()))
            if (legacy.length() > 0) tvConnections.sendDisplayMessage(unitId, legacy)
        } catch (_: Exception) { }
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

    private fun showMessageEditor(type:String){
        pendingMessageType=type;val prefs=getSharedPreferences("display_messages",MODE_PRIVATE)
        val saved=try{JSONObject(prefs.getString(type,"{}")?:"{}")}catch(_:Exception){JSONObject()};pendingImageBase64=saved.optString("imageBase64","")
        val panel=settingsPanel();val message=settingsField(panel,"ISI PESAN","Tulis pesan untuk pelanggan",saved.optString("text",""),multiline=true)
        val bg=settingsField(panel,"WARNA LATAR","#0F172A",saved.optString("backgroundColor","#0F172A"));val fg=settingsField(panel,"WARNA TULISAN","#FFFFFF",saved.optString("textColor","#FFFFFF"))
        val size=settingsField(panel,"UKURAN TULISAN","34",saved.optInt("textSize",34).toString(),true)
        val status=TextView(this).apply{text=if(pendingImageBase64.isNotBlank())"Gambar terpasang" else "Belum ada gambar";setTextColor(ElvanoTheme.TextSecondary);textSize=11f};panel.addView(status)
        val pick=actionButton("PILIH / GANTI GAMBAR",ElvanoTheme.ElectricBlue){startActivityForResult(Intent.createChooser(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"),"Pilih gambar"),7101)}
        panel.addView(pick,LinearLayout.LayoutParams(-1,dp(42)))
        val clear=actionButton("HAPUS GAMBAR",Color.rgb(75,35,43)){pendingImageBase64="";status.text="Gambar akan dihapus";status.tag="cleared"}
        panel.addView(clear,LinearLayout.LayoutParams(-1,dp(42)))
        val d=AlertDialog.Builder(this).setTitle(if(type=="opening")"PESAN PEMBUKA" else "PESAN PENUTUP").setView(ScrollView(this).apply{addView(panel)}).setPositiveButton("SIMPAN",null).setNegativeButton("BATAL",null).create()
        d.setOnShowListener{styleDialog(d);d.getButton(-1).setOnClickListener{
            val b=bg.text.toString().ifBlank{"#0F172A"};val f=fg.text.toString().ifBlank{"#FFFFFF"}
            try{Color.parseColor(b);Color.parseColor(f)}catch(_:Exception){Toast.makeText(this,"Format warna harus #RRGGBB",Toast.LENGTH_LONG).show();return@setOnClickListener}
            val data=JSONObject().apply{put("action",if(type=="opening")"OPENING_MESSAGE" else "CLOSING_MESSAGE");put("text",message.text.toString());put("backgroundColor",b);put("textColor",f);put("textSize",(size.text.toString().toIntOrNull()?:34).coerceIn(18,64));if(status.tag!="cleared"&&pendingImageBase64.isNotBlank())put("imageBase64",pendingImageBase64);put("durationMs",8000L)}
            prefs.edit().putString(type,data.toString()).apply();d.dismiss();Toast.makeText(this,"Pesan disimpan",Toast.LENGTH_SHORT).show()
        }};d.show()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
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
        if (requestCode == 7103) {
            try {
                val bitmap = contentResolver.openInputStream(data.data!!)?.use { BitmapFactory.decodeStream(it) }
                    ?: throw IllegalArgumentException("Gambar tidak dapat dibaca")
                val scale = minOf(1f, 1280f / maxOf(bitmap.width, bitmap.height))
                val resized = if (scale < 1f) Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true) else bitmap
                val output = java.io.ByteArrayOutputStream()
                @Suppress("DEPRECATION")
                resized.compress(Bitmap.CompressFormat.WEBP, 80, output)
                pendingAlertImageBase64 = Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
                getSharedPreferences("display_messages", MODE_PRIVATE).edit().putString("alert_image_base64", pendingAlertImageBase64).apply()
                Toast.makeText(this, "Gambar peringatan disimpan", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "Gagal memuat gambar: ${e.message}", Toast.LENGTH_LONG).show()
            }
            return
        }
        if (requestCode != 7101) return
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
            tvConnections.sendDisplayMessage(unitId, json)
        } catch (_: Exception) { }
    }

    private fun showAlertComposer(){
        val panel=settingsPanel();val message=settingsField(panel,"ISI PERINGATAN","Tulis pengumuman","",multiline=true)
        val target=Spinner(this).apply{
            adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,listOf("Semua unit","Unit 1","Unit 2","Unit 3","Unit 4","Unit 5","Unit 6"))
            background=HudPanelDrawable(ElvanoTheme.BgSecondary,Color.rgb(48,73,100),ElvanoTheme.ElectricBlueGlow,resources.displayMetrics.density)
            setPadding(dp(10),dp(7),dp(10),dp(7))
        }
        panel.addView(TextView(this).apply{text="TUJUAN PENGIRIMAN";textSize=10f;setTextColor(ElvanoTheme.LimeGreen)});panel.addView(target)
        val bg=settingsField(panel,"WARNA LATAR","#172033","#172033");val fg=settingsField(panel,"WARNA TULISAN","#D4FF66","#D4FF66")
        pendingAlertImageBase64 = getSharedPreferences("display_messages", MODE_PRIVATE).getString("alert_image_base64", "") ?: ""
        val imageStatus = TextView(this).apply {
            text = if (pendingAlertImageBase64.isBlank()) "Belum ada gambar tambahan" else "Gambar peringatan terpasang"
            textSize = 11f; setTextColor(ElvanoTheme.TextSecondary); setPadding(0, dp(8), 0, dp(4))
        }
        panel.addView(imageStatus)
        panel.addView(actionButton("PILIH GAMBAR PERINGATAN", ElvanoTheme.ElectricBlue) {
            startActivityForResult(Intent.createChooser(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), "Pilih gambar peringatan"), 7103)
        }, LinearLayout.LayoutParams(-1, dp(40)))
        panel.addView(actionButton("HAPUS GAMBAR", Color.rgb(75,35,43)) {
            pendingAlertImageBase64 = ""
            getSharedPreferences("display_messages", MODE_PRIVATE).edit().remove("alert_image_base64").apply()
            imageStatus.text = "Gambar akan dihapus"
        }, LinearLayout.LayoutParams(-1, dp(40)))
        val d=AlertDialog.Builder(this).setTitle("KIRIM PERINGATAN").setView(panel).setPositiveButton("KIRIM SEKARANG",null).setNegativeButton("BATAL",null).create()
        d.setOnShowListener{styleDialog(d);d.getButton(-1).setOnClickListener{
            if(message.text.isBlank()){message.error="Pesan wajib diisi";return@setOnClickListener}
            val b=bg.text.toString();val f=fg.text.toString();try{Color.parseColor(b);Color.parseColor(f)}catch(_:Exception){Toast.makeText(this,"Format warna tidak valid",Toast.LENGTH_LONG).show();return@setOnClickListener}
            val data=JSONObject().apply{put("action","ALERT");put("text",message.text.toString());put("backgroundColor",b);put("textColor",f);put("textSize",30);put("durationMs",10000L);if(pendingAlertImageBase64.isNotBlank())put("imageBase64",pendingAlertImageBase64)}
            val n=target.selectedItemPosition;val count=tvConnections.sendDisplayMessage(if(n==0)null else n,data);d.dismiss();Toast.makeText(this,"Peringatan dikirim ke $count TV",Toast.LENGTH_SHORT).show()
        }};d.show()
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
        d.setOnShowListener{styleDialog(d);d.getButton(-1).setOnClickListener{
            val current=getSharedPreferences("admin",MODE_PRIVATE).getString("pin","1234");val value=fresh.text.toString()
            if(old.text.toString()!=current){old.error="PIN lama salah";return@setOnClickListener}
            if(value.length<4||!value.all{it.isDigit()}){fresh.error="Minimal 4 angka";return@setOnClickListener}
            if(value!=confirm.text.toString()){confirm.error="PIN tidak sama";return@setOnClickListener}
            getSharedPreferences("admin",MODE_PRIVATE).edit().putString("pin",value).apply();d.dismiss();Toast.makeText(this,"PIN berhasil diperbarui",Toast.LENGTH_SHORT).show()
        }};d.show()
    }

    private fun persistSessions() {
        val array = JSONArray()
        units.forEach { u ->
            array.put(JSONObject().apply {
                put("id", u.id); put("running", u.isRunning); put("paused", u.isPaused)
                put("name", u.customerName); put("remaining", u.remainingSec)
                put("billed", u.billedSec); put("end", u.endAtMillis)
                put("expired", u.hasExpired); put("lastPrice", u.lastPrice)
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
                u.hasExpired = item.optBoolean("expired")
                u.lastPrice = item.optLong("lastPrice")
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
        if (::tvConnections.isInitialized) tvConnections.close()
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
