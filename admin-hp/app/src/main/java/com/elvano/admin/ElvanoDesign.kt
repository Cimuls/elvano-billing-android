package com.elvano.admin

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.TextView

/** Shared visual tokens and small View helpers for the Admin HP application. */
object ElvanoDesign {
    val background = Color.rgb(8, 13, 24)       // #080D18
    val surface = Color.rgb(21, 31, 48)         // #151F30
    val elevated = Color.rgb(29, 42, 61)        // #1D2A3D
    val primary = Color.rgb(56, 189, 248)       // #38BDF8
    val success = Color.rgb(163, 230, 53)       // #A3E635
    val accent = Color.rgb(249, 115, 22)        // #F97316
    val danger = Color.rgb(239, 68, 68)         // #EF4444
    val textPrimary = Color.rgb(248, 250, 252)  // #F8FAFC
    val textSecondary = Color.rgb(148, 163, 184)// #94A3B8
    val divider = Color.rgb(41, 53, 72)         // #293548

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun rounded(context: Context, color: Int, radiusDp: Int = 16): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(context, radiusDp).toFloat()
        }

    fun outlined(context: Context, color: Int, stroke: Int, radiusDp: Int = 16): GradientDrawable =
        rounded(context, color, radiusDp).apply {
            setStroke(dp(context, 1), stroke)
        }

    fun styleText(view: TextView, sizeSp: Float, color: Int, bold: Boolean = false) {
        view.textSize = sizeSp
        view.setTextColor(color)
        if (bold) view.typeface = Typeface.create("sans-serif", Typeface.BOLD)
    }

    fun applyCard(context: Context, view: View) {
        view.background = outlined(context, surface, divider, 16)
        view.elevation = dp(context, 2).toFloat()
    }
}
