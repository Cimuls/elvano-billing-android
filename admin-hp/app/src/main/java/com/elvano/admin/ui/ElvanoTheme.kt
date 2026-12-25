package com.elvano.admin.ui

import android.graphics.Color

/**
 * Shared Elvano Station design tokens.
 * Core colors intentionally mirror elvano-billing/style.css so web and
 * native admin surfaces read as one product.
 */
object ElvanoTheme {
    // Core surfaces
    val BgPrimary = Color.parseColor("#080B12")
    val BgSecondary = Color.parseColor("#111722")
    val BgAlternative = Color.parseColor("#192333")
    val Border = Color.parseColor("#263246")

    // Brand accents
    val ElectricBlue = Color.parseColor("#087CFF")
    val ElectricBlueDark = Color.parseColor("#005FCC")
    val ElectricBlueGlow = Color.parseColor("#53A4FF")

    val LimeGreen = Color.parseColor("#A5F52B")
    val LimeGreenDark = Color.parseColor("#78B51E")
    val LimeGreenLight = Color.parseColor("#C5FF69")

    // Feedback and mascot accents
    val AlertRed = Color.parseColor("#FF4E5B")
    val FoxOrange = Color.parseColor("#FF7518")
    val FoxOrangeDark = Color.parseColor("#C94D13")
    val FoxOrangeLight = Color.parseColor("#FFAA55")

    // Typography
    val TextPrimary = Color.parseColor("#F4F7FB")
    val TextSecondary = Color.parseColor("#8995A8")
    val TextMuted = Color.parseColor("#64748B")
}
