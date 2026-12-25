package com.elvano.admin.model

import org.json.JSONObject

/**
 * Model konfigurasi presisi yang dikirim dari Admin HP ke TV Client melalui WebSocket (port 8080).
 */
data class TvDisplayConfig(
    val overlayPosition: String = "TOP_RIGHT",
    val offsetXDp: Int = 48,
    val offsetYDp: Int = 27,
    val timerScalePercent: Int = 100,
    val bgOpacityPercent: Int = 80,
    val showUnitName: Boolean = true,
    val showRemainingTime: Boolean = true,
    val showRunningCost: Boolean = true,
    val showConsoleType: Boolean = true,
    val ratePs3PerHour: Int = 5000,
    val ratePs4PerHour: Int = 7000,
    val rateSteamDeckPerHour: Int = 7000,
    val minRentalMinutes: Int = 30,
    val roundingMinutes: Int = 15,
    val gracePeriodMinutes: Int = 5,
    val warningStage1Minutes: Int = 10,
    val warningStage2Minutes: Int = 5,
    val warningBannerDurationSec: Int = 8,
    val enableSoundWarning: Boolean = true,
    val enableTtsAnnouncement: Boolean = true,
    val warningMessage: String = "Lapor kasir untuk tambah waktu agar game tidak terputus!",
    val brandName: String = "ELVANO STATION",
    val brandTagline: String = "PlayStation & Gaming Lounge",
    val accentColorHex: String = "#00E5FF",
    val idleMessage: String = "Silakan hubungi kasir atau tekan OK pada remote untuk memulai.",
    val themeMode: String = "DARK",
    val adminPin: String = "1234",
    val reconnectIntervalSec: Int = 5,
    val offlineBehavior: String = "CONTINUE_LOCAL",
    val brandLogoBase64: String = "",
    val standbyMascotBase64: String = "",
    val expiredMascotBase64: String = "",
    val standbyBackgroundBase64: String = "",
    val expiredBackgroundBase64: String = "",
    val standbyMessage: String = "SIAP DIMAINKAN",
    val expiredTitle: String = "WAKTU HABIS",
    val expiredMessage: String = "Silakan ke kasir untuk pembayaran atau perpanjang sesi."
) {
    fun toJson(): String = JSONObject().apply {
        put("type", "CONFIG_UPDATE")
        put("action", "CONFIG_UPDATE")
        put("overlayPosition", overlayPosition)
        put("offsetXDp", offsetXDp)
        put("offsetYDp", offsetYDp)
        put("timerScalePercent", timerScalePercent)
        put("bgOpacityPercent", bgOpacityPercent)
        put("showUnitName", showUnitName)
        put("showRemainingTime", showRemainingTime)
        put("showRunningCost", showRunningCost)
        put("showConsoleType", showConsoleType)
        put("ratePs3PerHour", ratePs3PerHour)
        put("ratePs4PerHour", ratePs4PerHour)
        put("rateSteamDeckPerHour", rateSteamDeckPerHour)
        put("minRentalMinutes", minRentalMinutes)
        put("roundingMinutes", roundingMinutes)
        put("gracePeriodMinutes", gracePeriodMinutes)
        put("warningStage1Minutes", warningStage1Minutes)
        put("warningStage2Minutes", warningStage2Minutes)
        put("warningBannerDurationSec", warningBannerDurationSec)
        put("enableSoundWarning", enableSoundWarning)
        put("enableTtsAnnouncement", enableTtsAnnouncement)
        put("warningMessage", warningMessage)
        put("brandName", brandName)
        put("brandTagline", brandTagline)
        put("accentColorHex", accentColorHex)
        put("idleMessage", idleMessage)
        put("themeMode", themeMode)
        put("adminPin", adminPin)
        put("reconnectIntervalSec", reconnectIntervalSec)
        put("offlineBehavior", offlineBehavior)
        put("brandLogoBase64", brandLogoBase64)
        put("standbyMascotBase64", standbyMascotBase64)
        put("expiredMascotBase64", expiredMascotBase64)
        put("standbyBackgroundBase64", standbyBackgroundBase64)
        put("expiredBackgroundBase64", expiredBackgroundBase64)
        put("standbyMessage", standbyMessage)
        put("expiredTitle", expiredTitle)
        put("expiredMessage", expiredMessage)
    }.toString()
}
