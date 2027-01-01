package com.chevstrap.rbx.integrations

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityService.ScreenshotResult
import android.accessibilityservice.AccessibilityService.TakeScreenshotCallback
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import java.io.File
import java.io.FileOutputStream

class ScreenshotCaptureService : AccessibilityService() {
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
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            Toast.makeText(this, "Screenshot capture requires Android 11 or newer.", Toast.LENGTH_LONG).show()
            return
        }
        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(screenshot: ScreenshotResult) {
                val hardware = screenshot.hardwareBuffer
                val bitmap = try { Bitmap.wrapHardwareBuffer(hardware, screenshot.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false) } finally { hardware.close() }
                if (bitmap == null) { Toast.makeText(this@ScreenshotCaptureService, "Could not capture the screen.", Toast.LENGTH_SHORT).show(); return }
                val name = "Nullstrap-${System.currentTimeMillis()}.png"
                val saved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, name)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Nullstrap")
                    }
                    val uri = runCatching { contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) }.getOrNull()
                    uri?.let { target -> runCatching { contentResolver.openOutputStream(target)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } == true }.getOrDefault(false) } == true
                } else {
                    val directory = getExternalFilesDir(Environment.DIRECTORY_PICTURES)?.resolve("Nullstrap")
                    runCatching {
                        if (directory?.exists() != true) directory?.mkdirs()
                        directory?.let { folder -> FileOutputStream(File(folder, name)).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } } == true
                    }.getOrDefault(false)
                }
                bitmap.recycle()
                Toast.makeText(this@ScreenshotCaptureService, if (saved) "Screenshot saved to Pictures/Nullstrap" else "Could not save screenshot", Toast.LENGTH_SHORT).show()
            }

            override fun onFailure(errorCode: Int) {
                Toast.makeText(this@ScreenshotCaptureService, "Screenshot failed (code $errorCode).", Toast.LENGTH_SHORT).show()
            }
        })
    }

    companion object {
        @Volatile private var instance: ScreenshotCaptureService? = null

        fun captureScreenshot(context: Context) {
            instance?.capture() ?: context.startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
