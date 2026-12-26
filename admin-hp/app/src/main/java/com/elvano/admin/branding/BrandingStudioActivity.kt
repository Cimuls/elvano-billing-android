package com.elvano.admin.branding

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Intent
import androidx.appcompat.app.AppCompatActivity
import com.elvano.admin.ui.ElvanoTheme

/**
 * Native Views based asset studio. Uses Android Photo Picker via GetContent,
 * stores images privately and updates each slot immediately.
 */
class BrandingStudioActivity : AppCompatActivity() {
    private lateinit var manager: CustomImageManager
    private lateinit var list: LinearLayout
    private var selectedSlot: ImageSlot? = null
    // Keep the same ACTION_GET_CONTENT flow that was used by the previous,
    // working Branding Studio image picker in MainActivity.
    private val picker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val slot = selectedSlot ?: return@registerForActivityResult
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        val uri = result.data?.data ?: run {
            Toast.makeText(this, "Tidak ada gambar yang dipilih", Toast.LENGTH_SHORT).show()
            return@registerForActivityResult
        }
        try {
            result.data?.flags?.let { flags ->
                if (flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0) {
                    runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                }
            }
            manager.import(slot, uri)
            renderSlots()
            Toast.makeText(this, "${slot.title} diperbarui", Toast.LENGTH_SHORT).show()
        } catch (error: Exception) {
            Toast.makeText(this, "Gagal memuat gambar: ${error.message ?: error.javaClass.simpleName}", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        manager = CustomImageManager(this)
        window.statusBarColor = ElvanoTheme.BgPrimary
        window.navigationBarColor = ElvanoTheme.BgPrimary
        buildScreen()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ElvanoTheme.BgPrimary)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(14))
        }
        header.addView(TextView(this).apply {
            text = "ELVANO STATION"
            textSize = 12f
            letterSpacing = .18f
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            setTextColor(ElvanoTheme.LimeGreen)
        })
        header.addView(TextView(this).apply {
            text = "BRANDING STUDIO"
            textSize = 24f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, dp(4), 0, dp(3))
        })
        header.addView(TextView(this).apply {
            text = "Kelola gambar aplikasi dan TV tanpa rebuild APK."
            textSize = 12f
            setTextColor(ElvanoTheme.TextSecondary)
        })
        root.addView(header)
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            setPadding(dp(14), 0, dp(14), dp(12))
        }
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val footer = LinearLayout(this).apply {
            setPadding(dp(14), dp(10), dp(14), dp(14))
            setBackgroundColor(ElvanoTheme.BgSecondary)
        }
        val resetAll = button("RESET SEMUA", ElvanoTheme.FoxOrange) { confirmResetAll() }
        footer.addView(resetAll, LinearLayout.LayoutParams(0, dp(46), 1f))
        root.addView(footer)
        setContentView(root)
        renderSlots()
    }

    private fun renderSlots() {
        list.removeAllViews()
        ImageSlot.values().forEach { slot ->
            val metadata = manager.metadata(slot)
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(13), dp(12), dp(13), dp(12))
                background = panelBackground()
            }
            val titleRow = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
            }
            val title = TextView(this).apply {
                text = slot.title
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
            }
            titleRow.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
            titleRow.addView(TextView(this).apply {
                text = if (metadata == null) "DEFAULT" else "CUSTOM"
                textSize = 10f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(if (metadata == null) ElvanoTheme.TextSecondary else ElvanoTheme.LimeGreen)
            })
            card.addView(titleRow)
            card.addView(TextView(this).apply {
                text = slot.description
                textSize = 11f
                setTextColor(ElvanoTheme.TextSecondary)
                setPadding(0, dp(3), 0, dp(9))
            })
            val preview = ImageView(this).apply {
                setBackgroundColor(ElvanoTheme.BgAlternative)
                scaleType = if (metadata?.scaleMode == AssetScaleMode.CROP) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER
                alpha = (metadata?.opacityPercent ?: 100) / 100f
                adjustViewBounds = true
                val bitmap = manager.loadBitmap(slot)
                if (bitmap != null) setImageBitmap(bitmap)
                else setImageResource(android.R.drawable.ic_menu_gallery)
                contentDescription = slot.title
            }
            card.addView(preview, LinearLayout.LayoutParams(-1, if (slot.background) dp(112) else dp(88)))
            val actions = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(9), 0, 0)
            }
            actions.addView(button("PILIH GAMBAR", ElvanoTheme.ElectricBlue) {
                selectedSlot = slot
                picker.launch(Intent.createChooser(Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }, "Pilih gambar"))
            }, LinearLayout.LayoutParams(0, dp(40), 1f).apply { rightMargin = dp(6) })
            actions.addView(button("RESET", ElvanoTheme.BgAlternative) {
                manager.reset(slot)
                renderSlots()
            }, LinearLayout.LayoutParams(dp(86), dp(40)))
            card.addView(actions)
            if (metadata != null) {
                val controls = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, dp(8), 0, 0)
                }
                val mode = Spinner(this).apply {
                    adapter = ArrayAdapter(
                        this@BrandingStudioActivity,
                        android.R.layout.simple_spinner_dropdown_item,
                        AssetScaleMode.values().map { it.name }
                    )
                    setSelection(AssetScaleMode.values().indexOf(metadata.scaleMode).coerceAtLeast(0))
                    onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                        override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
                        override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                            manager.updatePresentation(slot, AssetScaleMode.values()[position], metadata.opacityPercent)
                            preview.scaleType = if (position == 1) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER
                        }
                    }
                }
                controls.addView(mode)
                if (slot.background) {
                    val opacityLabel = TextView(this).apply {
                        text = "Opacity: ${metadata.opacityPercent}%"
                        textSize = 11f
                        setTextColor(ElvanoTheme.TextSecondary)
                    }
                    controls.addView(opacityLabel)
                    controls.addView(SeekBar(this).apply {
                        max = 100
                        progress = metadata.opacityPercent
                        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                                opacityLabel.text = "Opacity: $progress%"
                                preview.alpha = progress / 100f
                            }
                            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                                manager.updatePresentation(slot, metadata.scaleMode, seekBar?.progress ?: 100)
                            }
                        })
                    })
                }
                card.addView(controls)
            }
            list.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        }
    }

    private fun confirmResetAll() {
        android.app.AlertDialog.Builder(this)
            .setTitle("Reset seluruh gambar?")
            .setMessage("Semua gambar custom akan dihapus dan slot kembali menggunakan aset bawaan.")
            .setNegativeButton("BATAL", null)
            .setPositiveButton("RESET") { _, _ ->
                manager.resetAll()
                renderSlots()
            }.show()
    }

    private fun button(label: String, color: Int, action: () -> Unit) = TextView(this).apply {
        text = label
        gravity = Gravity.CENTER
        textSize = 11f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(7).toFloat()
        }
        setOnClickListener { action() }
    }

    private fun panelBackground() = GradientDrawable().apply {
        setColor(ElvanoTheme.BgSecondary)
        setStroke(dp(1), ElvanoTheme.Border)
        cornerRadius = dp(10).toFloat()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
