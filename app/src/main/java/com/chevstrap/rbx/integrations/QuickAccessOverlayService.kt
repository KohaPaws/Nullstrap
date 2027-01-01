package com.chevstrap.rbx.integrations

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.toColorInt
import com.chevstrap.rbx.SettingsActivity
import com.chevstrap.rbx.ui.components.FluentTheme

class QuickAccessOverlayService : Service() {
    private var windowManager: WindowManager? = null
    private var root: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var panel: LinearLayout? = null
    private var expanded = false

    override fun onCreate() {
        super.onCreate()
        attach()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (root == null) attach()
        return START_STICKY
    }

    override fun onBind(intent: Intent?) = null

    override fun onDestroy() {
        root?.let { runCatching { windowManager?.removeView(it) } }
        root = null
        panel = null
        super.onDestroy()
    }

    private fun attach() {
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return }
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        windowManager = wm
        val density = resources.displayMetrics.density
        val prefs = getSharedPreferences("quick_access_overlay", Context.MODE_PRIVATE)
        val bubble = TextView(this).apply {
            text = "N"
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = rounded(0xFF4F46E5.toInt(), 28f * density)
            elevation = 8f * density
        }
        val toolPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding((8 * density).toInt(), (8 * density).toInt(), (8 * density).toInt(), (8 * density).toInt())
            background = rounded(FluentTheme.SURFACE.toColorInt(), 18f * density)
        }
        addTool(toolPanel, getString(com.chevstrap.rbx.R.string.quick_access_open)) { launch(SettingsActivity::class.java) }
        addTool(toolPanel, getString(com.chevstrap.rbx.R.string.quick_access_session_tools)) { launch(com.chevstrap.rbx.ui.views.settings.pages.SessionToolsActivity::class.java) }
        addTool(toolPanel, getString(com.chevstrap.rbx.R.string.quick_access_macros)) { launch(com.chevstrap.rbx.ui.views.settings.pages.MacroManagerActivity::class.java) }
        addTool(toolPanel, getString(com.chevstrap.rbx.R.string.quick_access_stop_macro)) { MacroAccessibilityService.stop() }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            addView(bubble, LinearLayout.LayoutParams((52 * density).toInt(), (52 * density).toInt()))
            addView(toolPanel, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (6 * density).toInt()
            })
        }
        val layout = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt("x", (resources.displayMetrics.widthPixels - 68 * density).toInt())
            y = prefs.getInt("y", (resources.displayMetrics.heightPixels / 3))
        }
        var downRawX = 0f
        var downRawY = 0f
        var downX = 0
        var downY = 0
        var dragged = false
        bubble.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX; downRawY = event.rawY
                    downX = layout.x; downY = layout.y; dragged = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (kotlin.math.abs(dx) + kotlin.math.abs(dy) > (8 * density).toInt()) dragged = true
                    if (dragged) {
                        layout.x = (downX + dx).coerceAtLeast(0)
                        layout.y = (downY + dy).coerceAtLeast(0)
                        runCatching { wm.updateViewLayout(container, layout) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    prefs.edit().putInt("x", layout.x).putInt("y", layout.y).apply()
                    if (!dragged) {
                        expanded = !expanded
                        toolPanel.visibility = if (expanded) View.VISIBLE else View.GONE
                        runCatching { wm.updateViewLayout(container, layout) }
                    }
                    true
                }
                else -> true
            }
        }
        try {
            wm.addView(container, layout)
            root = container
            panel = toolPanel
            params = layout
        } catch (_: Exception) { stopSelf() }
    }

    private fun addTool(parent: LinearLayout, title: String, action: () -> Unit) {
        val density = resources.displayMetrics.density
        parent.addView(TextView(this).apply {
            text = title
            textSize = 13f
            setTextColor(FluentTheme.TEXT.toColorInt())
            gravity = Gravity.CENTER_VERTICAL
            setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
            background = rounded(FluentTheme.SURFACE_2.toColorInt(), 12f * density)
            setOnClickListener { action() }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = (4 * density).toInt()
        })
    }

    private fun launch(target: Class<*>) {
        runCatching { startActivity(Intent(this, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private fun rounded(color: Int, radius: Float) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius
        setStroke((resources.displayMetrics.density).toInt().coerceAtLeast(1), 0x55444444)
    }

    companion object {
        fun start(context: Context) {
            if (Settings.canDrawOverlays(context)) runCatching {
                context.applicationContext.startService(Intent(context, QuickAccessOverlayService::class.java))
            }
        }
        fun stop(context: Context) { runCatching { context.applicationContext.stopService(Intent(context, QuickAccessOverlayService::class.java)) } }
    }
}
