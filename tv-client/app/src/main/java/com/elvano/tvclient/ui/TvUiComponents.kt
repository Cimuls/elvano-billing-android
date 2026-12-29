package com.elvano.tvclient.ui

import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.graphics.drawable.BitmapDrawable
import android.content.res.ColorStateList
import android.widget.ProgressBar
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale
import com.elvano.tvclient.R
import com.elvano.tvclient.FoxMascotView
import com.elvano.tvclient.model.TvDisplayConfig

object TvUiComponents {
    private val hudAssetCache = HashMap<String, BitmapDrawable>()
    private fun hudState(paused: Boolean, remainingSeconds: Long, sessionState: String, openBilling: Boolean): String = when {
        sessionState == "STARTING_SOON" -> "STARTING_SOON"
        paused -> "PAUSED"
        openBilling -> "ACTIVE_RUNNING"
        sessionState == "EXPIRED" || remainingSeconds <= 0L -> "TIME_UP"
        remainingSeconds <= 60L -> "CRITICAL_1M"
        remainingSeconds <= 600L -> "WARNING_10M"
        else -> "ACTIVE_RUNNING"
    }
    private fun hudAsset(context: Context, state: String): BitmapDrawable? {
        val file = when (state) {
            "STARTING_SOON" -> "elvano-hud-timer-01-starting-soon.png"
            "WARNING_10M" -> "elvano-hud-timer-03-warning-10m.png"
            "CRITICAL_1M" -> "elvano-hud-timer-04-critical-1m.png"
            "PAUSED" -> "elvano-hud-timer-05-paused.png"
            "TIME_UP" -> "elvano-hud-timer-06-time-up.png"
            else -> "elvano-hud-timer-02-active-running.png"
        }
        synchronized(hudAssetCache) {
            hudAssetCache[file]?.let { return it }
            return try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.assets.open(file).use { BitmapFactory.decodeStream(it, null, bounds) }
                val options = BitmapFactory.Options().apply { inSampleSize = 4 }
                val bitmap = context.assets.open(file).use { BitmapFactory.decodeStream(it, null, options) } ?: return null
                BitmapDrawable(context.resources, bitmap).also { hudAssetCache[file] = it }
            } catch (error: Exception) {
                android.util.Log.w("ELVANO_HUD", "HUD asset unavailable: $file", error)
                null
            }
        }
    }

    fun dpToPx(context: Context, dp: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp.toFloat(), context.resources.displayMetrics).toInt()

    private fun label(c: Context, value: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(c).apply {
            text = value; setTextColor(color); textSize = size; includeFontPadding = false
            typeface = if (bold) Typeface.create("sans-serif", Typeface.BOLD) else Typeface.create("sans-serif", Typeface.NORMAL)
        }

    fun createOverlayCard(context: Context, config: TvDisplayConfig, unitLabel: String,
        consoleType: String, timeText: String, costText: String, status: String,
        paused: Boolean = false, openBilling: Boolean = false, endTimeText: String = "",
        remainingSeconds: Long = 0L, totalSeconds: Long = 0L, sessionState: String = "RUNNING"): View {
        val warning = status == "WARNING"
        val accent = when {
            paused -> ElvanoTheme.ElectricBlue
            warning -> ElvanoTheme.FoxOrange
            openBilling -> ElvanoTheme.ElectricBlue
            else -> ElvanoTheme.LimeGreen
        }
        val scale = config.timerScalePercent.coerceIn(60, 110) / 100f
        val densityScale = (context.resources.displayMetrics.widthPixels / 1920f).coerceIn(0.82f, 1f)
        val factor = scale * densityScale * 0.78f // Keep the HUD discreet on real TV screens, even with older saved settings.
        val dp = { value: Int -> (dpToPx(context, value) * factor).toInt().coerceAtLeast(if (value > 0) 1 else 0) }
        val opacity = config.bgOpacityPercent.coerceIn(35, 100) * 255 / 100
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            // Compact two-line HUD: timer/status above, end time and running cost below.
            setPadding(dp(9), dp(5), dp(9), dp(5))
            minimumWidth = dpToPx(context, 280)
            background = hudAsset(context, hudState(paused, remainingSeconds, sessionState, openBilling))
                ?: android.graphics.drawable.GradientDrawable().apply {
                    setColor(Color.argb(opacity, 8, 14, 27))
                    cornerRadius = dp(13).toFloat()
                }
            elevation = dp(7).toFloat()
            clipChildren = false
            clipToPadding = false
            tag = "tv_hud_panel"
        }
        val top = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(View(context).apply { tag = "tv_accent_strip"; setBackgroundColor(accent) },
            LinearLayout.LayoutParams(dp(2), dp(18)).apply { rightMargin = dp(6) })
        val unit = label(context, if (config.showUnitName) unitLabel.replace("UNIT ", "UNIT ") else config.brandName, 9f * factor, Color.WHITE, true).apply {
            tag = "tv_header"; maxLines = 1; setSingleLine(true); ellipsize = android.text.TextUtils.TruncateAt.END
            letterSpacing = 0.045f
        }
        top.addView(unit, LinearLayout.LayoutParams(0, dp(16), 1f))
        val console = label(context, if (config.showConsoleType) consoleType.uppercase(Locale.US) else "", 8f * factor, ElvanoTheme.ElectricBlueGlow, true).apply {
            tag = "tv_console"; gravity = Gravity.CENTER; maxLines = 1
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(0x222D82E8); cornerRadius = dp(5).toFloat()
            }
            setPadding(dp(6), dp(4), dp(6), dp(4))
        }
        top.addView(console, LinearLayout.LayoutParams(-2, dp(13)))
        panel.addView(top, LinearLayout.LayoutParams(-1, dp(19)))
        val timerRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val timer = label(context, if (config.showRemainingTime) timeText else "—", 27f * factor,
            if (paused) ElvanoTheme.TextSecondary else if (warning) ElvanoTheme.FoxOrange else Color.WHITE, true).apply {
            tag = "tv_timer"; typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            if (android.os.Build.VERSION.SDK_INT >= 21) fontFeatureSettings = "tnum"
            gravity = Gravity.CENTER_VERTICAL; includeFontPadding = false; setSingleLine(true)
        }
        timerRow.addView(timer, LinearLayout.LayoutParams(0, dp(25), 1f))
        val statusText = when {
            paused -> "JEDA"
            warning -> "SEGERA HABIS"
            openBilling -> "OPEN"
            else -> "AKTIF"
        }
        val statusPill = label(context, statusText, 7f * factor, accent, true).apply {
            tag = "tv_status"; gravity = Gravity.CENTER
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.argb(32, Color.red(accent), Color.green(accent), Color.blue(accent)))
                setStroke(dp(1), Color.argb(130, Color.red(accent), Color.green(accent), Color.blue(accent)))
                cornerRadius = dp(5).toFloat()
            }
            setPadding(dp(5), dp(2), dp(5), dp(2))
        }
        timerRow.addView(statusPill, LinearLayout.LayoutParams(-2, dp(18)).apply { leftMargin = dp(5) })
        panel.addView(timerRow, LinearLayout.LayoutParams(-1, dp(25)))
        val bottom = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        bottom.addView(label(context, when {
            paused -> "WAKTU DIJEDA"
            warning -> "HUBUNGI KASIR"
            openBilling -> "DURASI BERJALAN"
            else -> endTimeText.ifBlank { "WAKTU TERSISA" }
        }, 7f * factor, ElvanoTheme.TextSecondary, true).apply {
            tag = "tv_end_time"; maxLines = 1; setSingleLine(true); ellipsize = android.text.TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, dp(13), 1f))
        val cost = label(context, if (config.showRunningCost) costText else "", 8f * factor, ElvanoTheme.LimeGreen, true).apply {
            tag = "tv_cost"; gravity = Gravity.END; maxLines = 1; setSingleLine(true)
        }
        bottom.addView(cost, LinearLayout.LayoutParams(-2, dp(17)))
        panel.addView(bottom, LinearLayout.LayoutParams(-1, dp(14)))
        val progress = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            tag = "tv_session_progress"
            max = 1000
            progress = if (totalSeconds > 0L && !openBilling) ((remainingSeconds.toDouble() / totalSeconds.toDouble()) * 1000.0).toInt().coerceIn(0, 1000) else 0
            progressTintList = ColorStateList.valueOf(if (warning) ElvanoTheme.FoxOrange else ElvanoTheme.LimeGreen)
            progressBackgroundTintList = ColorStateList.valueOf(0x553A465A)
            visibility = if (totalSeconds > 0L && !openBilling) View.VISIBLE else View.GONE
        }
        panel.addView(progress, LinearLayout.LayoutParams(-1, dp(3)).apply { topMargin = dp(3) })
        panel.foreground = TimerHudBorderDrawable(context, accent)
        panel.scaleX = (config.timerWidthPercent.coerceIn(65, 110) / 100f) * 0.78f
        panel.pivotX = 0f
        panel.setLayerType(View.LAYER_TYPE_NONE, null)
        return panel
    }



    /** Update the one persistent HUD tree; never replace its TextViews during a phase change. */
    fun updateOverlayCard(view: View, config: TvDisplayConfig, unitLabel: String, consoleType: String, timeText: String,
        costText: String, status: String, paused: Boolean, openBilling: Boolean, endTimeText: String,
        remainingSeconds: Long = 0L, totalSeconds: Long = 0L, sessionState: String = "RUNNING") {
        val warning = status == "WARNING"
        val accent = when {
            paused -> ElvanoTheme.ElectricBlue
            warning -> ElvanoTheme.FoxOrange
            openBilling -> ElvanoTheme.ElectricBlue
            else -> ElvanoTheme.LimeGreen
        }
        view.findViewWithTag<TextView>("tv_header")?.text = if (config.showUnitName) unitLabel else config.brandName
        view.findViewWithTag<TextView>("tv_console")?.apply { text = if (config.showConsoleType) consoleType.uppercase(Locale.US) else ""; visibility = if (config.showConsoleType) View.VISIBLE else View.GONE }
        view.findViewWithTag<TextView>("tv_timer")?.apply {
            text = if (config.showRemainingTime) timeText else "—"
            setTextColor(if (paused) ElvanoTheme.TextSecondary else if (warning) ElvanoTheme.FoxOrange else Color.WHITE)
        }
        view.findViewWithTag<TextView>("tv_status")?.apply {
            text = when {
                paused -> "JEDA"
                warning -> "SEGERA HABIS"
                openBilling -> "OPEN"
                else -> "AKTIF"
            }
            setTextColor(accent)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.argb(32, Color.red(accent), Color.green(accent), Color.blue(accent)))
                setStroke(dpToPx(context, 1), Color.argb(130, Color.red(accent), Color.green(accent), Color.blue(accent)))
                cornerRadius = dpToPx(context, 5).toFloat()
            }
        }
        view.findViewWithTag<TextView>("tv_end_time")?.text = when {
            paused -> "WAKTU DIJEDA"
            warning -> "HUBUNGI KASIR"
            openBilling -> "DURASI BERJALAN"
            else -> endTimeText.ifBlank { "WAKTU TERSISA" }
        }
        view.findViewWithTag<TextView>("tv_cost")?.apply { text = if (config.showRunningCost) costText else ""; visibility = if (config.showRunningCost) View.VISIBLE else View.GONE }
        val state = hudState(paused, remainingSeconds, sessionState, openBilling)
        hudAsset(view.context, state)?.let { view.background = it }
        view.findViewWithTag<ProgressBar>("tv_session_progress")?.apply {
            progress = if (totalSeconds > 0L && !openBilling) ((remainingSeconds.toDouble() / totalSeconds.toDouble()) * 1000.0).toInt().coerceIn(0, 1000) else 0
            progressTintList = ColorStateList.valueOf(when (state) {
                "CRITICAL_1M", "WARNING_10M" -> ElvanoTheme.FoxOrange
                "PAUSED" -> ElvanoTheme.ElectricBlue
                else -> ElvanoTheme.LimeGreen
            })
            visibility = if (totalSeconds > 0L && !openBilling && state != "TIME_UP") View.VISIBLE else View.GONE
        }
        view.findViewWithTag<View>("tv_accent_strip")?.setBackgroundColor(accent)
        (view as? LinearLayout)?.foreground = TimerHudBorderDrawable(view.context, accent)
        view.scaleX = (config.timerWidthPercent.coerceIn(65, 110) / 100f) * 0.78f
        view.pivotX = view.width.toFloat()
        view.setLayerType(View.LAYER_TYPE_NONE, null)
    }



    private class TimerHudBorderDrawable(context: Context, accent: Int) : Drawable() {
        private val density = context.resources.displayMetrics.density
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            style = Paint.Style.STROKE
            strokeWidth = density
        }
        override fun draw(canvas: Canvas) {
            val b = bounds
            val inset = paint.strokeWidth / 2f
            val cut = 5f * density
            val path = Path().apply {
                moveTo(b.left + inset + cut, b.top + inset)
                lineTo(b.right - inset - cut, b.top + inset)
                lineTo(b.right - inset, b.top + inset + cut)
                lineTo(b.right - inset, b.bottom - inset - cut)
                lineTo(b.right - inset - cut, b.bottom - inset)
                lineTo(b.left + inset + cut, b.bottom - inset)
                lineTo(b.left + inset, b.bottom - inset - cut)
                lineTo(b.left + inset, b.top + inset + cut)
                close()
            }
            canvas.drawPath(path, paint)
        }
        override fun setAlpha(alpha: Int) { paint.alpha = alpha; invalidateSelf() }
        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
            paint.colorFilter = colorFilter
            invalidateSelf()
        }
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
    }

    private fun bitmapFromBase64(value: String): Bitmap? {
        if (value.isBlank()) return null
        return try {
            val bytes = Base64.decode(value, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) { null }
    }

    private fun applyFullScreenBackground(root: FrameLayout, encoded: String) {
        bitmapFromBase64(encoded)?.let { bitmap ->
            root.addView(ImageView(root.context).apply {
                setImageBitmap(bitmap)
                scaleType = ImageView.ScaleType.CENTER_CROP
                alpha = 0.42f
                contentDescription = "Latar Elvano kustom"
            }, FrameLayout.LayoutParams(-1, -1))
        }
        root.addView(HexGridBackdrop(root.context), FrameLayout.LayoutParams(-1, -1))
    }

    /**
     * Full-screen ready-to-play surface. Connection/session decisions remain owned by
     * BillingOverlayService; this function only renders the supplied current state.
     */
    fun createStandbyScreen(context: Context, unitId: Int, connectionState: String, config: TvDisplayConfig = TvDisplayConfig()): View {
        val connected = connectionState == "CONNECTED"
        val reconnecting = connectionState == "RECONNECTING"
        val dp = { value: Int -> dpToPx(context, value) }
        val console = when (unitId) { in 1..4 -> "PS3"; 5 -> "PS4"; 6 -> "STEAM DECK"; else -> "GAMING" }
        val root = FrameLayout(context).apply {
            setBackgroundColor(0xFF070B13.toInt())
            clipChildren = true
            clipToPadding = true
        }
        val customBackground = bitmapFromBase64(config.standbyBackgroundBase64)
        val backgroundImage = ImageView(context).apply {
            if (customBackground != null) setImageBitmap(customBackground)
            else setImageResource(R.drawable.bg_elvano_standby)
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = "Latar standby Elvano Station"
        }
        root.addView(backgroundImage, FrameLayout.LayoutParams(-1, -1))
        root.addView(View(context).apply {
            setBackgroundColor(0x66060A13)
        }, FrameLayout.LayoutParams(-1, -1))
        root.addView(HexGridBackdrop(context).apply { alpha = 0.26f }, FrameLayout.LayoutParams(-1, -1))

        val page = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(58), dp(34), dp(58), dp(30))
            clipChildren = false
            clipToPadding = false
        }
        val header = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val logoBitmap = bitmapFromBase64(config.brandLogoBase64)
        val logoId = context.resources.getIdentifier("wordmark_elvano", "drawable", context.packageName)
            .takeIf { it != 0 } ?: context.resources.getIdentifier("elvano_logo_header", "drawable", context.packageName)
        val logo = ImageView(context).apply {
            if (logoBitmap != null) setImageBitmap(logoBitmap)
            else if (logoId != 0) setImageResource(logoId)
            else contentDescription = config.brandName
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = config.brandName
        }
        header.addView(logo, LinearLayout.LayoutParams(dp(220), dp(66)))
        header.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        header.addView(label(context, "UNIT $unitId  /  $console", 15f, Color.WHITE, true).apply {
            background = CutCornerDrawable(0xE6101624.toInt(), ElvanoTheme.ElectricBlue, dp(10), dp(1))
            setPadding(dp(17), dp(10), dp(17), dp(10))
            letterSpacing = 0.045f
        })
        page.addView(header, LinearLayout.LayoutParams(-1, dp(74)))

        val body = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        val copy = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(10), dp(12), dp(10))
            clipChildren = false
        }
        copy.addView(label(context, "ELVANO STATION", 12f, ElvanoTheme.ElectricBlueGlow, true).apply {
            letterSpacing = 0.19f
        })
        copy.addView(label(context, config.standbyMessage.ifBlank { "SIAP BERMAIN" }, 58f, Color.WHITE, true).apply {
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            letterSpacing = -0.025f
            maxLines = 1
            includeFontPadding = false
            setShadowLayer(dp(8).toFloat(), 0f, 0f, 0x553C91FF)
            setPadding(0, dp(8), 0, 0)
        }, LinearLayout.LayoutParams(-1, -2))
        copy.addView(label(context, config.idleMessage.ifBlank { "Hubungi kasir untuk memulai sesi bermain." }, 18f, 0xFFD2D9E5.toInt()).apply {
            setPadding(0, dp(12), 0, dp(20))
            maxLines = 2
        }, LinearLayout.LayoutParams(-1, -2))

        val connectionAccent = when {
            connected -> ElvanoTheme.LimeGreen
            reconnecting -> ElvanoTheme.ElectricBlue
            else -> ElvanoTheme.FoxOrange
        }
        val connectionLabel = when {
            connected -> "TERHUBUNG • SIAP MENERIMA SESI"
            reconnecting -> "MENGHUBUNGKAN KEMBALI..."
            else -> "CONNECTION LOST • MENUNGGU ADMIN"
        }
        val stateCard = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = CutCornerDrawable(0xE00C1728.toInt(), connectionAccent, dp(11), dp(2))
            setPadding(dp(16), dp(11), dp(20), dp(11))
        }
        stateCard.addView(StandbyPulseDot(context, connected, reconnecting), LinearLayout.LayoutParams(dp(11), dp(11)).apply { rightMargin = dp(11) })
        stateCard.addView(label(context, connectionLabel, 13f, Color.WHITE, true).apply { letterSpacing = 0.035f })
        copy.addView(stateCard, LinearLayout.LayoutParams(-2, dp(46)))
        copy.addView(label(context, "PLAY  •  RENT  •  CHILL", 12f, 0xFFC0CAD9.toInt(), true).apply {
            letterSpacing = 0.12f
            setPadding(dp(2), dp(20), 0, 0)
        })
        body.addView(copy, LinearLayout.LayoutParams(0, -1, 1.12f))

        val mascotBitmap = bitmapFromBase64(config.standbyMascotBase64)
        val mascot = ImageView(context).apply {
            if (mascotBitmap != null) setImageBitmap(mascotBitmap)
            else setImageResource(R.drawable.elvan_ready_fu)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Maskot Elvano Station"
        }
        body.addView(mascot, LinearLayout.LayoutParams(0, -1, 0.88f))
        page.addView(body, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(page, FrameLayout.LayoutParams(-1, -1))
        return root
    }



    fun createLockScreen(context: Context, unitId: Int, summary: String, config: TvDisplayConfig = TvDisplayConfig()): View {
        val density = context.resources.displayMetrics.density
        val dp = { value: Int -> (value * density).toInt() }
        val console = when (unitId) { in 1..4 -> "PS3"; 5 -> "PS4"; 6 -> "STEAM DECK"; else -> "GAMING" }
        val root = FrameLayout(context).apply {
            setBackgroundColor(ElvanoTheme.BgPrimary)
            clipChildren = false
            clipToPadding = false
        }
        // Reuse the standby HUD so standby and expired screens feel like one cohesive TV experience.
        root.addView(StandbyHudBackdrop(context), FrameLayout.LayoutParams(-1, -1))

        val page = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(42), dp(26), dp(42), dp(26))
        }
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val logoBitmap = bitmapFromBase64(config.brandLogoBase64)
        val logo = ImageView(context).apply {
            if (logoBitmap != null) setImageBitmap(logoBitmap) else setImageResource(R.drawable.elvano_logo_header)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Logo Elvano Station"
        }
        header.addView(logo, LinearLayout.LayoutParams(dp(250), dp(82)))
        header.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        val unitPill = label(context, "U$unitId  •  $console", 14f, Color.WHITE, true).apply {
            background = CutCornerDrawable(ElvanoTheme.BgSecondary, ElvanoTheme.BgAlternative, dp(9), dp(1))
            setPadding(dp(13), dp(9), dp(13), dp(9))
            letterSpacing = 0.04f
        }
        header.addView(unitPill, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(12) })
        val statusPill = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = CutCornerDrawable(ElvanoTheme.BgSecondary, ElvanoTheme.FoxOrange, dp(12), dp(2))
            setPadding(dp(15), dp(9), dp(18), dp(9))
        }
        statusPill.addView(StandbyPulseDot(context, false),
            LinearLayout.LayoutParams(dp(11), dp(11)).apply { rightMargin = dp(9) })
        statusPill.addView(label(context, "SESI SELESAI", 17f, Color.WHITE, true))
        header.addView(statusPill, LinearLayout.LayoutParams(-2, -2))
        page.addView(header, LinearLayout.LayoutParams(-1, dp(86)))

        val body = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val copy = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        val expiredBadge = label(context, "STATUS: EXPIRED", 17f, ElvanoTheme.BgPrimary, true).apply {
            background = CutCornerDrawable(ElvanoTheme.FoxOrange, ElvanoTheme.FoxOrangeLight, dp(10), dp(2))
            setPadding(dp(18), dp(10), dp(22), dp(10))
            letterSpacing = 0.025f
        }
        expiredBadge.gravity = Gravity.CENTER
        expiredBadge.textAlignment = View.TEXT_ALIGNMENT_CENTER
        copy.addView(expiredBadge, LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(18) })
        copy.addView(label(context, "WAKTU", 54f, Color.WHITE, true).apply {
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            letterSpacing = -0.025f
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
        }, LinearLayout.LayoutParams(-1, -2))
        val expiredHeadline = config.expiredTitle.trim().substringAfterLast(' ').ifBlank { "HABIS" }
        copy.addView(label(context, expiredHeadline, 54f, ElvanoTheme.FoxOrange, true).apply {
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            letterSpacing = -0.025f
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            setShadowLayer(dp(7).toFloat(), 0f, 0f, 0x55FF7518)
        }, LinearLayout.LayoutParams(-1, -2))
        if (summary.isNotBlank()) {
            copy.addView(label(context, summary, 19f, Color.WHITE, true).apply {
                gravity = Gravity.CENTER
                textAlignment = View.TEXT_ALIGNMENT_CENTER
                setPadding(0, dp(12), 0, dp(5))
            }, LinearLayout.LayoutParams(-1, -2))
        }
        copy.addView(label(context,
            config.expiredMessage.ifBlank { "Silakan ke kasir untuk melanjutkan bermain atau periksa barang bawaan Anda." },
            20f, ElvanoTheme.TextSecondary).apply {
                gravity = Gravity.CENTER
                textAlignment = View.TEXT_ALIGNMENT_CENTER
                setLineSpacing(dp(4).toFloat(), 1.0f)
                setPadding(0, dp(7), 0, 0)
            }, LinearLayout.LayoutParams(-1, -2))
        val instruction = label(context, "SILAKAN KE KASIR", 15f, ElvanoTheme.TextPrimary, true).apply {
            background = CutCornerDrawable(ElvanoTheme.BgSecondary, ElvanoTheme.BgAlternative, dp(9), dp(1))
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            setPadding(dp(18), dp(11), dp(18), dp(11))
            letterSpacing = 0.035f
        }
        copy.addView(instruction, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(20) })

        val mascotColumn = FrameLayout(context).apply { clipChildren = false; clipToPadding = false }
        mascotColumn.addView(StandbyReticleView(context), FrameLayout.LayoutParams(-1, -1))
        val mascotBitmap = bitmapFromBase64(config.expiredMascotBase64)
            ?: bitmapFromBase64(config.standbyMascotBase64)
        val mascot: View = if (mascotBitmap != null) ImageView(context).apply {
            setImageBitmap(mascotBitmap)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Maskot rubah Elvano Station"
        } else FoxMascotView(context).apply {
            contentDescription = "Maskot Elvano Station"
        }
        mascotColumn.addView(mascot, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER)
            .apply { setMargins(dp(12), dp(2), dp(8), dp(2)) })

        body.addView(copy, LinearLayout.LayoutParams(0, -1, 1.08f))
        body.addView(mascotColumn, LinearLayout.LayoutParams(0, -1, 0.92f))
        page.addView(body, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(page, FrameLayout.LayoutParams(-1, -1))
        return root
    }

    private fun addEdgeAccents(c: Context, root: FrameLayout) {
        root.addView(View(c).apply { setBackgroundColor(ElvanoTheme.ElectricBlue) },
            FrameLayout.LayoutParams(dpToPx(c,170),dpToPx(c,3),Gravity.TOP or Gravity.START).apply { leftMargin=dpToPx(c,48); topMargin=dpToPx(c,38) })
        root.addView(View(c).apply { setBackgroundColor(ElvanoTheme.LimeGreen) },
            FrameLayout.LayoutParams(dpToPx(c,100),dpToPx(c,3),Gravity.BOTTOM or Gravity.END).apply { rightMargin=dpToPx(c,48); bottomMargin=dpToPx(c,38) })
    }

    fun createFocusableTvButton(context: Context, label: String, accentHex: String = "#00A3FF", onClick: () -> Unit): Button {
        val accent = try { Color.parseColor(accentHex) } catch (_: Exception) { ElvanoTheme.ElectricBlueGlow }
        val normal = CutCornerDrawable(ElvanoTheme.BgSecondary,ElvanoTheme.BgAlternative,dpToPx(context,9),dpToPx(context,1))
        val focused = CutCornerDrawable(Color.rgb(12,38,65),accent,dpToPx(context,9),dpToPx(context,3))
        val pressed = CutCornerDrawable(Color.rgb(7,22,42),ElvanoTheme.LimeGreen,dpToPx(context,9),dpToPx(context,2))
        return Button(context).apply {
            text=label; setTextColor(Color.WHITE); textSize=15f; setTypeface(Typeface.DEFAULT_BOLD)
            isFocusable=true; isFocusableInTouchMode=false; backgroundTintList=null
            background=android.graphics.drawable.StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed),pressed)
                addState(intArrayOf(android.R.attr.state_focused),focused)
                addState(intArrayOf(android.R.attr.state_hovered),focused)
                addState(intArrayOf(),normal)
            }
            gravity=Gravity.CENTER; setPadding(dpToPx(context,20),dpToPx(context,10),dpToPx(context,20),dpToPx(context,10))
            onFocusChangeListener=View.OnFocusChangeListener { v, hasFocus ->
                v.animate().scaleX(if(hasFocus)1.03f else 1f).scaleY(if(hasFocus)1.03f else 1f).setDuration(120).start()
            }
            setOnClickListener { onClick() }
        }
    }
}

/** Low-cost HUD frame and corner details for the always-on idle screen. */
private class StandbyHudBackdrop(context: Context) : View(context) {
    private val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ElvanoTheme.ElectricBlue; style = Paint.Style.STROKE; strokeWidth = 3.2f; alpha = 205
    }
    private val detail = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ElvanoTheme.BgAlternative; style = Paint.Style.STROKE; strokeWidth = 1.4f; alpha = 175
    }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = RadialGradient(0f, 0f, 1f,
        intArrayOf(0x330047AB, 0x000047AB), null, Shader.TileMode.CLAMP) }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat(); val h = height.toFloat()
        val safe = (w * .025f).coerceAtLeast(18f)
        val inset = Path().apply {
            moveTo(safe + 34f, safe); lineTo(w * .39f, safe); lineTo(w * .405f, safe + 12f)
            lineTo(w * .595f, safe + 12f); lineTo(w * .61f, safe); lineTo(w - safe - 34f, safe)
            lineTo(w - safe, safe + 34f); lineTo(w - safe, h * .40f)
            lineTo(w - safe - 10f, h * .42f); lineTo(w - safe - 10f, h * .58f)
            lineTo(w - safe, h * .60f); lineTo(w - safe, h - safe - 34f)
            lineTo(w - safe - 34f, h - safe); lineTo(w * .61f, h - safe)
            lineTo(w * .595f, h - safe - 12f); lineTo(w * .405f, h - safe - 12f)
            lineTo(w * .39f, h - safe); lineTo(safe + 34f, h - safe)
            lineTo(safe, h - safe - 34f); lineTo(safe, safe + 34f); close()
        }
        canvas.drawPath(inset, frame)
        val corners = Path().apply {
            moveTo(safe + 14f, h * .20f); lineTo(safe + 48f, h * .20f); lineTo(safe + 65f, h * .17f)
            moveTo(w - safe - 14f, h * .78f); lineTo(w - safe - 48f, h * .78f); lineTo(w - safe - 65f, h * .81f)
            moveTo(w * .18f, safe + 4f); lineTo(w * .39f, safe + 4f)
            moveTo(w * .62f, h - safe - 4f); lineTo(w * .82f, h - safe - 4f)
        }
        canvas.drawPath(corners, detail)
        glow.shader = RadialGradient(w * .76f, h * .50f, w * .34f,
            intArrayOf(0x300047AB, 0x120047AB, 0x000047AB), floatArrayOf(0f, .55f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, glow)
        glow.shader = null
        for (row in 0..4) for (col in 0..6) {
            val x = w - safe - 24f - col * 15f
            val y = safe + 45f + row * 15f
            canvas.drawCircle(x, y, 1.8f, detail)
        }
    }
}

/** A restrained breathing status light; animation is released when the view leaves the window. */
private class StandbyPulseDot(context: Context, connected: Boolean, reconnecting: Boolean = false) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = when {
            connected -> ElvanoTheme.LimeGreen
            reconnecting -> ElvanoTheme.ElectricBlue
            else -> ElvanoTheme.FoxOrange
        }
    }
    private var pulse: android.animation.ObjectAnimator? = null
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val radius = (minOf(width, height) / 2f) * .78f
        canvas.drawCircle(width / 2f, height / 2f, radius, paint)
    }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        pulse = android.animation.ObjectAnimator.ofFloat(this, View.ALPHA, 1f, .62f, 1f).apply {
            duration = 2200L; repeatCount = android.animation.ValueAnimator.INFINITE; start()
        }
    }
    override fun onDetachedFromWindow() {
        pulse?.cancel(); pulse = null
        alpha = 1f
        super.onDetachedFromWindow()
    }
}

/** Subtle reticle behind the mascot, kept static to avoid unnecessary GPU work. */
private class StandbyReticleView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ElvanoTheme.ElectricBlueGlow; style = Paint.Style.STROKE; strokeWidth = 1.5f
        alpha = 48
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width/2f; val cy = height/2f
        val radius = minOf(width,height)*.38f
        canvas.drawCircle(cx,cy,radius,paint)
        canvas.drawCircle(cx,cy,radius*.82f,paint)
        canvas.drawArc(cx-radius*1.12f,cy-radius*1.12f,cx+radius*1.12f,cy+radius*1.12f,
            205f,130f,false,paint)
        canvas.drawLine(cx-radius*1.3f,cy,cx-radius*.98f,cy,paint)
        canvas.drawLine(cx+radius*.98f,cy,cx+radius*1.3f,cy,paint)
        canvas.drawLine(cx,cy-radius*1.3f,cx,cy-radius*.98f,paint)
    }
}

private class CutCornerDrawable(private val fillColor:Int,private val strokeColor:Int,private val cut:Int,private val strokeWidth:Int):Drawable(){
    private val fill=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=fillColor;style=Paint.Style.FILL}
    private val stroke=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=strokeColor;style=Paint.Style.STROKE;this.strokeWidth=this@CutCornerDrawable.strokeWidth.toFloat()}
    override fun draw(canvas:Canvas){
        val b=bounds; val inset=stroke.strokeWidth/2f; val c=cut.toFloat()
        val p=Path().apply{
            moveTo(b.left+c,b.top+inset);lineTo(b.right-c,b.top+inset);lineTo(b.right-inset,b.top+c)
            lineTo(b.right-inset,b.bottom-c);lineTo(b.right-c,b.bottom-inset);lineTo(b.left+c,b.bottom-inset)
            lineTo(b.left+inset,b.bottom-c);lineTo(b.left+inset,b.top+c);close()
        }
        canvas.drawPath(p,fill);canvas.drawPath(p,stroke)
    }
    override fun setAlpha(alpha:Int){fill.alpha=alpha;stroke.alpha=alpha;invalidateSelf()}
    override fun setColorFilter(colorFilter:ColorFilter?){fill.colorFilter=colorFilter;stroke.colorFilter=colorFilter;invalidateSelf()}
    @Deprecated("Deprecated in Java") override fun getOpacity()=PixelFormat.TRANSLUCENT
}

private class HexGridBackdrop(context:Context):View(context){
    private val hex=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.rgb(35,56,79);alpha=85;style=Paint.Style.STROKE;strokeWidth=1.2f}
    private val speed=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=ElvanoTheme.ElectricBlue;alpha=70;style=Paint.Style.STROKE;strokeWidth=3f}
    override fun onDraw(canvas:Canvas){
        super.onDraw(canvas);val r=34f;val dx=r*1.72f;val dy=r*1.5f;var row=0;var y=-r
        while(y<height+r){var x=-r+if(row%2==0)0f else dx/2f
            while(x<width+r){val p=Path();for(i in 0..6){val a=Math.PI/3.0*i;val px=x+r*kotlin.math.cos(a).toFloat();val py=y+r*kotlin.math.sin(a).toFloat();if(i==0)p.moveTo(px,py)else p.lineTo(px,py)};canvas.drawPath(p,hex);x+=dx}
            y+=dy;row++
        }
        val streak=Path().apply{moveTo(0f,height*.22f);lineTo(width*.12f,height*.10f);lineTo(width*.24f,height*.10f);moveTo(width.toFloat(),height*.78f);lineTo(width*.88f,height*.90f);lineTo(width*.75f,height*.90f)}
        canvas.drawPath(streak,speed)
    }
}
