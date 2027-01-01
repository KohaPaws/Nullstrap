package com.chevstrap.rbx.ui.viewModels.settings.pages

import com.chevstrap.rbx.App
import com.chevstrap.rbx.ConfigManager
import com.chevstrap.rbx.R
import com.chevstrap.rbx.SettingsActivity
import com.chevstrap.rbx.enums.ThemeRecreated
import com.chevstrap.rbx.extensions.ResourceManagerEx
import com.chevstrap.rbx.ui.Frontend
import com.chevstrap.rbx.ui.viewModels.settings.SettingsScreenViewModel
import kotlin.collections.iterator

class ChevstrapViewModel {

    var compactGuiEnabled: Boolean
        get() = App.config.data.compactGuiEnabled
        set(value) {
            App.config.data.compactGuiEnabled = value
            App.saveConfigIfChanged()
        }

    var compactPlusEnabled: Boolean
        get() = App.config.data.compactPlusEnabled
        set(value) {
            App.config.data.compactPlusEnabled = value
            App.saveConfigIfChanged()
            if (value) com.chevstrap.rbx.WatcherService.start(App.appContext)
            else runCatching { com.chevstrap.rbx.utility.PrivateServerStore.clearPending() }
        }

    var liquidGlassEnabled: Boolean
        get() = App.config.data.liquidGlassEnabled
        set(value) {
            App.config.data.liquidGlassEnabled = value
            App.saveConfigIfChanged()
        }

    var quickAccessEnabled: Boolean
        get() = App.config.data.quickAccessEnabled
        set(value) {
            val context = App.appContext
            if (value && context != null && !android.provider.Settings.canDrawOverlays(context)) {
                runCatching {
                    context.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        android.net.Uri.parse("package:${context.packageName}")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                return
            }
            App.config.data.quickAccessEnabled = value
            App.saveConfigIfChanged()
            if (context != null) {
                if (value) com.chevstrap.rbx.integrations.QuickAccessOverlayService.start(context)
                else com.chevstrap.rbx.integrations.QuickAccessOverlayService.stop(context)
            }
        }

    var appThemeInApp: String
        get() {
            val value = App.config.data.appThemeInApp

            for ((mode, theme) in ConfigManager.ThemeRecreates) {
                if (theme == value) {
                    return mode.name
                }
            }

            return ConfigManager.ThemeRecreates.keys
                .firstOrNull()
                ?.name
                ?: ThemeRecreated.Dark.name
        }

        set(modeName) {
            try {
                val mode = ThemeRecreated.valueOf(modeName)
                App.config.data.appThemeInApp =
                    ConfigManager.ThemeRecreates[mode] ?: "dark"

                App.config.checkForChanges()
            } catch (_: IllegalArgumentException) {
                App.config.data.appThemeInApp = "dark"
            }
        }

    fun importCustomAppBackground() {
        val settingsActivity = App.savedSettingsActivity

        if (settingsActivity is SettingsActivity) {
            if (App.config.data.backgroundImageUri.isNotEmpty()) {
                Frontend.showMessageBoxWithRunnable(
                    App.savedFragmentActivity,
                    ResourceManagerEx.getStringOrEmpty(App.appContext, R.string.dialog_remove_custom_background),
                    true,
                    {
                        App.config.data.backgroundImageUri = ""
                        settingsActivity.removeBackgroundImage()
                    },
                    {}
                )
            } else {
                settingsActivity.imagePickerLauncher.launch("image/*")
            }
        }
    }

    fun logExplorer() {
        (App.savedSettingsActivity as? SettingsActivity)?.movePage(SettingsScreenViewModel.PAGE_LOGS)
    }

    var activeProfileId: String
        get() {
            val profiles = com.chevstrap.rbx.utility.profiles.ProfileStore.profiles()
            return profiles.firstOrNull { it.id == App.config.data.activeProfileId }?.id
                ?: profiles.first().id
        }
        set(value) {
            com.chevstrap.rbx.utility.profiles.ProfileStore.applyById(value)
        }

    var virtualSpacePackage: String
        get() = App.config.data.virtualSpacePackage
        set(value) {
            App.config.data.virtualSpacePackage = value.trim()
            App.saveConfigIfChanged()
        }

    fun captureProfile() {
        val store = com.chevstrap.rbx.utility.profiles.ProfileStore
        val name = "Profile ${store.profiles().size + 1}"
        store.capture(name)
    }

    fun deleteActiveProfile() {
        val store = com.chevstrap.rbx.utility.profiles.ProfileStore
        val active = store.active()
        if (active.id != com.chevstrap.rbx.utility.profiles.ProfileStore.DEFAULT_ID) {
            store.delete(active.id)
        }
    }
}
