package com.elvano.tvclient

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import java.io.File

/**
 * Fully opaque, full-screen standby surface. The drawable asset screen_standby.webp
 * is intentionally not fabricated; until it is supplied, this ImageView paints a
 * solid fallback. A custom image can be installed at filesDir/custom_standby/screen_standby.webp.
 */
class ElvanoStandbyActivity : Activity() {
    companion object {
        @Volatile private var active: ElvanoStandbyActivity? = null
        fun finishActive() {
            (active)?.runOnUiThread { active?.finish() }
        }
        fun isShowing(): Boolean = active != null && active?.isFinishing == false
        fun refreshActive() {
            (active)?.runOnUiThread { active?.renderImage() }
        }
    }

    private lateinit var image: ImageView
    private var currentBitmap: Bitmap? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureOpaqueWindow()
        image = ImageView(this).apply {
            setBackgroundColor(Color.rgb(8, 11, 18))
            scaleType = ImageView.ScaleType.CENTER_CROP
            alpha = 1f
            imageAlpha = 255
            setLayerType(View.LAYER_TYPE_NONE, null)
            contentDescription = "Layar standby Elvano Station"
        }
        setContentView(image, WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT
        ))
        renderImage()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        renderImage()
    }

    override fun onResume() {
        super.onResume()
        active = this
        configureOpaqueWindow()
        renderImage()
    }

    override fun onDestroy() {
        if (active === this) active = null
        image.setImageDrawable(null)
        currentBitmap?.takeIf { !it.isRecycled }?.recycle()
        currentBitmap = null
        super.onDestroy()
    }

    private fun configureOpaqueWindow() {
        window.setBackgroundDrawable(ColorDrawable(0xFF080B12.toInt()))
        window.attributes = window.attributes.apply { alpha = 1f; dimAmount = 0f }
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.hide(
                android.view.WindowInsets.Type.statusBars() or android.view.WindowInsets.Type.navigationBars()
            )
            window.insetsController?.systemBarsBehavior =
                android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                )
        }
    }

    private fun renderImage() {
        val file = File(filesDir, "custom_standby/screen_standby.webp")
        val filePresent = file.isFile && file.length() in 1..1_000_000L
        var decoded: Bitmap? = null
        if (filePresent) {
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                if (bounds.outWidth in 1..1920 && bounds.outHeight in 1..1080) {
                    val sample = maxOf(1, kotlin.math.ceil(maxOf(
                        bounds.outWidth / 1920.0,
                        bounds.outHeight / 1080.0
                    )).toInt())
                    decoded = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply {
                        inSampleSize = sample
                        inPreferredConfig = Bitmap.Config.RGB_565
                    })
                }
            } catch (_: Exception) {
                decoded = null
            } catch (_: OutOfMemoryError) {
                decoded = null
            }
        }
        val defaultId = resources.getIdentifier("screen_standby", "drawable", packageName)
        when (StandbyImageFallbackPolicy.choose(filePresent, decoded != null, defaultId != 0)) {
            StandbyImageFallbackPolicy.Source.CUSTOM -> {
                val bitmap = decoded ?: run {
                    showDefaultImage(defaultId)
                    return
                }
                val previous = currentBitmap
                currentBitmap = bitmap
                image.setBackgroundColor(0xFF080B12.toInt())
                image.setImageBitmap(bitmap)
                if (previous != null && previous !== bitmap && !previous.isRecycled) previous.recycle()
            }
            StandbyImageFallbackPolicy.Source.DEFAULT -> {
                if (file.exists()) file.delete()
                decoded?.takeIf { !it.isRecycled }?.recycle()
                showDefaultImage(defaultId)
            }
            StandbyImageFallbackPolicy.Source.SOLID -> {
                if (file.exists()) file.delete()
                decoded?.takeIf { !it.isRecycled }?.recycle()
                showDefaultImage(0)
            }
        }
    }

    private fun showDefaultImage(defaultId: Int = resources.getIdentifier("screen_standby", "drawable", packageName)) {
        image.setImageDrawable(null)
        currentBitmap?.takeIf { !it.isRecycled }?.recycle()
        currentBitmap = null
        if (defaultId != 0) image.setImageResource(defaultId)
        else image.setBackgroundColor(0xFF0B1730.toInt())
    }
}
