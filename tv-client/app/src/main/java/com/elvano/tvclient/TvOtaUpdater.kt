package com.elvano.tvclient

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

/** Idle-only OTA. Room state is checked before and after transfer; Android handles install confirmation. */
class TvOtaUpdater(
    context: Context,
    private val isIdle: suspend () -> Boolean,
    private val report: (String, String) -> Unit
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = AtomicBoolean(false)

    companion object {
        const val DEFAULT_MANIFEST_URL = "https://github.com/Cimuls/elvano-billing-android/releases/download/tv-client-latest/tv-client-release.json"
        private const val PREFS = "elvano_tv_ota"
        private const val PENDING_APK = "pending_apk"
        private const val MAX_APK_BYTES = 100L * 1024L * 1024L
        private val APK_HOSTS = setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com", "githubusercontent.com")
    }

    fun update(manifestUrl: String) {
        if (!running.compareAndSet(false, true)) { report("ALREADY_RUNNING", "Pembaruan sedang diproses"); return }
        scope.launch {
            var apk: File? = null
            try {
                require(isAllowedUrl(manifestUrl, setOf("github.com"))) { "Manifest harus berasal dari GitHub melalui HTTPS" }
                if (!isIdle()) { report("DEFERRED_BUSY", "Sesi TV aktif, dijeda, atau habis"); return@launch }
                report("CHECKING", "Memeriksa versi terbaru")
                val manifest = JSONObject(readHttps(manifestUrl, setOf("github.com")))
                val remoteCode = manifest.getLong("versionCode")
                val versionName = manifest.getString("versionName").take(40)
                val apkUrl = manifest.getString("apkUrl")
                val expectedSha = manifest.getString("sha256").lowercase()
                require(remoteCode > 0L) { "versionCode manifest tidak valid" }
                require(expectedSha.matches(Regex("[0-9a-f]{64}"))) { "SHA-256 manifest tidak valid" }
                require(isAllowedUrl(apkUrl, APK_HOSTS)) { "URL APK tidak diizinkan" }
                val info = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
                val currentCode = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
                if (remoteCode <= currentCode) { report("UP_TO_DATE", "TV sudah menggunakan versi terbaru " + versionName); return@launch }
                if (!isIdle()) { report("DEFERRED_BUSY", "Sesi dimulai saat pemeriksaan update"); return@launch }

                report("DOWNLOADING", "Mengunduh versi " + versionName)
                apk = File(appContext.cacheDir, "elvano-tv-update.apk")
                apk.delete()
                downloadHttps(apkUrl, apk)
                if (!isIdle()) { apk.delete(); report("DEFERRED_BUSY", "Sesi dimulai saat unduhan; file dibuang"); return@launch }
                if (sha256(apk) != expectedSha) { apk.delete(); report("FAILED", "Verifikasi SHA-256 gagal"); return@launch }

                appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(PENDING_APK, apk.absolutePath).apply()
                report("INSTALL_READY", "Unduhan valid; menunggu konfirmasi instalasi di TV")
                if (Build.VERSION.SDK_INT >= 26 && !appContext.packageManager.canRequestPackageInstalls()) {
                    val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + appContext.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    appContext.startActivity(intent)
                    report("NEED_INSTALL_PERMISSION", "Izinkan pemasangan aplikasi, lalu kembali ke Elvano TV Client")
                    return@launch
                }
                launchInstaller(apk)
            } catch (error: Exception) {
                apk?.delete()
                report("FAILED", (error.message ?: "Pembaruan gagal").take(240))
            } finally { running.set(false) }
        }
    }

    fun resumePendingInstall() {
        scope.launch {
            try {
                if (!isIdle()) return@launch
                val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val path = prefs.getString(PENDING_APK, null) ?: return@launch
                val apk = File(path)
                if (!apk.isFile || apk.length() !in 1..MAX_APK_BYTES) {
                    prefs.edit().remove(PENDING_APK).apply(); apk.delete()
                    report("FAILED", "File pembaruan tertunda tidak valid"); return@launch
                }
                if (Build.VERSION.SDK_INT >= 26 && !appContext.packageManager.canRequestPackageInstalls()) return@launch
                if (!isIdle()) return@launch
                launchInstaller(apk)
                prefs.edit().remove(PENDING_APK).apply()
                report("INSTALL_READY", "Installer Android dibuka; konfirmasi di layar TV")
            } catch (error: Exception) { report("FAILED", (error.message ?: "Tidak dapat melanjutkan instalasi").take(240)) }
        }
    }

    private fun launchInstaller(apk: File) {
        val uri = FileProvider.getUriForFile(appContext, appContext.packageName + ".ota.provider", apk)
        appContext.startActivity(Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        })
    }

    private fun isAllowedUrl(address: String, hosts: Set<String>): Boolean = try {
        val uri = Uri.parse(address)
        uri.scheme == "https" && uri.userInfo == null && uri.host?.lowercase() in hosts && uri.port in listOf(-1, 443)
    } catch (_: Exception) { false }

    private fun openHttps(address: String, hosts: Set<String>): HttpURLConnection {
        var current = address
        repeat(6) { hop ->
            require(isAllowedUrl(current, hosts)) { "Redirect keluar dari host HTTPS yang diizinkan" }
            val connection = URL(current).openConnection() as HttpURLConnection
            connection.connectTimeout = 15000
            connection.readTimeout = 60000
            connection.instanceFollowRedirects = false
            val code = connection.responseCode
            if (code in 300..399) {
                val location = connection.getHeaderField("Location")
                connection.disconnect()
                require(!location.isNullOrBlank() && hop < 5) { "Redirect OTA tidak valid" }
                current = URL(URL(current), location).toString()
            } else {
                if (code !in 200..299) { connection.disconnect(); error("Server OTA merespons HTTP " + code) }
                return connection
            }
        }
        error("Terlalu banyak redirect OTA")
    }

    private fun readHttps(address: String, hosts: Set<String>): String {
        val connection = openHttps(address, hosts)
        try {
            connection.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= 65536) { "Manifest terlalu besar" }
                    output.write(buffer, 0, count)
                }
                return String(output.toByteArray(), Charsets.UTF_8)
            }
        } finally { connection.disconnect() }
    }

    private fun downloadHttps(address: String, target: File) {
        val connection = openHttps(address, APK_HOSTS)
        try {
            require(connection.contentLength.toLong() <= MAX_APK_BYTES) { "APK melebihi batas 100 MB" }
            connection.inputStream.use { input ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(16384)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= MAX_APK_BYTES) { "APK melebihi batas 100 MB" }
                        output.write(buffer, 0, count)
                    }
                    output.fd.sync()
                }
            }
        } finally { connection.disconnect() }
        require(target.isFile && target.length() > 0L) { "APK kosong atau gagal diunduh" }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(16384)
            while (true) { val count = input.read(buffer); if (count < 0) break; digest.update(buffer, 0, count) }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun close() { scope.cancel() }
}