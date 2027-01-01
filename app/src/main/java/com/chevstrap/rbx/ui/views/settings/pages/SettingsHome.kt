package com.chevstrap.rbx.ui.views.settings.pages

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import android.widget.LinearLayout
import com.chevstrap.rbx.R
import com.chevstrap.rbx.SettingsActivity
import com.chevstrap.rbx.ui.viewModels.settings.SettingsScreenViewModel
import com.chevstrap.rbx.utility.PrivilegeStatus
import com.chevstrap.rbx.utility.RootShell
import com.chevstrap.rbx.enums.ThemeRecreated
import com.chevstrap.rbx.ui.viewModels.MethodAction
import com.chevstrap.rbx.ui.viewModels.MethodPair
import com.chevstrap.rbx.integrations.QuickAccessOverlayService
import com.chevstrap.rbx.ui.viewModels.settings.pages.BehaviourViewModel
import com.chevstrap.rbx.ui.viewModels.settings.pages.ChevstrapViewModel

object SettingsHome {

    fun addPresets(
        context: Context,
        parent: LinearLayout,
        fragment: SettingsHomeFragment
    ) {
        val behaviour = NullUiRows.behaviourViewModel
        val chevstrap = NullUiRows.chevstrapViewModel

        fragment.addSection(
            parent,
            NullUiRows.string(
                context,
                R.string.menu_settings_accordion_title_appearence,
                "Appearance"
            )
        )

        fragment.addThemeCards(
            ThemeRecreated.entries.map { it.displayName to it.name },
            MethodPair(
                chevstrap,
                ChevstrapViewModel::appThemeInApp
            )
        )

        fragment.addButton(
            NullUiRows.string(
                context,
                R.string.menu_settings_background_image_title,
                "Custom Background Image"
            ),
            NullUiRows.string(
                context,
                R.string.menu_settings_background_image_description
            ),
            parent,
            MethodAction { chevstrap.importCustomAppBackground() }
        )

        fragment.addSection(parent, context.getString(R.string.settings_beta_features))
        fragment.addCompactGuiBetaToggle()
        fragment.addToggle(
            "compact_plus_enabled",
            context.getString(R.string.settings_compact_plus),
            context.getString(R.string.settings_compact_plus_description),
            parent,
            MethodPair(chevstrap, ChevstrapViewModel::compactPlusEnabled),
            icon = R.drawable.lucide_sparkles
        )
        fragment.addToggle(
            "liquid_glass_enabled",
            context.getString(R.string.settings_liquid_glass) + " (Beta)",
            context.getString(R.string.settings_liquid_glass_description) + " Changes apply immediately.",
            parent,
            MethodPair(chevstrap, ChevstrapViewModel::liquidGlassEnabled),
            icon = R.drawable.lucide_sparkles,
            onToggle = { (fragment.activity as? SettingsActivity)?.refreshAppearance() }
        )

        fragment.addSection(parent, "Profiles")
        fragment.addTextSetting("Virtual space package", "Optional package name of the cloned Roblox client.", MethodPair(chevstrap, ChevstrapViewModel::virtualSpacePackage))
        fragment.addDropdown(
            "Active profile",
            "Applies saved FastFlags, region, and virtual space package. Changes apply to Roblox when relaunched.",
            parent,
            NullUiRows.options(
                com.chevstrap.rbx.utility.profiles.ProfileStore.organizedProfiles()
                    .map { it.id to it.name }
            ),
            MethodPair(chevstrap, ChevstrapViewModel::activeProfileId)
        )
        fragment.addButton(
            "Compare profiles",
            "Preview saved settings against the current configuration before switching.",
            parent,
            MethodAction { fragment.showProfileComparison() }
        )
        fragment.addButton(
            "Organize profiles",
            "Favorite profiles, group them into folders, or add notes.",
            parent,
            MethodAction { fragment.showProfileOrganization() }
        )
        fragment.addButton(
            context.getString(R.string.settings_device_diagnostics_title),
            context.getString(R.string.settings_device_diagnostics_description),
            parent,
            MethodAction { fragment.showDeviceDiagnostics() }
        )
        fragment.addButton(
            context.getString(R.string.settings_game_controls_title),
            context.getString(R.string.settings_game_controls_description),
            parent,
            MethodAction { fragment.startActivity(android.content.Intent(fragment.requireContext(), GameControlsActivity::class.java)) }
        )
        fragment.addButton(
            context.getString(R.string.settings_language_title,
                com.chevstrap.rbx.utility.AppLanguageManager.label(context, com.chevstrap.rbx.App.config.data.appLanguage)),
            context.getString(R.string.settings_language_description),
            parent,
            MethodAction { fragment.showLanguagePicker() }
        )
        fragment.addToggle(
            "quick_access_enabled",
            context.getString(R.string.settings_quick_access_title),
            context.getString(R.string.settings_quick_access_description),
            parent,
            MethodPair(chevstrap, ChevstrapViewModel::quickAccessEnabled),
            icon = R.drawable.lucide_flag,
            onToggle = { enabled ->
                if (enabled && !android.provider.Settings.canDrawOverlays(context)) {
                    chevstrap.quickAccessEnabled = false
                    val intent = android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        android.net.Uri.parse("package:${context.packageName}"))
                    runCatching { fragment.startActivity(intent) }
                } else if (enabled) QuickAccessOverlayService.start(context)
                else QuickAccessOverlayService.stop(context)
            }
        )
        fragment.addButton(
            "Capture current as profile",
            "Save the current FastFlags and virtual space package as a new profile.",
            parent,
            MethodAction { chevstrap.captureProfile() }
        )
        fragment.addButton(
            "Delete active profile",
            "Removes the active profile (the default profile is protected).",
            parent,
            MethodAction { chevstrap.deleteActiveProfile() }
        )

        fragment.addSection(parent, context.getString(R.string.settings_general))

        fragment.addToggle("check_nullstrap_updates", context.getString(R.string.settings_check_updates),
            context.getString(R.string.settings_check_updates_description), parent,
            MethodPair(behaviour, BehaviourViewModel::checkNullstrapUpdates),
            onToggle = { (fragment.activity as? SettingsActivity)?.apply { refreshUpdateIndicator(); prepareUpdateNotifications() } })

        fragment.addDropdown(
            context.getString(R.string.settings_update_install_mode),
            context.getString(R.string.settings_update_install_mode_description),
            parent,
            NullUiRows.options(listOf("Android installer" to "system", "Root (automatic)" to "root")),
            MethodPair(behaviour, BehaviourViewModel::updateInstallMode)
        )
        fragment.addButton(
            context.getString(R.string.settings_download_debug),
            context.getString(R.string.settings_download_debug_description),
            parent,
            MethodAction {
                fragment.startActivity(com.chevstrap.rbx.UpdateInstallerActivity.intent(context, com.chevstrap.rbx.utility.NullstrapApkUpdater.Source.DEBUG))
            }
        )

        fragment.addButton(
            context.getString(R.string.settings_notifications_title),
            context.getString(R.string.settings_notifications_description),
            parent,
            MethodAction {
                val notificationSettings = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                val appSettings = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                if (runCatching { fragment.startActivity(notificationSettings) }.isFailure &&
                    runCatching { fragment.startActivity(appSettings) }.isFailure
                ) Toast.makeText(context, R.string.settings_notifications_unavailable, Toast.LENGTH_SHORT).show()
            }
        )

        fragment.addSection(parent, "Monitor")
        fragment.addMonitor()

        if (com.chevstrap.rbx.ui.components.FluentTheme.compactGuiEnabled) {
            val integrations = NullUiRows.integrationsViewModel
            fragment.addSection(parent, context.getString(R.string.menu_integrations_section_rovalra))
            fragment.addButton(context.getString(R.string.menu_integrations_rovalra_datacenters_title),
                context.getString(R.string.menu_integrations_rovalra_datacenters_description), parent,
                MethodAction { integrations.showRoValraDatacenters() }, R.drawable.lucide_server)
            fragment.addButton(context.getString(R.string.menu_integrations_rovalra_server_counts_title),
                context.getString(R.string.menu_integrations_rovalra_server_counts_description), parent,
                MethodAction { integrations.showRoValraServerCounts() }, R.drawable.lucide_layers)
        }

        fragment.addSection(parent, NullUiRows.string(context, R.string.menu_settings_section_privileged, "Privileged access"))

        fragment.addStatus(
            NullUiRows.string(context, R.string.menu_settings_shizuku_status_title, "Shizuku"),
            R.drawable.lucide_zap,
            { PrivilegeStatus.shizuku(it) }
        ) { behaviour.requestShizukuPermission() }

        fragment.addStatus(
            NullUiRows.string(context, R.string.menu_settings_root_status_title, "Root (superuser)"),
            R.drawable.lucide_shield_check,
            { PrivilegeStatus.root(it) },
            background = true
        ) { if (PrivilegeStatus.suGranted()) RootShell.clearCache() }

        fragment.addToggle(
            "use_root_access",
            NullUiRows.string(context, R.string.menu_behaviour_use_root_access_title),
            NullUiRows.string(context, R.string.menu_behaviour_use_root_access_description),
            parent,
            MethodPair(behaviour, BehaviourViewModel::useRootAccess),
            icon = R.drawable.lucide_server,
            onToggle = { fragment.refreshStatuses() }
        )

        fragment.addSection(
            parent,
            NullUiRows.string(
                context,
                R.string.common_general,
                "General"
            )
        )

        fragment.addButton(
            NullUiRows.string(
                context,
                R.string.menu_settings_open_logs_viewer_title
            ),
            NullUiRows.string(
                context,
                R.string.menu_settings_open_logs_viewer_description
            ),
            parent,
            MethodAction { chevstrap.logExplorer() }
        )

        fragment.addButton(
            NullUiRows.string(context, R.string.about_title, "About"),
            NullUiRows.string(context, R.string.menu_settings_about_description),
            parent,
            MethodAction { (fragment.activity as? SettingsActivity)?.movePage(SettingsScreenViewModel.PAGE_ABOUT) }
        )
    }
}
