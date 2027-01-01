package com.chevstrap.rbx.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.toColorInt
import com.chevstrap.rbx.App
import com.chevstrap.rbx.R
import com.chevstrap.rbx.enums.OverlayPosition
import com.chevstrap.rbx.ui.components.FluentTheme
import com.chevstrap.rbx.ui.views.settings.pages.LauncherSampleUi
import com.chevstrap.rbx.utility.PerformanceHudRules

object FpsOverlay {

    private const val MARGIN_DP = 16

    private val mainHandler = Handler(Looper.getMainLooper())

    private var currentView: LinearLayout? = null
    private var currentValue: TextView? = null
    private var currentDetails: TextView? = null
    private var currentIcon: ImageView? = null
    private var currentParams: WindowManager.LayoutParams? = null
    private var currentGravity: Int? = null

    fun show(context: Context, fps: String?, details: String?, position: String) {
        val appContext = context.applicationContext
        mainHandler.post { showOnMain(appContext, fps, details, position) }
    }

    fun dismiss() {
        mainHandler.post { dismissOnMain() }
    }

    private fun showOnMain(context: Context, fps: String?, details: String?, position: String) {
        if (!Settings.canDrawOverlays(context)) {
            dismissOnMain()
            return
        }

        val windowManager = getWindowManager(context) ?: return
        val windowGravity = gravityFor(position)
        val margin = dpToPx(context, MARGIN_DP)
        val existingView = currentView
        val existingParams = currentParams

        if (existingView != null && existingParams != null) {
            render(fps, details)
            if (currentGravity != windowGravity) {
                existingParams.gravity = windowGravity
                existingParams.x = margin
                existingParams.y = margin
                currentGravity = windowGravity
                try {
                    windowManager.updateViewLayout(existingView, existingParams)
                } catch (e: Exception) {
                    App.logger.writeLine("FpsOverlay::show", "Failed to move overlay: ${e.message}")
                }
            }
            return
        }

        val view = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpToPx(context, 10), dpToPx(context, 6), dpToPx(context, 12), dpToPx(context, 6))
            background = LauncherSampleUi.rounded(context, ColorUtils.setAlphaComponent(FluentTheme.SURFACE.toColorInt(), 0xE6).toHexColor(), FluentTheme.OVERLAY_RADIUS, FluentTheme.BORDER_STRONG)
            elevation = dpToPx(context, 8).toFloat()
        }
        val icon = ImageView(context).apply { setImageResource(R.drawable.lucide_gauge) }
        view.addView(icon, LinearLayout.LayoutParams(dpToPx(context, 14), dpToPx(context, 14)).apply { marginEnd = dpToPx(context, 6) })
        val value = LauncherSampleUi.label(context, "", 13f, FluentTheme.TEXT, true).apply {
            fontFeatureSettings = "tnum"
            minWidth = dpToPx(context, 22)
            gravity = Gravity.END
        }
        view.addView(value)
        view.addView(LauncherSampleUi.label(context, "FPS", 11f, FluentTheme.SUBTLE, true).apply { setPadding(dpToPx(context, 4), 0, 0, 0) })
        val detailView = LauncherSampleUi.label(context, "", 11f, FluentTheme.SUBTLE).apply {
            setPadding(dpToPx(context, 8), 0, 0, 0)
            isSingleLine = true
        }
        view.addView(detailView)

        currentView = view
        currentValue = value
        currentDetails = detailView
        currentIcon = icon
        render(fps, details)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = windowGravity
            x = margin
            y = margin
        }

        try {
            windowManager.addView(view, params)
        } catch (e: Exception) {
            App.logger.writeLine("FpsOverlay::show", "Failed to add overlay view: ${e.message}")
            currentView = null
            currentValue = null
            currentDetails = null
            currentIcon = null
            return
        }

        currentParams = params
        currentGravity = windowGravity
    }

    private fun render(fpsText: String?, details: String?) {
        val fps = PerformanceHudRules.parseFps(fpsText)
        val color = when {
            fps == null -> FluentTheme.SUBTLE
            fps >= 55 -> FluentTheme.SUCCESS
            fps >= 30 -> FluentTheme.WARNING
            else -> FluentTheme.DANGER
        }
        currentValue?.text = PerformanceHudRules.formatFps(fpsText) ?: "--"
        currentValue?.setTextColor(if (fps == null) FluentTheme.SUBTLE.toColorInt() else FluentTheme.TEXT.toColorInt())
        currentIcon?.imageTintList = ColorStateList.valueOf(color.toColorInt())
        currentDetails?.text = details.orEmpty()
        currentDetails?.visibility = if (details.isNullOrBlank()) android.view.View.GONE else android.view.View.VISIBLE
    }

    private fun dismissOnMain() {
        val view = currentView ?: return
        val windowManager = getWindowManager(view.context) ?: return
        currentView = null
        currentValue = null
        currentDetails = null
        currentIcon = null
        currentParams = null
        currentGravity = null
        try {
            windowManager.removeView(view)
        } catch (_: Exception) {
        }
    }

    private fun gravityFor(position: String): Int {
        val normalized = when (position) {
            "top_left", OverlayPosition.TopLeft.name -> OverlayPosition.TopLeft
            "top_right", OverlayPosition.TopRight.name -> OverlayPosition.TopRight
            "bottom_left", OverlayPosition.BottomLeft.name -> OverlayPosition.BottomLeft
            "bottom_right", OverlayPosition.BottomRight.name -> OverlayPosition.BottomRight
            else -> OverlayPosition.BottomRight
        }
        return when (normalized) {
            OverlayPosition.TopLeft -> Gravity.TOP or Gravity.START
            OverlayPosition.TopRight -> Gravity.TOP or Gravity.END
            OverlayPosition.BottomLeft -> Gravity.BOTTOM or Gravity.START
            OverlayPosition.BottomRight -> Gravity.BOTTOM or Gravity.END
        }
    }

    private fun Int.toHexColor(): String = String.format("#%08X", this)

    private fun getWindowManager(context: Context): WindowManager? = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

    private fun dpToPx(context: Context, dp: Int): Int = (dp * context.resources.displayMetrics.density).toInt()
}
