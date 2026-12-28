package com.chevstrap.rbx.integrations

import android.app.Activity
import android.net.Uri
import android.os.Handler
import android.os.Looper
import chevstrap.preference.PrefsManager
import com.chevstrap.rbx.App
import com.discord.socialsdk.DiscordSocialSdkInit
import com.chevstrap.rbx.utility.DiscordAccount
import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArrayList

/** SDK Rich Presence can use the Discord app session or an explicitly linked account. */
object DiscordSocialPresence {
    private val main = Handler(Looper.getMainLooper())
    private var initialized = false
    private var started = false
    private var generation = 0L
    private var pending = false
    private var linkedReady = false
    private var linking = false
    private var linkError: String? = null
    private var lastPresence: String? = null
    private val presence = PresenceSelection()
    private val linkListeners = CopyOnWriteArrayList<() -> Unit>()

    fun isAccountLinkEnabled(): Boolean = PrefsManager.isSdkAccountLinkEnabled()
    fun isLinkedReady(): Boolean = linkedReady
    fun isLinking(): Boolean = linking
    fun accountLinkError(): String? = linkError
    fun linkedUsername(): String = PrefsManager.getSdkLinkedUsername()
    fun addLinkListener(listener: () -> Unit) { linkListeners.add(listener) }
    fun removeLinkListener(listener: () -> Unit) { linkListeners.remove(listener) }
    private fun notifyLinkListeners() {
        DiscordAccount.onSdkAccountChanged()
        linkListeners.forEach { runCatching { it() } }
    }

    private fun startNative() {
        if (started) return
        nativeStart(RobloxDiscordRPC.APPLICATION_ID.toLong())
        started = true
        main.post(pump)
    }

    private fun resumeLinkedAccount() {
        if (!isAccountLinkEnabled() || linking || linkedReady) return
        val access = PrefsManager.getSdkAccessToken()
        val refresh = PrefsManager.getSdkRefreshToken()
        if (access.isBlank() || refresh.isBlank()) {
            linkError = "Link your Discord account to use this mode."
            notifyLinkListeners()
            return
        }
        startNative()
        linking = true
        linkError = null
        notifyLinkListeners()
        nativeResumeLink(access, refresh, PrefsManager.getSdkTokenExpiry() <= System.currentTimeMillis() + 60_000L)
    }

    fun linkAccount(activity: Activity) {
        if (!initialize(activity)) return
        if (linking) return
        stopNative()
        PrefsManager.setSdkAccountLinkEnabled(true)
        PrefsManager.setSdkLinkedUsername("")
        PrefsManager.setSdkLinkedAvatarUrl("")
        linkError = null
        linking = true
        startNative()
        notifyLinkListeners()
        try {
            nativeBeginLink()
        } catch (e: Throwable) {
            linking = false
            linkError = "Could not start Discord authorization."
            RpcStatus.reportFailure(linkError)
            notifyLinkListeners()
        }
    }

    fun unlinkAccount() {
        stopNative()
        PrefsManager.clearSdkAccountLink()
        linkError = null
        notifyLinkListeners()
        main.post { lastPresence?.let(::publish) }
    }

    private fun handleLinkEvent(event: String): Boolean {
        when {
            event == "AUTH_TOKENS" -> {
                val tokens = nativeTakeAccountTokens()
                val expires = tokens?.getOrNull(2)?.toLongOrNull() ?: 0L
                if (tokens == null || tokens.size < 3 || tokens[0].isBlank() || tokens[1].isBlank() || expires <= 0) {
                    linkError = "Discord did not return a usable account session."
                    linking = false
                    RpcStatus.reportFailure(linkError)
                } else {
                    PrefsManager.setSdkAccountTokens(tokens[0], tokens[1], System.currentTimeMillis() + expires * 1000L)
                }
                notifyLinkListeners()
                return true
            }
            event == "AUTH_READY" -> {
                linkedReady = true
                linking = false
                linkError = null
                RpcStatus.setLive(RpcStatus.State.CONNECTED)
                notifyLinkListeners()
                lastPresence?.let(::publish)
                return true
            }
            event.startsWith("AUTH_USER:") -> {
                PrefsManager.setSdkLinkedUsername(event.removePrefix("AUTH_USER:"))
                notifyLinkListeners()
                return true
            }
            event.startsWith("AUTH_AVATAR:") -> {
                val url = event.removePrefix("AUTH_AVATAR:")
                val parsed = runCatching { Uri.parse(url) }.getOrNull()
                if (parsed?.scheme == "https" && parsed.host == "cdn.discordapp.com") {
                    PrefsManager.setSdkLinkedAvatarUrl(url)
                    notifyLinkListeners()
                }
                return true
            }
            event.startsWith("AUTH_ERROR:") -> {
                linkedReady = false
                linking = false
                linkError = event.removePrefix("AUTH_ERROR:")
                RpcStatus.reportFailure(linkError)
                notifyLinkListeners()
                return true
            }
            else -> return false
        }
    }
    private val pump = object : Runnable {
        override fun run() {
            if (!started) return
            try {
                var result = nativePoll()
                while (result != null) {
                    if (handleLinkEvent(result)) {
                        result = nativePoll()
                        continue
                    }
                    val id = result.substringBefore(':').toLongOrNull()
                    val message = result.substringAfter(':')
                    if (id == generation) {
                        pending = false
                        if (message == "OK") RpcStatus.setLive(RpcStatus.State.CONNECTED)
                        else RpcStatus.reportFailure("Discord Social SDK: $message")
                    }
                    result = nativePoll()
                }
                main.postDelayed(this, 50)
            } catch (e: Throwable) {
                stopNative()
                if (isAccountLinkEnabled()) {
                    linkError = "Discord account connection stopped. Try linking again."
                    notifyLinkListeners()
                }
                RpcStatus.reportFailure("Discord Social SDK failed: ${e.message}")
            }
        }
    }

    fun initialize(activity: Activity): Boolean {
        if (!PrefsManager.isSdkMode() || !DiscordSdkDownload.isInstalled(activity)) return false
        return try {
            if (!initialized) {
                System.load(DiscordSdkDownload.library(activity).absolutePath)
                System.loadLibrary("nullstrap_discord")
                initialized = true
            }
            DiscordSocialSdkInit.setEngineActivity(activity)
            if (isAccountLinkEnabled()) resumeLinkedAccount()
            true
        } catch (e: Throwable) {
            initialized = false
            App.logger.writeLine("DiscordSocialPresence", "SDK initialization failed: $e")
            RpcStatus.reportFailure("Discord Social SDK could not start: ${e.message}")
            false
        }
    }

    fun update(json: String) = main.post {
        presence.game = json
        publish(json)
    }

    fun setIdlePresence(json: String?) = main.post {
        if (presence.idle == json) return@post
        presence.idle = json
        if (presence.game == null) {
            val selected = presence.current()
            if (selected == null) clearPublished() else publish(selected)
        }
    }

    private fun publish(json: String) {
        lastPresence = json
        if (!initialized || !PrefsManager.isSdkMode() || !PrefsManager.isSdkInstalled()) {
            RpcStatus.reportFailure("Open Nullstrap before starting Discord Rich Presence.")
            return
        }
        try {
            if (isAccountLinkEnabled() && !linkedReady) {
                if (!linking && linkError == null) resumeLinkedAccount()
                return
            }
            startNative()
            val activity = JSONObject(json)
            val assets = activity.optJSONObject("assets")
            val timestamps = activity.optJSONObject("timestamps")
            val buttons = activity.optJSONArray("buttons")
            val urls = activity.optJSONObject("metadata")?.optJSONArray("button_urls")
            val values = arrayOf(
                activity.optString("name", "Roblox"),
                activity.optString("details", ""),
                activity.optString("state", ""),
                assets?.optString("large_image", "").orEmpty(),
                assets?.optString("large_text", "").orEmpty(),
                assets?.optString("small_image", "").orEmpty(),
                assets?.optString("small_text", "").orEmpty(),
                buttons?.optString(0, "").orEmpty(),
                urls?.optString(0, "").orEmpty(),
                buttons?.optString(1, "").orEmpty(),
                urls?.optString(1, "").orEmpty()
            ).map { if (it == "null") "" else it }.toTypedArray()
            val request = ++generation
            pending = true
            RpcStatus.setLive(RpcStatus.State.CONNECTING)
            nativeUpdate(values, (timestamps?.optLong("start") ?: 0L) / 1000,
                (timestamps?.optLong("end") ?: 0L) / 1000, request)
            main.postDelayed({
                if (pending && request == generation) {
                    pending = false
                    RpcStatus.reportFailure(
                        "Discord did not accept the presence update. Make sure the Discord app is installed and signed in."
                    )
                }
            }, 15_000)
        } catch (e: Throwable) {
            RpcStatus.reportFailure("Discord Social SDK failed: ${e.message}")
        }
    }

    fun clear() = main.post {
        presence.game = null
        val selected = presence.current()
        if (selected == null) clearPublished() else publish(selected)
    }

    private fun clearPublished() {
        lastPresence = null
        generation++
        pending = false
        if (started) runCatching { nativeClear() }
    }

    /** Called on the main thread before removing the downloaded library. */
    fun stopForUninstall() {
        stopNative()
        notifyLinkListeners()
    }

    private fun stopNative() {
        generation++
        pending = false
        main.removeCallbacks(pump)
        if (started) runCatching { nativeStop() }
        started = false
        linking = false
        linkedReady = false
    }

    private external fun nativeStart(appId: Long)
    private external fun nativeBeginLink()
    private external fun nativeResumeLink(access: String, refresh: String, shouldRefresh: Boolean)
    private external fun nativeTakeAccountTokens(): Array<String>?
    private external fun nativeUpdate(values: Array<String>, start: Long, end: Long, request: Long)
    private external fun nativeClear()
    private external fun nativeStop()
    private external fun nativePoll(): String?
}
