package com.elvano.tvclient.ui

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/** Komponen UI ringkas dengan aturan kontras warna Elvano yang konsisten. */
object ElvanoUiComponents {
    private fun dp(context: Context, value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), context.resources.displayMetrics).toInt()

    fun cardBackground(
        context: Context,
        fillColor: Int = ElvanoTheme.BgSecondary,
        strokeColor: Int = ElvanoTheme.Border,
        strokeWidthDp: Int = 1,
        cornerRadiusDp: Int = 16
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(fillColor)
        setStroke(dp(context, strokeWidthDp), strokeColor)
        cornerRadius = dp(context, cornerRadiusDp).toFloat()
    }

    private fun foregroundForAccent(accentColor: Int): Int = when (accentColor) {
        ElvanoTheme.LimeGreen, ElvanoTheme.FoxOrange -> ElvanoTheme.OnAccent
        ElvanoTheme.Danger, ElvanoTheme.DangerLight, ElvanoTheme.ElectricBlue -> ElvanoTheme.OnBlue
        else -> ElvanoTheme.TextPrimary
    }

    fun createStatusBadge(context: Context, label: String, accentColor: Int): TextView =
        TextView(context).apply {
            text = label.uppercase()
            setTextColor(foregroundForAccent(accentColor))
            textSize = 11f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(context, 10), dp(context, 5), dp(context, 10), dp(context, 5))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(accentColor)
                cornerRadius = dp(context, 999).toFloat()
            }
            minHeight = dp(context, 28)
        }

    fun createUnitCard(
        context: Context,
        unitName: String,
        timerText: String,
        priceText: String,
        statusLabel: String,
        borderColor: Int,
        badgeColor: Int = borderColor
    ): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(context, 14), dp(context, 14), dp(context, 14), dp(context, 14))
        background = cardBackground(
            context,
            fillColor = if (borderColor == ElvanoTheme.Danger) ElvanoTheme.DangerSurface else ElvanoTheme.BgSecondary,
            strokeColor = borderColor,
            strokeWidthDp = if (borderColor == ElvanoTheme.Border) 1 else 2
        )
        elevation = dp(context, 2).toFloat()

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(context).apply {
                text = unitName.uppercase()
                setTextColor(ElvanoTheme.TextPrimary)
                textSize = 16f
                typeface = Typeface.create("sans-serif", Typeface.BOLD)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(createStatusBadge(context, statusLabel, badgeColor))
        }
        addView(header)
        addView(TextView(context).apply {
            text = timerText
            setTextColor(ElvanoTheme.TextPrimary)
            textSize = 26f
            typeface = Typeface.create("monospace", Typeface.BOLD)
            if (Build.VERSION.SDK_INT >= 21) fontFeatureSettings = "tnum"
            setPadding(0, dp(context, 12), 0, dp(context, 6))
        })
        addView(TextView(context).apply {
            text = priceText
            setTextColor(ElvanoTheme.TextSecondary)
            textSize = 14f
            typeface = Typeface.create("monospace", Typeface.BOLD)
            if (Build.VERSION.SDK_INT >= 21) fontFeatureSettings = "tnum"
        })
    }

    fun attachFocusState(view: View) {
        view.isFocusable = true
        view.isFocusableInTouchMode = false
        view.setOnFocusChangeListener { target, focused ->
            target.animate().scaleX(if (focused) 1.05f else 1f)
                .scaleY(if (focused) 1.05f else 1f).setDuration(135L).start()
            target.elevation = dp(target.context, if (focused) 12 else 2).toFloat()
            target.background = cardBackground(
                target.context,
                fillColor = if (focused) ElvanoTheme.BgAlternative else ElvanoTheme.BgSecondary,
                strokeColor = if (focused) ElvanoTheme.LimeGreen else ElvanoTheme.Border,
                strokeWidthDp = if (focused) 4 else 1,
                cornerRadiusDp = 12
            )
        }
    }
}
