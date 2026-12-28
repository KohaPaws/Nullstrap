package com.chevstrap.rbx.ui.viewModels.settings.pages

import com.chevstrap.rbx.App
import com.chevstrap.rbx.ConfigManager
import com.chevstrap.rbx.enums.LaunchMode
import com.chevstrap.rbx.utility.PrivilegedShell

class BehaviourViewModel {

    var updateInstallMode: String
        get() = App.config.data.updateInstallMode.takeIf { it == "root" } ?: "system"
        set(value) {
            App.config.data.updateInstallMode = if (value == "root") "root" else "system"
            App.saveConfigIfChanged()
        }

    var checkNullstrapUpdates: Boolean
        get() = App.config.data.checkNullstrapUpdates
        set(value) {
            App.config.data.checkNullstrapUpdates = value
            App.saveConfigIfChanged()
        }

    var bringToLatestUpdate: Boolean
        get() = App.config.data.manualUpdateBootstrapper
        set(value) {
            App.config.data.manualUpdateBootstrapper = value
        }

    var useRootAccess: Boolean
        get() = App.config.data.useRootAccess
        set(value) {
            App.config.data.useRootAccess = value
        }

    fun requestShizukuPermission() {
        PrivilegedShell.requestPermission()
    }

    var preferredRobloxApp: String
        get() {
            val value = App.config.data.preferredRobloxApp

            for (entry in ConfigManager.RobloxAppTypes.entries) {
                if (entry.value == value) {
                    return entry.key.name
                }
            }

            return ConfigManager.RobloxAppTypes.keys
                .firstOrNull()
                ?.name
                ?: LaunchMode.Global.name
        }

        set(modeName) {
            try {
                val mode = LaunchMode.valueOf(modeName)
                App.config.data.preferredRobloxApp =
                    ConfigManager.RobloxAppTypes[mode] ?: "global"
            } catch (_: IllegalArgumentException) {
                App.config.data.preferredRobloxApp = "global"
            }
        }

    var afkAutoRejoinEnabled: Boolean
        get() = App.config.data.afkAutoRejoinEnabled
        set(value) {
            App.config.data.afkAutoRejoinEnabled = value
            App.saveConfigIfChanged()
            if (!value) com.chevstrap.rbx.utility.AfkRejoinService.stop(App.appContext)
            else App.appContext?.let { com.chevstrap.rbx.WatcherService.start(it) }
        }

    var preferredRegion: String
        get() = App.config.data.preferredRegion.ifBlank { "auto" }
        set(value) {
            App.config.data.preferredRegion = value.ifBlank { "auto" }
            App.saveConfigIfChanged()
        }

    var afkAutoRejoinCooldownSeconds: String
        get() = App.config.data.afkAutoRejoinCooldownSeconds.toString()
        set(value) {
            App.config.data.afkAutoRejoinCooldownSeconds = value.toIntOrNull()?.coerceIn(5, 600) ?: 60
            App.saveConfigIfChanged()
        }

    var afkAutoRejoinMaxRetries: String
        get() = App.config.data.afkAutoRejoinMaxRetries.toString()
        set(value) {
            App.config.data.afkAutoRejoinMaxRetries = value.toIntOrNull()?.coerceIn(1, 10) ?: 3
            App.saveConfigIfChanged()
        }

    var playtimeTrackingEnabled: Boolean
        get() = App.config.data.playtimeTrackingEnabled
        set(value) {
            App.config.data.playtimeTrackingEnabled = value
            App.saveConfigIfChanged()
            if (value) App.appContext?.let { com.chevstrap.rbx.WatcherService.start(it) }
        }
}
