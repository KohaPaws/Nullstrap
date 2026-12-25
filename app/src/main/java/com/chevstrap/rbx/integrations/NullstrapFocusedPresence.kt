package com.chevstrap.rbx.integrations

import android.app.Activity
import chevstrap.preference.PrefsManager
import com.chevstrap.rbx.App
import org.json.JSONArray
import org.json.JSONObject
import java.lang.ref.WeakReference

/** Publishes the selected page only while a Nullstrap window has focus. */
object NullstrapFocusedPresence {
    private const val ROBLOX_IMAGE = "https://raw.githubusercontent.com/KohaPaws/Nullstrap/main/images/roblox-rpc.png"
    private const val NULLSTRAP_IMAGE = "https://raw.githubusercontent.com/KohaPaws/Nullstrap/main/app/src/main/res/drawable-xhdpi/chevstrap_icon.png"
    private const val PROJECT_URL = "https://github.com/KohaPaws/Nullstrap"

    private var owner: WeakReference<Activity>? = null
    private var page = "Launcher"

    fun setFocus(activity: Activity, focused: Boolean, currentPage: String) {
        if (focused) {
            owner = WeakReference(activity)
            page = currentPage
            refresh()
        } else if (owner?.get() === activity) {
            owner = null
            DiscordSocialPresence.setFocusedPresence(null)
        }
    }

    fun setPage(activity: Activity, currentPage: String) {
        if (owner?.get() !== activity) return
        page = currentPage
        refresh()
    }

    fun refresh() {
        val activity = owner?.get()
        if (activity == null || !App.config.data.discordShowNullstrapActivity ||
            !PrefsManager.isSdkMode() || !PrefsManager.isSdkInstalled() ||
            !DiscordSocialPresence.initialize(activity)
        ) {
            DiscordSocialPresence.setFocusedPresence(null)
            return
        }
        DiscordSocialPresence.setFocusedPresence(payload(page, App.config.data.discordShowNullstrapGithubButton).toString())
    }

    internal fun payload(currentPage: String, showGithubButton: Boolean): JSONObject {
        val activity = JSONObject()
            .put("name", "Roblox")
            .put("details", "Editing Nullstrap")
            .put("state", currentPage.ifBlank { "Launcher" }.take(128))
            .put("assets", JSONObject()
                .put("large_image", ROBLOX_IMAGE)
                .put("large_text", "Roblox")
                .put("small_image", NULLSTRAP_IMAGE)
                .put("small_text", "Nullstrap"))
        if (showGithubButton) {
            activity.put("buttons", JSONArray().put("Get Nullstrap"))
                .put("metadata", JSONObject().put("button_urls", JSONArray().put(PROJECT_URL)))
        }
        return activity
    }
}
