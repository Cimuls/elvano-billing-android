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
import android.widget.*
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    private val unitLabels = listOf(
        "PS1 • PS3", "PS2 • PS3", "PS3 • PS3",
        "PS4 • PS3", "PS5 • PS4", "PS6 • Steam Deck"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("elvano_tv", Context.MODE_PRIVATE)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#080D18"))
            setPadding(48, 36, 48, 36)
        }
        val title = TextView(this).apply {
            text = "ELVANO STATION"
            textSize = 27f
            setTextColor(Color.parseColor("#38BDF8"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 8)
        }
        val subtitle = TextView(this).apply {
            text = "TV CLIENT • PAIRING"
            textSize = 13f
            setTextColor(Color.parseColor("#A3E635"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 28)
        }
        val unitLabel = TextView(this).apply {
            text = "PILIH UNIT TV"
            textSize = 12f
            setTextColor(Color.LTGRAY)
        }
        val unitSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, unitLabels)
            setSelection((prefs.getInt("unit_id", 1).coerceIn(1, 6)) - 1)
            isFocusable = true
        }
        val serverLabel = TextView(this).apply {
            text = "IP HP ADMIN (SATU JARINGAN WI-FI)"
            textSize = 12f
            setTextColor(Color.LTGRAY)
            setPadding(0, 18, 0, 4)
        }
        val etServerIp = EditText(this).apply {
            hint = "Contoh: 192.168.18.10"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setText(prefs.getString("server_ip", ""))
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            setBackgroundColor(Color.parseColor("#1D2A3D"))
            setPadding(24, 16, 24, 16)
            isSingleLine = true
        }
        val status = TextView(this).apply {
            text = "Pilih unit dan masukkan IP server dari Dashboard Admin."
            textSize = 12f
            setTextColor(Color.parseColor("#94A3B8"))
            gravity = Gravity.CENTER
            setPadding(0, 18, 0, 10)
        }
        val btnConnect = Button(this).apply { text = "PAIR & HUBUNGKAN"; isFocusable = true }
        val btnTest = Button(this).apply { text = "TES OVERLAY 15 DETIK"; isFocusable = true }
        val lp = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 8, 0, 8) }

        root.addView(title)
        root.addView(subtitle)
        root.addView(unitLabel, lp)
        root.addView(unitSpinner, lp)
        root.addView(serverLabel, lp)
        root.addView(etServerIp, lp)
        root.addView(status, lp)
        root.addView(btnConnect, lp)
        root.addView(btnTest, lp)
        setContentView(root)

        btnConnect.setOnClickListener {
            val unitId = unitSpinner.selectedItemPosition + 1
            val serverIp = etServerIp.text.toString().trim()
            if (serverIp.isBlank() || !serverIp.matches(Regex("^[0-9.]{7,15}$"))) {
                etServerIp.error = "Masukkan IPv4 HP Admin, contoh 192.168.18.10"
                return@setOnClickListener
            }
            val label = unitLabels[unitId - 1].substringBefore(" •")
            prefs.edit().putInt("unit_id", unitId).putString("unit_label", label)
                .putString("server_ip", serverIp).apply()
            if (!checkOverlayPermission()) return@setOnClickListener
            val serviceIntent = Intent(this, BillingOverlayService::class.java).apply {
                action = "CONNECT"
                putExtra("unit_id", unitId)
                putExtra("unit_label", label)
                putExtra("server_ip", serverIp)
            }
            startOverlayService(serviceIntent)
            status.text = "PAIRING $label • Menghubungkan ke $serverIp:8080"
            status.setTextColor(Color.parseColor("#A3E635"))
        }

        btnTest.setOnClickListener {
            val unitId = unitSpinner.selectedItemPosition + 1
            val label = unitLabels[unitId - 1].substringBefore(" •")
            if (!checkOverlayPermission()) return@setOnClickListener
            prefs.edit().putInt("unit_id", unitId).putString("unit_label", label).apply()
            val testIntent = Intent(this, BillingOverlayService::class.java).apply {
                action = "TEST"
                putExtra("unit_id", unitId)
                putExtra("unit_label", label)
                putExtra("seconds", 15L)
            }
            startOverlayService(testIntent)
            status.text = "Mode tes aktif untuk $label."
        }
    }

    private fun checkOverlayPermission(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Izinkan Elvano TV tampil di atas aplikasi lain", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return false
        }
        return true
    }

    private fun startOverlayService(serviceIntent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(serviceIntent)
        else startService(serviceIntent)
    }
}
