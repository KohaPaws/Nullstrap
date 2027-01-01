package com.chevstrap.rbx.ui

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.core.graphics.toColorInt
import com.chevstrap.rbx.App
import com.chevstrap.rbx.R
import com.chevstrap.rbx.ui.components.FluentTheme
import com.chevstrap.rbx.ui.views.settings.pages.LauncherSampleUi
import com.chevstrap.rbx.ui.views.settings.pages.ScreenshotCropActivity
import com.chevstrap.rbx.ui.views.settings.pages.ScreenshotGalleryActivity
import android.graphics.Bitmap

object ScreenshotCropOverlay {
    private const val DISPLAY_DURATION_MS = 12_000L
    private const val ANIMATION_MS = 250L
    private const val MARGIN_DP = 20
    private val handler = Handler(Looper.getMainLooper())
    private var currentView: View? = null
    private var currentPreview: Bitmap? = null
    private var dismissRunnable: Runnable? = null
    private var raiseRunnable: Runnable? = null

    fun show(context: Context, uri: String, preview: Bitmap) {
        val appContext = context.applicationContext
        handler.post { showOnMain(appContext, uri, preview) }
    }

    fun dismiss() {
        handler.post { dismissOnMain(true) }
    }

    private fun showOnMain(context: Context, uri: String, preview: Bitmap) {
        dismissOnMain(true)
        if (!Settings.canDrawOverlays(context)) {
            runCatching { preview.recycle() }
            android.widget.Toast.makeText(context, context.getString(R.string.screenshot_saved_crop_hint), android.widget.Toast.LENGTH_LONG).show()
            return
        }
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: run {
            runCatching { preview.recycle() }
            return
        }
        val view = buildView(context, uri, preview)
        val margin = dp(context, MARGIN_DP)
        val params = WindowManager.LayoutParams(
            context.resources.getDimensionPixelSize(R.dimen.overlay_max_width),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.BOTTOM or Gravity.END; x = margin; y = margin }
        try { windowManager.addView(view, params) } catch (e: Exception) {
            App.logger.writeLine("ScreenshotCropOverlay", "Could not attach crop prompt: ${e.message}")
            runCatching { preview.recycle() }
            return
        }
        currentView = view
        currentPreview = preview
        val dismiss = Runnable { dismissOnMain(false) }
        dismissRunnable = dismiss
        handler.postDelayed(dismiss, DISPLAY_DURATION_MS)
        val raise = object : Runnable {
            override fun run() {
                if (currentView !== view) return
                runCatching { view.bringToFront(); windowManager.updateViewLayout(view, params) }
                handler.postDelayed(this, 2_000L)
            }
        }
        raiseRunnable = raise
        handler.postDelayed(raise, 2_000L)
        view.post {
            view.translationX = (view.width + margin).toFloat()
            view.alpha = 0f
            view.animate().translationX(0f).alpha(1f).setDuration(ANIMATION_MS).setInterpolator(DecelerateInterpolator()).start()
        }
    }

    private fun buildView(context: Context, uri: String, preview: Bitmap): View {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 14), dp(context, 12), dp(context, 14), dp(context, 12))
            background = LauncherSampleUi.rounded(context, FluentTheme.SURFACE, FluentTheme.OVERLAY_RADIUS, FluentTheme.BORDER_STRONG)
            elevation = dp(context, 12).toFloat()
        }
        val header = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val thumbnail = ImageView(context).apply {
            setImageBitmap(preview)
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = LauncherSampleUi.rounded(context, FluentTheme.SUBTLE_FILL, FluentTheme.OVERLAY_RADIUS, FluentTheme.BORDER_STRONG)
            clipToOutline = true
            contentDescription = context.getString(R.string.screenshot_overlay_title)
        }
        header.addView(thumbnail, LinearLayout.LayoutParams(dp(context, 64), dp(context, 64)).apply { marginEnd = dp(context, 12) })
        val text = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        text.addView(LauncherSampleUi.label(context, context.getString(R.string.screenshot_overlay_title), 14f, FluentTheme.TEXT, true))
        text.addView(LauncherSampleUi.label(context, context.getString(R.string.screenshot_overlay_body), 12f, FluentTheme.MUTED))
        header.addView(text, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(header)
        val actions = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END; setPadding(0, dp(context, 8), 0, 0) }
        actions.addView(LauncherSampleUi.smallButton(context, context.getString(R.string.screenshot_overlay_view)) {
            dismissOnMain(true)
            context.startActivity(Intent(context, ScreenshotGalleryActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.apply { minHeight = dp(context, 48); minWidth = dp(context, 76) })
        actions.addView(LauncherSampleUi.accentButton(context, context.getString(R.string.screenshot_overlay_crop), R.drawable.lucide_image) {
            dismissOnMain(true)
            context.startActivity(Intent(context, ScreenshotCropActivity::class.java)
                .putExtra(ScreenshotCropActivity.EXTRA_SCREENSHOT_URI, uri)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.apply { minHeight = dp(context, 48); minWidth = dp(context, 92) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(context, 48)).apply { marginStart = dp(context, 8) })
        root.addView(actions)
        return root
    }

    private fun dismissOnMain(immediate: Boolean) {
        dismissRunnable?.let(handler::removeCallbacks)
        dismissRunnable = null
        raiseRunnable?.let(handler::removeCallbacks)
        raiseRunnable = null
        val view = currentView ?: return
        currentView = null
        val preview = currentPreview
        currentPreview = null
        val manager = view.context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        if (immediate) { remove(manager, view); runCatching { preview?.recycle() }; return }
        view.animate().translationX((view.width + dp(view.context, MARGIN_DP)).toFloat()).alpha(0f).setDuration(ANIMATION_MS)
            .setInterpolator(AccelerateInterpolator()).withEndAction { remove(manager, view); runCatching { preview?.recycle() } }.start()
    }

    private fun remove(manager: WindowManager, view: View) {
        runCatching { manager.removeView(view) }
    }

    private fun dp(context: Context, value: Int) = (value * context.resources.displayMetrics.density).toInt()
}
