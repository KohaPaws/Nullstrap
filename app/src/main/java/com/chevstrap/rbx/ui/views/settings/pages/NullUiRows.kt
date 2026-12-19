package com.chevstrap.rbx.ui.views.settings.pages

import android.content.Context
import android.widget.LinearLayout
import chevstrap.preference.PrefsManager
import com.chevstrap.rbx.App
import com.chevstrap.rbx.R
import com.chevstrap.rbx.extensions.ResourceManagerEx
import com.chevstrap.rbx.utility.DiscordAccount
import com.chevstrap.rbx.ui.components.ComponentUtils
import com.chevstrap.rbx.ui.components.holders.ToggleResult
import com.chevstrap.rbx.ui.viewModels.MethodPair
import com.chevstrap.rbx.ui.viewModels.settings.pages.BehaviourViewModel
import com.chevstrap.rbx.ui.viewModels.settings.pages.ChevstrapViewModel
import com.chevstrap.rbx.ui.viewModels.settings.pages.IntegrationsViewModel
import com.chevstrap.rbx.ui.viewModels.settings.pages.LauncherHomeViewModel
import org.json.JSONArray
import org.json.JSONObject

object NullUiRows {

    val behaviourViewModel = BehaviourViewModel()
    val integrationsViewModel = IntegrationsViewModel()
    val chevstrapViewModel = ChevstrapViewModel()
    val launcherHomeViewModel = LauncherHomeViewModel()

    fun label(context: Context?, name: String, fallback: String): String {
        val ctx = context ?: return fallback
        val id = ctx.resources.getIdentifier(name, "string", ctx.packageName)
        if (id == 0) return fallback
        return try {
            ctx.getString(id).takeIf { it.isNotBlank() } ?: fallback
        } catch (_: Exception) {
            fallback
        }
    }

    fun string(context: Context?, id: Int, fallback: String = ""): String {
        return ResourceManagerEx.getStringOrEmpty(context, id).ifBlank { fallback }
    }

    fun options(entries: Iterable<Pair<String, String>>): JSONArray {
        val array = JSONArray()
        for (entry in entries) {
            array.put(
                JSONObject()
                    .put("label", entry.first)
                    .put("value", entry.second)
            )
        }
        return array
    }

    fun discordIdentity(context: Context?): Pair<String, String> {
        val loginTitle = label(
            context,
            "nullstrap_discord_login_title",
            string(
                context,
                R.string.menu_integrations_login_with_discord_title,
                "Login with Discord"
            )
        )

        if (!PrefsManager.hasDiscordSession()) {
            return Pair(loginTitle, "Not signed in")
        }
        if (PrefsManager.isSdkMode()) return Pair(loginTitle, "Using Discord app")

        if (DiscordAccount.isSessionExpired) {
            return Pair(loginTitle, "Session expired")
        }

        val parts = App.userData.split("#", limit = 3)
        val username = parts.getOrNull(0).orEmpty().trim()

        if (username.isEmpty()) {
            return Pair(loginTitle, if (DiscordAccount.profileLoadFailed) "Profile unavailable · tap to retry" else "Loading account...")
        }

        val discriminator = parts.getOrNull(1).orEmpty().trim()
        val subtitle = if (discriminator.isEmpty() || discriminator == "0") {
            "Connected"
        } else {
            discriminator
        }

        return Pair(username, subtitle)
    }
}

class NullToggleRegistry(private val context: () -> Context?) {

    private val toggleMap: MutableMap<String, ToggleResult> = mutableMapOf()
    private val reverseToggleMap: MutableMap<ToggleResult, String> = mutableMapOf()
    private val childMap: MutableMap<String, MutableList<ToggleResult>> = mutableMapOf()

    fun addToggle(
        id: String,
        name: String?,
        description: String?,
        parent: LinearLayout,
        method: MethodPair<*, Boolean>,
        parentId: String? = null,
        parentEnabled: Boolean? = null
    ): ToggleResult? {
        val toggle = ComponentUtils.addToggle(context(), name, description, method)

        toggleMap[id] = toggle
        reverseToggleMap[toggle] = id

        if (parentId != null) {
            childMap.getOrPut(parentId) { mutableListOf() }.add(toggle)
        }

        val originalEnable = toggle.enable
        val originalDisable = toggle.disable
        val originalClick = toggle.onToggleClick

        toggle.enable = Runnable {
            originalEnable?.run()
            propagate(id)
        }

        toggle.disable = Runnable {
            originalDisable?.run()
            propagate(id)
        }

        toggle.onToggleClick = ToggleResult.OnToggleClickListener { view, checked ->
            originalClick?.onClick(view, checked)
            toggle.isChecked = checked
            propagate(id)
        }

        if (parentId != null) {
            val enabled = parentEnabled ?: toggleMap[parentId]?.isChecked ?: false
            if (enabled) {
                originalEnable?.run()
            } else {
                originalDisable?.run()
            }
        }

        parent.addView(toggle.toggleView)

        return toggle
    }

    fun get(id: String): ToggleResult? = toggleMap[id]

    fun propagate(id: String?) {
        if (id == null) return

        val parent = toggleMap[id] ?: return
        val enabled = parent.isChecked

        childMap[id]?.forEach { child ->
            if (enabled) {
                child.enable?.run()
            } else {
                child.disable?.run()
            }

            propagate(reverseToggleMap[child])
        }
    }
}
