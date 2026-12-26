package com.elvano.tvclient.ui

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

/** Komponen UI programatik bersama untuk tampilan Elvano Station. */
object ElvanoUiComponents {
    private fun dp(context: Context, value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            context.resources.displayMetrics
        ).toInt()

    fun cardBackground(
        context: Context,
        fillColor: Int = ElvanoTheme.BgSecondary,
        strokeColor: Int = ElvanoTheme.BgAlternative,
        strokeWidthDp: Int = 2,
        cornerRadiusDp: Int = 14
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(fillColor)
        setStroke(dp(context, strokeWidthDp), strokeColor)
        cornerRadius = dp(context, cornerRadiusDp).toFloat()
    }

    fun createStatusBadge(context: Context, label: String, accentColor: Int): TextView =
        TextView(context).apply {
            text = label.uppercase()
            setTextColor(accentColor)
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(context, 10), dp(context, 4), dp(context, 10), dp(context, 4))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(ElvanoTheme.BgPrimary)
                setStroke(dp(context, 1), accentColor)
                cornerRadius = dp(context, 999).toFloat()
            }
        }

    /**
     * Kartu unit generik. Border dan warna badge dipisah agar status BERJALAN
     * dapat memakai border biru dan badge lime sesuai panduan brand.
     */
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
            context = context,
            fillColor = ElvanoTheme.BgSecondary,
            strokeColor = borderColor
        )

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(context).apply {
                text = unitName.uppercase()
                setTextColor(ElvanoTheme.TextPrimary)
                textSize = 14f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(createStatusBadge(context, statusLabel, badgeColor))
        }
        addView(header)
        addView(TextView(context).apply {
            text = timerText
            setTextColor(ElvanoTheme.TextPrimary)
            textSize = 24f
            typeface = Typeface.MONOSPACE
            setPadding(0, dp(context, 12), 0, dp(context, 6))
        })
        addView(TextView(context).apply {
            text = priceText
            setTextColor(ElvanoTheme.TextSecondary)
            textSize = 13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        })
    }
}
