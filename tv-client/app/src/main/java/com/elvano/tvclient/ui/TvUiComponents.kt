package com.elvano.tvclient.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.elvano.tvclient.model.TvDisplayConfig

object TvUiComponents {
    fun dpToPx(context: Context, dp: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp.toFloat(),
            context.resources.displayMetrics).toInt()

    private fun pill(context: Context, fill: Int, stroke: Int) =
        GradientDrawable().apply {
            setColor(fill)
            setStroke(dpToPx(context, 1), stroke)
            cornerRadius = dpToPx(context, 999).toFloat()
        }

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
            "WARNING", "EXPIRED" -> ElvanoTheme.FoxOrange
            else -> try { Color.parseColor(config.accentColorHex) }
                catch (_: Exception) { ElvanoTheme.ElectricBlueGlow }
        }
        val alpha = config.bgOpacityPercent.coerceIn(55, 100) * 255 / 100
        val bgColor = Color.argb(alpha, 8, 14, 24)
        val scale = config.timerScalePercent.coerceIn(85, 115) / 100f

        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadius = dpToPx(context, 12).toFloat()
                setStroke(dpToPx(context, 1), accentColor)
            }
            setPadding(dpToPx(context, 12), dpToPx(context, 9),
                dpToPx(context, 12), dpToPx(context, 9))

            addView(TextView(context).apply {
                tag = "tv_brand"
                text = config.brandName.ifBlank { "ELVANO STATION" }
                setTextColor(ElvanoTheme.TextPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
                letterSpacing = 0.08f
                includeFontPadding = false
            })

            addView(TextView(context).apply {
                tag = "tv_header"
                text = if (config.showConsoleType) "$unitLabel • $consoleType" else unitLabel
                visibility = if (config.showUnitName) View.VISIBLE else View.GONE
                setTextColor(ElvanoTheme.LimeGreen)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding(0, dpToPx(context, 3), 0, 0)
                includeFontPadding = false
            })

            addView(TextView(context).apply {
                tag = "tv_status"
                text = when (status) {
                    "WARNING" -> "SEGERA HABIS"
                    "EXPIRED" -> "WAKTU HABIS"
                    else -> "BERJALAN"
                }
                setTextColor(accentColor)
                textSize = 8f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(dpToPx(context, 7), dpToPx(context, 3),
                    dpToPx(context, 7), dpToPx(context, 3))
                background = pill(context, Color.argb(45, Color.red(accentColor),
                    Color.green(accentColor), Color.blue(accentColor)), accentColor)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dpToPx(context, 6) }
            })

            addView(TextView(context).apply {
                tag = "tv_timer"
                text = timeText
                visibility = if (config.showRemainingTime) View.VISIBLE else View.GONE
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 23f * scale)
                typeface = Typeface.create("sans-serif-monospace", Typeface.BOLD)
                setPadding(0, dpToPx(context, 4), 0, dpToPx(context, 2))
                includeFontPadding = false
            })

            addView(TextView(context).apply {
                tag = "tv_cost"
                text = costText
                visibility = if (config.showRunningCost) View.VISIBLE else View.GONE
                setTextColor(ElvanoTheme.TextSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                typeface = Typeface.DEFAULT_BOLD
                includeFontPadding = false
            })
        }
    }

    fun createFocusableTvButton(
        context: Context, label: String, accentHex: String = "#00A3FF",
        onClick: () -> Unit
    ): Button {
        val accentColor = try { Color.parseColor(accentHex) }
            catch (_: Exception) { ElvanoTheme.ElectricBlueGlow }
        val normalBg = GradientDrawable().apply {
            setColor(ElvanoTheme.BgSecondary)
            cornerRadius = dpToPx(context, 10).toFloat()
            setStroke(dpToPx(context, 1), ElvanoTheme.BgAlternative)
        }
        val focusedBg = GradientDrawable().apply {
            setColor(Color.rgb(12, 38, 65))
            cornerRadius = dpToPx(context, 10).toFloat()
            setStroke(dpToPx(context, 3), accentColor)
        }
        val pressedBg = GradientDrawable().apply {
            setColor(Color.rgb(7, 22, 42))
            cornerRadius = dpToPx(context, 10).toFloat()
            setStroke(dpToPx(context, 2), ElvanoTheme.LimeGreen)
        }
        return Button(context).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTypeface(Typeface.DEFAULT_BOLD)
            isFocusable = true
            isFocusableInTouchMode = false
            backgroundTintList = null
            background = android.graphics.drawable.StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed), pressedBg)
                addState(intArrayOf(android.R.attr.state_focused), focusedBg)
                addState(intArrayOf(android.R.attr.state_hovered), focusedBg)
                addState(intArrayOf(), normalBg)
            }
            gravity = Gravity.CENTER
            setPadding(dpToPx(context, 20), dpToPx(context, 10),
                dpToPx(context, 20), dpToPx(context, 10))
            onFocusChangeListener = View.OnFocusChangeListener { v, hasFocus ->
                v.animate().scaleX(if (hasFocus) 1.03f else 1f)
                    .scaleY(if (hasFocus) 1.03f else 1f).setDuration(120).start()
            }
            setOnClickListener { onClick() }
        }
    }
}
