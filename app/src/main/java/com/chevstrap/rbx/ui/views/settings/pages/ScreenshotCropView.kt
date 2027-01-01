package com.chevstrap.rbx.ui.views.settings.pages

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.chevstrap.rbx.ui.components.FluentTheme
import androidx.core.graphics.toColorInt
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class ScreenshotCropView(context: Context) : View(context) {
    private val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99000000.toInt() }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = FluentTheme.ACCENT.toColorInt(); style = Paint.Style.STROKE; strokeWidth = dp(2f) }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = FluentTheme.ACCENT.toColorInt(); style = Paint.Style.FILL }
    private val imageRect = RectF()
    private val cropRect = RectF()
    private var bitmap: Bitmap? = null
    private var cropReady = false
    private var activeHandle = Handle.NONE
    private var downX = 0f
    private var downY = 0f
    private val startCrop = RectF()
    private val minSize by lazy { dp(60f) }
    private val handleRadius by lazy { dp(26f) }

    private enum class Handle { NONE, MOVE, LEFT_TOP, RIGHT_TOP, LEFT_BOTTOM, RIGHT_BOTTOM }

    fun setBitmap(value: Bitmap) {
        bitmap = value
        cropReady = false
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val source = bitmap ?: return
        updateImageRect(source)
        if (!cropReady) {
            cropRect.set(imageRect)
            cropRect.inset(imageRect.width() * 0.1f, imageRect.height() * 0.1f)
            cropReady = true
        }
        canvas.drawBitmap(source, null, imageRect, imagePaint)
        canvas.drawRect(imageRect.left, imageRect.top, imageRect.right, cropRect.top, shadePaint)
        canvas.drawRect(imageRect.left, cropRect.bottom, imageRect.right, imageRect.bottom, shadePaint)
        canvas.drawRect(imageRect.left, cropRect.top, cropRect.left, cropRect.bottom, shadePaint)
        canvas.drawRect(cropRect.right, cropRect.top, imageRect.right, cropRect.bottom, shadePaint)
        canvas.drawRect(cropRect, borderPaint)
        drawHandle(canvas, cropRect.left, cropRect.top)
        drawHandle(canvas, cropRect.right, cropRect.top)
        drawHandle(canvas, cropRect.left, cropRect.bottom)
        drawHandle(canvas, cropRect.right, cropRect.bottom)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val source = bitmap ?: return false
        updateImageRect(source)
        if (!cropReady) {
            cropRect.set(imageRect)
            cropRect.inset(imageRect.width() * 0.1f, imageRect.height() * 0.1f)
            cropReady = true
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                startCrop.set(cropRect)
                activeHandle = pickHandle(event.x, event.y)
                if (activeHandle == Handle.NONE) {
                    if (cropRect.contains(event.x, event.y)) activeHandle = Handle.MOVE
                    else {
                        cropRect.set(event.x - imageRect.width() * 0.3f, event.y - imageRect.height() * 0.3f,
                            event.x + imageRect.width() * 0.3f, event.y + imageRect.height() * 0.3f)
                        clampCrop()
                        startCrop.set(cropRect)
                        downX = event.x
                        downY = event.y
                        activeHandle = Handle.MOVE
                    }
                }
                parent?.requestDisallowInterceptTouchEvent(true)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - downX
                val dy = event.y - downY
                when (activeHandle) {
                    Handle.MOVE -> cropRect.set(startCrop.left + dx, startCrop.top + dy, startCrop.right + dx, startCrop.bottom + dy)
                    Handle.LEFT_TOP -> cropRect.set(startCrop.left + dx, startCrop.top + dy, startCrop.right, startCrop.bottom)
                    Handle.RIGHT_TOP -> cropRect.set(startCrop.left, startCrop.top + dy, startCrop.right + dx, startCrop.bottom)
                    Handle.LEFT_BOTTOM -> cropRect.set(startCrop.left + dx, startCrop.top, startCrop.right, startCrop.bottom + dy)
                    Handle.RIGHT_BOTTOM -> cropRect.set(startCrop.left, startCrop.top, startCrop.right + dx, startCrop.bottom + dy)
                    Handle.NONE -> Unit
                }
                clampCrop()
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                activeHandle = Handle.NONE
                parent?.requestDisallowInterceptTouchEvent(false)
                performClick()
                return true
            }
        }
        return true
    }

    override fun performClick(): Boolean { super.performClick(); return true }

    fun croppedBitmap(): Bitmap? {
        val source = bitmap ?: return null
        if (!cropReady || imageRect.width() <= 0f || imageRect.height() <= 0f) return null
        val scaleX = source.width / imageRect.width()
        val scaleY = source.height / imageRect.height()
        val left = ((cropRect.left - imageRect.left) * scaleX).roundToInt().coerceIn(0, source.width - 1)
        val top = ((cropRect.top - imageRect.top) * scaleY).roundToInt().coerceIn(0, source.height - 1)
        val right = ((cropRect.right - imageRect.left) * scaleX).roundToInt().coerceIn(left + 1, source.width)
        val bottom = ((cropRect.bottom - imageRect.top) * scaleY).roundToInt().coerceIn(top + 1, source.height)
        return runCatching { Bitmap.createBitmap(source, left, top, right - left, bottom - top) }.getOrNull()
    }

    private fun updateImageRect(source: Bitmap) {
        if (width <= 0 || height <= 0 || source.width <= 0 || source.height <= 0) return
        val scale = min(width.toFloat() / source.width, height.toFloat() / source.height)
        val targetWidth = source.width * scale
        val targetHeight = source.height * scale
        val left = (width - targetWidth) / 2f
        val top = (height - targetHeight) / 2f
        imageRect.set(left, top, left + targetWidth, top + targetHeight)
    }

    private fun pickHandle(x: Float, y: Float): Handle {
        if (distance(x, y, cropRect.left, cropRect.top) <= handleRadius) return Handle.LEFT_TOP
        if (distance(x, y, cropRect.right, cropRect.top) <= handleRadius) return Handle.RIGHT_TOP
        if (distance(x, y, cropRect.left, cropRect.bottom) <= handleRadius) return Handle.LEFT_BOTTOM
        if (distance(x, y, cropRect.right, cropRect.bottom) <= handleRadius) return Handle.RIGHT_BOTTOM
        return Handle.NONE
    }

    private fun clampCrop() {
        if (imageRect.width() <= 0f || imageRect.height() <= 0f) return
        val minWidth = min(minSize, imageRect.width())
        val minHeight = min(minSize, imageRect.height())
        cropRect.left = cropRect.left.coerceIn(imageRect.left, max(imageRect.left, imageRect.right - minWidth))
        cropRect.right = cropRect.right.coerceIn(min(imageRect.right, cropRect.left + minWidth), imageRect.right)
        cropRect.top = cropRect.top.coerceIn(imageRect.top, max(imageRect.top, imageRect.bottom - minHeight))
        cropRect.bottom = cropRect.bottom.coerceIn(min(imageRect.bottom, cropRect.top + minHeight), imageRect.bottom)
    }

    private fun drawHandle(canvas: Canvas, x: Float, y: Float) = canvas.drawCircle(x, y, dp(6f), handlePaint)
    private fun distance(x: Float, y: Float, tx: Float, ty: Float): Float = kotlin.math.hypot((x - tx).toDouble(), (y - ty).toDouble()).toFloat()
    private fun dp(value: Float) = value * resources.displayMetrics.density
}
