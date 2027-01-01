package com.chevstrap.rbx.integrations

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityService.ScreenshotResult
import android.accessibilityservice.AccessibilityService.TakeScreenshotCallback
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import com.chevstrap.rbx.R
import com.chevstrap.rbx.ui.ScreenshotCropOverlay
import com.chevstrap.rbx.utility.ScreenshotStore
import java.util.concurrent.Executors

class ScreenshotCaptureService : AccessibilityService() {
    private var captureToken = 0
    private var captureInProgress = false
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    private fun capture() {
        mainHandler.post {
            if (captureInProgress) return@post
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                showToast(getString(R.string.screenshot_android11_required))
                return@post
            }
            captureInProgress = true
            val token = ++captureToken
            val previousQuickAccessVisibility = QuickAccessOverlayService.hideForScreenshot()
            mainHandler.postDelayed({
                if (captureInProgress && captureToken == token) {
                    captureInProgress = false
                    QuickAccessOverlayService.restoreAfterScreenshot(previousQuickAccessVisibility)
                    showToast(getString(R.string.screenshot_capture_failed))
                }
            }, 20_000L)
            // Let the overlay window be redrawn without the quick-access button before capture.
            mainHandler.postDelayed({
                if (captureInProgress && captureToken == token) beginCapture(token, previousQuickAccessVisibility)
            }, 350L)
        }
    }

    private fun beginCapture(token: Int, previousQuickAccessVisibility: Int?) {
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, captureExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(screenshot: ScreenshotResult) {
                    var wrapped: Bitmap? = null
                    var copy: Bitmap? = null
                    var preview: Bitmap? = null
                    try {
                        val hardware = screenshot.hardwareBuffer
                        try {
                            wrapped = Bitmap.wrapHardwareBuffer(hardware, screenshot.colorSpace)
                            copy = wrapped?.copy(Bitmap.Config.ARGB_8888, false)
                        } finally {
                            runCatching { hardware.close() }
                        }
                        val bitmap = copy ?: throw IllegalStateException("Could not decode the captured screen.")
                        val uri = ScreenshotStore.saveBitmap(applicationContext, bitmap)
                            ?: throw IllegalStateException("Could not save the screenshot.")
                        val scale = minOf(1f, 200f / maxOf(bitmap.width, bitmap.height).coerceAtLeast(1))
                        preview = if (scale < 1f) {
                            Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true)
                        } else bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: throw IllegalStateException("Could not prepare the screenshot preview.")
                        finishCapture(token, previousQuickAccessVisibility, uri.toString(), preview, null)
                        preview = null
                    } catch (error: Throwable) {
                        finishCapture(token, previousQuickAccessVisibility, null, null,
                            error.message?.takeIf { it.isNotBlank() } ?: getString(R.string.screenshot_capture_failed))
                    } finally {
                        runCatching { copy?.recycle() }
                        if (wrapped !== copy) runCatching { wrapped?.recycle() }
                        runCatching { preview?.recycle() }
                    }
                }

                override fun onFailure(errorCode: Int) {
                    finishCapture(token, previousQuickAccessVisibility, null, null, getString(R.string.screenshot_capture_failed))
                }
            })
        } catch (error: Throwable) {
            finishCapture(token, previousQuickAccessVisibility, null, null,
                error.message?.takeIf { it.isNotBlank() } ?: getString(R.string.screenshot_capture_failed))
        }
    }

    private fun finishCapture(token: Int, previousQuickAccessVisibility: Int?, uri: String?, preview: Bitmap?, error: String?) {
        mainHandler.post {
            if (!captureInProgress || captureToken != token) { runCatching { preview?.recycle() }; return@post }
            captureInProgress = false
            QuickAccessOverlayService.restoreAfterScreenshot(previousQuickAccessVisibility)
            if (uri != null && preview != null) ScreenshotCropOverlay.show(applicationContext, uri, preview)
            else showToast(error ?: getString(R.string.screenshot_capture_failed))
        }
    }

    private fun showToast(message: String) {
        mainHandler.post { Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show() }
    }

    companion object {
        @Volatile private var instance: ScreenshotCaptureService? = null
        private val captureExecutor = Executors.newSingleThreadExecutor()
        private val mainHandler = Handler(Looper.getMainLooper())

        fun captureScreenshot(context: Context) {
            instance?.capture() ?: context.startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
