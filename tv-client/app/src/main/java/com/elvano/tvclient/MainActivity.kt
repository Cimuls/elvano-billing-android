package com.elvano.tvclient

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.util.TypedValue
import android.util.Base64
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.elvano.tvclient.ui.ElvanoTheme
import com.elvano.tvclient.model.TvDisplayConfig

class MainActivity : AppCompatActivity() {

    private val prefs by lazy { getSharedPreferences("elvano_tv", Context.MODE_PRIVATE) }
    private lateinit var unitInput: EditText
    private lateinit var tvIpValue: TextView
    private lateinit var statusText: TextView
    private var adminSettingsVisible = false
    private var adminHoldTriggered = false
    private val adminHoldHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val adminHoldRunnable = Runnable {
        if (!adminSettingsVisible && prefs.getBoolean("configured", false)) {
            adminHoldTriggered = true
            adminSettingsVisible = true
            setContentView(createScreen())
            startOverlayService(Intent(this, BillingOverlayService::class.java).apply { action = "SHOW_ADMIN_SETTINGS" })
            unitInput.requestFocus()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        applyImmersiveMode()
        if (prefs.getBoolean("configured", false)) {
            setContentView(View(this).apply { setBackgroundColor(ElvanoTheme.BgPrimary) })
            if (checkOverlayPermission()) startHostService(prefs.getInt("unit_id", 1))
        } else {
            adminSettingsVisible = true
            setContentView(createScreen())
        }
        enterKioskMode()
    }

    private fun createScreen(): View {
        val root = FrameLayout(this).apply {
            setBackgroundColor(ElvanoTheme.BgPrimary)
            addView(CircuitBackdrop(this@MainActivity), FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(48), dp(27), dp(48), dp(27))
        }

        val left = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        val setupConfig = TvDisplayConfig.load(this)
        val setupMascotBitmap = decodeScaledBitmap(setupConfig.standbyMascotBase64)
        val mascotView: View = if (setupMascotBitmap != null) ImageView(this).apply {
            setImageBitmap(setupMascotBitmap)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Maskot Elvano"
        } else FoxMascotView(this)
        left.addView(mascotView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        left.addView(label("GAMING • CONNECT • PLAY", 16f, ElvanoTheme.TextSecondary).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.16f
        })

        val right = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(4), dp(8), dp(4))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val setupLogoBitmap = decodeScaledBitmap(setupConfig.brandLogoBase64)
        val logo = ImageView(this).apply {
            if (setupLogoBitmap != null) setImageBitmap(setupLogoBitmap) else setImageResource(R.drawable.elvano_logo_header)
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = true
            contentDescription = "Elvano Station"
        }
        header.addView(logo, LinearLayout.LayoutParams(dp(245), dp(76)))
        header.addView(label("•  TV CLIENT", 27f, Color.WHITE).apply {
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            setPadding(dp(12), 0, 0, 0)
        })
        right.addView(header, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(88)
        ).apply { bottomMargin = dp(12) })

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(28), dp(24), dp(28), dp(24))
            background = hudPanel()
        }
        val leftColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, dp(20), 0)
        }
        leftColumn.addView(label("KONFIGURASI PERANGKAT", 18f, ElvanoTheme.ElectricBlueGlow).apply {
            typeface = Typeface.DEFAULT_BOLD
            isFocusable = false
        })
        leftColumn.addView(label("UNIT ID", 16f, ElvanoTheme.TextSecondary).apply {
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(4), dp(16), 0, dp(6))
            isFocusable = false
        })
        unitInput = EditText(this).apply {
            id = View.generateViewId()
            setText(prefs.getInt("unit_id", 1).toString())
            inputType = InputType.TYPE_CLASS_NUMBER
            textSize = 22f
            setTextColor(Color.WHITE)
            setHintTextColor(ElvanoTheme.TextMuted)
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            maxLines = 1
            setSelectAllOnFocus(true)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = fieldBackground()
            isFocusable = true
            isFocusableInTouchMode = false
            attachRemoteFocus(this)
        }
        leftColumn.addView(unitInput, fieldParams())
        leftColumn.addView(label("IP TV CLIENT • HOST OTOMATIS", 16f, ElvanoTheme.TextSecondary).apply {
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(4), dp(16), 0, dp(6))
            isFocusable = false
        })
        tvIpValue = label(getLocalIpv4(), 18f, Color.WHITE).apply {
            typeface = Typeface.create("sans-serif-monospace", Typeface.BOLD)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(13), dp(16), dp(13))
            background = fieldBackground()
            isSingleLine = true
            isFocusable = false
        }
        leftColumn.addView(tvIpValue, fieldParams())
        leftColumn.addView(label("IP dibuat otomatis oleh TV • Port WebSocket 8080", 16f, ElvanoTheme.TextSecondary).apply {
            setPadding(dp(4), dp(10), 0, 0)
            isFocusable = false
        })
        val rightColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(18), 0, 0, 0)
        }
        val saveButton = actionButton("SIMPAN & HUBUNGKAN", ElvanoTheme.LimeGreen, Color.rgb(20, 30, 4)).apply { id = View.generateViewId() }
        val testButton = actionButton("TEST TIMER 15 DETIK", Color.rgb(28, 23, 24), ElvanoTheme.FoxOrangeLight).apply {
            id = View.generateViewId()
            background = GradientDrawable().apply {
                setColor(Color.rgb(28, 23, 24))
                setStroke(dp(2), ElvanoTheme.FoxOrange)
                cornerRadius = dp(10).toFloat()
            }
        }
        val closeButton = actionButton("TUTUP", Color.rgb(25, 37, 53), Color.WHITE).apply { id = View.generateViewId() }
        listOf(saveButton, testButton, closeButton).forEachIndexed { index, button ->
            button.isFocusable = true
            button.isFocusableInTouchMode = false
            rightColumn.addView(button, buttonParams(if (index == 0) 0 else dp(14)))
            attachRemoteFocus(button)
        }
        saveButton.setOnClickListener { saveAndConnect() }
        testButton.setOnClickListener { runTimerTest() }
        unitInput.nextFocusUpId = unitInput.id
        unitInput.nextFocusDownId = saveButton.id
        unitInput.nextFocusLeftId = unitInput.id
        unitInput.nextFocusRightId = saveButton.id
        saveButton.nextFocusUpId = unitInput.id
        saveButton.nextFocusDownId = testButton.id
        saveButton.nextFocusLeftId = unitInput.id
        saveButton.nextFocusRightId = saveButton.id
        testButton.nextFocusUpId = saveButton.id
        testButton.nextFocusDownId = closeButton.id
        testButton.nextFocusLeftId = unitInput.id
        testButton.nextFocusRightId = testButton.id
        closeButton.nextFocusUpId = testButton.id
        closeButton.nextFocusDownId = closeButton.id
        closeButton.nextFocusLeftId = unitInput.id
        closeButton.nextFocusRightId = closeButton.id
        closeButton.setOnClickListener { returnToStandby() }
        val pairingQr = ImageView(this).apply {
            contentDescription = "QR Pairing Elvano TV"
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(createPairingQr())
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        rightColumn.addView(pairingQr, LinearLayout.LayoutParams(dp(92), dp(92)).apply {
            gravity = Gravity.CENTER
            topMargin = dp(10)
        })
        rightColumn.addView(label("SCAN DARI ADMIN HP", 16f, ElvanoTheme.TextSecondary).apply {
            gravity = Gravity.CENTER
            isFocusable = false
        })
        panel.addView(leftColumn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.1f))
        panel.addView(rightColumn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f))
        right.addView(panel, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        statusText = label("MODE KIOSK AKTIF • KONEKSI AKAN DICOBA OTOMATIS", 16f, ElvanoTheme.TextSecondary).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, 0)
        }
        right.addView(statusText)

        content.addView(left, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.37f))
        content.addView(right, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.63f))
        root.addView(content, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        return root
    }

    private fun decodeScaledBitmap(encoded: String): Bitmap? {
        if (encoded.isBlank()) return null
        return try {
            val bytes = Base64.decode(encoded, Base64.DEFAULT)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / sample > 1200 || bounds.outHeight / sample > 700) sample *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            })
        } catch (_: Exception) { null }
    }

    private fun createPairingQr(): Bitmap? {
        return try {
            val ip = getLocalIpv4()
            val unit = prefs.getInt("unit_id", 1)
            if (ip == "Tidak terdeteksi") return null
            val payload = "elvano://pair?ip=" + ip + "&port=8080&unit=" + unit
            val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 280, 280)
            Bitmap.createBitmap(280, 280, Bitmap.Config.RGB_565).also { bitmap ->
                for (x in 0 until 280) for (y in 0 until 280) {
                    bitmap.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
                }
            }
        } catch (_: Exception) { null }
    }

    private fun saveAndConnect() {
        val unitId = unitInput.text.toString().toIntOrNull()
        if (unitId == null || unitId !in 1..6) {
            unitInput.error = "Masukkan Unit 1 sampai 6"
            return
        }
        prefs.edit().putInt("unit_id", unitId).putBoolean("configured", true).apply()
        if (!checkOverlayPermission()) return
        startHostService(unitId)
        statusText.text = "UNIT $unitId AKTIF • MENUNGGU KONEKSI DARI ADMIN"
        Toast.makeText(this, "Pengaturan tersimpan • Unit $unitId", Toast.LENGTH_SHORT).show()
        enterKioskMode()
    }

    private fun runTimerTest() {
        val unitId = unitInput.text.toString().toIntOrNull()
        if (unitId == null || unitId !in 1..6) {
            unitInput.error = "Masukkan Unit 1 sampai 6"
            return
        }
        if (!checkOverlayPermission()) return
        val testIntent = Intent(this, BillingOverlayService::class.java).apply {
            action = "TEST"
            putExtra("unit_id", unitId)
            putExtra("seconds", 15L)
        }
        startOverlayService(testIntent)
    }

    private fun label(textValue: String, size: Float, color: Int) = TextView(this).apply {
        text = textValue
        textSize = size
        setTextColor(color)
        includeFontPadding = false
    }

    private fun fieldParams() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, dp(56)
    )

    private fun buttonParams(top: Int) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, dp(58)
    ).apply { topMargin = top }

    private fun actionButton(textValue: String, fill: Int, textColor: Int) = Button(this).apply {
        text = textValue
        textSize = 16f
        setTextColor(textColor)
        typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
        isAllCaps = false
        background = GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(7).toFloat()
            if (fill == ElvanoTheme.LimeGreen) setStroke(dp(2), ElvanoTheme.LimeGreenLight)
        }
        isFocusable = true
        isFocusableInTouchMode = true
        setPadding(dp(16), 0, dp(16), 0)
    }

    private fun attachRemoteFocus(view: View) {
        view.isFocusable = true
        view.isFocusableInTouchMode = false
        view.setOnFocusChangeListener { target, focused ->
            target.animate().scaleX(if (focused) 1.05f else 1f)
                .scaleY(if (focused) 1.05f else 1f).setDuration(135L).start()
            target.elevation = dp(if (focused) 14 else 2).toFloat()
            target.background = GradientDrawable().apply {
                setColor(if (focused) Color.rgb(24, 48, 62) else Color.rgb(25, 37, 53))
                setStroke(dp(if (focused) 4 else 2), if (focused) ElvanoTheme.LimeGreen else ElvanoTheme.ElectricBlue)
                cornerRadius = dp(10).toFloat()
            }
        }
    }

    private fun fieldBackground() = GradientDrawable().apply {
        setColor(Color.rgb(25, 37, 53))
        setStroke(dp(2), ElvanoTheme.ElectricBlue)
        cornerRadius = dp(7).toFloat()
    }

    private fun hudPanel() = GradientDrawable().apply {
        setColor(Color.argb(238, 13, 21, 33))
        setStroke(dp(3), ElvanoTheme.ElectricBlueDark)
        cornerRadius = dp(15).toFloat()
    }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics
    ).toInt()

    private fun getLocalIpv4(): String {
        return try {
            java.util.Collections.list(java.net.NetworkInterface.getNetworkInterfaces())
                .asSequence()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { java.util.Collections.list(it.inetAddresses).asSequence() }
                .filterIsInstance<java.net.Inet4Address>()
                .firstOrNull { !it.isLoopbackAddress }
                ?.hostAddress ?: "Tidak terdeteksi"
        } catch (_: Exception) {
            "Tidak terdeteksi"
        }
    }

    private fun startHostService(unitId: Int) {
        val serviceIntent = Intent(this, BillingOverlayService::class.java).apply {
            action = "HOST"
            putExtra("unit_id", unitId)
        }
        startOverlayService(serviceIntent)
    }

    private fun applyImmersiveMode() {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            )
    }

    private fun enterKioskMode() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) startLockTask()
        } catch (_: Exception) { }
    }

    override fun onBackPressed() {
        if (adminSettingsVisible && prefs.getBoolean("configured", false)) {
            returnToStandby()
            return
        }
        if (!prefs.getBoolean("configured", false)) super.onBackPressed()
        // Tombol Back di layar pelanggan ditahan agar TV tidak keluar ke launcher.
    }

    private fun returnToStandby() {
        adminSettingsVisible = false
        setContentView(View(this).apply { setBackgroundColor(ElvanoTheme.BgPrimary) })
        startOverlayService(Intent(this, BillingOverlayService::class.java).apply { action = "SHOW_CUSTOMER_STANDBY" })
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (!adminSettingsVisible && prefs.getBoolean("configured", false) &&
            (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_MENU)) {
            if (event?.repeatCount == 0) {
                adminHoldTriggered = false
                adminHoldHandler.removeCallbacks(adminHoldRunnable)
                adminHoldHandler.postDelayed(adminHoldRunnable, 3000L)
            }
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_MENU) {
            adminHoldHandler.removeCallbacks(adminHoldRunnable)
            if (adminHoldTriggered) {
                adminHoldTriggered = false
                return true
            }
            if (!adminSettingsVisible && prefs.getBoolean("configured", false)) return true
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveMode()
        if (::tvIpValue.isInitialized) tvIpValue.text = getLocalIpv4()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyImmersiveMode()
    }

    private fun checkOverlayPermission(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Izinkan Elvano TV tampil di atas aplikasi lain", Toast.LENGTH_LONG).show()
            val permissionIntent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")
            )
            startActivity(permissionIntent)
            return false
        }
        return true
    }

    private fun startOverlayService(serviceIntent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(serviceIntent)
        else startService(serviceIntent)
    }
}

/** Decorative circuit-board backdrop, drawn locally so the TV screen needs no network asset. */
private class CircuitBackdrop(context: Context) : View(context) {
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(0, 105, 220)
        style = Paint.Style.STROKE
        strokeWidth = 3f
        alpha = 150
    }
    private val faint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(42, 65, 91)
        style = Paint.Style.STROKE
        strokeWidth = 2f
        alpha = 105
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val p = Path().apply {
            moveTo(0f, h * .17f); lineTo(w * .11f, h * .17f); lineTo(w * .17f, 0f)
            moveTo(w * .68f, 0f); lineTo(w * .73f, h * .07f); lineTo(w, h * .07f)
            moveTo(0f, h * .83f); lineTo(w * .08f, h * .83f); lineTo(w * .13f, h)
            moveTo(w * .77f, h); lineTo(w * .84f, h * .88f); lineTo(w, h * .88f)
            moveTo(w * .86f, h * .34f); lineTo(w * .94f, h * .24f); lineTo(w, h * .24f)
        }
        canvas.drawPath(p, line)
        val p2 = Path().apply {
            moveTo(0f, h * .28f); lineTo(w * .08f, h * .28f); lineTo(w * .12f, h * .20f)
            moveTo(w * .54f, h * .06f); lineTo(w * .63f, h * .06f); lineTo(w * .67f, 0f)
            moveTo(w * .36f, h); lineTo(w * .42f, h * .91f); lineTo(w * .53f, h * .91f)
        }
        canvas.drawPath(p2, faint)
        for (row in 0..4) for (col in 0..5) {
            canvas.drawCircle(w * .78f + col * 17f, h * .10f + row * 16f, 3f, line)
        }
        drawHex(canvas, w * .10f, h * .40f, 35f)
        drawHex(canvas, w * .92f, h * .55f, 42f)
    }
    private fun drawHex(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        val path = Path()
        for (i in 0..6) {
            val a = Math.PI / 3.0 * i
            val x = cx + (r * kotlin.math.cos(a)).toFloat()
            val y = cy + (r * kotlin.math.sin(a)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        canvas.drawPath(path, faint)
    }
}

/** Stylized fox mark used as a lightweight fallback while keeping the UI fully offline. */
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
        val s = kotlin.math.min(width * .82f, height * .82f)
        val cx = width / 2f
        val cy = height * .49f
        canvas.save()
        canvas.translate(cx - s / 2f, cy - s / 2f)
        canvas.scale(s / 300f, s / 300f)
        // Headphones
        canvas.drawArc(35f, 25f, 265f, 270f, 180f, 180f, false, blue)
        canvas.drawRoundRect(23f, 125f, 58f, 205f, 15f, 15f, dark)
        canvas.drawRoundRect(242f, 125f, 277f, 205f, 15f, 15f, dark)
        // Ears and head
        val ears = Path().apply {
            moveTo(48f, 130f); lineTo(34f, 8f); lineTo(126f, 70f)
            lineTo(174f, 70f); lineTo(266f, 8f); lineTo(252f, 130f)
            lineTo(230f, 235f); lineTo(70f, 235f); close()
        }
        canvas.drawPath(ears, orange)
        val inner = Path().apply {
            moveTo(57f, 93f); lineTo(48f, 30f); lineTo(105f, 78f); close()
            moveTo(243f, 93f); lineTo(252f, 30f); lineTo(195f, 78f); close()
        }
        canvas.drawPath(inner, cream)
        canvas.drawOval(48f, 65f, 252f, 260f, orange)
        // Cheeks and muzzle
        canvas.drawOval(65f, 164f, 151f, 242f, cream)
        canvas.drawOval(149f, 164f, 235f, 242f, cream)
        canvas.drawOval(108f, 185f, 192f, 249f, cream)
        // Eyes
        canvas.drawOval(84f, 132f, 126f, 184f, white)
        canvas.drawOval(174f, 132f, 216f, 184f, white)
        canvas.drawOval(99f, 145f, 118f, 178f, dark)
        canvas.drawOval(183f, 145f, 202f, 178f, dark)
        canvas.drawCircle(106f, 154f, 5f, white)
        canvas.drawCircle(190f, 154f, 5f, white)
        // Nose and smile
        canvas.drawOval(136f, 190f, 164f, 211f, dark)
        val smile = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = dark.color; style = Paint.Style.STROKE; strokeWidth = 4f
        }
        val mouth = Path().apply {
            moveTo(150f, 209f); cubicTo(143f, 231f, 125f, 232f, 116f, 220f)
            moveTo(150f, 209f); cubicTo(157f, 231f, 175f, 232f, 184f, 220f)
        }
        canvas.drawPath(mouth, smile)
        canvas.restore()
    }
}
