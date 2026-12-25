package com.elvano.tvclient

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.*
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private val prefs by lazy { getSharedPreferences("elvano_tv", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        applyImmersiveMode()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#0F172A"))
            setPadding(48, 36, 48, 36)
        }

        val title = TextView(this).apply {
            text = "ELVANO STATION • TV CLIENT"
            textSize = 24f
            setTextColor(Color.parseColor("#38BDF8"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 24)
        }

        val etUnit = EditText(this).apply {
            hint = "Nomor Unit (1 - 6)"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(prefs.getInt("unit_id", 1).toString())
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            setBackgroundColor(Color.parseColor("#1E293B"))
            setPadding(24, 16, 24, 16)
        }

        val etServerIp = EditText(this).apply {
            hint = "IP HP Admin (contoh: 192.168.1.50)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setText(prefs.getString("server_ip", "192.168.1.50"))
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            setBackgroundColor(Color.parseColor("#1E293B"))
            setPadding(24, 16, 24, 16)
        }

        val hdmiLabel = TextView(this).apply {
            text = "INPUT HDMI KONSOL"
            textSize = 14f
            setTextColor(Color.LTGRAY)
            setPadding(0, 8, 0, 4)
        }
        val hdmiOptions = listOf("HDMI 1", "HDMI 2", "HDMI 3")
        val hdmiSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_item, hdmiOptions).also {
                it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
            setSelection((prefs.getInt("hdmi_port", 1) - 1).coerceIn(0, 2))
        }

        val status = TextView(this).apply {
            text = "Mode kiosk aktif • koneksi akan dicoba otomatis"
            textSize = 13f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 12)
        }
        val btnStart = Button(this).apply { text = "SIMPAN & HUBUNGKAN" }
        val btnTest = Button(this).apply { text = "TEST TIMER 15 DETIK" }

        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(0, 10, 0, 10) }

        root.addView(title)
        root.addView(etUnit, lp)
        root.addView(etServerIp, lp)
        root.addView(hdmiLabel, lp)
        root.addView(hdmiSpinner, lp)
        root.addView(btnStart, lp)
        root.addView(btnTest, lp)
        root.addView(status)
        setContentView(root)

        btnStart.setOnClickListener {
            val unitId = etUnit.text.toString().toIntOrNull()
            val serverIp = etServerIp.text.toString().trim()
            if (unitId == null || unitId !in 1..6) {
                etUnit.error = "Masukkan Unit 1 sampai 6"
                return@setOnClickListener
            }
            if (serverIp.isBlank()) {
                etServerIp.error = "IP HP Admin wajib diisi"
                return@setOnClickListener
            }
            prefs.edit()
                .putInt("unit_id", unitId)
                .putString("server_ip", serverIp)
                .putInt("hdmi_port", hdmiSpinner.selectedItemPosition + 1)
                .putBoolean("configured", true)
                .apply()
            if (!checkOverlayPermission()) return@setOnClickListener
            startConnectionService(unitId, serverIp)
            enterKioskMode()
            Toast.makeText(this, "Pengaturan tersimpan • Unit $unitId", Toast.LENGTH_SHORT).show()
        }

        btnTest.setOnClickListener {
            val unitId = etUnit.text.toString().toIntOrNull()
            if (unitId == null || unitId !in 1..6) {
                etUnit.error = "Masukkan Unit 1 sampai 6"
                return@setOnClickListener
            }
            if (!checkOverlayPermission()) return@setOnClickListener
            val testIntent = Intent(this, BillingOverlayService::class.java).apply {
                action = "TEST"
                putExtra("unit_id", unitId)
                putExtra("seconds", 15L)
            }
            startOverlayService(testIntent)
        }

        // Restore the billing connection whenever the TV client is opened after boot.
        if (prefs.getBoolean("configured", false)) {
            val unitId = prefs.getInt("unit_id", 1)
            val serverIp = prefs.getString("server_ip", null)
            if (!serverIp.isNullOrBlank() && checkOverlayPermission()) {
                startConnectionService(unitId, serverIp)
            }
        }

        enterKioskMode()
    }

    private fun startConnectionService(unitId: Int, serverIp: String) {
        val serviceIntent = Intent(this, BillingOverlayService::class.java).apply {
            action = "CONNECT"
            putExtra("unit_id", unitId)
            putExtra("server_ip", serverIp)
        }
        startOverlayService(serviceIntent)
    }

    private fun applyImmersiveMode() {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            )
    }

    private fun enterKioskMode() {
        try {
            // Fully locked task mode requires this app to be allowlisted by a Device Owner.
            // On ordinary TVs Android falls back to user screen-pinning behavior.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) startLockTask()
        } catch (_: Exception) {
            // Keep immersive fullscreen even when the TV firmware disallows task pinning.
        }
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveMode()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyImmersiveMode()
    }

    private fun checkOverlayPermission(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Izinkan Elvano TV tampil di atas aplikasi lain", Toast.LENGTH_LONG).show()
            val permissionIntent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(permissionIntent)
            return false
        }
        return true
    }

    private fun startOverlayService(serviceIntent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent)
        } else {
            startService(serviceIntent)
        }
    }
}
