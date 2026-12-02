package com.easycom.app.util

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager

/**
 * Mantiene una micro-finestra overlay 1x1 px effettivamente visibile su schermo
 * prima di avviare un Foreground Service microfono/camera da background su Android 14/15+.
 */
object OverlayAnchorHelper {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var anchorView: View? = null
    private var autoDetachRunnable: Runnable? = null

    fun attachAndRun(
        context: Context,
        timeoutMs: Long = 10_000L,
        onVisible: () -> Unit
    ) {
        val appContext = context.applicationContext
        if (!Settings.canDrawOverlays(appContext)) {
            onVisible()
            return
        }

        mainHandler.post {
            val wm = appContext.getSystemService(WindowManager::class.java)
            if (wm == null) {
                onVisible()
                return@post
            }

            removeExistingLocked(wm)
            autoDetachRunnable?.let { mainHandler.removeCallbacks(it) }

            var triggered = false
            fun triggerOnce() {
                if (!triggered) {
                    triggered = true
                    onVisible()
                }
            }

            val view = object : View(appContext) {
                override fun onWindowVisibilityChanged(visibility: Int) {
                    super.onWindowVisibilityChanged(visibility)
                    if (visibility == VISIBLE) {
                        post { triggerOnce() }
                    }
                }
            }.apply {
                visibility = View.VISIBLE
            }

            @Suppress("DEPRECATION")
            val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED

            val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }

            val params = WindowManager.LayoutParams(
                1,
                1,
                layoutType,
                flags,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                alpha = 0.02f
            }

            val added = runCatching {
                wm.addView(view, params)
                anchorView = view
                true
            }.getOrDefault(false)

            if (!added) {
                triggerOnce()
                return@post
            }

            mainHandler.postDelayed({ triggerOnce() }, 250L)

            val detachTask = Runnable { detach(appContext) }
            autoDetachRunnable = detachTask
            mainHandler.postDelayed(detachTask, timeoutMs)
        }
    }

    fun detach(context: Context) {
        val appContext = context.applicationContext
        mainHandler.post {
            autoDetachRunnable?.let { mainHandler.removeCallbacks(it) }
            autoDetachRunnable = null
            val wm = appContext.getSystemService(WindowManager::class.java) ?: return@post
            removeExistingLocked(wm)
        }
    }

    @SuppressLint("ObsoleteSdkInt")
    private fun removeExistingLocked(wm: WindowManager) {
        val current = anchorView ?: return
        anchorView = null
        runCatching { wm.removeViewImmediate(current) }
    }
}
