package com.chevstrap.rbx.ui.views.settings.pages

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.toColorInt
import com.chevstrap.rbx.App
import com.chevstrap.rbx.integrations.AndroidGameControls
import com.chevstrap.rbx.ui.components.FluentTheme
import com.chevstrap.rbx.ui.views.customDialogs.FluentDialog

class GameControlsActivity : AppCompatActivity() {
    private lateinit var root: LinearLayout
    private var brightnessLabel: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = getString(com.chevstrap.rbx.R.string.game_controls_title)
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(20), dp(20), dp(24)); setBackgroundColor(FluentTheme.BACKGROUND.toColorInt()) }
        setContentView(android.widget.ScrollView(this).apply { addView(root) })
        render()
    }

    override fun onResume() { super.onResume(); render() }

    private fun render() {
        root.removeAllViews()
        root.addView(label(getString(com.chevstrap.rbx.R.string.game_controls_desc)))
        root.addView(toggle(getString(com.chevstrap.rbx.R.string.game_controls_enable), App.config.data.gameControlsEnabled) { enabled ->
            App.config.data.gameControlsEnabled = enabled
            saveAndApply()
        })
        root.addView(label(getString(com.chevstrap.rbx.R.string.game_controls_brightness)))
        brightnessLabel = label(brightnessText())
        root.addView(brightnessLabel)
        root.addView(SeekBar(this).apply {
            max = 100
            progress = App.config.data.gameControlBrightnessPercent.coerceIn(0, 100)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    App.config.data.gameControlBrightnessPercent = progress
                    brightnessLabel?.text = brightnessText()
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) { saveAndApply() }
            })
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)))
        root.addView(button(getString(com.chevstrap.rbx.R.string.game_controls_grant_brightness)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.System.canWrite(this)) {
                runCatching { startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:$packageName"))) }
            }
        })
        root.addView(button(refreshLabel()) { chooseRefreshRate() })
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        root.addView(toggle(getString(com.chevstrap.rbx.R.string.game_controls_dnd), App.config.data.gameControlDndEnabled) { enabled ->
            if (enabled && !notificationManager.isNotificationPolicyAccessGranted) {
                App.config.data.gameControlDndEnabled = false
                runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
                render()
            } else {
                App.config.data.gameControlDndEnabled = enabled
                saveAndApply()
            }
        })
        root.addView(toggle(getString(com.chevstrap.rbx.R.string.game_controls_wifi), App.config.data.gameControlLowLatencyWifiEnabled) { enabled ->
            if (enabled && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                App.config.data.gameControlLowLatencyWifiEnabled = false
                android.widget.Toast.makeText(this, getString(com.chevstrap.rbx.R.string.session_android10_required), android.widget.Toast.LENGTH_SHORT).show()
                render()
            } else {
                App.config.data.gameControlLowLatencyWifiEnabled = enabled
                saveAndApply()
            }
        })
        root.addView(label(getString(com.chevstrap.rbx.R.string.game_controls_note)))
    }

    private fun saveAndApply() {
        App.saveConfigIfChanged()
        AndroidGameControls.applyIfSessionActive(this)
    }

    private fun refreshLabel(): String {
        val target = App.config.data.gameControlRefreshRateHz
        return if (target <= 0) getString(com.chevstrap.rbx.R.string.game_controls_refresh_default)
        else getString(com.chevstrap.rbx.R.string.game_controls_refresh_value, target)
    }

    private fun chooseRefreshRate() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.System.canWrite(this)) {
            runCatching { startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:$packageName"))) }
            return
        }
        val manager = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        val rates = manager.displays.flatMap { display -> display.supportedModes.map { it.refreshRate.toInt() } }
            .filter { it in 30..240 }.distinct().sorted()
        val items = listOf(0).plus(rates).map { hz ->
            FluentDialog.Item(if (hz == 0) getString(com.chevstrap.rbx.R.string.game_controls_refresh_default) else getString(com.chevstrap.rbx.R.string.game_controls_refresh_value, hz), selected = App.config.data.gameControlRefreshRateHz == hz) {
                App.config.data.gameControlRefreshRateHz = hz
                saveAndApply()
                root.post { render() }
            }
        }
        FluentDialog.showList(this, getString(com.chevstrap.rbx.R.string.game_controls_refresh_title), items, getString(android.R.string.cancel), subtitle = "Only display modes exposed by Android are listed.")
    }

    private fun brightnessText(): String = when (val value = App.config.data.gameControlBrightnessPercent) {
        in 1..100 -> getString(com.chevstrap.rbx.R.string.game_controls_brightness_value, value)
        else -> getString(com.chevstrap.rbx.R.string.game_controls_brightness_unchanged)
    }

    private fun toggle(title: String, checked: Boolean, onChanged: (Boolean) -> Unit) = Switch(this).apply {
        text = title
        isChecked = checked
        setTextColor(FluentTheme.TEXT.toColorInt())
        setPadding(0, dp(8), 0, dp(8))
        setOnCheckedChangeListener { _, value -> onChanged(value) }
    }

    private fun button(title: String, action: () -> Unit) = android.widget.Button(this).apply { text = title; setOnClickListener { action() } }
    private fun label(text: String) = TextView(this).apply { this.text = text; textSize = 13f; setTextColor(FluentTheme.TEXT.toColorInt()); setPadding(0, dp(7), 0, dp(7)) }
    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()
}
