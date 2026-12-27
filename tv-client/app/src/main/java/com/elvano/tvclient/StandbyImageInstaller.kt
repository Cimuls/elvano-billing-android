package com.elvano.tvclient

import android.content.Context
import android.graphics.BitmapFactory
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Validates and atomically installs an owner-provided standby WebP fetched only from a private LAN host. */
object StandbyImageInstaller {
    data class Result(val success: Boolean, val code: String, val version: Long = 0L)

    fun isPrivateLanHost(host: String): Boolean {
        val parts = host.split(".").mapNotNull { it.toIntOrNull() }
        if (parts.size != 4 || parts.any { it !in 0..255 }) return false
        val a = parts[0]; val b = parts[1]
        return a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168)
    }

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun isDuplicateRequest(requestId: String, processed: Set<String>): Boolean =
        requestId.isBlank() || requestId in processed

    fun validateRequest(urlText: String, expectedSize: Long, version: Long): String? {
        if (expectedSize !in 1..1_000_000L || version <= 0L) return "INVALID_METADATA"
        val url = try { URL(urlText) } catch (_: Exception) { return "INVALID_URL" }
        if (url.protocol != "http" || !isPrivateLanHost(url.host)) return "URL_NOT_LAN"
        return null
    }

    fun install(context: Context, urlText: String, expectedSize: Long, expectedSha256: String, version: Long): Result {
        validateRequest(urlText, expectedSize, version)?.let { return Result(false, it) }
        val url = try { URL(urlText) } catch (_: Exception) { return Result(false, "INVALID_URL") }
        val connection = try { (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 12_000
            requestMethod = "GET"
            instanceFollowRedirects = false
        } } catch (_: Exception) { return Result(false, "DOWNLOAD_FAILED") }
        val bytes = try {
            connection.connect()
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return Result(false, "HTTP_${connection.responseCode}")
            connection.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > 1_000_000) return Result(false, "IMAGE_TOO_LARGE")
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
        } catch (_: Exception) {
            return Result(false, "DOWNLOAD_FAILED")
        } finally { connection.disconnect() }
        if (bytes.size.toLong() != expectedSize) return Result(false, "SIZE_MISMATCH")
        val digest = sha256Hex(bytes)
        if (!digest.equals(expectedSha256, true)) return Result(false, "SHA256_MISMATCH")
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0 ||
            bounds.outWidth > 1920 || bounds.outHeight > 1080) return Result(false, "INVALID_IMAGE")
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return Result(false, "INVALID_IMAGE")
        decoded.recycle()
        val directory = File(context.filesDir, "custom_standby")
        if (!directory.exists() && !directory.mkdirs()) return Result(false, "STORAGE_FAILED")
        val target = File(directory, "screen_standby.webp")
        val temporary = File(directory, "screen_standby.tmp")
        return try {
            temporary.writeBytes(bytes)
            val backup = File(directory, "screen_standby.bak")
            if (backup.exists()) backup.delete()
            if (target.exists() && !target.renameTo(backup)) return Result(false, "REPLACE_FAILED")
            if (!temporary.renameTo(target)) {
                if (backup.exists()) backup.renameTo(target)
                return Result(false, "ATOMIC_RENAME_FAILED")
            }
            backup.delete()
            context.getSharedPreferences("standby_image", Context.MODE_PRIVATE)
                .edit().putLong("version", version).putString("sha256", digest).apply()
            ElvanoStandbyActivity.refreshActive()
            Result(true, "APPLIED", version)
        } catch (_: Exception) {
            temporary.delete()
            Result(false, "STORAGE_FAILED")
        }
    }

    fun reset(context: Context): Result {
        val file = File(context.filesDir, "custom_standby/screen_standby.webp")
        val removed = !file.exists() || file.delete()
        if (!removed) return Result(false, "RESET_FAILED")
        context.getSharedPreferences("standby_image", Context.MODE_PRIVATE).edit()
            .putLong("version", 0L).remove("sha256").apply()
        ElvanoStandbyActivity.refreshActive()
        return Result(true, "RESET", 0L)
    }
}
