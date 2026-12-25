package com.elvano.tvclient.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.elvano.tvclient.model.TvDisplayConfig

object TvUiComponents {
    fun dpToPx(context: Context, dp: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp.toFloat(),
            context.resources.displayMetrics).toInt()

    fun createOverlayCard(
        context: Context,
        config: TvDisplayConfig,
        unitLabel: String,
        consoleType: String,
        timeText: String,
        costText: String,
        status: String
    ): LinearLayout {
        val accentColor = when (status) {
            "WARNING" -> Color.parseColor("#FFC400")
            "EXPIRED" -> Color.parseColor("#FF3D00")
            else -> try { Color.parseColor(config.accentColorHex) }
                catch (_: Exception) { Color.parseColor("#00E5FF") }
        }
        val alpha = (config.bgOpacityPercent.coerceIn(40, 100) * 255 / 100)
        val bgColor = Color.argb(alpha, 13, 17, 23)
        val bg = GradientDrawable().apply {
            setColor(bgColor)
            cornerRadius = dpToPx(context, 14).toFloat()
            setStroke(dpToPx(context, 2), accentColor)
        }
        val scale = config.timerScalePercent.coerceIn(80, 150) / 100f

        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = bg
            setPadding(dpToPx(context, 16), dpToPx(context, 12),
                dpToPx(context, 16), dpToPx(context, 12))
            addView(TextView(context).apply {
                tag = "tv_status"
                text = "●"
                textSize = 9f
                setTextColor(accentColor)
                gravity = Gravity.END
            })
            addView(TextView(context).apply {
                tag = "tv_brand"
                text = config.brandName.ifBlank { "ELVANO STATION" }
                visibility = View.VISIBLE
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD))
                letterSpacing = 0.04f
            })
            if (config.brandTagline.isNotBlank()) {
                addView(TextView(context).apply {
                    tag = "tv_tagline"
                    text = config.brandTagline
                    setTextColor(Color.parseColor("#A3E635"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
                    setTypeface(Typeface.DEFAULT_BOLD)
                    setPadding(0, 0, 0, dpToPx(context, 5))
                })
            }
            addView(TextView(context).apply {
                tag = "tv_header"
                text = if (config.showConsoleType) "$unitLabel • $consoleType" else unitLabel
                visibility = if (config.showUnitName) View.VISIBLE else View.GONE
                setTextColor(accentColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f * scale)
                setTypeface(Typeface.DEFAULT_BOLD)
            })
            addView(TextView(context).apply {
                tag = "tv_timer"
                text = timeText
                visibility = if (config.showRemainingTime) View.VISIBLE else View.GONE
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f * scale)
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                setPadding(0, dpToPx(context, 2), 0, dpToPx(context, 2))
            })
            addView(TextView(context).apply {
                tag = "tv_cost"
                text = costText
                visibility = if (config.showRunningCost) View.VISIBLE else View.GONE
                setTextColor(Color.parseColor("#CBD5E1"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f * scale)
                setTypeface(Typeface.DEFAULT_BOLD)
            })
        }
    }

    fun createFocusableTvButton(
        context: Context, label: String, accentHex: String = "#00E5FF",
        onClick: () -> Unit
    ): Button {
        val accentColor = try { Color.parseColor(accentHex) }
            catch (_: Exception) { Color.parseColor("#00E5FF") }
        val normalBg = GradientDrawable().apply {
            setColor(Color.parseColor("#1E293B"))
            cornerRadius = dpToPx(context, 10).toFloat()
            setStroke(dpToPx(context, 1), Color.parseColor("#334155"))
        }
        val focusedBg = GradientDrawable().apply {
            setColor(Color.parseColor("#0F172A"))
            cornerRadius = dpToPx(context, 10).toFloat()
            setStroke(dpToPx(context, 3), accentColor)
        }
        return Button(context).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTypeface(Typeface.DEFAULT_BOLD)
            isFocusable = true
            isFocusableInTouchMode = false
            background = normalBg
            gravity = Gravity.CENTER
            setPadding(dpToPx(context, 24), dpToPx(context, 12),
                dpToPx(context, 24), dpToPx(context, 12))
            onFocusChangeListener = View.OnFocusChangeListener { v, hasFocus ->
                v.background = if (hasFocus) focusedBg else normalBg
                v.animate().scaleX(if (hasFocus) 1.06f else 1f)
                    .scaleY(if (hasFocus) 1.06f else 1f).setDuration(120).start()
            }
            setOnClickListener { onClick() }
        }
    }
}
