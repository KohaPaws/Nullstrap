package com.chevstrap.rbx.ui.viewModels.settings.pages

import android.provider.Settings
import chevstrap.preference.PrefsManager
import com.chevstrap.rbx.App
import com.chevstrap.rbx.ConfigManager
import com.chevstrap.rbx.CustomWatcher
import com.chevstrap.rbx.R
import com.chevstrap.rbx.SettingsActivity
import com.chevstrap.rbx.WatcherService
import com.chevstrap.rbx.enums.DiscordAuthMode
import com.chevstrap.rbx.enums.DiscordStatusType
import com.chevstrap.rbx.enums.OverlayPosition
import com.chevstrap.rbx.extensions.ResourceManagerEx
import com.chevstrap.rbx.integrations.RpcStatus
import com.chevstrap.rbx.ui.Frontend
import com.chevstrap.rbx.ui.views.customDialogs.RoValraTools
import com.chevstrap.rbx.ui.viewModels.settings.SettingsScreenViewModel
import com.chevstrap.rbx.utility.DiscordAccount
import kotlin.collections.iterator

class IntegrationsViewModel {
    private val overlayPermissionGranted: Boolean
        get() = App.appContext?.let { Settings.canDrawOverlays(it) } == true

    var queryServerLocation: Boolean
        get() {
            if (!overlayPermissionGranted) {
                return false
            }

            return App.config.data.serverLocationIndicatorEnabled
        }
        set(value) {
            if (!overlayPermissionGranted) {
                requestOverlayPermission()

                Frontend.showMessageBox(
                    App.savedFragmentActivity,
                    ResourceManagerEx.getStringOrEmpty(
                        App.appContext,
                        R.string.dialog_feature_requires_overlay_permission
                    )
                )
            }

            App.config.data.serverLocationIndicatorEnabled = value
        }

    var fpsOverlayEnabled: Boolean
        get() {
            if (!overlayPermissionGranted) {
                return false
            }

            return App.config.data.fpsOverlayEnabled
        }
        set(value) {
            if (!overlayPermissionGranted) {
                requestOverlayPermission()

                Frontend.showMessageBox(
                    App.savedFragmentActivity,
                    ResourceManagerEx.getStringOrEmpty(
                        App.appContext,
                        R.string.dialog_feature_requires_overlay_permission
                    )
                )
            }

            App.config.data.fpsOverlayEnabled = value

            if (value) {
                WatcherService.start(App.appContext)
            } else {
                com.chevstrap.rbx.integrations.FpsMonitor.stop()
            }
        }

    var fpsOverlayPosition: String
        get() {
            val value = App.config.data.fpsOverlayPosition

            for ((position, valueName) in ConfigManager.OverlayPositions) {
                if (valueName == value) {
                    return position.name
                }
            }

            return OverlayPosition.BottomRight.name
        }
        set(positionName) {
            try {
                val position = OverlayPosition.valueOf(positionName)
                App.config.data.fpsOverlayPosition =
                    ConfigManager.OverlayPositions[position] ?: "bottom_right"
            } catch (_: IllegalArgumentException) {
                App.config.data.fpsOverlayPosition = "bottom_right"
            }
        }

    var showGameActivity: Boolean
        get() = App.config.data.showGameActivity
        set(value) {
            if (isUserNotLoggedDiscord()) {
                showDialogUserNotLoggedDiscord()
                return
            }
            App.config.data.showGameActivity = value

            App.logger.writeLine(
                "IntegrationsViewModel",
                "Discord Rich Presence setting changed to $value"
            )

            if (value) {
                RpcStatus.invalidate()
                RpcStatus.setErrorMessage(null)
                CustomWatcher.resumeRpc()
            } else {
                CustomWatcher.stopRpc()
                RpcStatus.setErrorMessage(null)
            }
        }

    var discordShowNullstrapActivity: Boolean
        get() = App.config.data.discordShowNullstrapActivity
        set(value) {
            App.config.data.discordShowNullstrapActivity = value
            if (value && PrefsManager.isSdkMode() && PrefsManager.isSdkInstalled()) WatcherService.start(App.appContext)
            com.chevstrap.rbx.integrations.NullstrapIdlePresence.refresh()
        }

    var discordShowNullstrapGithubButton: Boolean
        get() = App.config.data.discordShowNullstrapGithubButton
        set(value) {
            App.config.data.discordShowNullstrapGithubButton = value
            com.chevstrap.rbx.integrations.NullstrapIdlePresence.refresh()
        }

    var discordAuthMode: String
        get() = PrefsManager.getDiscordAuthMode()
        set(value) {
            val normalized = DiscordAuthMode.normalizeKey(value)
            if (normalized == PrefsManager.getDiscordAuthMode()) return

            CustomWatcher.stopRpc()
            PrefsManager.setDiscordAuthMode(normalized)
            if (PrefsManager.isSdkMode()) {
                (App.savedSettingsActivity as? android.app.Activity)?.let {
                    com.chevstrap.rbx.integrations.DiscordSocialPresence.initialize(it)
                }
            }
            DiscordAccount.resetCachedState()
            RpcStatus.resetSessionState()
            if (PrefsManager.hasDiscordSession()) {
                DiscordAccount.ensureLoaded()
            }
            App.logger.writeLine(
                "IntegrationsViewModel",
                "Discord auth mode changed to $normalized"
            )
        }

    fun disconnectDiscord() {
        DiscordAccount.logout()
    }

    var activityTrackerEnabled: Boolean
        get() = App.config.data.activityTrackerEnabled
        set(value) {
            App.config.data.activityTrackerEnabled = value
        }

    var showRobloxAccount: Boolean
        get() = App.config.data.showRobloxAccount
        set(value) {
            if (isUserNotLoggedDiscord()) {
                showDialogUserNotLoggedDiscord()
                return
            }
            App.config.data.showRobloxAccount = value
        }

    var discordSetOnlineStatus: String
        get() {
            val value = App.config.data.discordSetOnlineStatus

            for ((mode, status) in ConfigManager.DiscordOnlineStatus) {
                if (status == value) {
                    return mode.name
                }
            }

            return ConfigManager.DiscordOnlineStatus.keys
                .firstOrNull()
                ?.name
                ?: DiscordStatusType.Online.name
        }

        set(modeName) {
            if (isUserNotLoggedDiscord()) {
                showDialogUserNotLoggedDiscord()
                return
            }
            try {
                val mode = DiscordStatusType.valueOf(modeName)
                App.config.data.discordSetOnlineStatus =
                    ConfigManager.DiscordOnlineStatus[mode] ?: "online"

            } catch (_: IllegalArgumentException) {
                App.config.data.discordSetOnlineStatus = "online"
            }
        }

    var allowActivityJoining: Boolean
        get() = App.config.data.allowActivityJoining
        set(value) {
            if (isUserNotLoggedDiscord()) {
                showDialogUserNotLoggedDiscord()
                return
            }
            App.config.data.allowActivityJoining = value
        }

    var discordAllowCustomPresence: Boolean
        get() = App.config.data.discordAllowCustomPresence
        set(value) {
            if (isUserNotLoggedDiscord()) {
                showDialogUserNotLoggedDiscord()
                return
            }
            App.config.data.discordAllowCustomPresence = value
        }

    var discordVerifiedCustomPresenceOnly: Boolean
        get() = App.config.data.discordVerifiedCustomPresenceOnly
        set(value) {
            if (isUserNotLoggedDiscord()) {
                showDialogUserNotLoggedDiscord()
                return
            }
            App.config.data.discordVerifiedCustomPresenceOnly = value
        }

    private fun isUserNotLoggedDiscord(): Boolean {
        return !PrefsManager.hasDiscordSession()
    }

    private fun showDialogUserNotLoggedDiscord() {
        Frontend.showMessageBox(
            App.savedFragmentActivity,
            ResourceManagerEx.getStringOrEmpty(App.appContext,  R.string.dialog_feature_requires_discord_login)
        )
    }

    fun serverHistoryDialog() {
        val settingsActivity = App.savedSettingsActivity

        if (settingsActivity is SettingsActivity) {
            settingsActivity.movePage(SettingsScreenViewModel.PAGE_GAMES_HISTORY)
        }
    }

    fun showRoValraDatacenters() {
        RoValraTools.showDatacenters(App.savedFragmentActivity)
    }

    fun showRoValraUnderratedGames() {
        RoValraTools.showUnderratedGames(App.savedFragmentActivity)
    }

    fun showRoValraServerCounts() {
        RoValraTools.showServerCounts(App.savedFragmentActivity)
    }

    fun myDiscordAccountPage() {
        val settingsActivity = App.savedSettingsActivity

        if (settingsActivity is SettingsActivity) {
            settingsActivity.openDiscordAccount()
        }
    }

    private fun requestOverlayPermission() {
        val activity = App.savedSettingsActivity

        if (activity is SettingsActivity) {
            activity.requestOverlayPermission()
        }
    }
}
