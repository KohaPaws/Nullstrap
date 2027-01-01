package com.chevstrap.rbx.integrations

import android.app.NotificationManager
import android.content.Context
import android.net.wifi.WifiManager
import android.provider.Settings
import com.chevstrap.rbx.App
import com.chevstrap.rbx.models.entities.ActivityData

/** Applies only user-selected, reversible device controls during a tracked Roblox session. */
object AndroidGameControls : ExperienceSessionBus.Listener {
    private const val PREFS = "android_game_controls"
    private const val PENDING = "restore_pending"
    private const val BRIGHTNESS = "brightness"
    private const val BRIGHTNESS_MODE = "brightness_mode"
    private const val PEAK_REFRESH = "peak_refresh"
    private const val MIN_REFRESH = "min_refresh"
    private const val DND = "dnd_filter"
    private const val PEAK_REFRESH_SETTING = "peak_refresh_rate"
    private const val MIN_REFRESH_SETTING = "min_refresh_rate"
    @Volatile private var wifiLock: WifiManager.WifiLock? = null
    @Volatile private var installed = false

    fun install(context: Context) {
        if (!installed) { ExperienceSessionBus.addListener(this); installed = true }
        restorePending(context)
        if (ExperienceSessionBus.hasActiveSession()) apply(context)
    }

    fun applyIfSessionActive(context: Context) {
        if (ExperienceSessionBus.hasActiveSession()) {
            if (App.config.data.gameControlsEnabled) apply(context) else restore(context)
        }
    }

    fun restorePending(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(PENDING, false) && !ExperienceSessionBus.hasActiveSession()) restore(context)
    }

    override fun onSessionStarted(data: ActivityData) { App.appContext?.let(::apply) }
    override fun onSessionEnded(data: ActivityData, reason: ExperienceSessionBus.EndReason) { App.appContext?.let(::restore) }

    private fun apply(context: Context) {
        if (!App.config.data.gameControlsEnabled) { restore(context); return }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(PENDING, false)) {
            val brightness = runCatching { Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) }.getOrNull()
            val mode = runCatching { Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE) }.getOrNull()
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            prefs.edit()
                .putBoolean(PENDING, true)
                .putInt(BRIGHTNESS, brightness ?: -1)
                .putInt(BRIGHTNESS_MODE, mode ?: Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC)
                .putString(PEAK_REFRESH, Settings.System.getString(context.contentResolver, PEAK_REFRESH_SETTING))
                .putString(MIN_REFRESH, Settings.System.getString(context.contentResolver, MIN_REFRESH_SETTING))
                .putInt(DND, notificationManager.currentInterruptionFilter)
                .apply()
        }
        val brightness = App.config.data.gameControlBrightnessPercent
        if (brightness in 1..100 && Settings.System.canWrite(context)) {
            runCatching {
                Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, brightness * 255 / 100)
            }
        } else if (brightness <= 0) restoreBrightness(context, prefs)
        val refresh = App.config.data.gameControlRefreshRateHz
        if (refresh > 0 && Settings.System.canWrite(context)) {
            runCatching {
                Settings.System.putInt(context.contentResolver, PEAK_REFRESH_SETTING, refresh)
                Settings.System.putInt(context.contentResolver, MIN_REFRESH_SETTING, refresh)
            }
        } else if (refresh <= 0) restoreRefresh(context, prefs)
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (App.config.data.gameControlDndEnabled && notificationManager.isNotificationPolicyAccessGranted) {
            runCatching { notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY) }
        } else if (!App.config.data.gameControlDndEnabled && notificationManager.isNotificationPolicyAccessGranted) {
            runCatching { notificationManager.setInterruptionFilter(prefs.getInt(DND, NotificationManager.INTERRUPTION_FILTER_ALL)) }
        }
        if (App.config.data.gameControlLowLatencyWifiEnabled && wifiLock == null) {
            runCatching {
                val manager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    wifiLock = manager.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "Nullstrap:game-low-latency").apply { setReferenceCounted(false); acquire() }
                }
            }
        } else if (!App.config.data.gameControlLowLatencyWifiEnabled) releaseWifi()
    }

    private fun restore(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(PENDING, false)) { releaseWifi(); return }
        restoreBrightness(context, prefs)
        restoreRefresh(context, prefs)
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (notificationManager.isNotificationPolicyAccessGranted) runCatching { notificationManager.setInterruptionFilter(prefs.getInt(DND, NotificationManager.INTERRUPTION_FILTER_ALL)) }
        releaseWifi()
        prefs.edit().clear().apply()
    }

    private fun restoreBrightness(context: Context, prefs: android.content.SharedPreferences) {
        if (!Settings.System.canWrite(context)) return
        val brightness = prefs.getInt(BRIGHTNESS, -1)
        val mode = prefs.getInt(BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC)
        if (brightness >= 0) runCatching { Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, brightness) }
        runCatching { Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, mode) }
    }

    private fun restoreRefresh(context: Context, prefs: android.content.SharedPreferences) {
        if (!Settings.System.canWrite(context)) return
        runCatching { Settings.System.putString(context.contentResolver, PEAK_REFRESH_SETTING, prefs.getString(PEAK_REFRESH, null)) }
        runCatching { Settings.System.putString(context.contentResolver, MIN_REFRESH_SETTING, prefs.getString(MIN_REFRESH, null)) }
    }

    private fun releaseWifi() {
        val lock = wifiLock ?: return
        runCatching { if (lock.isHeld) lock.release() }
        wifiLock = null
    }
}
