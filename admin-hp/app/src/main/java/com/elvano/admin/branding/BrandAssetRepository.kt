package com.elvano.admin.branding

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * Persists custom images in app-private storage. Only small metadata is stored in
 * SharedPreferences; no large Base64 strings are kept in preferences.
 */
class BrandAssetRepository(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val assetDir = File(appContext.filesDir, ASSET_DIRECTORY).apply { mkdirs() }

    fun get(slot: ImageSlot): BrandAssetMetadata? {
        val raw = prefs.getString(slot.name, null) ?: return null
        return try {
            val json = JSONObject(raw)
            val fileName = json.optString("fileName")
            val file = File(assetDir, fileName)
            if (fileName.isBlank() || !file.isFile || file.length() <= 0L) {
                prefs.edit().remove(slot.name).apply()
                null
            } else {
                BrandAssetMetadata(
                    slot = slot,
                    fileName = fileName,
                    scaleMode = runCatching { AssetScaleMode.valueOf(json.optString("scaleMode", "FIT")) }
                        .getOrDefault(AssetScaleMode.FIT),
                    opacityPercent = json.optInt("opacityPercent", 100).coerceIn(0, 100)
                )
            }
        } catch (error: Exception) {
            Log.w(TAG, "Invalid metadata for ${slot.name}; using fallback", error)
            prefs.edit().remove(slot.name).apply()
            null
        }
    }

    fun fileFor(slot: ImageSlot): File? = get(slot)?.let { File(assetDir, it.fileName) }

    /**
     * Imports the selected content URI into a private temporary file first.
     * Some document/photo providers expose a one-shot or non-streamable URI;
     * decoding a stable local copy avoids reopening that provider URI.
     */
    @Synchronized
    fun import(slot: ImageSlot, uri: Uri): BrandAssetMetadata {
        val tempFile = File.createTempFile("brand_import_", ".img", appContext.cacheDir)
        try {
            val input = appContext.contentResolver.openInputStream(uri)
                ?: appContext.contentResolver.openFileDescriptor(uri, "r")?.let {
                    android.os.ParcelFileDescriptor.AutoCloseInputStream(it)
                }
                ?: error("Android tidak dapat membuka file yang dipilih. Coba pilih gambar dari Galeri atau File.")

            input.use { source ->
                FileOutputStream(tempFile).use { destination -> source.copyTo(destination) }
            }
            require(tempFile.length() > 0L) { "File gambar kosong atau tidak dapat dibaca" }

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(tempFile.absolutePath, bounds)
            require(bounds.outWidth > 0 && bounds.outHeight > 0) {
                "Format gambar tidak didukung. Gunakan JPG, PNG, atau WEBP."
            }

            val options = BitmapFactory.Options().apply {
                inSampleSize = calculateSampleSize(bounds.outWidth, bounds.outHeight, MAX_DIMENSION)
            }
            val bitmap = BitmapFactory.decodeFile(tempFile.absolutePath, options)
                ?: error("Gambar berhasil dibuka tetapi gagal didekode. Coba simpan ulang sebagai JPG atau PNG.")

            val scale = minOf(1f, MAX_DIMENSION.toFloat() / maxOf(bitmap.width, bitmap.height))
            val resized = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * scale).toInt().coerceAtLeast(1),
                    (bitmap.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else bitmap

            val fileName = "${slot.name.lowercase()}_${UUID.randomUUID()}.webp"
            val destination = File(assetDir, fileName)
            try {
                FileOutputStream(destination).use { output ->
                    check(resized.compress(Bitmap.CompressFormat.WEBP, WEBP_QUALITY, output)) {
                        "Gagal mengompresi gambar"
                    }
                    output.fd.sync()
                }
            } catch (error: Exception) {
                destination.delete()
                throw error
            } finally {
                if (resized !== bitmap) resized.recycle()
                bitmap.recycle()
            }

            val previous = get(slot)
            val metadata = BrandAssetMetadata(
                slot = slot,
                fileName = fileName,
                scaleMode = previous?.scaleMode ?: AssetScaleMode.FIT,
                opacityPercent = previous?.opacityPercent ?: 100
            )
            save(metadata)
            previous?.let { File(assetDir, it.fileName).delete() }
            return metadata
        } finally {
            tempFile.delete()
        }
    }

    fun updatePresentation(slot: ImageSlot, scaleMode: AssetScaleMode, opacityPercent: Int) {
        val current = get(slot) ?: return
        save(current.copy(scaleMode = scaleMode, opacityPercent = opacityPercent.coerceIn(0, 100)))
    }

    fun reset(slot: ImageSlot) {
        get(slot)?.let { File(assetDir, it.fileName).delete() }
        prefs.edit().remove(slot.name).apply()
    }

    fun resetAll() {
        ImageSlot.values().forEach(::reset)
    }

    fun observe(listener: () -> Unit): AutoCloseable {
        val preferenceListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> listener() }
        prefs.registerOnSharedPreferenceChangeListener(preferenceListener)
        return AutoCloseable { prefs.unregisterOnSharedPreferenceChangeListener(preferenceListener) }
    }

    private fun save(metadata: BrandAssetMetadata) {
        prefs.edit().putString(metadata.slot.name, JSONObject().apply {
            put("fileName", metadata.fileName)
            put("scaleMode", metadata.scaleMode.name)
            put("opacityPercent", metadata.opacityPercent)
        }.toString()).apply()
    }

    private fun calculateSampleSize(width: Int, height: Int, maxDimension: Int): Int {
        var sample = 1
        while (maxOf(width / sample, height / sample) > maxDimension * 2) sample *= 2
        return sample
    }

    companion object {
        private const val TAG = "BrandAssetRepository"
        private const val PREFS = "elvano_brand_asset_metadata"
        private const val ASSET_DIRECTORY = "custom_assets"
        private const val MAX_DIMENSION = 1600
        private const val WEBP_QUALITY = 84
    }
}
