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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("elvano_tv", Context.MODE_PRIVATE)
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

        val btnStart = Button(this).apply {
            text = "SIMPAN & JALANKAN OVERLAY"
        }
        val btnTest = Button(this).apply {
            text = "TEST TIMER 15 DETIK"
        }

        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(0, 10, 0, 10) }

        root.addView(title)
        root.addView(etUnit, lp)
        root.addView(etServerIp, lp)
        root.addView(btnStart, lp)
        root.addView(btnTest, lp)
        setContentView(root)

        btnStart.setOnClickListener {
            val unitId = etUnit.text.toString().toIntOrNull()
            val serverIp = etServerIp.text.toString().trim()
            if (unitId == null || unitId !in 1..6) {
                etUnit.error = "Masukkan Unit ID 1 sampai 6"
                return@setOnClickListener
            }
            if (serverIp.isBlank()) {
                etServerIp.error = "IP HP Admin wajib diisi"
                return@setOnClickListener
            }
            prefs.edit().putInt("unit_id", unitId).putString("server_ip", serverIp).apply()
            if (!checkOverlayPermission()) return@setOnClickListener

            val serviceIntent = Intent(this, BillingOverlayService::class.java).apply {
                action = "CONNECT"
                putExtra("unit_id", unitId)
                putExtra("server_ip", serverIp)
            }
            startOverlayService(serviceIntent)
            Toast.makeText(this, "Overlay dimulai untuk Unit $unitId", Toast.LENGTH_SHORT).show()
        }

        btnTest.setOnClickListener {
            val unitId = etUnit.text.toString().toIntOrNull()
            if (unitId == null || unitId !in 1..6) {
                etUnit.error = "Masukkan Unit ID 1 sampai 6"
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
