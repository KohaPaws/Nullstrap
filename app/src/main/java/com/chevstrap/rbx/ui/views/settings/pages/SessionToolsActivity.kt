package com.chevstrap.rbx.ui.views.settings.pages

import android.content.Context
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.toColorInt
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.chevstrap.rbx.App
import com.chevstrap.rbx.integrations.ScreenshotCaptureService
import com.chevstrap.rbx.integrations.SessionToolsStore
import com.chevstrap.rbx.ui.components.FluentTheme
import com.chevstrap.rbx.ui.views.customDialogs.FluentDialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import com.chevstrap.rbx.utility.SessionCountdownWorker
import com.chevstrap.rbx.utility.SessionReminderWorker
import java.util.concurrent.TimeUnit

class SessionToolsActivity : AppCompatActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private var stopwatchStart = 0L
    private var stopwatchElapsed = 0L
    private var stopwatchRunning = false
    private var sessionLabel: TextView? = null
    private var stopwatchLabel: TextView? = null
    private var noteInput: EditText? = null

    private val refresh = object : Runnable {
        override fun run() {
            val elapsed = if (SessionToolsStore.isSessionActive(this@SessionToolsActivity)) {
                (System.currentTimeMillis() - SessionToolsStore.sessionStartedAt(this@SessionToolsActivity)).coerceAtLeast(0L)
            } else null
            sessionLabel?.text = if (elapsed == null) getString(com.chevstrap.rbx.R.string.session_not_active)
                else getString(com.chevstrap.rbx.R.string.session_current, format(elapsed))
            stopwatchLabel?.text = getString(com.chevstrap.rbx.R.string.session_stopwatch,
                format((if (stopwatchRunning) SystemClock.elapsedRealtime() - stopwatchStart else 0L) + stopwatchElapsed))
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = getString(com.chevstrap.rbx.R.string.session_tools_title)
        window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(18))
            background = LauncherSampleUi.rounded(this@SessionToolsActivity, FluentTheme.SURFACE, 24f, FluentTheme.BORDER_STRONG)
            clipToOutline = true
        }
        val scroll = ScrollView(this).apply { isFillViewport = false; addView(root) }
        setContentView(scroll)
        window?.setLayout((resources.displayMetrics.widthPixels - dp(28)).coerceAtLeast(dp(280)), ViewGroup.LayoutParams.WRAP_CONTENT)
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(label(getString(com.chevstrap.rbx.R.string.session_tools_title)), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(button(getString(com.chevstrap.rbx.R.string.session_close)) { finish() })
        root.addView(header)
        sessionLabel = label(getString(com.chevstrap.rbx.R.string.session_current_checking))
        root.addView(sessionLabel)
        stopwatchLabel = label(getString(com.chevstrap.rbx.R.string.session_stopwatch, "0:00"))
        root.addView(stopwatchLabel)
        row(root, listOf(
            button(getString(com.chevstrap.rbx.R.string.session_start_stop)) { toggleStopwatch() },
            button(getString(com.chevstrap.rbx.R.string.session_reset)) { stopwatchElapsed = 0L; stopwatchStart = SystemClock.elapsedRealtime(); stopwatchLabel?.text = getString(com.chevstrap.rbx.R.string.session_stopwatch, "0:00") }
        ))
        root.addView(label(getString(com.chevstrap.rbx.R.string.session_countdown_break)))
        row(root, listOf(
            button(getString(com.chevstrap.rbx.R.string.session_set_countdown)) { setCountdown() },
            button(getString(if (breakReminderEnabled()) com.chevstrap.rbx.R.string.session_break_stop else com.chevstrap.rbx.R.string.session_break_start)) { toggleBreakReminder() }
        ))
        root.addView(button(getString(com.chevstrap.rbx.R.string.session_break_interval, getSharedPreferences("session_tools", Context.MODE_PRIVATE).getInt("break_minutes", 60))) { setBreakInterval() })
        root.addView(button(getString(com.chevstrap.rbx.R.string.session_cancel_countdown)) { WorkManager.getInstance(this).cancelUniqueWork("session-countdown") })
        root.addView(label(getString(com.chevstrap.rbx.R.string.session_note)))
        noteInput = EditText(this).apply {
            setText(getSharedPreferences("session_tools", Context.MODE_PRIVATE).getString("note", ""))
            hint = getString(com.chevstrap.rbx.R.string.session_note_hint)
            minLines = 3
            maxLines = 7
            setTextColor(FluentTheme.TEXT.toColorInt())
            setHintTextColor(FluentTheme.SUBTLE.toColorInt())
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = LauncherSampleUi.rounded(this@SessionToolsActivity, FluentTheme.SURFACE_2, 12f, FluentTheme.BORDER_STRONG)
        }
        root.addView(noteInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(button(getString(com.chevstrap.rbx.R.string.session_save_note)) {
            getSharedPreferences("session_tools", Context.MODE_PRIVATE).edit().putString("note", noteInput?.text?.toString().orEmpty().take(4000)).apply()
            android.widget.Toast.makeText(this, getString(com.chevstrap.rbx.R.string.session_note_saved), android.widget.Toast.LENGTH_SHORT).show()
        })
        root.addView(button(getString(com.chevstrap.rbx.R.string.session_capture_screenshot)) { ScreenshotCaptureService.captureScreenshot(this) })
        root.addView(button(getString(com.chevstrap.rbx.R.string.session_media_toggle)) { toggleMedia() })
    }

    override fun onResume() { super.onResume(); handler.removeCallbacks(refresh); handler.post(refresh) }
    override fun onPause() { handler.removeCallbacks(refresh); super.onPause() }
    override fun onDestroy() { handler.removeCallbacksAndMessages(null); super.onDestroy() }

    private fun toggleStopwatch() {
        if (stopwatchRunning) {
            stopwatchElapsed += SystemClock.elapsedRealtime() - stopwatchStart
            stopwatchRunning = false
        } else {
            stopwatchStart = SystemClock.elapsedRealtime()
            stopwatchRunning = true
        }
    }

    private fun setCountdown() {
        FluentDialog.showInput(this, getString(com.chevstrap.rbx.R.string.session_countdown_dialog_title), getString(com.chevstrap.rbx.R.string.session_minutes_hint), getString(com.chevstrap.rbx.R.string.session_start), inputType = android.text.InputType.TYPE_CLASS_NUMBER) { raw ->
            val minutes = raw.toIntOrNull()?.coerceIn(1, 24 * 60) ?: return@showInput
            val request = OneTimeWorkRequestBuilder<SessionCountdownWorker>()
                .setInitialDelay(minutes.toLong(), TimeUnit.MINUTES)
                .setInputData(workDataOf("minutes" to minutes))
                .build()
            WorkManager.getInstance(this).enqueueUniqueWork("session-countdown", androidx.work.ExistingWorkPolicy.REPLACE, request)
            android.widget.Toast.makeText(this, getString(com.chevstrap.rbx.R.string.session_countdown_started), android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    private fun setBreakInterval() {
        val prefs = getSharedPreferences("session_tools", Context.MODE_PRIVATE)
        FluentDialog.showInput(this, getString(com.chevstrap.rbx.R.string.session_break_interval_dialog_title), getString(com.chevstrap.rbx.R.string.session_break_minutes_hint), getString(com.chevstrap.rbx.R.string.session_save), initial = prefs.getInt("break_minutes", 60).toString(), inputType = android.text.InputType.TYPE_CLASS_NUMBER) { raw ->
            val minutes = raw.toIntOrNull()?.takeIf { it in 15..240 } ?: return@showInput
            prefs.edit().putInt("break_minutes", minutes).apply()
            if (breakReminderEnabled()) {
                WorkManager.getInstance(this).cancelUniqueWork("session-break-reminder")
                scheduleBreakReminder()
            }
            recreate()
        }
    }

    private fun toggleBreakReminder() {
        val manager = WorkManager.getInstance(this)
        if (breakReminderEnabled()) {
            manager.cancelUniqueWork("session-break-reminder")
            getSharedPreferences("session_tools", Context.MODE_PRIVATE).edit().putBoolean("break_reminder_enabled", false).apply()
        } else {
            scheduleBreakReminder()
        }
        recreate()
    }

    private fun scheduleBreakReminder() {
        val prefs = getSharedPreferences("session_tools", Context.MODE_PRIVATE)
        val minutes = prefs.getInt("break_minutes", 60).coerceIn(15, 240)
        val request = PeriodicWorkRequestBuilder<SessionReminderWorker>(minutes.toLong(), TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().build())
            .build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("session-break-reminder", ExistingPeriodicWorkPolicy.UPDATE, request)
        prefs.edit().putBoolean("break_reminder_enabled", true).apply()
    }

    private fun breakReminderEnabled() = getSharedPreferences("session_tools", Context.MODE_PRIVATE).getBoolean("break_reminder_enabled", false)

    private fun toggleMedia() {
        val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val down = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        val up = KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        val sent = runCatching { audio.dispatchMediaKeyEvent(down); audio.dispatchMediaKeyEvent(up); true }.getOrDefault(false)
        if (!sent) android.widget.Toast.makeText(this, getString(com.chevstrap.rbx.R.string.session_media_unavailable), android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun label(textValue: String) = TextView(this).apply {
        text = textValue
        textSize = 14f
        setTextColor(FluentTheme.TEXT.toColorInt())
        setPadding(0, dp(10), 0, dp(10))
    }

    private fun button(textValue: String, action: () -> Unit) = LauncherSampleUi.smallButton(this, textValue, action)
    private fun row(parent: LinearLayout, buttons: List<TextView>) {
        parent.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            buttons.forEach { addView(it, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(4) }) }
        })
    }
    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()
    private fun format(millis: Long?): String {
        if (millis == null) return getString(com.chevstrap.rbx.R.string.session_not_active)
        val total = millis / 1000
        val h = total / 3600
        val m = (total / 60) % 60
        val s = total % 60
        return if (h > 0) String.format("%d:%02d:%02d", h, m, s) else String.format("%d:%02d", total / 60, s)
    }
}
