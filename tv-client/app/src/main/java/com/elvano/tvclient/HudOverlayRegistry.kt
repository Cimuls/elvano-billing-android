package com.elvano.tvclient

import android.content.Context
import android.graphics.PixelFormat
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.annotation.MainThread

/**
 * Process-wide owner of the single gameplay HUD window.
 * Activity visibility changes only hide/show this window; only terminal session
 * transitions and service destruction detach it.
 */
object HudOverlayRegistry {
    const val HUD_TAG = "ELVANO_HUD_TIMER_OVERLAY"

    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var currentLayoutParams: WindowManager.LayoutParams? = null
    private val attachedViews = LinkedHashSet<View>()
    private var addViewCount = 0

    private fun assertMainThread() {
        check(Looper.myLooper() == Looper.getMainLooper()) { "HUD WindowManager mutations must run on Main thread" }
    }

    @MainThread
    fun currentView(): View? {
        assertMainThread()
        return overlayView
    }

    @MainThread
    fun attachedCount(): Int {
        assertMainThread()
        return attachedViews.count { it.isAttachedToWindow }
    }

    @MainThread
    fun addCount(): Int {
        assertMainThread()
        return addViewCount
    }

    @MainThread
    fun attachOnce(context: Context, candidate: View, params: WindowManager.LayoutParams,
                   serviceHash: Int, subtitle: String, formattedTime: String): View? {
        assertMainThread()
        val wm = windowManager ?: (context.applicationContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager)
            .also { windowManager = it }

        val current = overlayView
        if (current != null && current.isAttachedToWindow) {
            if (candidate !== current && !candidate.isAttachedToWindow) {
                Log.d("ELVANO_HUD", "attach-reuse serviceHash=$serviceHash viewHash=${current.hashCode()} addViewCount=$addViewCount attachedCount=${attachedCount()} inApp=false subtitle=$subtitle formattedTime=$formattedTime")
            }
            current.visibility = View.VISIBLE
            return current
        }

        // Never add a replacement until every view previously owned by this process is
        // synchronously detached. If an OEM WM refuses removal, fail closed.
        if (!detachAllOverlaysImmediately(serviceHash, "pre-attach", subtitle, formattedTime)) {
            Log.e("ELVANO_HUD", "attach-blocked serviceHash=$serviceHash addViewCount=$addViewCount attachedCount=${attachedCount()} reason=orphan-still-attached")
            return null
        }

        candidate.tag = HUD_TAG
        candidate.setLayerType(View.LAYER_TYPE_NONE, null)
        return try {
            wm.addView(candidate, params)
            overlayView = candidate
            currentLayoutParams = WindowManager.LayoutParams().apply { copyFrom(params) }
            attachedViews.add(candidate)
            addViewCount++
            Log.d("ELVANO_HUD", "attach serviceHash=$serviceHash viewHash=${candidate.hashCode()} addViewCount=$addViewCount attachedCount=${attachedCount()} inApp=false subtitle=$subtitle formattedTime=$formattedTime")
            candidate
        } catch (error: Exception) {
            // Some OEM WindowManager implementations can throw after partially attaching.
            // Retain ownership if the window did attach; never permit a replacement above it.
            if (candidate.isAttachedToWindow) {
                overlayView = candidate
                attachedViews.add(candidate)
            }
            Log.e("ELVANO_HUD", "attach-failed serviceHash=$serviceHash viewHash=${candidate.hashCode()} addViewCount=$addViewCount attachedCount=${attachedCount()}", error)
            null
        }
    }

    @MainThread
    fun show(serviceHash: Int, subtitle: String, formattedTime: String, inApp: Boolean) {
        assertMainThread()
        overlayView?.takeIf { it.isAttachedToWindow }?.let {
            it.visibility = View.VISIBLE
            Log.d("ELVANO_HUD", "show serviceHash=$serviceHash viewHash=${it.hashCode()} addViewCount=$addViewCount attachedCount=${attachedCount()} inApp=$inApp subtitle=$subtitle formattedTime=$formattedTime")
        }
    }

    @MainThread
    fun hide(serviceHash: Int, subtitle: String, formattedTime: String, inApp: Boolean) {
        assertMainThread()
        overlayView?.takeIf { it.isAttachedToWindow }?.let {
            it.visibility = View.GONE
            Log.d("ELVANO_HUD", "hide serviceHash=$serviceHash viewHash=${it.hashCode()} addViewCount=$addViewCount attachedCount=${attachedCount()} inApp=$inApp subtitle=$subtitle formattedTime=$formattedTime")
        }
    }

    @MainThread
    fun updateLayout(params: WindowManager.LayoutParams) {
        assertMainThread()
        val view = overlayView ?: return
        if (!view.isAttachedToWindow) return
        // Keep an owned copy: mutating View.layoutParams alone is not enough on
        // vendor WindowManager implementations that retain the original params object.
        val applied = WindowManager.LayoutParams().apply { copyFrom(params) }
        try {
            windowManager?.updateViewLayout(view, applied)
            currentLayoutParams = applied
            Log.d("ELVANO_HUD", "layout-updated viewHash=${view.hashCode()} gravity=${applied.gravity} x=${applied.x} y=${applied.y} attachedCount=${attachedCount()}")
        } catch (error: Exception) {
            Log.w("ELVANO_HUD", "updateLayout failed viewHash=${view.hashCode()}", error)
        }
    }

    @MainThread
    fun detachAllOrphansImmediately(serviceHash: Int, reason: String,
                                    subtitle: String = "", formattedTime: String = ""): Boolean =
        detachAllOverlaysImmediately(serviceHash, reason, subtitle, formattedTime)

    @MainThread
    fun detachAllOverlaysImmediately(serviceHash: Int, reason: String,
                                     subtitle: String = "", formattedTime: String = ""): Boolean {
        assertMainThread()
        val wm = windowManager ?: return true
        val candidates = LinkedHashSet<View>().apply {
            addAll(attachedViews)
            overlayView?.let { add(it) }
        }
        var clean = true
        candidates.forEach { view ->
            try {
                if (view.isAttachedToWindow) wm.removeViewImmediate(view)
            } catch (error: IllegalArgumentException) {
                Log.d("ELVANO_HUD", "detach-already-removed serviceHash=$serviceHash viewHash=${view.hashCode()} reason=$reason")
            } catch (error: Exception) {
                clean = false
                Log.e("ELVANO_HUD", "detach-failed serviceHash=$serviceHash viewHash=${view.hashCode()} reason=$reason", error)
            }
            if (!view.isAttachedToWindow) attachedViews.remove(view)
            else clean = false
            Log.d("ELVANO_HUD", "detach serviceHash=$serviceHash viewHash=${view.hashCode()} addViewCount=$addViewCount attachedCount=${attachedCount()} inApp=false subtitle=$subtitle formattedTime=$formattedTime reason=$reason")
        }
        if (overlayView?.isAttachedToWindow != true) { overlayView = null; currentLayoutParams = null }
        return clean && attachedViews.none { it.isAttachedToWindow }
    }
}
