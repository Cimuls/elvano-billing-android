package com.elvano.tvclient

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.elvano.tvclient.ui.ElvanoTheme

class HdmiSettingsActivity : Activity() {
    private lateinit var controller: HdmiController
    private lateinit var autoSwitch: Switch
    private lateinit var returnStandby: Switch
    private lateinit var inputSpinner: Spinner
    private lateinit var fallbackPackage: EditText
    private lateinit var status: TextView
    private var inputs: List<HdmiInput> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        controller = HdmiController(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(28), dp(22), dp(28), dp(22))
            setBackgroundColor(ElvanoTheme.BgPrimary)
        }
        root.addView(TextView(this).apply {
            text = "ELVANO • HDMI CONFIGURATION"; textSize = 22f
            typeface = Typeface.DEFAULT_BOLD; setTextColor(ElvanoTheme.ElectricBlueGlow)
        })
        root.addView(label("PENGATURAN INPUT TV INI"))
        autoSwitch = Switch(this).apply {
            text = "Auto-switch HDMI saat mulai sesi"; setTextColor(Color.WHITE)
            isChecked = controller.isAutoSwitchEnabled(); isFocusable = true
        }
        root.addView(autoSwitch, fieldParams())
        root.addView(label("INPUT HDMI TERDETEKSI"))
        inputSpinner = Spinner(this).apply { isFocusable = true }
        root.addView(inputSpinner, fieldParams())
        root.addView(button("SCAN ULANG HDMI") { scanInputs() }, fieldParams())
        returnStandby = Switch(this).apply {
            text = "Kembali ke standby saat sesi dihentikan"; setTextColor(Color.WHITE)
            isChecked = controller.shouldReturnToStandby(); isFocusable = true
        }
        root.addView(returnStandby, fieldParams())
        root.addView(label("PACKAGE LIVE TV FALLBACK (OPSIONAL)"))
        fallbackPackage = EditText(this).apply {
            hint = "Contoh: com.vendor.tv"; setText(controller.fallbackPackage())
            setTextColor(Color.WHITE); setHintTextColor(Color.GRAY); isSingleLine = true
            isFocusable = true; background = fieldBackground(); setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        root.addView(fallbackPackage, fieldParams())
        status = TextView(this).apply { textSize = 13f; setTextColor(ElvanoTheme.LimeGreen); setPadding(0, dp(12), 0, dp(12)) }
        root.addView(status)
        root.addView(button("SIMPAN PENGATURAN") { save(); status.text = "Pengaturan HDMI tersimpan." }, fieldParams())
        root.addView(button("TEST PINDAH HDMI") {
            save(); val result = controller.switchSelectedInput()
            status.text = result.status + "\n" + result.message + "\ninputId: " + result.inputId
            Toast.makeText(this, result.message, Toast.LENGTH_LONG).show()
        }, fieldParams())
        root.addView(button("KEMBALI") { finish() }, fieldParams())
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(root) })
        scanInputs()
    }

    private fun scanInputs() {
        inputs = controller.discoverInputs()
        val entries = if (inputs.isEmpty()) listOf("Tidak ada input HDMI terdeteksi") else inputs.map {
            it.label + " • " + it.inputId + if (it.passthrough) "" else " • tidak passthrough"
        }
        inputSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, entries).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        val selected = inputs.indexOfFirst { it.inputId == controller.selectedInputId() }
        if (selected >= 0) inputSpinner.setSelection(selected)
        status.text = if (inputs.isEmpty()) "HDMI_UNSUPPORTED\nTIF tidak mengekspos input HDMI pada firmware ini."
            else "Ditemukan " + inputs.size + " input. Pilih port yang terhubung ke PlayStation."
    }

    private fun save() {
        val id = inputs.getOrNull(inputSpinner.selectedItemPosition)?.inputId.orEmpty()
        controller.saveSettings(autoSwitch.isChecked, id, returnStandby.isChecked, fallbackPackage.text.toString())
    }
    private fun label(value: String) = TextView(this).apply {
        text = value; textSize = 12f; typeface = Typeface.DEFAULT_BOLD
        setTextColor(ElvanoTheme.TextSecondary); setPadding(0, dp(12), 0, dp(6))
    }
    private fun button(title: String, action: () -> Unit) = Button(this).apply {
        text = title; textSize = 13f; isAllCaps = false; typeface = Typeface.DEFAULT_BOLD
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply {
            setColor(ElvanoTheme.BgSecondary); setStroke(dp(2), ElvanoTheme.ElectricBlue); cornerRadius = dp(10).toFloat()
        }
        isFocusable = true; isFocusableInTouchMode = false; setOnClickListener { action() }
    }
    private fun fieldParams() = LinearLayout.LayoutParams(-1, dp(50)).apply { bottomMargin = dp(7) }
    private fun fieldBackground() = GradientDrawable().apply {
        setColor(ElvanoTheme.BgSecondary); setStroke(dp(1), ElvanoTheme.ElectricBlue); cornerRadius = dp(8).toFloat()
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
