package com.chevstrap.rbx.ui.views.settings.pages

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.SeekBar
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.toColorInt
import com.chevstrap.rbx.App
import com.chevstrap.rbx.R
import com.chevstrap.rbx.integrations.AndroidGameControls
import com.chevstrap.rbx.ui.components.FluentTheme
import com.chevstrap.rbx.ui.views.customDialogs.FluentDialog

class GameControlsActivity : AppCompatActivity() {
    private lateinit var content: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = getString(R.string.game_controls_title)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
            setBackgroundColor(FluentTheme.BG.toColorInt())
        }
        setContentView(android.widget.ScrollView(this).apply { isFillViewport = true; addView(content) })
        render()
    }

    override fun onResume() { super.onResume(); if (::content.isInitialized) render() }

    private fun render() {
        content.removeAllViews()
        val header = LinearLayout(this).apply { gravity = android.view.Gravity.CENTER_VERTICAL }
        header.addView(LauncherSampleUi.smallButton(this, "‹") { finish() }, LinearLayout.LayoutParams(dp(48), dp(48)))
        header.addView(LauncherSampleUi.label(this, getString(R.string.game_controls_title), 20f, FluentTheme.TEXT, true),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(12) })
        content.addView(header)
        content.addView(LauncherSampleUi.label(this, getString(R.string.game_controls_desc), 13f, FluentTheme.SUBTLE).apply {
            maxLines = Int.MAX_VALUE
            ellipsize = null
            setPadding(dp(4), dp(10), dp(4), dp(12))
        })
        content.addView(LauncherSampleUi.sectionTitle(this, getString(R.string.game_controls_title)))
        val controls = LauncherSampleUi.group(this)
        content.addView(controls, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addToggle(
            controls,
            getString(R.string.game_controls_enable),
            getString(R.string.game_controls_enable_desc),
            App.config.data.gameControlsEnabled
        ) { enabled ->
            App.config.data.gameControlsEnabled = enabled
            saveAndApply()
        }
        addBrightnessControl(controls)
        addAction(controls, getString(R.string.game_controls_grant_brightness)) { requestWriteSettings() }
        addAction(controls, refreshLabel()) { chooseRefreshRate() }
        val notifications = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        addToggle(controls, getString(R.string.game_controls_dnd), getString(R.string.game_controls_dnd_desc), App.config.data.gameControlDndEnabled) { enabled ->
            if (enabled && !notifications.isNotificationPolicyAccessGranted) {
                App.config.data.gameControlDndEnabled = false
                runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
                render()
            } else {
                App.config.data.gameControlDndEnabled = enabled
                saveAndApply()
            }
        }
        addToggle(controls, getString(R.string.game_controls_wifi), getString(R.string.game_controls_wifi_desc), App.config.data.gameControlLowLatencyWifiEnabled) { enabled ->
            if (enabled && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                App.config.data.gameControlLowLatencyWifiEnabled = false
                android.widget.Toast.makeText(this, getString(R.string.session_android10_required), android.widget.Toast.LENGTH_SHORT).show()
                render()
            } else {
                App.config.data.gameControlLowLatencyWifiEnabled = enabled
                saveAndApply()
            }
        }
        content.addView(LauncherSampleUi.label(this, getString(R.string.game_controls_note), 11f, FluentTheme.SUBTLE).apply {
            maxLines = Int.MAX_VALUE
            ellipsize = null
            setPadding(dp(8), dp(8), dp(8), dp(10))
        })
    }

    private fun addToggle(parent: LinearLayout, title: String, subtitle: String, checked: Boolean, onChanged: (Boolean) -> Unit) {
        val holder = LauncherSampleUi.switch(this, checked, onChanged)
        LauncherSampleUi.addCardRow(parent, LauncherSampleUi.row(this, title, subtitle, R.drawable.lucide_settings, holder.view, {
            holder.setChecked(!holder.isChecked)
        }))
    }

    private fun addAction(parent: LinearLayout, title: String, action: () -> Unit) {
        LauncherSampleUi.addCardRow(parent, LauncherSampleUi.row(this, title, null, R.drawable.lucide_settings,
            LauncherSampleUi.chevron(this), action))
    }

    private fun addBrightnessControl(parent: LinearLayout) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(8))
        }
        val label = LauncherSampleUi.label(this, brightnessText(), 13f, FluentTheme.TEXT, true)
        card.addView(label)
        card.addView(LauncherSampleUi.label(this, getString(R.string.game_controls_brightness), 11f, FluentTheme.MUTED).apply {
            maxLines = Int.MAX_VALUE
            ellipsize = null
        })
        card.addView(SeekBar(this).apply {
            max = 100
            progress = App.config.data.gameControlBrightnessPercent.coerceIn(0, 100)
            progressTintList = ColorStateList.valueOf(FluentTheme.ACCENT.toColorInt())
            thumbTintList = ColorStateList.valueOf(FluentTheme.ACCENT.toColorInt())
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    App.config.data.gameControlBrightnessPercent = progress
                    label.text = brightnessText()
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) { saveAndApply() }
            })
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)))
        LauncherSampleUi.addCardRow(parent, card)
    }

    private fun requestWriteSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.System.canWrite(this)) {
            runCatching { startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:$packageName"))) }
        }
    }

    private fun saveAndApply() {
        App.saveConfigIfChanged()
        AndroidGameControls.applyIfSessionActive(this)
    }

    private fun refreshLabel(): String {
        val target = App.config.data.gameControlRefreshRateHz
        return if (target <= 0) getString(R.string.game_controls_refresh_default) else getString(R.string.game_controls_refresh_value, target)
    }

    private fun chooseRefreshRate() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.System.canWrite(this)) {
            requestWriteSettings()
            return
        }
        val manager = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        val rates = manager.displays.flatMap { display -> display.supportedModes.map { it.refreshRate.toInt() } }
            .filter { it in 30..240 }.distinct().sorted()
        val items = listOf(0).plus(rates).map { hz ->
            FluentDialog.Item(
                if (hz == 0) getString(R.string.game_controls_refresh_default) else getString(R.string.game_controls_refresh_value, hz),
                selected = App.config.data.gameControlRefreshRateHz == hz
            ) {
                App.config.data.gameControlRefreshRateHz = hz
                saveAndApply()
                render()
            }
        }
        FluentDialog.showList(this, getString(R.string.game_controls_refresh_title), items, getString(android.R.string.cancel),
            subtitle = "Only display modes exposed by Android are listed.")
    }

    private fun brightnessText(): String = when (val value = App.config.data.gameControlBrightnessPercent) {
        in 1..100 -> getString(R.string.game_controls_brightness_value, value)
        else -> getString(R.string.game_controls_brightness_unchanged)
    }

    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()
}
