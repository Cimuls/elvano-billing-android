package com.elvano.tvclient.model

import android.content.Context
import org.json.JSONObject

/**
 * Menyimpan dan membaca konfigurasi tampilan TV secara lokal menggunakan SharedPreferences
 * agar pengaturan tetap bertahan meski Android TV di-restart.
 */
data class TvDisplayConfig(
    val hudEnabled: Boolean = true,
    val showEndTime: Boolean = true,
    val overlayPosition: String = "TOP_RIGHT",
    val offsetXDp: Int = 48,
    val offsetYDp: Int = 27,
    val timerScalePercent: Int = 100,
    val bgOpacityPercent: Int = 80,
    val showUnitName: Boolean = true,
    val showRemainingTime: Boolean = true,
    val showRunningCost: Boolean = true,
    val showConsoleType: Boolean = true,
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
    val ratePs3PerHour: Int = 5000,
    val ratePs4PerHour: Int = 7000,
    val rateSteamDeckPerHour: Int = 7000,
    val rateUnit1PerHour: Int = 5000,
    val rateUnit2PerHour: Int = 5000,
    val rateUnit3PerHour: Int = 5000,
    val rateUnit4PerHour: Int = 5000,
    val rateUnit5PerHour: Int = 7000,
    val rateUnit6PerHour: Int = 7000,
    val brandLogoBase64: String = "",
    val standbyMascotBase64: String = "",
    val expiredMascotBase64: String = "",
    val standbyBackgroundBase64: String = "",
    val expiredBackgroundBase64: String = "",
    val standbyMessage: String = "SIAP DIMAINKAN",
    val expiredTitle: String = "WAKTU HABIS",
    val expiredMessage: String = "Silakan ke kasir untuk pembayaran atau perpanjang sesi."
) {
    companion object {
        private const val PREF_NAME = "elvano_tv_config"
        private const val KEY_JSON = "config_json"

        fun fromJson(jsonString: String): TvDisplayConfig {
            val json = JSONObject(jsonString)
            return TvDisplayConfig(
                hudEnabled = json.optBoolean("hudEnabled", true),
                showEndTime = json.optBoolean("showEndTime", true),
                overlayPosition = json.optString("overlayPosition", "TOP_RIGHT"),
                offsetXDp = json.optInt("offsetXDp", 48),
                offsetYDp = json.optInt("offsetYDp", 27),
                timerScalePercent = json.optInt("timerScalePercent", 100),
                bgOpacityPercent = json.optInt("bgOpacityPercent", 80),
                showUnitName = json.optBoolean("showUnitName", true),
                showRemainingTime = json.optBoolean("showRemainingTime", true),
                showRunningCost = json.optBoolean("showRunningCost", true),
                showConsoleType = json.optBoolean("showConsoleType", true),
                warningStage1Minutes = json.optInt("warningStage1Minutes", 10),
                warningStage2Minutes = json.optInt("warningStage2Minutes", 5),
                warningBannerDurationSec = json.optInt("warningBannerDurationSec", 8),
                enableSoundWarning = json.optBoolean("enableSoundWarning", true),
                enableTtsAnnouncement = json.optBoolean("enableTtsAnnouncement", true),
                warningMessage = json.optString("warningMessage", "Lapor kasir untuk tambah waktu!"),
                brandName = json.optString("brandName", "ELVANO STATION"),
                brandTagline = json.optString("brandTagline", "PlayStation & Gaming Lounge"),
                accentColorHex = json.optString("accentColorHex", "#00E5FF"),
                idleMessage = json.optString("idleMessage", "Silakan hubungi kasir untuk memulai."),
                themeMode = json.optString("themeMode", "DARK"),
                adminPin = json.optString("adminPin", "1234"),
                reconnectIntervalSec = json.optInt("reconnectIntervalSec", 5),
                offlineBehavior = json.optString("offlineBehavior", "CONTINUE_LOCAL"),
                ratePs3PerHour = json.optInt("ratePs3PerHour", 5000),
                ratePs4PerHour = json.optInt("ratePs4PerHour", 7000),
                rateSteamDeckPerHour = json.optInt("rateSteamDeckPerHour", 7000),
                rateUnit1PerHour = json.optInt("rateUnit1PerHour", json.optInt("ratePs3PerHour", 5000)),
                rateUnit2PerHour = json.optInt("rateUnit2PerHour", json.optInt("ratePs3PerHour", 5000)),
                rateUnit3PerHour = json.optInt("rateUnit3PerHour", json.optInt("ratePs3PerHour", 5000)),
                rateUnit4PerHour = json.optInt("rateUnit4PerHour", json.optInt("ratePs3PerHour", 5000)),
                rateUnit5PerHour = json.optInt("rateUnit5PerHour", json.optInt("ratePs4PerHour", 7000)),
                rateUnit6PerHour = json.optInt("rateUnit6PerHour", json.optInt("rateSteamDeckPerHour", 7000)),
                brandLogoBase64 = json.optString("brandLogoBase64", ""),
                standbyMascotBase64 = json.optString("standbyMascotBase64", ""),
                expiredMascotBase64 = json.optString("expiredMascotBase64", ""),
                standbyBackgroundBase64 = json.optString("standbyBackgroundBase64", ""),
                expiredBackgroundBase64 = json.optString("expiredBackgroundBase64", ""),
                standbyMessage = json.optString("standbyMessage", "SIAP DIMAINKAN"),
                expiredTitle = json.optString("expiredTitle", "WAKTU HABIS"),
                expiredMessage = json.optString("expiredMessage", "Silakan ke kasir untuk pembayaran atau perpanjang sesi.")
            )
        }

        fun save(context: Context, jsonString: String) {
            context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit().putString(KEY_JSON, jsonString).apply()
        }

        fun load(context: Context): TvDisplayConfig {
            val saved = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .getString(KEY_JSON, null) ?: return TvDisplayConfig()
            return try { fromJson(saved) } catch (_: Exception) { TvDisplayConfig() }
        }
    }
}
