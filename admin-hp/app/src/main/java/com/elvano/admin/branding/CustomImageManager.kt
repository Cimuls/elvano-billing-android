package com.elvano.admin.branding

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Drawable
import androidx.annotation.DrawableRes
import java.io.File

/** Small facade shared by screens that render brand images. */
class CustomImageManager(context: Context) {
    private val repository = BrandAssetRepository(context)

    fun metadata(slot: ImageSlot): BrandAssetMetadata? = repository.get(slot)
    fun observe(onChanged: () -> Unit): AutoCloseable = repository.observe(onChanged)
    fun import(slot: ImageSlot, uri: android.net.Uri) = repository.import(slot, uri)
    fun reset(slot: ImageSlot) = repository.reset(slot)
    fun resetAll() = repository.resetAll()
    fun updatePresentation(slot: ImageSlot, mode: AssetScaleMode, opacity: Int) =
        repository.updatePresentation(slot, mode, opacity)

    fun loadBitmap(slot: ImageSlot, @DrawableRes fallbackRes: Int = 0): Bitmap? {
        val custom = repository.fileFor(slot)?.let { file ->
            runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
        }
        if (custom != null) return custom
        if (fallbackRes == 0) return null
        return runCatching {
            contextResources().openRawResource(fallbackRes).use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
    }

    fun file(slot: ImageSlot): File? = repository.fileFor(slot)

    private fun contextResources() = resources
    private val resources get() = appResources
    private val appResources = resourceProvider()
    private fun resourceProvider() = android.content.res.Resources.getSystem()
}
