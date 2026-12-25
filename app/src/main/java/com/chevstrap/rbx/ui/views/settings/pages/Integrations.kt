package com.chevstrap.rbx.ui.views.settings.pages

import android.content.Context
import android.widget.LinearLayout
import com.chevstrap.rbx.App
import com.chevstrap.rbx.R
import com.chevstrap.rbx.enums.DiscordStatusType
import com.chevstrap.rbx.enums.OverlayPosition
import com.chevstrap.rbx.extensions.ResourceManagerEx
import com.chevstrap.rbx.ui.viewModels.MethodAction
import com.chevstrap.rbx.ui.viewModels.MethodPair
import com.chevstrap.rbx.ui.viewModels.settings.pages.IntegrationsViewModel
import org.json.JSONArray
import org.json.JSONObject

object Integrations {

    private val viewModel = IntegrationsViewModel()

    fun addEveryPresets(
        context: Context,
        parentLayout: LinearLayout,
        fragment: IntegrationsFragment
    ) {

        fragment.addSection(
            parentLayout,
            ResourceManagerEx.getStringOrEmpty(
                context,
                R.string.menu_integrations_section_activity_tracking
            )
        )

        fragment.addToggle(
            "enable_activity_tracking",
            ResourceManagerEx.getStringOrEmpty(
                context,
                R.string.menu_integrations_enable_activity_tracking_title
            ),
            ResourceManagerEx.getStringOrEmpty(
                context,
                R.string.menu_integrations_enable_activity_tracking_description
            ),
            parentLayout,
            MethodPair(
                viewModel,
                IntegrationsViewModel::activityTrackerEnabled
            ),
            null
        )

        fragment.addToggle(
            "query_server_location",
            ResourceManagerEx.getStringOrEmpty(
                context,
                R.string.menu_integrations_query_server_location_title
            ),
            ResourceManagerEx.getStringOrEmpty(
                context,
                R.string.menu_integrations_query_server_location_description
            ),
            parentLayout,
            MethodPair(
                viewModel,
                IntegrationsViewModel::queryServerLocation
            ),
            "enable_activity_tracking"
        )

        fragment.addButton(
            ResourceManagerEx.getStringOrEmpty(
                App.appContext!!,
                R.string.menu_integrations_game_history_title
            ),
            ResourceManagerEx.getStringOrEmpty(
                App.appContext!!,
                R.string.menu_integrations_game_history_description
            ),
            parentLayout,
            MethodAction { viewModel.serverHistoryDialog() },
        )

        fragment.addSection(
            parentLayout,
            ResourceManagerEx.getStringOrEmpty(
                context,
                R.string.menu_integrations_section_overlays
            )
        )

        fragment.addToggle(
            "fps_overlay_enabled",
            ResourceManagerEx.getStringOrEmpty(
                context,
                R.string.menu_integrations_fps_overlay_title
            ),
            ResourceManagerEx.getStringOrEmpty(
                context,
                R.string.menu_integrations_fps_overlay_description
            ),
            parentLayout,
            MethodPair(
                viewModel,
                IntegrationsViewModel::fpsOverlayEnabled
            ),
            null
        )

        val overlayPositionArray = JSONArray()
        for (position in OverlayPosition.entries) {
            overlayPositionArray.put(
                JSONObject()
                    .put("label", position.displayName)
                    .put("value", position.name)
            )
        }

        fragment.addDropdown(
            "fps_overlay_position",
            ResourceManagerEx.getStringOrEmpty(
                context,
                R.string.menu_integrations_fps_overlay_position_title
            ),
            ResourceManagerEx.getStringOrEmpty(
                context,
                R.string.menu_integrations_fps_overlay_position_description
            ),
            parentLayout,
            overlayPositionArray,
            MethodPair(
                viewModel,
                IntegrationsViewModel::fpsOverlayPosition
            ),
            null
        )

        fragment.addSection(
            parentLayout,
            ResourceManagerEx.getStringOrEmpty(
                context,
                R.string.menu_discord_account_title
            )
        )

        fragment.addDiscordErrorRow(parentLayout)

        fragment.addSection(
            parentLayout,
            ResourceManagerEx.getStringOrEmpty(
                context,
                R.string.menu_integrations_section_discord_gateway
            )
        )

        val array = JSONArray()
        for (mode in DiscordStatusType.entries) {

            array.put(
                JSONObject()
                    .put(
                        "label",
                        mode.displayName
                    )
                    .put(
                        "value",
                        mode.name
                    )
            )
        }

        fragment.addDropdown(
            "discord_set_status",
            ResourceManagerEx.getStringOrEmpty(
                context,
                R.string.menu_integrations_discord_status_title
            ),
            ResourceManagerEx.getStringOrEmpty(
                context,
                R.string.menu_integrations_discord_status_description
            ),
            parentLayout,
            array,
            MethodPair(
                viewModel,
                IntegrationsViewModel::discordSetOnlineStatus
            ),
            null
        )

        fragment.addSection(
            parentLayout,
            ResourceManagerEx.getStringOrEmpty(
                context,
                R.string.menu_integrations_section_discord_rich_presence
            )
        )

        fragment.addToggle(
            "discord_show_game_activity",
            ResourceManagerEx.getStringOrEmpty(
                context,
                R.string.menu_integrations_show_game_activity_title
            ),
            ResourceManagerEx.getStringOrEmpty(
                context,
                R.string.menu_integrations_show_game_activity_description
            ),
            parentLayout,
            MethodPair(
                viewModel,
                IntegrationsViewModel::showGameActivity
            ),
            null
        )

        fragment.addToggle(
            "show_nullstrap_activity",
            ResourceManagerEx.getStringOrEmpty(context, R.string.menu_integrations_show_nullstrap_activity_title),
            ResourceManagerEx.getStringOrEmpty(context, R.string.menu_integrations_show_nullstrap_activity_description),
            parentLayout,
            MethodPair(viewModel, IntegrationsViewModel::discordShowNullstrapActivity),
            null
        )

        fragment.addToggle(
            "show_nullstrap_github_button",
            ResourceManagerEx.getStringOrEmpty(context, R.string.menu_integrations_show_nullstrap_github_button_title),
            ResourceManagerEx.getStringOrEmpty(context, R.string.menu_integrations_show_nullstrap_github_button_description),
            parentLayout,
            MethodPair(viewModel, IntegrationsViewModel::discordShowNullstrapGithubButton),
            null
        )

        fragment.addToggle(
            "allow_activity_joining",
            ResourceManagerEx.getStringOrEmpty(
                context,
                R.string.menu_integrations_allow_activity_joining_title
            ),
            ResourceManagerEx.getStringOrEmpty(
                context,
                R.string.menu_integrations_allow_activity_joining_description
            ),
            parentLayout,
            MethodPair(
                viewModel,
                IntegrationsViewModel::allowActivityJoining
            ),
            "discord_show_game_activity"
        )

        fragment.addToggle(
            "show_roblox_account",
            ResourceManagerEx.getStringOrEmpty(
                context,
                R.string.menu_integrations_show_roblox_account_title
            ),
            ResourceManagerEx.getStringOrEmpty(
                context,
                R.string.menu_integrations_show_game_activity_description
            ),
            parentLayout,
            MethodPair(
                viewModel,
                IntegrationsViewModel::showRobloxAccount
            ),
            "discord_show_game_activity"
        )

        fragment.addToggle(
            "discord_allow_custom_presence",
            ResourceManagerEx.getStringOrEmpty(
                context,
                R.string.menu_integrations_allow_custom_presence_title
            ),
            ResourceManagerEx.getStringOrEmpty(
                context,
                R.string.menu_integrations_allow_custom_presence_description
            ),
            parentLayout,
            MethodPair(
                viewModel,
                IntegrationsViewModel::discordAllowCustomPresence
            ),
            "discord_show_game_activity"
        )

        fragment.addToggle(
            "discord_verified_custom_presence_only",
            ResourceManagerEx.getStringOrEmpty(
                context,
                R.string.menu_integrations_verified_custom_presence_only_title
            ),
            ResourceManagerEx.getStringOrEmpty(
                context,
                R.string.menu_integrations_verified_custom_presence_only_description
            ),
            parentLayout,
            MethodPair(
                viewModel,
                IntegrationsViewModel::discordVerifiedCustomPresenceOnly
            ),
            "discord_allow_custom_presence"
        )

    }
}
