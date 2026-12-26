package com.elvano.tvclient.ui

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.View

/** Shared, outline-only focus style for Android TV remote/D-pad navigation. */
object TvFocusStyle {
    fun apply(view: View, context: Context, fillColor: Int, radiusDp: Int = 8, focusColor: Int = 0xFFB7FF00.toInt()) {
        val density = context.resources.displayMetrics.density
        val radius = radiusDp * density
        val normalStroke = (1 * density).coerceAtLeast(1f).toInt()
        val focusedStroke = (2 * density).coerceAtLeast(2f).toInt()
        fun shape(strokeColor: Int, strokeWidth: Int) = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fillColor)
            setStroke(strokeWidth, strokeColor)
            cornerRadius = radius
        }
        view.isFocusable = true
        view.isFocusableInTouchMode = false
        view.background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), shape(focusColor, focusedStroke))
            addState(intArrayOf(android.R.attr.state_pressed), shape(focusColor, focusedStroke))
            addState(intArrayOf(), shape(0xFF2B354A.toInt(), normalStroke))
        }
    }
}
