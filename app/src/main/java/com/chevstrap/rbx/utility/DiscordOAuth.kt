package com.chevstrap.rbx.utility

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Base64
import chevstrap.preference.PrefsManager
import com.chevstrap.rbx.App
import com.chevstrap.rbx.CustomWatcher
import com.chevstrap.rbx.integrations.RpcStatus
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom

object DiscordOAuth {

    sealed class Result {
        data class Success(
            val user: DiscordAccount.User,
            val warning: String? = null
        ) : Result()

        data class Failure(val message: String) : Result()
    }

    private const val CLIENT_ID =
        "1583574915775332394"

    private const val REDIRECT_URI =
        "https://kohapaws.github.io/Nullstrap/callback"

    // Presence uses the installed Discord app via Social SDK, not OAuth RPC scopes.
    private const val SCOPES =
        "identify"

    private const val AUTHORIZE_URL =
        "https://discord.com/oauth2/authorize"

    private const val TOKEN_URL =
        "https://discord.com/api/oauth2/token"

    private const val USER_URL =
        "https://discord.com/api/users/@me"

    private const val REFRESH_SKEW_MS = 60_000L

    private val client = OkHttpClient()
    private val main = Handler(Looper.getMainLooper())
    private val secureRandom = SecureRandom()

    fun isOAuthCallback(uri: Uri?): Boolean {
        if (uri == null) return false
        if (!"nullstrap".equals(uri.scheme, ignoreCase = true)) return false
        if (!"oauth".equals(uri.host, ignoreCase = true)) return false
        return uri.path?.startsWith("/callback") == true
    }

    fun beginLogin(
        context: Context
    ): String? {
        return try {
            val verifier = randomUrlSafe(32)
            val state = randomUrlSafe(32)
            val scopes = SCOPES

            PrefsManager.setOAuthCodeVerifier(verifier)
            PrefsManager.setOAuthState(state)
            PrefsManager.setOAuthRequestedScopes(scopes)

            val uri = Uri.parse(AUTHORIZE_URL)
                .buildUpon()
                .appendQueryParameter("response_type", "code")
                .appendQueryParameter("client_id", CLIENT_ID)
                .appendQueryParameter("redirect_uri", REDIRECT_URI)
                .appendQueryParameter("scope", scopes)
                .appendQueryParameter("state", state)
                .appendQueryParameter("code_challenge", challenge(verifier))
                .appendQueryParameter("code_challenge_method", "S256")
                .appendQueryParameter("prompt", "consent")
                .build()

            App.logger.writeLine(
                "DiscordOAuth::beginLogin",
                "Opening Discord authorization with scopes='$scopes'"
            )

            val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            null
        } catch (_: ActivityNotFoundException) {
            "No browser is available to open Discord."
        } catch (e: Exception) {
            App.logger.writeException("DiscordOAuth::beginLogin", e)
            e.message?.takeIf { it.isNotBlank() } ?: "Could not open Discord sign-in."
        }
    }

    fun handleCallback(
        uri: Uri,
        onResult: (Result) -> Unit
    ) {
        Thread {
            val result = try {
                completeCallback(uri)
            } catch (e: Exception) {
                App.logger.writeException("DiscordOAuth::handleCallback", e)
                Result.Failure(friendlyNetworkMessage(e))
            }

            main.post { onResult(result) }
        }.start()
    }

    /**
     * Clears an OAuth2 session issued for a previous Discord application ID so
     * tokens cannot be reused after the client ID changes. Safe to call on startup.
     */
    fun resetSessionIfClientChanged(): Boolean {
        val storedClientId = PrefsManager.getOAuthClientId()
        if (storedClientId == CLIENT_ID) return false

        val hadSession = PrefsManager.hasDiscordSession()
        PrefsManager.setOAuthClientId(CLIENT_ID)
        if (PrefsManager.isOAuth2Mode() && hadSession) {
            PrefsManager.clearOAuthSession()
            App.logger.writeLine(
                "DiscordOAuth::resetSessionIfClientChanged",
                "Cleared OAuth2 session from previous client ID '$storedClientId'"
            )
            return true
        }
        return false
    }

    fun needsRefresh(): Boolean {
        if (!PrefsManager.isOAuth2Mode()) return false
        val token = PrefsManager.getOAuthAccessToken()
        if (token.isBlank()) {
            return PrefsManager.getOAuthRefreshToken().isNotBlank()
        }
        val expiresAt = PrefsManager.getOAuthTokenExpiresAt()
        return expiresAt > 0L &&
                System.currentTimeMillis() >= expiresAt - REFRESH_SKEW_MS
    }

    /**
     * Returns a usable token for the active Discord auth mode. In OAuth2 mode
     * this refreshes the access token when it is missing, expired, or about to
     * expire. Call from a background thread.
     */
    @Synchronized
    fun ensureValidDiscordTokenSync(forceRefresh: Boolean = false): String {
        if (!PrefsManager.isOAuth2Mode()) {
            return PrefsManager.getToken()
        }

        val currentToken = PrefsManager.getOAuthAccessToken()
        val expiresAt = PrefsManager.getOAuthTokenExpiresAt()
        val now = System.currentTimeMillis()
        val expiresSoon = expiresAt > 0L && now >= expiresAt - REFRESH_SKEW_MS
        val stillValid = currentToken.isNotBlank() &&
                (expiresAt <= 0L || now < expiresAt)

        if (currentToken.isNotBlank() && !expiresSoon && !forceRefresh) {
            return currentToken
        }

        val refreshToken = PrefsManager.getOAuthRefreshToken()
        if (refreshToken.isBlank()) {
            if (stillValid) return currentToken
            RpcStatus.setErrorMessage(
                "Discord session expired. Sign in again with Discord OAuth2."
            )
            return ""
        }

        return refreshAccessTokenLocked(refreshToken, currentToken, expiresAt, now)
    }

    private fun refreshAccessTokenLocked(
        refreshToken: String,
        oldToken: String,
        expiresAt: Long,
        now: Long
    ): String {
        return try {
            val response = post(
                TOKEN_URL,
                FormBody.Builder()
                    .add("client_id", CLIENT_ID)
                    .add("grant_type", "refresh_token")
                    .add("refresh_token", refreshToken)
                    .build()
            )
            val code = response.code
            val body = response.body.string()
            response.close()

            if (!response.isSuccessful) {
                App.logger.writeLine(
                    "DiscordOAuth::refresh",
                    "Token refresh failed ($code): $body"
                )
                val detail = DiscordErrors.extractMessage(body).ifBlank { body }
                val lower = detail.lowercase()
                val invalidGrant = code == 400 ||
                        code == 401 ||
                        lower.contains("invalid_grant") ||
                        lower.contains("invalid grant") ||
                        lower.contains("invalid token") ||
                        lower.contains("revoked")

                if (invalidGrant) {
                    PrefsManager.clearOAuthSession()
                    DiscordAccount.onTokenRefreshed()
                    CustomWatcher.stopRpc()
                    RpcStatus.setErrorMessage(
                        "Discord session expired or was revoked. Reconnect your Discord account."
                    )
                    return ""
                }

                val message = if (code == 429) {
                    "Discord rate limit reached while refreshing the session. Try again shortly."
                } else {
                    DiscordErrors.friendly(detail, code)
                }
                RpcStatus.setErrorMessage(message)

                return if (oldToken.isNotBlank() &&
                    (expiresAt <= 0L || System.currentTimeMillis() < expiresAt)
                ) {
                    oldToken
                } else {
                    ""
                }
            }

            val tokens = JSONObject(body)
            logTokenResponse("DiscordOAuth::refresh", tokens)
            val newToken = tokens.optString("access_token").orEmpty()
            if (newToken.isBlank()) {
                RpcStatus.setErrorMessage(
                    "Discord did not return a refreshed access token."
                )
                return ""
            }

            val newRefreshToken = tokens.optString("refresh_token")
                .orEmpty()
                .ifBlank { refreshToken }
            val expiresIn = tokens.optLong("expires_in", 0L)
            val newExpiresAt = if (expiresIn > 0L) {
                System.currentTimeMillis() + expiresIn * 1000L
            } else {
                0L
            }
            val returnedScope = tokens.optString("scope").orEmpty()
            val scopes = returnedScope.ifBlank { PrefsManager.getOAuthScopes() }

            PrefsManager.setOAuthAccessToken(newToken)
            PrefsManager.setOAuthRefreshToken(newRefreshToken)
            PrefsManager.setOAuthTokenExpiresAt(newExpiresAt)
            PrefsManager.setOAuthScopes(scopes)

            val missingScopes = DiscordErrors.missingRequiredScopes(scopes)
            if (missingScopes.isNotEmpty()) {
                RpcStatus.setErrorMessage(
                    "Discord sign-in is missing required permissions " +
                            "(missing ${missingScopes.joinToString(", ")}). " +
                            "Use WebView login to sign in without Rich Presence permissions."
                )
            } else {
                RpcStatus.setErrorMessage(null)
            }

            DiscordAccount.onTokenRefreshed()
            App.logger.writeLine(
                "DiscordOAuth::refresh",
                "Discord OAuth2 access token refreshed"
            )
            newToken
        } catch (e: Exception) {
            App.logger.writeException("DiscordOAuth::refresh", e)
            RpcStatus.setErrorMessage(friendlyNetworkMessage(e))
            if (oldToken.isNotBlank() && (expiresAt <= 0L || now < expiresAt)) {
                oldToken
            } else {
                ""
            }
        }
    }

    private fun completeCallback(uri: Uri): Result {
        val error = uri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            val requestedScopes = PrefsManager.getOAuthRequestedScopes()
            PrefsManager.clearOAuthPendingFlow()
            val description = uri.getQueryParameter("error_description").orEmpty()
            App.logger.writeLine(
                "DiscordOAuth::completeCallback",
                "Authorization error='$error' description='$description' requestedScopes='$requestedScopes'"
            )
            if (
                error.equals("invalid_scope", ignoreCase = true) &&
                DiscordErrors.containsAnyRpcScope(requestedScopes)
            ) {
                App.logger.writeLine(
                    "DiscordOAuth::completeCallback",
                    "Discord rejected restricted RPC scopes for this app"
                )
                return Result.Failure(
                    "Discord rejected an older sign-in request containing restricted RPC " +
                            "permissions. Start sign-in again; the Social SDK no longer needs them."
                )
            }
            return Result.Failure(
                if (error.equals("access_denied", ignoreCase = true)) {
                    "Discord sign-in was canceled."
                } else if (description.isBlank()) {
                    DiscordErrors.friendly(error)
                } else {
                    DiscordErrors.friendly("$error: $description")
                }
            )
        }

        val code = uri.getQueryParameter("code")
        if (code.isNullOrBlank()) {
            PrefsManager.clearOAuthPendingFlow()
            return Result.Failure("Discord did not return an authorization code.")
        }

        val state = uri.getQueryParameter("state")
        val expectedState = PrefsManager.getOAuthState()
        val verifier = PrefsManager.getOAuthCodeVerifier()
        PrefsManager.clearOAuthPendingFlow()

        if (expectedState.isBlank() || state.isNullOrBlank() || state != expectedState) {
            return Result.Failure(
                if (expectedState.isBlank()) {
                    "Discord sign-in session expired. Please try again."
                } else {
                    "Discord sign-in state did not match. Please try again."
                }
            )
        }

        if (verifier.isBlank()) {
            return Result.Failure("Discord sign-in session expired. Please try again.")
        }

        val tokenResponse = post(
            TOKEN_URL,
            FormBody.Builder()
                .add("client_id", CLIENT_ID)
                .add("grant_type", "authorization_code")
                .add("code", code)
                .add("redirect_uri", REDIRECT_URI)
                .add("code_verifier", verifier)
                .build()
        )

        val tokenCode = tokenResponse.code
        val tokenBody = tokenResponse.body.string()
        tokenResponse.close()

        if (!tokenResponse.isSuccessful) {
            App.logger.writeLine(
                "DiscordOAuth::completeCallback",
                "Token exchange failed ($tokenCode): $tokenBody"
            )
            return Result.Failure(tokenErrorMessage(tokenBody, tokenCode))
        }

        val tokens = JSONObject(tokenBody)
        logTokenResponse("DiscordOAuth::completeCallback", tokens)
        val accessToken = tokens.optString("access_token").orEmpty()
        if (accessToken.isBlank()) {
            return Result.Failure("Discord did not return an access token.")
        }

        val grantedScopes = tokens.optString("scope").orEmpty().trim()
        val missingScopes = DiscordErrors.missingRequiredScopes(grantedScopes)
        if (tokens.has("scope") && missingScopes.isNotEmpty()) {
            App.logger.writeLine(
                "DiscordOAuth::completeCallback",
                "Missing required scopes: ${missingScopes.joinToString(", ")}"
            )
            return Result.Failure(
                "Discord did not grant required permissions " +
                        "(missing ${missingScopes.joinToString(", ")}). " +
                        "Try again and approve all requested permissions."
            )
        }

        val refreshToken = tokens.optString("refresh_token").orEmpty()
        val expiresIn = tokens.optLong("expires_in", 0L)
        val expiresAt = if (expiresIn > 0L) {
            System.currentTimeMillis() + expiresIn * 1000L
        } else {
            0L
        }

        val profileRequest = Request.Builder()
            .url(USER_URL)
            .header("Authorization", "Bearer $accessToken")
            .header("Accept", "application/json")
            .build()

        client.newCall(profileRequest).execute().use { profileResponse ->
            if (!profileResponse.isSuccessful) {
                val body = profileResponse.body.string()
                val profileCode = profileResponse.code
                App.logger.writeLine(
                    "DiscordOAuth::completeCallback",
                    "Profile fetch failed ($profileCode): $body"
                )
                return Result.Failure(DiscordErrors.friendly(body, profileCode))
            }

            val profile = JSONObject(profileResponse.body.string())
            CustomWatcher.stopRpc()
            PrefsManager.setDiscordAuthMode(PrefsManager.AUTH_MODE_OAUTH2)
            PrefsManager.setOAuthAccessToken(accessToken)
            PrefsManager.setOAuthRefreshToken(refreshToken)
            PrefsManager.setOAuthTokenExpiresAt(expiresAt)
            PrefsManager.setOAuthScopes(grantedScopes)
            PrefsManager.setOAuthClientId(CLIENT_ID)
            RpcStatus.resetSessionState()
            val user = DiscordAccount.applyOAuthProfile(profile)
            return Result.Success(user)
        }
    }

    private fun logTokenResponse(
        tag: String,
        tokens: JSONObject
    ) {
        if (tokens.has("scope")) {
            App.logger.writeLine(
                tag,
                "Token API granted scope: '${tokens.optString("scope")}'"
            )
        } else {
            App.logger.writeLine(tag, "Token API response has no scope field")
        }

        val redacted = JSONObject(tokens.toString())
        if (redacted.has("access_token")) {
            redacted.put("access_token", "<redacted>")
        }
        if (redacted.has("refresh_token")) {
            redacted.put("refresh_token", "<redacted>")
        }
        App.logger.writeLine(tag, "Token API response: $redacted")
    }

    private fun post(
        url: String,
        body: FormBody
    ): okhttp3.Response {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .post(body)
            .build()
        return client.newCall(request).execute()
    }

    private fun tokenErrorMessage(
        body: String,
        code: Int
    ): String {
        val description = try {
            val json = JSONObject(body)
            json.optString("error_description").orEmpty()
                .ifBlank { json.optString("error").orEmpty() }
        } catch (_: Exception) {
            ""
        }

        if (description.equals("invalid grant", ignoreCase = true) ||
            description.equals("invalid_grant", ignoreCase = true)
        ) {
            return "Discord sign-in code expired. Please try again."
        }

        return DiscordErrors.friendly(
            description.ifBlank { body },
            code
        )
    }

    private fun friendlyNetworkMessage(e: Exception): String {
        val message = e.message?.takeIf { it.isNotBlank() }
            ?: return "Could not reach Discord. Check your connection and try again."
        return if (message.contains("failed to connect", ignoreCase = true) ||
            message.contains("timeout", ignoreCase = true) ||
            message.contains("unable to resolve", ignoreCase = true)
        ) {
            "Could not reach Discord. Check your connection and try again."
        } else {
            message
        }
    }

    private fun randomUrlSafe(byteCount: Int): String {
        val bytes = ByteArray(byteCount)
        secureRandom.nextBytes(bytes)
        return Base64.encodeToString(
            bytes,
            Base64.URL_SAFE or Base64.NO_WRAP
        ).trimEnd('=')
    }

    private fun challenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(
            digest,
            Base64.URL_SAFE or Base64.NO_WRAP
        ).trimEnd('=')
    }
}
