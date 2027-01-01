package com.chevstrap.rbx.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.core.graphics.toColorInt
import com.chevstrap.rbx.App
import com.chevstrap.rbx.R
import com.chevstrap.rbx.integrations.QuickAccessOverlayService
import com.chevstrap.rbx.ui.components.FluentTheme
import com.chevstrap.rbx.ui.views.settings.pages.LauncherSampleUi
import com.chevstrap.rbx.ui.views.settings.pages.ScreenshotCropView
import com.chevstrap.rbx.ui.views.settings.pages.ScreenshotGalleryActivity
import com.chevstrap.rbx.utility.ScreenshotStore
import java.util.concurrent.Executors

object ScreenshotCropOverlay {
    private const val DISPLAY_DURATION_MS = 12_000L
    private const val ANIMATION_MS = 220L
    private const val MARGIN_DP = 20
    private val handler = Handler(Looper.getMainLooper())
    private val cropExecutor = Executors.newSingleThreadExecutor()
    private var currentView: View? = null
    private var currentWindowManager: WindowManager? = null
    private var currentPreview: Bitmap? = null
    private var currentCropBitmap: Bitmap? = null
    private var cropSourceUri: Uri? = null
    private var previousQuickAccessVisibility: Int? = null
    private var cropFinishedCallback: (() -> Unit)? = null
    private var cropRequestId = 0
    private var dismissRunnable: Runnable? = null
    private var raiseRunnable: Runnable? = null

    private data class CropEditor(val root: View, val cropView: ScreenshotCropView)

    fun show(context: Context, uri: String, preview: Bitmap) {
        val appContext = context.applicationContext
        handler.post { showPrompt(appContext, uri, preview) }
    }

    fun openCrop(context: Context, uri: String, onFinished: (() -> Unit)? = null) {
        val appContext = context.applicationContext
        handler.post { startCropEditor(appContext, uri, onFinished) }
    }

    fun dismiss() { handler.post { dismissOverlay(true) } }

    private fun showPrompt(context: Context, uri: String, preview: Bitmap) {
        dismissOverlay(true)
        if (!Settings.canDrawOverlays(context)) {
            runCatching { preview.recycle() }
            toast(context, context.getString(R.string.screenshot_saved_crop_hint))
            return
        }
        currentPreview = preview
        val view = buildPrompt(context, uri, preview)
        if (!attachOverlay(context, view, DISPLAY_DURATION_MS, keepOnTop = true)) dismissOverlay(true)
    }

    private fun buildPrompt(context: Context, uri: String, preview: Bitmap): View {
        val root = card(context)
        val header = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val thumbnail = ImageView(context).apply {
            setImageBitmap(preview)
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = LauncherSampleUi.rounded(context, FluentTheme.SUBTLE_FILL, FluentTheme.OVERLAY_RADIUS, FluentTheme.BORDER_STRONG)
            clipToOutline = true
            contentDescription = context.getString(R.string.screenshot_overlay_title)
        }
        header.addView(thumbnail, LinearLayout.LayoutParams(dp(context, 68), dp(context, 68)).apply { marginEnd = dp(context, 12) })
        val text = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        text.addView(LauncherSampleUi.label(context, context.getString(R.string.screenshot_overlay_title), 14f, FluentTheme.TEXT, true))
        text.addView(LauncherSampleUi.label(context, context.getString(R.string.screenshot_overlay_body), 12f, FluentTheme.MUTED))
        header.addView(text, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(header)
        val actions = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END; setPadding(0, dp(context, 8), 0, 0) }
        actions.addView(LauncherSampleUi.smallButton(context, context.getString(R.string.screenshot_overlay_view)) {
            dismissOverlay(true)
            context.startActivity(Intent(context, ScreenshotGalleryActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.apply { minHeight = dp(context, 48); minWidth = dp(context, 76) })
        actions.addView(LauncherSampleUi.accentButton(context, context.getString(R.string.screenshot_overlay_crop), R.drawable.lucide_image) {
            startCropEditor(context, uri, null)
        }.apply { minHeight = dp(context, 48); minWidth = dp(context, 96) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(context, 48)).apply { marginStart = dp(context, 8) })
        root.addView(actions)
        return root
    }

    private fun startCropEditor(context: Context, rawUri: String, onFinished: (() -> Unit)?) {
        dismissOverlay(true)
        if (!Settings.canDrawOverlays(context)) {
            toast(context, context.getString(R.string.screenshot_saved_crop_hint))
            onFinished?.invoke()
            return
        }
        val uri = runCatching { Uri.parse(rawUri) }.getOrNull()
        if (uri == null) { toast(context, context.getString(R.string.screenshots_preview_failed)); onFinished?.invoke(); return }
        previousQuickAccessVisibility = QuickAccessOverlayService.hideForScreenshot()
        cropSourceUri = uri
        cropFinishedCallback = onFinished
        val request = ++cropRequestId
        val loading = buildLoadingCard(context)
        if (!attachOverlay(context, loading, timeoutMs = 0L, keepOnTop = false)) {
            dismissOverlay(true)
            toast(context, context.getString(R.string.screenshot_saved_crop_hint))
            return
        }
        cropExecutor.execute {
            val bitmap = loadCropBitmap(context, uri)
            handler.post {
                if (request != cropRequestId || currentView !== loading) { runCatching { bitmap?.recycle() }; return@post }
                if (bitmap == null) {
                    dismissOverlay(true)
                    toast(context, context.getString(R.string.screenshots_preview_failed))
                    return@post
                }
                showCropEditor(context, bitmap)
            }
        }
    }

    private fun showCropEditor(context: Context, bitmap: Bitmap) {
        val editor = buildCropEditor(context, bitmap)
        currentCropBitmap = bitmap
        val old = currentView
        currentView = null
        old?.let { view -> currentWindowManager?.let { manager -> runCatching { manager.removeView(view) } } }
        if (!attachOverlay(context, editor.root, timeoutMs = 0L, keepOnTop = false)) {
            dismissOverlay(true)
            toast(context, context.getString(R.string.screenshots_crop_failed))
            return
        }
    }

    private fun buildLoadingCard(context: Context): View = card(context).apply {
        addView(LauncherSampleUi.label(context, context.getString(R.string.screenshots_crop_title), 16f, FluentTheme.TEXT, true))
        addView(LauncherSampleUi.label(context, context.getString(R.string.screenshots_loading), 13f, FluentTheme.MUTED))
    }

    private fun buildCropEditor(context: Context, bitmap: Bitmap): CropEditor {
        val root = card(context)
        val header = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(LauncherSampleUi.label(context, context.getString(R.string.screenshots_crop_title), 16f, FluentTheme.TEXT, true),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(LauncherSampleUi.smallButton(context, context.getString(R.string.screenshots_close)) { dismissOverlay(true) })
        root.addView(header)
        root.addView(LauncherSampleUi.label(context, context.getString(R.string.screenshots_crop_hint), 11f, FluentTheme.MUTED))
        val cropView = ScreenshotCropView(context).apply {
            setBitmap(bitmap)
            setBackgroundColor(0xFF111111.toInt())
        }
        val height = minOf(dp(context, 360), (context.resources.displayMetrics.heightPixels * 0.45f).toInt()).coerceAtLeast(dp(context, 180))
        root.addView(cropView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height).apply { topMargin = dp(context, 8); bottomMargin = dp(context, 8) })
        root.addView(LauncherSampleUi.accentButton(context, context.getString(R.string.screenshots_crop_save), R.drawable.lucide_image) {
            saveCrop(context, cropView)
        }.apply { minHeight = dp(context, 48); minWidth = dp(context, 148) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 48)))
        return CropEditor(root, cropView)
    }

    private fun saveCrop(context: Context, cropView: ScreenshotCropView) {
        val cropped = cropView.croppedBitmap()
        if (cropped == null) { toast(context, context.getString(R.string.screenshots_crop_failed)); return }
        val original = cropSourceUri
        cropExecutor.execute {
            val newUri = runCatching { ScreenshotStore.saveBitmap(context, cropped, cropped = true) }.getOrNull()
            val originalDeleted = if (newUri != null && original != null) runCatching { ScreenshotStore.delete(context, original) }.getOrDefault(false) else false
            runCatching { cropped.recycle() }
            handler.post {
                if (newUri == null) {
                    toast(context, context.getString(R.string.screenshots_crop_failed))
                    return@post
                }
                if (!originalDeleted) toast(context, context.getString(R.string.screenshots_original_delete_failed))
                else toast(context, context.getString(R.string.screenshots_crop_saved))
                dismissOverlay(true)
            }
        }
    }

    private fun loadCropBitmap(context: Context, uri: Uri): Bitmap? = runCatching {
        val bytes = ScreenshotStore.open(context, uri)?.use { it.readBytes() } ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        val maxDimension = maxOf(bounds.outWidth, bounds.outHeight)
        while (maxDimension / sample > 2400) sample *= 2
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 })
    }.getOrNull()

    private fun attachOverlay(context: Context, view: View, timeoutMs: Long, keepOnTop: Boolean): Boolean {
        val manager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return false
        val margin = dp(context, MARGIN_DP)
        val maxWidth = context.resources.getDimensionPixelSize(R.dimen.overlay_max_width)
        val width = minOf(maxWidth, context.resources.displayMetrics.widthPixels - margin * 2).coerceAtLeast(dp(context, 250))
        val params = WindowManager.LayoutParams(width, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT).apply {
            gravity = if (timeoutMs > 0L) Gravity.BOTTOM or Gravity.END else Gravity.CENTER
            x = if (timeoutMs > 0L) margin else 0
            y = if (timeoutMs > 0L) margin else 0
        }
        return try {
            manager.addView(view, params)
            currentView = view
            currentWindowManager = manager
            if (timeoutMs > 0L) {
                dismissRunnable = Runnable { dismissOverlay(false) }.also { handler.postDelayed(it, timeoutMs) }
            }
            if (keepOnTop) {
                val raise = object : Runnable {
                    override fun run() {
                        if (currentView !== view) return
                        runCatching { view.bringToFront(); manager.updateViewLayout(view, params) }
                        handler.postDelayed(this, 2_000L)
                    }
                }
                raiseRunnable = raise
                handler.postDelayed(raise, 2_000L)
            }
            view.post {
                view.translationY = dp(context, 18).toFloat()
                view.alpha = 0f
                view.animate().translationY(0f).alpha(1f).setDuration(ANIMATION_MS).setInterpolator(DecelerateInterpolator()).start()
            }
            true
        } catch (e: Exception) {
            App.logger.writeLine("ScreenshotCropOverlay", "Could not attach crop overlay: ${e.message}")
            false
        }
    }

    private fun card(context: Context) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(context, 14), dp(context, 12), dp(context, 14), dp(context, 12))
        background = LauncherSampleUi.rounded(context, FluentTheme.SURFACE, FluentTheme.OVERLAY_RADIUS, FluentTheme.BORDER_STRONG)
        elevation = dp(context, 12).toFloat()
    }

    private fun dismissOverlay(immediate: Boolean) {
        dismissRunnable?.let(handler::removeCallbacks)
        dismissRunnable = null
        raiseRunnable?.let(handler::removeCallbacks)
        raiseRunnable = null
        cropRequestId++
        val view = currentView
        currentView = null
        val manager = currentWindowManager
        currentWindowManager = null
        runCatching { currentPreview?.recycle() }
        currentPreview = null
        runCatching { currentCropBitmap?.recycle() }
        currentCropBitmap = null
        cropSourceUri = null
        QuickAccessOverlayService.restoreAfterScreenshot(previousQuickAccessVisibility)
        previousQuickAccessVisibility = null
        val finished = cropFinishedCallback
        cropFinishedCallback = null
        if (view == null || manager == null) { finished?.invoke(); return }
        if (immediate) {
            runCatching { manager.removeView(view) }
            finished?.invoke()
        } else {
            view.animate().translationY(dp(view.context, 18).toFloat()).alpha(0f).setDuration(ANIMATION_MS)
                .setInterpolator(AccelerateInterpolator()).withEndAction { runCatching { manager.removeView(view) }; finished?.invoke() }.start()
        }
    }

    private fun toast(context: Context, message: String) {
        android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
    }

    private fun dp(context: Context, value: Int) = (value * context.resources.displayMetrics.density).toInt()
}
