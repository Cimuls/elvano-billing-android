package com.elvano.tvclient

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.net.Uri
import android.provider.Settings
import android.util.Log

data class HdmiInput(val inputId: String, val label: String, val passthrough: Boolean)
data class HdmiResult(val status: String, val message: String, val inputId: String = "")

class HdmiController(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val inputManager: TvInputManager?
        get() = appContext.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager

    fun isAutoSwitchEnabled() = prefs.getBoolean(KEY_AUTO_SWITCH, false)
    fun shouldReturnToStandby() = prefs.getBoolean(KEY_RETURN_STANDBY, true)
    fun selectedInputId() = prefs.getString(KEY_SELECTED_INPUT, "").orEmpty()
    fun fallbackPackage() = prefs.getString(KEY_FALLBACK_PACKAGE, "").orEmpty()

    fun saveSettings(autoSwitch: Boolean, inputId: String, returnStandby: Boolean, fallbackPackage: String) {
        prefs.edit().putBoolean(KEY_AUTO_SWITCH, autoSwitch).putString(KEY_SELECTED_INPUT, inputId)
            .putBoolean(KEY_RETURN_STANDBY, returnStandby).putString(KEY_FALLBACK_PACKAGE, fallbackPackage.trim()).apply()
    }

    fun discoverInputs(): List<HdmiInput> {
        val manager = inputManager ?: run { Log.e(TAG, "TvInputManager unavailable"); return emptyList() }
        return try {
            manager.tvInputList.filter { it.type == TvInputInfo.TYPE_HDMI || it.isPassthroughInput }
                .map { info -> HdmiInput(info.id, info.loadLabel(appContext)?.toString()?.takeIf { it.isNotBlank() } ?: "HDMI input", info.isPassthroughInput) }
                .distinctBy { it.inputId }
                .sortedWith(compareBy<HdmiInput> { it.label }.thenBy { it.inputId })
                .also { list -> list.forEach { Log.i(TAG, "Detected " + it.label + " inputId=" + it.inputId + " passthrough=" + it.passthrough) } }
        } catch (error: Exception) { Log.e(TAG, "Unable to enumerate TV inputs", error); emptyList() }
    }

    fun switchOnSessionStart(): HdmiResult =
        if (!isAutoSwitchEnabled()) HdmiResult("HDMI_DISABLED", "Auto-switch HDMI tidak diaktifkan.") else switchSelectedInput()

    fun switchSelectedInput(): HdmiResult {
        val availableInputs = discoverInputs()
        if (availableInputs.isEmpty()) {
            return HdmiResult("HDMI_UNSUPPORTED", "TV tidak mengekspos input HDMI melalui Android TV Input Framework.")
        }
        val inputId = selectedInputId()
        if (inputId.isBlank()) return HdmiResult("HDMI_NOT_CONFIGURED", "Pilih input HDMI terlebih dahulu.")
        val input = availableInputs.firstOrNull { it.inputId == inputId }
            ?: return HdmiResult("HDMI_NOT_CONFIGURED", "Input tersimpan tidak ditemukan. Scan ulang.", inputId)
        if (!input.passthrough) return HdmiResult("HDMI_UNSUPPORTED", "Input bukan passthrough.", inputId)
        val uri: Uri = TvContract.buildChannelUriForPassthroughInput(input.inputId)
        val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val resolved = try { appContext.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) }
        catch (error: Exception) { Log.e(TAG, "resolveActivity failed for " + uri, error); null }
        if (resolved == null) return launchFallback(inputId, "Tidak ada Activity yang menerima URI HDMI.")
        if (!Settings.canDrawOverlays(appContext)) return HdmiResult("HDMI_ERROR", "Izin overlay diperlukan untuk perpindahan dari service.", inputId)
        return try {
            appContext.startActivity(intent)
            Log.i(TAG, "HDMI switch intent dispatched for " + inputId)
            HdmiResult("HDMI_SWITCH_OK", "Perintah pindah ke " + input.label + " telah dikirim.", inputId)
        } catch (error: ActivityNotFoundException) {
            Log.e(TAG, "HDMI Activity not found", error); launchFallback(inputId, error.message ?: "HDMI Activity tidak ditemukan.")
        } catch (error: SecurityException) {
            Log.e(TAG, "HDMI intent blocked by TV firmware", error)
            HdmiResult("HDMI_ERROR", "Firmware menolak perpindahan HDMI: " + error.message, inputId)
        } catch (error: Exception) {
            Log.e(TAG, "HDMI switch failed", error); HdmiResult("HDMI_ERROR", error.message ?: "Gagal berpindah HDMI.", inputId)
        }
    }

    private fun launchFallback(inputId: String, reason: String): HdmiResult {
        val packageName = fallbackPackage()
        if (packageName.isBlank()) return HdmiResult("HDMI_ERROR", reason + " Package Live TV fallback belum dikonfigurasi.", inputId)
        return try {
            val fallback = appContext.packageManager.getLaunchIntentForPackage(packageName)
                ?: return HdmiResult("HDMI_ERROR", "Package fallback tidak ditemukan: " + packageName, inputId)
            fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); appContext.startActivity(fallback)
            HdmiResult("HDMI_FALLBACK_LAUNCHED", "Aplikasi Live TV dibuka; pilih HDMI jika belum otomatis.", inputId)
        } catch (error: Exception) {
            Log.e(TAG, "Live TV fallback failed", error); HdmiResult("HDMI_ERROR", "Fallback gagal: " + error.message, inputId)
        }
    }

    companion object {
        private const val TAG = "ElvanoHDMI"
        private const val PREFS = "elvano_hdmi"
        const val KEY_AUTO_SWITCH = "auto_switch"
        const val KEY_SELECTED_INPUT = "selected_input"
        const val KEY_RETURN_STANDBY = "return_standby"
        const val KEY_FALLBACK_PACKAGE = "fallback_package"
    }
}
