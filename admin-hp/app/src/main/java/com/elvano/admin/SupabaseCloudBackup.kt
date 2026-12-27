package com.elvano.admin

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** Supabase Auth + private Storage client. Public publishable key only; RLS owns authorization. */
internal class SupabaseCloudBackup(context: Context) {
    private val app = context.applicationContext
    private val prefs by lazy {
        val master = MasterKey.Builder(app).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(app, "cloud_backup_auth", master,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
    }
    private val baseUrl = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val apiKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY

    data class BackupInfo(
        val id: String, val objectPath: String, val createdAt: String,
        val sizeBytes: Long, val checksum: String
    )

    private fun configured() {
        check(baseUrl.startsWith("https://") && apiKey.isNotBlank()) {
            "Konfigurasi Supabase belum tersedia. Atur SUPABASE_URL dan SUPABASE_PUBLISHABLE_KEY."
        }
    }

    private fun refreshIfNeeded() {
        val expiresAt = prefs.getLong("expires_at", 0L)
        if (prefs.getString("refresh_token", null).isNullOrBlank() ||
            System.currentTimeMillis() < expiresAt - 60_000L) return
        val refresh = prefs.getString("refresh_token", null) ?: error("Sesi cloud berakhir. Login kembali.")
        val body = JSONObject().put("refresh_token", refresh).toString().toByteArray()
        val bytes = request("POST", "/auth/v1/token?grant_type=refresh_token", body, authenticated = false)
        val response = JSONObject(bytes.toString(Charsets.UTF_8))
        prefs.edit().putString("access_token", response.getString("access_token"))
            .putString("refresh_token", response.optString("refresh_token", refresh))
            .putLong("expires_at", System.currentTimeMillis() + response.optLong("expires_in", 3600L) * 1000L)
            .putString("user_id", response.getJSONObject("user").getString("id")).apply()
    }

    private fun request(method: String, path: String, body: ByteArray? = null,
                        contentType: String = "application/json", authenticated: Boolean = true): ByteArray {
        configured()
        if (authenticated) refreshIfNeeded()
        val connection = (URL("$baseUrl$path").openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15000
            readTimeout = 30000
            setRequestProperty("apikey", apiKey)
            setRequestProperty("Accept", "application/json")
            val token = if (authenticated) prefs.getString("access_token", null)
                ?: error("Belum login ke akun cloud.") else apiKey
            setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", contentType)
                outputStream.use { it.write(body) }
            }
        }
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
            if (code !in 200..299) {
                val message = runCatching { JSONObject(bytes.toString(Charsets.UTF_8)).optString("message") }.getOrNull()
                error(message?.takeIf { it.isNotBlank() } ?: "Supabase HTTP $code")
            }
            return bytes
        } finally { connection.disconnect() }
    }

    suspend fun signIn(email: String, password: String) = withContext(Dispatchers.IO) {
        val body = JSONObject().put("email", email).put("password", password).toString().toByteArray()
        val response = JSONObject(request("POST", "/auth/v1/token?grant_type=password", body, authenticated = false)
            .toString(Charsets.UTF_8))
        prefs.edit().putString("access_token", response.getString("access_token"))
            .putString("refresh_token", response.getString("refresh_token"))
            .putLong("expires_at", System.currentTimeMillis() + response.optLong("expires_in", 3600L) * 1000L)
            .putString("user_id", response.getJSONObject("user").getString("id")).apply()
    }

    suspend fun signOut() = withContext(Dispatchers.IO) {
        runCatching { request("POST", "/auth/v1/logout") }
        prefs.edit().clear().apply()
    }

    fun isSignedIn(): Boolean = !prefs.getString("refresh_token", null).isNullOrBlank()

    suspend fun createBackup(payload: JSONObject): BackupInfo = withContext(Dispatchers.IO) {
        val userId = prefs.getString("user_id", null) ?: error("Belum login.")
        val raw = payload.toString().toByteArray(Charsets.UTF_8)
        require(raw.size <= 50 * 1024 * 1024) { "Backup melebihi batas 50 MB." }
        val compressed = ByteArrayOutputStream().use { out ->
            GZIPOutputStream(out).use { it.write(raw) }
            out.toByteArray()
        }
        val checksum = sha256(compressed)
        val path = "$userId/${System.currentTimeMillis()}-${UUID.randomUUID()}.json.gz"
        request("POST", "/storage/v1/object/elvano-backups/$path", compressed, "application/gzip")
        try {
            val row = JSONObject().put("owner_id", userId).put("object_path", path)
                .put("schema_version", 1).put("checksum_sha256", checksum).put("size_bytes", compressed.size)
            request("POST", "/rest/v1/cloud_backups", row.toString().toByteArray())
        } catch (error: Exception) {
            runCatching { request("DELETE", "/storage/v1/object/elvano-backups/$path") }
            throw error
        }
        BackupInfo(path.substringAfterLast('/'), path, "", compressed.size.toLong(), checksum)
    }

    suspend fun listBackups(): List<BackupInfo> = withContext(Dispatchers.IO) {
        val bytes = request("GET", "/rest/v1/cloud_backups?select=id,object_path,created_at,size_bytes,checksum_sha256&order=created_at.desc")
        val rows = JSONArray(bytes.toString(Charsets.UTF_8))
        (0 until rows.length()).map { i ->
            rows.getJSONObject(i).let {
                BackupInfo(it.getString("id"), it.getString("object_path"), it.optString("created_at"),
                    it.getLong("size_bytes"), it.getString("checksum_sha256"))
            }
        }
    }

    suspend fun downloadBackup(info: BackupInfo): JSONObject = withContext(Dispatchers.IO) {
        val compressed = request("GET", "/storage/v1/object/authenticated/elvano-backups/${info.objectPath}")
        require(compressed.size.toLong() == info.sizeBytes) { "Ukuran backup tidak cocok." }
        require(sha256(compressed) == info.checksum) { "Checksum backup tidak cocok. File mungkin rusak." }
        val raw = GZIPInputStream(ByteArrayInputStream(compressed)).use { it.readBytes() }
        require(raw.size <= 100 * 1024 * 1024) { "Isi backup terlalu besar." }
        val json = JSONObject(raw.toString(Charsets.UTF_8))
        require(json.optInt("schema_version") == 1) { "Versi backup tidak didukung." }
        json
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
