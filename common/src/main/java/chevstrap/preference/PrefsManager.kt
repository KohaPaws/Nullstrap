package chevstrap.preference

import android.content.Context
import android.util.Base64
import chevstrap.extensions.EncryptionManager

object PrefsManager {

    private lateinit var kv: FLKVManager

    fun initialize(
        context: Context
    ) {
        if (!::kv.isInitialized) {
            kv = FLKVManager.defaultFLKV(
                context.applicationContext
            )
            migrateLegacyOAuthSession()
            if (!isSdkMode()) setDiscordAuthMode(AUTH_MODE_SDK)
        }
    }

    private fun migrateLegacyOAuthSession() {
        runCatching {
            val mode = get(DISCORD_AUTH_MODE, "")
            val oauthToken = getEncrypted(OAUTH_ACCESS_TOKEN)
            val legacyToken = getEncrypted(TOKEN)
            val refreshToken = getEncrypted(OAUTH_REFRESH_TOKEN)

            if (mode.isBlank()) {
                if (legacyToken.isBlank() || refreshToken.isBlank()) return
                if (oauthToken.isBlank()) {
                    setEncrypted(OAUTH_ACCESS_TOKEN, legacyToken)
                }
                remove(TOKEN)
                set(DISCORD_AUTH_MODE, AUTH_MODE_OAUTH2)
                return
            }

            // Older OAuth2 builds left the bearer token in the WebView TOKEN slot.
            if (
                mode == AUTH_MODE_OAUTH2 &&
                oauthToken.isBlank() &&
                legacyToken.isNotBlank() &&
                refreshToken.isNotBlank()
            ) {
                setEncrypted(OAUTH_ACCESS_TOKEN, legacyToken)
                remove(TOKEN)
            }
        }
    }

    fun setToken(
        token: String
    ) {
        if (token.isEmpty()) {
            remove(TOKEN)
        } else {
            setEncrypted(
                TOKEN,
                token
            )
        }
    }

    fun getToken(): String =
        getEncrypted(
            TOKEN
        )

    fun clearToken() {
        remove(TOKEN)
    }

    fun setDiscordAuthMode(mode: String) {
        set(
            DISCORD_AUTH_MODE,
            when (mode) {
                AUTH_MODE_OAUTH2 -> AUTH_MODE_OAUTH2
                AUTH_MODE_SDK -> AUTH_MODE_SDK
                else -> AUTH_MODE_SDK
            }
        )
    }

    fun getDiscordAuthMode(): String =
        get(
            DISCORD_AUTH_MODE,
            AUTH_MODE_SDK
        )

    fun isOAuth2Mode(): Boolean =
        getDiscordAuthMode() == AUTH_MODE_OAUTH2

    fun isSdkMode(): Boolean = getDiscordAuthMode() == AUTH_MODE_SDK

    fun setSdkInstalled(installed: Boolean) = set(DISCORD_SDK_INSTALLED, installed)

    fun isSdkInstalled(): Boolean = get(DISCORD_SDK_INSTALLED, false)

    fun getDiscordClientPackage(): String = get(DISCORD_CLIENT_PACKAGE, "com.discord")

    fun setDiscordClientPackage(packageName: String) = set(DISCORD_CLIENT_PACKAGE, packageName)

    fun isSdkAccountLinkEnabled(): Boolean = get(SDK_LINK_ENABLED, false)
    fun setSdkAccountLinkEnabled(enabled: Boolean) = set(SDK_LINK_ENABLED, enabled)
    fun getSdkAccessToken(): String = getEncrypted(SDK_LINK_ACCESS_TOKEN)
    fun getSdkRefreshToken(): String = getEncrypted(SDK_LINK_REFRESH_TOKEN)
    fun getSdkTokenExpiry(): Long = get(SDK_LINK_EXPIRY, 0L)
    fun getSdkLinkedUsername(): String = get(SDK_LINK_USERNAME, "")
    fun setSdkLinkedUsername(username: String) = set(SDK_LINK_USERNAME, username)

    fun setSdkAccountTokens(access: String, refresh: String, expiresAt: Long) {
        setEncrypted(SDK_LINK_ACCESS_TOKEN, access)
        setEncrypted(SDK_LINK_REFRESH_TOKEN, refresh)
        set(SDK_LINK_EXPIRY, expiresAt)
    }

    fun clearSdkAccountLink() {
        remove(SDK_LINK_ENABLED)
        remove(SDK_LINK_ACCESS_TOKEN)
        remove(SDK_LINK_REFRESH_TOKEN)
        remove(SDK_LINK_EXPIRY)
        remove(SDK_LINK_USERNAME)
    }

    fun setOAuthAccessToken(token: String) {
        if (token.isEmpty()) {
            remove(OAUTH_ACCESS_TOKEN)
        } else {
            setEncrypted(
                OAUTH_ACCESS_TOKEN,
                token
            )
        }
    }

    fun getOAuthAccessToken(): String =
        getEncrypted(
            OAUTH_ACCESS_TOKEN
        )

    fun setOAuthClientId(clientId: String) {
        set(
            OAUTH_CLIENT_ID,
            clientId
        )
    }

    fun getOAuthClientId(): String =
        get(
            OAUTH_CLIENT_ID,
            ""
        )

    fun setOAuthScopes(scopes: String) {
        set(
            OAUTH_SCOPES,
            scopes
        )
    }

    fun getOAuthScopes(): String =
        get(
            OAUTH_SCOPES,
            ""
        )

    fun getActiveDiscordToken(): String =
        when {
            isSdkMode() -> ""
            isOAuth2Mode() -> getOAuthAccessToken()
            else -> getToken()
        }

    fun hasDiscordSession(): Boolean =
        (isSdkMode() && isSdkInstalled()) ||
                (!isSdkMode() && getActiveDiscordToken().isNotBlank()) ||
                (isOAuth2Mode() && getOAuthRefreshToken().isNotBlank())

    fun getDiscordAuthorizationHeader(): String {
        if (isSdkMode()) return ""
        if (!hasDiscordSession()) return ""
        return if (isOAuth2Mode()) {
            val token = getOAuthAccessToken()
            if (token.isBlank()) "" else "Bearer $token"
        } else {
            getToken()
        }
    }

    fun setOAuthState(state: String) {
        set(
            OAUTH_STATE,
            state
        )
    }

    fun getOAuthState(): String =
        get(
            OAUTH_STATE,
            ""
        )

    fun setOAuthCodeVerifier(verifier: String) {
        set(
            OAUTH_CODE_VERIFIER,
            verifier
        )
    }

    fun getOAuthCodeVerifier(): String =
        get(
            OAUTH_CODE_VERIFIER,
            ""
        )

    fun setOAuthRefreshToken(token: String) {
        if (token.isEmpty()) {
            remove(OAUTH_REFRESH_TOKEN)
        } else {
            setEncrypted(
                OAUTH_REFRESH_TOKEN,
                token
            )
        }
    }

    fun getOAuthRefreshToken(): String =
        getEncrypted(
            OAUTH_REFRESH_TOKEN
        )

    fun setOAuthTokenExpiresAt(expiresAt: Long) {
        set(
            OAUTH_TOKEN_EXPIRY,
            expiresAt
        )
    }

    fun getOAuthTokenExpiresAt(): Long =
        get(
            OAUTH_TOKEN_EXPIRY,
            0L
        )

    fun setOAuthRequestedScopes(scopes: String) {
        set(
            OAUTH_REQUESTED_SCOPES,
            scopes
        )
    }

    fun getOAuthRequestedScopes(): String =
        get(
            OAUTH_REQUESTED_SCOPES,
            ""
        )

    fun clearOAuthPendingFlow() {
        remove(OAUTH_STATE)
        remove(OAUTH_CODE_VERIFIER)
        remove(OAUTH_REQUESTED_SCOPES)
    }

    fun clearOAuthSession() {
        remove(OAUTH_ACCESS_TOKEN)
        remove(OAUTH_REFRESH_TOKEN)
        remove(OAUTH_TOKEN_EXPIRY)
        remove(OAUTH_SCOPES)
        clearOAuthPendingFlow()
    }

    fun clearDiscordSession() {
        clearOAuthSession()
        clearToken()
        clearDiscordProfileCache()
    }

    fun setDiscordProfileCache(value: String) {
        if (value.isBlank()) remove(DISCORD_PROFILE_CACHE)
        else setEncrypted(DISCORD_PROFILE_CACHE, value)
    }

    fun getDiscordProfileCache(): String = getEncrypted(DISCORD_PROFILE_CACHE)

    fun clearDiscordProfileCache() {
        remove(DISCORD_PROFILE_CACHE)
    }

    private fun setEncrypted(
        key: String,
        value: String
    ) {
        ensureInitialized()

        val encrypted = EncryptionManager.encrypt(
            value.toByteArray()
        )

        set(
            key,
            Base64.encodeToString(
                encrypted,
                Base64.NO_WRAP
            )
        )
    }

    private fun getEncrypted(
        key: String
    ): String {
        ensureInitialized()

        val encoded = get(
            key,
            ""
        )

        if (encoded.isEmpty()) {
            return ""
        }

        return try {
            val encrypted = Base64.decode(
                encoded,
                Base64.NO_WRAP
            )

            val decrypted = EncryptionManager.decrypt(
                encrypted
            )

            String(
                decrypted,
                Charsets.UTF_8
            )
        } catch (_: Throwable) {
            ""
        }
    }

    fun getStatus(): String {
        ensureInitialized()

        return get(
            STATUS,
            ""
        )
    }

    fun setStatus(
        status: String
    ) {
        ensureInitialized()

        set(
            STATUS,
            status
        )
    }

    operator fun set(
        key: String,
        value: Any?
    ): Boolean {
        ensureInitialized()

        return when (value) {
            is String? ->
                kv.encode(
                    key,
                    value
                )

            is Int ->
                kv.encode(
                    key,
                    value
                )

            is Boolean ->
                kv.encode(
                    key,
                    value
                )

            is Float ->
                kv.encode(
                    key,
                    value
                )

            is Long ->
                kv.encode(
                    key,
                    value
                )

            else ->
                throw UnsupportedOperationException(
                    "Not yet implemented"
                )
        }
    }

    private inline operator fun <reified T : Any> get(
        key: String,
        defaultValue: T? = null
    ): T {
        ensureInitialized()

        return when (T::class) {

            String::class ->
                kv.decodeString(
                    key,
                    defaultValue as String? ?: ""
                ) as T

            Int::class ->
                kv.decodeInt(
                    key,
                    defaultValue as? Int ?: -1
                ) as T

            Boolean::class ->
                kv.decodeBool(
                    key,
                    defaultValue as? Boolean ?: false
                ) as T

            Float::class ->
                kv.decodeFloat(
                    key,
                    defaultValue as? Float ?: -1f
                ) as T

            Long::class ->
                kv.decodeLong(
                    key,
                    defaultValue as? Long ?: -1L
                ) as T

            else ->
                throw UnsupportedOperationException(
                    "Not yet implemented"
                )
        }
    }

    fun remove(
        key: String
    ) {
        ensureInitialized()

        kv.removeValueForKey(
            key
        )
    }

    fun ensureInitialized() {
        check(::kv.isInitialized) {
            "PrefsManager is not initialized. Call PrefsManager.initialize(context) first."
        }
    }

    const val TOKEN = "token"
    const val STATUS = "status"
    const val DISCORD_AUTH_MODE = "discord_auth_mode"
    const val AUTH_MODE_OAUTH2 = "oauth2"
    const val AUTH_MODE_SDK = "sdk"
    const val DISCORD_SDK_INSTALLED = "discord_sdk_installed"
    const val DISCORD_CLIENT_PACKAGE = "discord_client_package"
    private const val SDK_LINK_ENABLED = "sdk_link_enabled"
    private const val SDK_LINK_ACCESS_TOKEN = "sdk_link_access_token"
    private const val SDK_LINK_REFRESH_TOKEN = "sdk_link_refresh_token"
    private const val SDK_LINK_EXPIRY = "sdk_link_expiry"
    private const val SDK_LINK_USERNAME = "sdk_link_username"
    const val DISCORD_PROFILE_CACHE = "discord_profile_cache"
    const val OAUTH_ACCESS_TOKEN = "oauth_access_token"
    const val OAUTH_CLIENT_ID = "oauth_client_id"
    const val OAUTH_SCOPES = "oauth_scopes"
    const val OAUTH_STATE = "oauth_state"
    const val OAUTH_CODE_VERIFIER = "oauth_code_verifier"
    const val OAUTH_REQUESTED_SCOPES = "oauth_requested_scopes"
    const val OAUTH_REFRESH_TOKEN = "oauth_refresh_token"
    const val OAUTH_TOKEN_EXPIRY = "oauth_token_expiry"
}
