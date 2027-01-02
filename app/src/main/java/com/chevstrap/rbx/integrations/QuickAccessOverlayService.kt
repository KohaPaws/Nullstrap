package com.chevstrap.rbx.integrations

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.core.graphics.toColorInt
import com.chevstrap.rbx.App
import com.chevstrap.rbx.SettingsActivity
import com.chevstrap.rbx.ui.components.FluentTheme
import com.chevstrap.rbx.ui.views.settings.pages.LauncherSampleUi

class QuickAccessOverlayService : Service() {
    private var windowManager: WindowManager? = null
    private var root: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var panel: LinearLayout? = null
    private var sessionPanel: View? = null
    private var sessionLabel: TextView? = null
    private var stopwatchLabel: TextView? = null
    private var hudSwitch: LauncherSampleUi.SwitchHolder? = null
    private var stopwatchStart = 0L
    private var stopwatchElapsed = 0L
    private var stopwatchRunning = false
    private var expanded = false
    private val handler = Handler(Looper.getMainLooper())
    private val sessionRefresh = object : Runnable {
        override fun run() {
            sessionLabel?.text = if (SessionToolsStore.isSessionActive(this@QuickAccessOverlayService)) {
                val elapsed = (System.currentTimeMillis() - SessionToolsStore.sessionStartedAt(this@QuickAccessOverlayService)).coerceAtLeast(0L)
                getString(com.chevstrap.rbx.R.string.session_current, formatDuration(elapsed))
            } else getString(com.chevstrap.rbx.R.string.session_not_active)
            val elapsed = stopwatchElapsed + if (stopwatchRunning) SystemClock.elapsedRealtime() - stopwatchStart else 0L
            stopwatchLabel?.text = getString(com.chevstrap.rbx.R.string.session_stopwatch, formatDuration(elapsed))
            if (sessionPanel?.visibility == View.VISIBLE) handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        attach()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (root == null) attach()
        // Do not let Android recreate the floating window after the service is killed.
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?) = null

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        root?.let { runCatching { windowManager?.removeView(it) } }
        root = null
        panel = null
        sessionPanel = null
        if (instance === this) instance = null
        super.onDestroy()
    }

    private fun attach() {
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return }
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        windowManager = wm
        val density = resources.displayMetrics.density
        val prefs = getSharedPreferences("quick_access_overlay", Context.MODE_PRIVATE)
        val bubble = ImageView(this).apply {
            setImageResource(com.chevstrap.rbx.R.mipmap.ic_launcher)
            scaleType = ImageView.ScaleType.CENTER_CROP
            setPadding((5 * density).toInt(), (5 * density).toInt(), (5 * density).toInt(), (5 * density).toInt())
            background = GradientDrawable().apply {
                setColor(android.graphics.Color.BLACK)
                cornerRadius = 28f * density
                setStroke((2 * density).toInt().coerceAtLeast(1), android.graphics.Color.BLACK)
            }
            clipToOutline = true
            elevation = 8f * density
        }
        val toolPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding((8 * density).toInt(), (8 * density).toInt(), (8 * density).toInt(), (8 * density).toInt())
            background = rounded(FluentTheme.SURFACE.toColorInt(), 18f * density)
        }
        addTool(toolPanel, getString(com.chevstrap.rbx.R.string.quick_access_open)) { launch(SettingsActivity::class.java) }
        addTool(toolPanel, getString(com.chevstrap.rbx.R.string.quick_access_session_tools)) { showSessionPopup() }
        val tools = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding((10 * density).toInt(), (8 * density).toInt(), (10 * density).toInt(), (8 * density).toInt())
            background = rounded(FluentTheme.SURFACE.toColorInt(), 18f * density)
        }
        addTool(tools, getString(com.chevstrap.rbx.R.string.session_back_to_shortcuts)) { showShortcutPanel() }
        sessionLabel = TextView(this).apply { setTextColor(FluentTheme.TEXT.toColorInt()); textSize = 12f; setPadding((8 * density).toInt(), (4 * density).toInt(), (8 * density).toInt(), (4 * density).toInt()) }
        stopwatchLabel = TextView(this).apply { setTextColor(FluentTheme.TEXT.toColorInt()); textSize = 12f; setPadding((8 * density).toInt(), (4 * density).toInt(), (8 * density).toInt(), (4 * density).toInt()) }
        tools.addView(sessionLabel)
        tools.addView(stopwatchLabel)
        val fpsSwitch = LauncherSampleUi.switch(this, App.config.data.fpsOverlayEnabled) { enabled ->
            App.config.data.fpsOverlayEnabled = enabled
            App.saveConfigIfChanged()
            if (enabled) FpsMonitor.start() else FpsMonitor.stop()
        }
        hudSwitch = fpsSwitch
        tools.addView(LauncherSampleUi.row(this,
            getString(com.chevstrap.rbx.R.string.menu_integrations_fps_overlay_title),
            getString(com.chevstrap.rbx.R.string.menu_integrations_fps_overlay_description),
            com.chevstrap.rbx.R.drawable.lucide_activity,
            fpsSwitch.view,
            { fpsSwitch.setChecked(!fpsSwitch.isChecked) }
        ))
        addTool(tools, getString(com.chevstrap.rbx.R.string.session_start_stop)) { toggleStopwatch() }
        addTool(tools, getString(com.chevstrap.rbx.R.string.session_capture_screenshot)) { ScreenshotCaptureService.captureScreenshot(this) }
        addTool(tools, getString(com.chevstrap.rbx.R.string.quick_access_disable)) {
            App.config.data.quickAccessEnabled = false
            App.saveConfigIfChanged()
            QuickAccessOverlayService.stop(this)
        }
        val toolsScroller = android.widget.ScrollView(this).apply {
            visibility = View.GONE
            isFillViewport = false
            addView(tools)
        }
        tools.visibility = View.VISIBLE
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            addView(bubble, LinearLayout.LayoutParams((52 * density).toInt(), (52 * density).toInt()))
            addView(toolPanel, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (6 * density).toInt()
            })
            addView(toolsScroller, LinearLayout.LayoutParams((250 * density).toInt(), minOf((250 * density).toInt(), resources.displayMetrics.heightPixels / 2)).apply {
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
                        if (!expanded) {
                            toolPanel.visibility = View.GONE
                            toolsScroller.visibility = View.GONE
                            handler.removeCallbacks(sessionRefresh)
                        } else toolPanel.visibility = View.VISIBLE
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
            sessionPanel = toolsScroller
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

    private fun showSessionPopup() {
        panel?.visibility = View.GONE
        sessionPanel?.visibility = View.VISIBLE
        hudSwitch?.setChecked(App.config.data.fpsOverlayEnabled, notify = false)
        sessionRefresh.run()
        params?.let { layout -> root?.let { view -> runCatching { windowManager?.updateViewLayout(view, layout) } } }
    }

    private fun showShortcutPanel() {
        sessionPanel?.visibility = View.GONE
        panel?.visibility = View.VISIBLE
        handler.removeCallbacks(sessionRefresh)
        params?.let { layout -> root?.let { view -> runCatching { windowManager?.updateViewLayout(view, layout) } } }
    }

    private fun toggleStopwatch() {
        if (stopwatchRunning) {
            stopwatchElapsed += SystemClock.elapsedRealtime() - stopwatchStart
            stopwatchRunning = false
        } else {
            stopwatchStart = SystemClock.elapsedRealtime()
            stopwatchRunning = true
        }
        sessionRefresh.run()
    }

    private fun formatDuration(milliseconds: Long): String {
        val seconds = milliseconds.coerceAtLeast(0L) / 1000L
        val hours = seconds / 3600L
        val minutes = (seconds / 60L) % 60L
        val remaining = seconds % 60L
        return if (hours > 0L) String.format("%d:%02d:%02d", hours, minutes, remaining)
        else String.format("%d:%02d", seconds / 60L, remaining)
    }

    private fun rounded(color: Int, radius: Float) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius
        setStroke((resources.displayMetrics.density).toInt().coerceAtLeast(1), 0x55444444)
    }

    companion object {
        @Volatile private var instance: QuickAccessOverlayService? = null

        fun hideForScreenshot(): Int? {
            val service = instance ?: return null
            val view = service.root ?: return null
            val previousVisibility = view.visibility
            view.visibility = View.INVISIBLE
            return previousVisibility
        }

        fun restoreAfterScreenshot(previousVisibility: Int?) {
            if (previousVisibility == null) return
            instance?.root?.visibility = previousVisibility
        }

        fun start(context: Context) {
            if (Settings.canDrawOverlays(context)) runCatching {
                context.applicationContext.startService(Intent(context, QuickAccessOverlayService::class.java))
            }
        }
        fun stop(context: Context) { runCatching { context.applicationContext.stopService(Intent(context, QuickAccessOverlayService::class.java)) } }
    }
}
