package com.chevstrap.rbx.integrations

import android.os.Handler
import android.os.Looper
import chevstrap.preference.PrefsManager
import com.chevstrap.rbx.App
import com.chevstrap.rbx.utility.DiscordErrors
import java.util.concurrent.CopyOnWriteArrayList

object RpcStatus {
    enum class State { DISABLED, SIGNED_OUT, IDLE, CHECKING, CONNECTING, CONNECTED, FAILED }

    @Volatile var live: State? = null
        private set
    @Volatile var probed: State? = null
        private set
    @Volatile var lastError: String? = null
        private set

    val scopeWarning: String? get() = null
    val displayError: String?
        get() = listOfNotNull(scopeWarning, lastError).distinct()
            .takeIf { it.isNotEmpty() }?.joinToString("\n\n")
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private val main = Handler(Looper.getMainLooper())

    fun invalidate() { probed = null }
    fun resetSessionState() {
        live = null
        probed = null
        lastError = null
        notifyListeners()
    }
    fun setErrorMessage(message: String?) {
        lastError = message?.trim()?.takeIf { it.isNotEmpty() }
        notifyListeners()
    }
    fun reportFailure(rawMessage: String?, httpCode: Int? = null) {
        lastError = DiscordErrors.friendly(rawMessage, httpCode)
        live = State.FAILED
        notifyListeners()
    }
    fun clearErrorIfContains(fragment: String) {
        if (lastError?.contains(fragment, ignoreCase = true) == true) setErrorMessage(null)
    }
    fun addListener(listener: () -> Unit) { listeners += listener }
    fun removeListener(listener: () -> Unit) { listeners -= listener }
    fun setLive(state: State?) {
        live = state
        if (state == State.CONNECTED) lastError = null
        notifyListeners()
    }
    fun current(): State {
        if (!App.config.data.showGameActivity) return State.DISABLED
        if (!PrefsManager.hasDiscordSession()) return State.SIGNED_OUT
        live?.let { if (it != State.IDLE) return it }
        return probed ?: State.IDLE
    }
    fun probe(force: Boolean = false) {
        if (!App.config.data.showGameActivity || !PrefsManager.hasDiscordSession()) {
            notifyListeners()
            return
        }
        if (PrefsManager.isSdkAccountLinkEnabled()) {
            // Linked SDK presence does not depend on the selected installed app.
            probed = State.IDLE
            clearErrorIfContains("The selected Discord client is missing")
            notifyListeners()
            return
        }
        val installed = App.appContext?.let { DiscordClientApps.isSelectedInstalled(it) } == true
        probed = if (installed) State.IDLE else State.FAILED
        if (!installed) {
            lastError = "The selected Discord client is missing or disabled. Select an installed app in Discord SDK settings."
        } else if (lastError == "The selected Discord client is missing or disabled. Select an installed app in Discord SDK settings.") {
            lastError = null
        }
        notifyListeners()
    }
    private fun notifyListeners() {
        main.post { listeners.forEach { runCatching { it() } } }
    }
}
