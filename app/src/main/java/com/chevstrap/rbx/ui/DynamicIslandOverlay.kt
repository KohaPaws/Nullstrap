package com.chevstrap.rbx.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.toColorInt
import com.chevstrap.rbx.App
import com.chevstrap.rbx.R
import com.chevstrap.rbx.integrations.DynamicIslandInfo
import com.chevstrap.rbx.ui.components.FluentTheme
import com.chevstrap.rbx.ui.views.settings.pages.LauncherSampleUi

object DynamicIslandOverlay {

    private const val DEFAULT_OFFSET_DP = 24
    private const val ART_SIZE_PX = 128

    private val mainHandler = Handler(Looper.getMainLooper())

    private var currentView: View? = null

    fun show(
        context: Context,
        info: DynamicIslandInfo
    ) {
        val app = context.applicationContext

        mainHandler.post {
            showOnMain(app, info)
        }
    }

    fun dismiss() {
        mainHandler.post {
            dismissOnMain()
        }
    }

    private fun showOnMain(
        context: Context,
        info: DynamicIslandInfo
    ) {
        if (!Settings.canDrawOverlays(context)) {
            dismissOnMain()
            return
        }

        val windowManager = getWindowManager(context) ?: return
        val existingView = currentView

        if (existingView != null) {
            applyAppearance(existingView, context)
            runCatching {
                windowManager.updateViewLayout(
                    existingView,
                    buildParams(context)
                )
            }
            updateViews(existingView, info)
            return
        }

        val view =
            LayoutInflater.from(context).inflate(
                R.layout.dynamic_island_overlay,
                null
            ) ?: return

        applyAppearance(view, context)
        updateViews(view, info)

        try {
            windowManager.addView(view, buildParams(context))
            currentView = view
        } catch (e: Exception) {
            App.logger.writeLine(
                "DynamicIslandOverlay::show",
                "Failed to add overlay: ${e.message}"
            )
        }
    }

    private fun buildParams(context: Context): WindowManager.LayoutParams {
        val position = configPosition()
        val offset = configOffset()
        val bottom = position.startsWith("bottom")

        val gravity =
            when (position) {
                "top_left" -> Gravity.TOP or Gravity.START
                "top_right" -> Gravity.TOP or Gravity.END
                "bottom_left" -> Gravity.BOTTOM or Gravity.START
                "bottom_center" -> Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                "bottom_right" -> Gravity.BOTTOM or Gravity.END
                else -> Gravity.TOP or Gravity.CENTER_HORIZONTAL
            }

        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            this.gravity = gravity
            this.y = if (bottom) -dpToPx(context, offset) else dpToPx(context, offset)
        }
    }

    private fun applyAppearance(
        view: View,
        context: Context
    ) {
        val scale = configScale()
        val root = view.findViewById<LinearLayout>(R.id.dynamic_island_root)

        root.minimumWidth = dpToPx(context, (260 * scale).toInt())

        val padding = dpToPx(context, (10 * scale).toInt())
        root.setPadding(padding, padding, padding, padding)

        val artwork = view.findViewById<ImageView>(R.id.dynamic_island_art)
        artwork.layoutParams.width = dpToPx(context, (48 * scale).toInt())
        artwork.layoutParams.height = dpToPx(context, (48 * scale).toInt())

        setScaledTextSize(
            view,
            R.id.dynamic_island_title,
            14f,
            scale,
            context
        )
        setScaledTextSize(
            view,
            R.id.dynamic_island_time,
            12f,
            scale,
            context
        )
        setScaledTextSize(
            view,
            R.id.dynamic_island_artist,
            12f,
            scale,
            context
        )
        setScaledTextSize(
            view,
            R.id.dynamic_island_app,
            11f,
            scale,
            context
        )

        val opacity = configOpacity()
        val alpha = (opacity * 255f / 100f).toInt().coerceIn(0, 255)
        val radius = dpToPx(context, configCornerRadius()).toFloat()

        root.background =
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(ColorUtils.setAlphaComponent(FluentTheme.SURFACE.toColorInt(), alpha))
                setStroke(dpToPx(context, 1), ColorUtils.setAlphaComponent(FluentTheme.BORDER_STRONG.toColorInt(), alpha))
                cornerRadius = radius
            }

        artwork.background = GradientDrawable().apply {
            setColor(FluentTheme.SUBTLE_FILL.toColorInt())
            cornerRadius = (radius - padding).coerceIn(dpToPx(context, 4).toFloat(), dpToPx(context, 12).toFloat())
        }
        artwork.clipToOutline = true

        view.findViewById<TextView>(R.id.dynamic_island_title).setTextColor(FluentTheme.TEXT.toColorInt())
        view.findViewById<TextView>(R.id.dynamic_island_artist).setTextColor(FluentTheme.MUTED.toColorInt())
        view.findViewById<TextView>(R.id.dynamic_island_time).setTextColor(FluentTheme.ACCENT.toColorInt())
        view.findViewById<TextView>(R.id.dynamic_island_app).setTextColor(FluentTheme.SUBTLE.toColorInt())
        view.findViewById<TextView>(R.id.dynamic_island_title).typeface = LauncherSampleUi.SEMIBOLD

        view.requestLayout()
    }

    private fun setScaledTextSize(
        view: View,
        id: Int,
        baseSp: Float,
        scale: Float,
        context: Context
    ) {
        view.findViewById<TextView>(id).setTextSize(
            TypedValue.COMPLEX_UNIT_PX,
            spToPx(context, (baseSp * scale).toInt()).toFloat()
        )
    }

    private fun updateViews(
        view: View,
        info: DynamicIslandInfo
    ) {
        view.findViewById<TextView>(
            R.id.dynamic_island_title
        ).text = info.title

        view.findViewById<TextView>(
            R.id.dynamic_island_time
        ).text = info.time

        view.findViewById<TextView>(
            R.id.dynamic_island_artist
        ).text = info.artist

        view.findViewById<TextView>(
            R.id.dynamic_island_app
        ).text = info.app

        val artwork =
            view.findViewById<ImageView>(
                R.id.dynamic_island_art
            )

        val bitmap = info.artwork
        if (bitmap != null) {
            artwork.setImageBitmap(
                scaleBitmap(bitmap, configScale())
            )
        } else {
            artwork.setImageResource(
                R.drawable.chevstrap_icon
            )
        }
    }

    private fun dismissOnMain() {
        val view = currentView ?: return
        val windowManager =
            getWindowManager(view.context) ?: return

        currentView = null

        try {
            windowManager.removeView(view)
        } catch (_: Exception) {
        }
    }

    private fun getWindowManager(
        context: Context
    ): WindowManager? =
        context.getSystemService(
            Context.WINDOW_SERVICE
        ) as? WindowManager

    private fun configPosition(): String =
        runCatching {
            App.config.data.dynamicIslandPosition
        }.getOrDefault("top_center")

    private fun configScale(): Float =
        runCatching {
            (App.config.data.dynamicIslandScale / 100f).coerceIn(0.5f, 2f)
        }.getOrDefault(1f)

    private fun configOpacity(): Int =
        runCatching {
            App.config.data.dynamicIslandOpacity.coerceIn(10, 100)
        }.getOrDefault(90)

    private fun configCornerRadius(): Int =
        runCatching {
            App.config.data.dynamicIslandCornerRadius.coerceIn(0, 48)
        }.getOrDefault(24)

    private fun configOffset(): Int =
        runCatching {
            App.config.data.dynamicIslandOffsetDp.coerceIn(0, 200)
        }.getOrDefault(DEFAULT_OFFSET_DP)

    private fun scaleBitmap(
        bitmap: Bitmap,
        scale: Float
    ): Bitmap {
        val maxPx = ART_SIZE_PX * scale
        val ratio =
            minOf(
                maxPx / bitmap.width,
                maxPx / bitmap.height,
                1f
            )

        if (ratio >= 1f) return bitmap

        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * ratio)
                .toInt()
                .coerceAtLeast(1),
            (bitmap.height * ratio)
                .toInt()
                .coerceAtLeast(1),
            true
        )
    }

    private fun dpToPx(
        context: Context,
        dp: Int
    ): Int =
        (dp * context.resources.displayMetrics.density).toInt()

    private fun spToPx(
        context: Context,
        sp: Int
    ): Int =
        (sp * context.resources.displayMetrics.scaledDensity).toInt()
}
