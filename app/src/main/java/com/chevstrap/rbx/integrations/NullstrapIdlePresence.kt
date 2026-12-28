package com.chevstrap.rbx.integrations

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import chevstrap.preference.PrefsManager
import com.chevstrap.rbx.App
import com.chevstrap.rbx.WatcherService
import com.chevstrap.rbx.models.entities.ActivityData
import org.json.JSONArray
import org.json.JSONObject
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Tracks app visibility and never replaces a detected Roblox game. */
object NullstrapIdlePresence {
    private const val ROBLOX_IMAGE = "https://raw.githubusercontent.com/KohaPaws/Nullstrap/main/images/roblox-rpc.png"
    private const val PROJECT_URL = "https://github.com/KohaPaws/Nullstrap"
    private val main = Handler(Looper.getMainLooper())
    private val activities = WeakHashMap<Activity, Boolean>()
    private var lastActivity: WeakReference<Activity>? = null
    private var installed = false
    private val delayedRefresh = Runnable { refreshNow() }

    fun install(application: Application) {
        if (installed) return
        installed = true
        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) { activities[activity] = false }
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityResumed(activity: Activity) {
                activities[activity] = true
                lastActivity = WeakReference(activity)
                main.removeCallbacks(delayedRefresh)
                if (App.config.data.discordShowNullstrapActivity && PrefsManager.isSdkMode() && PrefsManager.isSdkInstalled()) {
                    DiscordSocialPresence.initialize(activity)
                    WatcherService.start(activity.applicationContext)
                }
                refreshNow()
            }
            override fun onActivityPaused(activity: Activity) { activities[activity] = false; scheduleRefresh() }
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) {
                activities.remove(activity)
                if (lastActivity?.get() === activity) lastActivity = activities.keys.firstOrNull()?.let { WeakReference(it) }
                scheduleRefresh()
            }
        })
        ExperienceSessionBus.addListener(object : ExperienceSessionBus.Listener {
            override fun onSessionStarted(data: ActivityData) { main.post { refreshNow() } }
            override fun onSessionEnded(data: ActivityData, reason: ExperienceSessionBus.EndReason) { main.post { scheduleRefresh() } }
        })
    }

    private fun scheduleRefresh() {
        main.removeCallbacks(delayedRefresh)
        main.postDelayed(delayedRefresh, 500L)
    }

    fun refresh() {
        if (Looper.myLooper() == Looper.getMainLooper()) refreshNow() else main.post { refreshNow() }
    }

    private fun refreshNow() {
        val foreground = activities.values.any { it }
        val activity = lastActivity?.get() ?: activities.keys.firstOrNull()
        val eligible = IdlePresenceRules.shouldShow(App.config.data.discordShowNullstrapActivity, activity != null, foreground, ExperienceSessionBus.hasActiveSession())
        if (!eligible || activity == null || !PrefsManager.isSdkMode() || !PrefsManager.isSdkInstalled() ||
            !DiscordSocialPresence.initialize(activity)) {
            DiscordSocialPresence.setIdlePresence(null)
            return
        }
        DiscordSocialPresence.setIdlePresence(payload(App.config.data.discordShowNullstrapGithubButton).toString())
    }

    internal fun payload(showGithubButton: Boolean): JSONObject {
        val activity = JSONObject()
            .put("name", "Roblox")
            .put("details", "In the Roblox app")
            .put("assets", JSONObject().put("large_image", ROBLOX_IMAGE).put("large_text", "Roblox"))
        if (showGithubButton) {
            activity.put("buttons", JSONArray().put("Get Nullstrap"))
                .put("metadata", JSONObject().put("button_urls", JSONArray().put(PROJECT_URL)))
        }
        return activity
    }
}
