package chevstrap.gateway

import org.json.JSONObject

class DiscordWsManager {

    private var implementation: DiscordWsImplementation? = null

    @Volatile private var listener:
            DiscordWsImplementation.DiscordWsListener? = null
    @Volatile private var profileListener:
            DiscordWsImplementation.DiscordWsListener? = null

    private val sharedListener = object : DiscordWsImplementation.DiscordWsListener {
        override fun onReady(user: JSONObject?) {
            profileListener?.onReady(user)
            listener?.onReady(user)
        }
        override fun onPresenceUpdate() {
            listener?.onPresenceUpdate()
        }
        override fun onError(message: String, throwable: Throwable?) {
            profileListener?.onError(message, throwable)
            listener?.onError(message, throwable)
        }
        override fun onConnectionEstablished() {
            profileListener?.onConnectionEstablished()
            listener?.onConnectionEstablished()
        }
        override fun onConnectionFailed() {
            profileListener?.onConnectionFailed()
            listener?.onConnectionFailed()
        }
        override fun onClose(reason: String, code: Int) {
            profileListener?.onClose(reason, code)
            listener?.onClose(reason, code)
        }
        override fun onDiagnostic(message: String) {
            profileListener?.onDiagnostic(message)
            listener?.onDiagnostic(message)
        }
        override fun matchesAuthenticatedProfileToken(token: String): Boolean? =
            listener?.matchesAuthenticatedProfileToken(token)
    }

    private var token: String? = null
    private var status: String? = null

    fun setListener(
        listener: DiscordWsImplementation.DiscordWsListener?
    ) {
        this.listener = listener
    }

    fun setProfileListener(listener: DiscordWsImplementation.DiscordWsListener?) {
        profileListener = listener
    }

    @Synchronized
    private fun create(): DiscordWsImplementation {
        return implementation
            ?: DiscordWsImplementation().also {
                it.setListener(sharedListener)

                token?.let { value ->
                    it.token = value
                }

                status?.let { value ->
                    it.status = value
                }

                implementation = it
            }
    }

    @Synchronized
    fun getUserInfo(
        callback: (JSONObject?) -> Unit
    ) {
        create().startUserInfo(callback)
    }

    @Synchronized
    fun setSession(
        tokenVal: String,
        statusVal: String
    ) {
        if (token != null && token != tokenVal) {
            stopRPC()
        }
        token = tokenVal
        status = statusVal

        implementation?.apply {
            token = tokenVal
            status = statusVal
        }
    }

    @Synchronized
    fun setRPC(
        activityRPC: String
    ) {
        create().setPresence(activityRPC)
    }

    @Synchronized
    fun clearRPC() {
        implementation?.clearPresence()
    }

    @Synchronized
    fun stopRPC() {
        implementation?.stop()
        implementation = null
    }

    @Synchronized
    fun clearSession() {
        stopRPC()
        token = null
        status = null
        profileListener = null
    }
}
