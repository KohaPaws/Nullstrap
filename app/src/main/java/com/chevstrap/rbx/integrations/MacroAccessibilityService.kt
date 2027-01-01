package com.chevstrap.rbx.integrations

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.accessibilityservice.AccessibilityService.ScreenshotResult
import android.accessibilityservice.AccessibilityService.TakeScreenshotCallback
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import com.chevstrap.rbx.models.persistable.MacroActionType
import com.chevstrap.rbx.models.persistable.MacroDefinition
import java.io.File
import java.io.FileOutputStream

class MacroAccessibilityService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var macro: MacroDefinition? = null
    private var stepIndex = 0
    private var loopsLeft = 0
    private var running = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() { stopMacro() }

    override fun onDestroy() {
        stopMacro()
        if (instance === this) instance = null
        super.onDestroy()
    }

    fun startMacro(definition: MacroDefinition): Boolean {
        if (definition.steps.isEmpty() || running) return false
        macro = definition
        stepIndex = 0
        loopsLeft = definition.repeatCount.coerceIn(-1, 100)
        if (loopsLeft == 0) loopsLeft = 1
        running = true
        runStep()
        return true
    }

    fun stopMacro() {
        running = false
        macro = null
        handler.removeCallbacksAndMessages(null)
    }

    private fun runStep() {
        if (!running) return
        val definition = macro ?: return stopMacro()
        if (stepIndex >= definition.steps.size) {
            if (loopsLeft == -1) stepIndex = 0
            else if (loopsLeft > 1) { loopsLeft--; stepIndex = 0 }
            else { stopMacro(); return }
        }
        val step = definition.steps.getOrNull(stepIndex++) ?: return stopMacro()
        when (step.type) {
            MacroActionType.DELAY -> handler.postDelayed({ runStep() }, step.durationMs.coerceIn(0, 60_000).toLong())
            MacroActionType.TAP, MacroActionType.SWIPE -> dispatch(step)
        }
    }

    private fun dispatch(step: com.chevstrap.rbx.models.persistable.MacroStep) {
        val width = resources.displayMetrics.widthPixels.toFloat()
        val height = resources.displayMetrics.heightPixels.toFloat()
        val x1 = step.x.coerceIn(0f, 1f) * width
        val y1 = step.y.coerceIn(0f, 1f) * height
        val path = Path().apply {
            moveTo(x1, y1)
            if (step.type == MacroActionType.SWIPE) lineTo(step.endX.coerceIn(0f, 1f) * width, step.endY.coerceIn(0f, 1f) * height)
        }
        val duration = if (step.type == MacroActionType.TAP) step.durationMs.coerceIn(40, 1000) else step.durationMs.coerceIn(80, 5000)
        val stroke = GestureDescription.StrokeDescription(path, 0L, duration.toLong())
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        if (!dispatchGesture(gesture, object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) { runStep() }
                override fun onCancelled(gestureDescription: GestureDescription?) { stopMacro() }
            }, handler)) stopMacro()
    }

    fun captureScreenshot() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            Toast.makeText(this, "Screenshot capture through accessibility requires Android 11 or newer.", Toast.LENGTH_LONG).show()
            return
        }
        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(screenshot: ScreenshotResult) {
                val hardware = screenshot.hardwareBuffer
                val bitmap = try { Bitmap.wrapHardwareBuffer(hardware, screenshot.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false) } finally { hardware.close() }
                if (bitmap == null) { Toast.makeText(this@MacroAccessibilityService, "Could not capture the screen.", Toast.LENGTH_SHORT).show(); return }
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
                Toast.makeText(this@MacroAccessibilityService, if (saved) "Screenshot saved to Pictures/Nullstrap" else "Could not save screenshot", Toast.LENGTH_SHORT).show()
            }

            override fun onFailure(errorCode: Int) {
                Toast.makeText(this@MacroAccessibilityService, "Screenshot failed (code $errorCode).", Toast.LENGTH_SHORT).show()
            }
        })
    }

    companion object {
        @Volatile private var instance: MacroAccessibilityService? = null
        fun isConnected(): Boolean = instance != null
        fun start(definition: MacroDefinition): Boolean = instance?.startMacro(definition) == true
        fun stop() = instance?.stopMacro()
        fun captureScreenshot(context: Context) {
            val service = instance
            if (service != null) service.captureScreenshot()
            else context.startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
