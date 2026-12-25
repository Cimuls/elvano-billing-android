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
        val accentColor = try { Color.parseColor(config.accentColorHex) }
            catch (_: Exception) { Color.parseColor("#00A3FF") }
        val alpha = config.bgOpacityPercent.coerceIn(40, 100) * 255 / 100
        val bgColor = Color.argb(alpha, 8, 11, 18)
        val scale = config.timerScalePercent.coerceIn(75, 125) / 100f

        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            minimumWidth = dpToPx(context, 142)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadius = dpToPx(context, 10).toFloat()
                setStroke(dpToPx(context, 1), accentColor)
            }
            setPadding(dpToPx(context, 11), dpToPx(context, 7),
                dpToPx(context, 11), dpToPx(context, 7))

            addView(TextView(context).apply {
                tag = "tv_header"
                text = config.brandName.ifBlank { "ELVANO STATION" }
                gravity = Gravity.CENTER
                maxLines = 1
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD))
                letterSpacing = 0.035f
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))

            addView(TextView(context).apply {
                tag = "tv_status"
                text = ""
                visibility = View.GONE
            }, LinearLayout.LayoutParams(0, 0))

            addView(TextView(context).apply {
                tag = "tv_timer"
                text = timeText
                gravity = Gravity.CENTER
                maxLines = 1
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f * scale)
                typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
                setPadding(0, dpToPx(context, 1), 0, 0)
                letterSpacing = 0.025f
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }
    }

    fun createFocusableTvButton(
        context: Context, label: String, accentHex: String = "#00A3FF",
        onClick: () -> Unit
    ): Button {
        val accentColor = try { Color.parseColor(accentHex) }
            catch (_: Exception) { Color.parseColor("#00A3FF") }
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
