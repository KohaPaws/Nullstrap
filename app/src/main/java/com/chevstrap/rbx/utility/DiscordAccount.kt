package com.chevstrap.rbx.utility

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import chevstrap.preference.PrefsManager
import com.chevstrap.rbx.App
import com.chevstrap.rbx.CustomWatcher
import com.chevstrap.rbx.integrations.RpcStatus
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

object DiscordAccount {

    data class User(val username: String, val discriminator: String, val avatarUrl: String) {
        val displayName: String get() = if (discriminator.isEmpty() || discriminator == "0") username else "$username#$discriminator"
    }

    private const val USER_URL = "https://discord.com/api/users/@me"

    private val executor = Executors.newSingleThreadExecutor()
    private val tokenExecutor = Executors.newSingleThreadExecutor()
    private val httpClient = OkHttpClient()
    private val main = Handler(Looper.getMainLooper())
    private val listeners = mutableSetOf<() -> Unit>()
    private var avatarCache: Pair<String, Bitmap>? = null
    @Volatile private var fetching = false
    @Volatile private var profileRetryAfter = 0L
    @Volatile var profileFromCache = false
        private set
    val profileLoadFailed: Boolean
        get() = current() == null && System.currentTimeMillis() < profileRetryAfter

    private const val PROFILE_RETRY_DELAY_MS = 60_000L

    val isSignedIn: Boolean get() = PrefsManager.hasDiscordSession()

    val isSessionExpired: Boolean get() {
        if (!isSignedIn) return false
        if (!PrefsManager.isOAuth2Mode()) return false
        val expiresAt = PrefsManager.getOAuthTokenExpiresAt()
        return expiresAt > 0L && System.currentTimeMillis() >= expiresAt
    }

    fun current(): User? {
        if (!isSignedIn) return null
        if (PrefsManager.isSdkMode()) {
            val name = if (PrefsManager.isSdkAccountLinkEnabled()) {
                PrefsManager.getSdkLinkedUsername().trim().ifBlank { "Linked account" }
            } else {
                "Discord app"
            }
            val avatar = if (PrefsManager.isSdkAccountLinkEnabled()) PrefsManager.getSdkLinkedAvatarUrl() else ""
            return User(name, "", avatar)
        }
        if (App.userData.isBlank()) restoreProfileCache()
        val parts = App.userData.split("#", limit = 3)
        val username = parts.getOrNull(0).orEmpty().trim()
        if (username.isEmpty()) return null
        return User(username, parts.getOrNull(1).orEmpty().trim(), parts.getOrNull(2).orEmpty().trim())
    }

    fun addListener(listener: () -> Unit) = synchronized(listeners) { listeners.add(listener) }

    fun removeListener(listener: () -> Unit) = synchronized(listeners) { listeners.remove(listener) }

    private fun notifyListeners() {
        val snapshot = synchronized(listeners) { listeners.toList() }
        main.post { snapshot.forEach { it() } }
    }

    fun onSdkAccountChanged() = notifyListeners()

    fun onTokenRefreshed() {
        RpcStatus.invalidate()
        notifyListeners()
    }

    fun resetCachedState() {
        profileRetryAfter = 0L
        profileFromCache = false
        App.userData = ""
        avatarCache = null
        RpcStatus.invalidate()
        notifyListeners()
    }

    fun applyOAuthProfile(profile: JSONObject): User {
        val id = profile.optString("id").orEmpty()
        val username = profile.optString("username").orEmpty()
        val avatar = profile.optString("avatar").orEmpty().let {
            if (it.isBlank() || it == "null") "" else it
        }
        val avatarUrl = if (avatar.isNotBlank()) {
            "https://cdn.discordapp.com/avatars/$id/$avatar.png"
        } else {
            "https://cdn.discordapp.com/embed/avatars/${
                runCatching { (id.toLong() shr 22).rem(6).toInt() }.getOrDefault(0)
            }.png"
        }
        val discriminator = profile.optString("discriminator").orEmpty()
            .let { if (it.isBlank() || it == "0") "" else it }

        App.userData = "$username#$discriminator#$avatarUrl"
        profileFromCache = false
        saveProfileCache(User(username, discriminator, avatarUrl))
        profileRetryAfter = 0L
        avatarCache = null
        RpcStatus.invalidate()
        notifyListeners()
        return User(username, discriminator, avatarUrl)
    }

    private fun tokenFingerprint(token: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(token.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 255) }

    private fun saveProfileCache(user: User) {
        val token = PrefsManager.getActiveDiscordToken()
        if (token.isBlank() || user.username.isBlank() || PrefsManager.isSdkMode()) return
        runCatching {
            val json = JSONObject()
                .put("mode", PrefsManager.getDiscordAuthMode())
                .put("token_fingerprint", tokenFingerprint(token))
                .put("username", user.username)
                .put("discriminator", user.discriminator)
                .put("avatar_url", user.avatarUrl)
            PrefsManager.setDiscordProfileCache(json.toString())
        }.onFailure { App.logger.writeException("DiscordAccount::saveProfileCache", it as? Exception ?: Exception(it)) }
    }

    private fun restoreProfileCache() {
        val token = PrefsManager.getActiveDiscordToken()
        if (token.isBlank()) return
        runCatching {
            val raw = PrefsManager.getDiscordProfileCache()
            if (raw.isBlank()) return
            val json = JSONObject(raw)
            if (json.optString("mode") != PrefsManager.getDiscordAuthMode() ||
                json.optString("token_fingerprint") != tokenFingerprint(token)
            ) return
            val username = json.optString("username").trim()
            if (username.isBlank()) return
            val discriminator = json.optString("discriminator")
            val avatarUrl = json.optString("avatar_url")
            App.userData = "$username#$discriminator#$avatarUrl"
            profileFromCache = true
            App.logger.writeLine("DiscordAccount::restoreProfileCache", "Restored saved Discord profile")
        }.onFailure { App.logger.writeException("DiscordAccount::restoreProfileCache", it as? Exception ?: Exception(it)) }
    }

    fun logout() {
        CustomWatcher.stopRpc()
        PrefsManager.clearDiscordSession()
        App.userData = ""
        profileFromCache = false
        profileRetryAfter = 0L
        avatarCache = null
        RpcStatus.resetSessionState()
        notifyListeners()
    }

    fun ensureLoaded(onDone: ((User?) -> Unit)? = null, force: Boolean = false) {
        DiscordOAuth.resetSessionIfClientChanged()
        if (PrefsManager.isSdkMode()) {
            main.post { onDone?.invoke(current()) }
            return
        }
        if (!isSignedIn) {
            main.post { onDone?.invoke(null) }
            return
        }
        if (force && profileRetryAfter != 0L) {
            profileRetryAfter = 0L
            notifyListeners()
        }
        if (!force && profileLoadFailed) {
            main.post { onDone?.invoke(null) }
            return
        }
        val refreshNeeded = DiscordOAuth.needsRefresh()
        if (!refreshNeeded && !force) {
            current()?.let { user ->
                main.post { onDone?.invoke(user) }
                return
            }
        }
        if (fetching) {
            if (onDone != null) {
                lateinit var once: () -> Unit
                once = { removeListener(once); onDone(current()) }
                addListener(once)
            }
            return
        }
        fetching = true
        tokenExecutor.execute {
            val token = try {
                DiscordOAuth.ensureValidDiscordTokenSync()
            } catch (e: Exception) {
                App.logger.writeException("DiscordAccount::ensureLoaded", e)
                ""
            }
            if (token.isBlank()) {
                fetching = false
                profileRetryAfter = System.currentTimeMillis() + PROFILE_RETRY_DELAY_MS
                main.post { onDone?.invoke(null) }
                notifyListeners()
                return@execute
            }

            val cached = current()
            if (cached != null && !force) {
                fetching = false
                main.post { onDone?.invoke(cached) }
                notifyListeners()
                return@execute
            }

            loadOAuthProfile(token, onDone)
        }
    }

    private data class ProfileFetchResult(
        val profile: JSONObject? = null,
        val errorBody: String? = null,
        val httpCode: Int? = null
    )

    private fun loadOAuthProfile(
        token: String,
        onDone: ((User?) -> Unit)?
    ) {
        val result = fetchOAuthProfile(token)
        fetching = false
        val profile = result.profile
        if (profile == null) {
            val raw = result.errorBody.orEmpty()
            App.logger.writeLine(
                "DiscordAccount::ensureLoaded",
                "OAuth2 profile request failed (${result.httpCode ?: "network"}): $raw"
            )
            RpcStatus.setErrorMessage(DiscordErrors.friendly(raw, result.httpCode))
            main.post { onDone?.invoke(null) }
            notifyListeners()
            return
        }

        RpcStatus.clearErrorIfContains("Could not load your Discord profile")
        RpcStatus.clearErrorIfContains("Could not reach Discord")
        RpcStatus.clearErrorIfContains("Could not connect to Discord")
        RpcStatus.clearErrorIfContains("Timed out")
        val user = applyOAuthProfile(profile)
        App.logger.writeLine(
            "DiscordAccount::ensureLoaded",
            "Loaded OAuth2 profile for ${user.username}"
        )
        main.post { onDone?.invoke(user) }
        notifyListeners()
    }

    private fun fetchOAuthProfile(
        token: String,
        allowRefreshRetry: Boolean = true
    ): ProfileFetchResult {
        val request = Request.Builder()
            .url(USER_URL)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .get()
            .build()

        return try {
            httpClient.newCall(request).execute().use { response ->
                val code = response.code
                val body = response.body.string()
                if (!response.isSuccessful) {
                    App.logger.writeLine(
                        "DiscordAccount::fetchOAuthProfile",
                        "GET $USER_URL failed ($code): ${body.take(1000)}"
                    )
                    if (
                        code == 401 &&
                        allowRefreshRetry &&
                        PrefsManager.getOAuthRefreshToken().isNotBlank()
                    ) {
                        val refreshed = try {
                            DiscordOAuth.ensureValidDiscordTokenSync(forceRefresh = true)
                        } catch (e: Exception) {
                            App.logger.writeException("DiscordAccount::fetchOAuthProfile", e)
                            ""
                        }
                        if (refreshed.isNotBlank()) {
                            App.logger.writeLine(
                                "DiscordAccount::fetchOAuthProfile",
                                "Retrying profile request with refreshed OAuth2 token"
                            )
                            return fetchOAuthProfile(refreshed, allowRefreshRetry = false)
                        }
                    }
                    ProfileFetchResult(null, body.ifBlank { "HTTP $code" }, code)
                } else {
                    App.logger.writeLine(
                        "DiscordAccount::fetchOAuthProfile",
                        "GET $USER_URL succeeded ($code): ${body.take(1000)}"
                    )
                    val json = runCatching { JSONObject(body) }.getOrNull()
                    when {
                        json == null -> ProfileFetchResult(
                            null,
                            "Invalid Discord profile response: ${body.take(500)}",
                            code
                        )
                        json.optString("id").isBlank() ||
                                json.optString("username").isBlank() -> ProfileFetchResult(
                            null,
                            "Incomplete Discord profile response: ${body.take(1000)}",
                            code
                        )
                        else -> ProfileFetchResult(json, null, code)
                    }
                }
            }
        } catch (e: Exception) {
            App.logger.writeException("DiscordAccount::fetchOAuthProfile", e)
            ProfileFetchResult(null, e.message ?: "Could not reach Discord.", null)
        }
    }

    fun loadAvatar(url: String, size: Int = 128, onLoaded: (Bitmap?) -> Unit) {
        avatarCache?.takeIf { it.first == url }?.let { cached ->
            onLoaded(cached.second)
            return
        }
        executor.execute {
            val bitmap = try {
                val separator = if ('?' in url) "&" else "?"
                val connection = (URL("$url${separator}size=$size").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5000
                    readTimeout = 5000
                    instanceFollowRedirects = true
                }
                connection.inputStream.use { BitmapFactory.decodeStream(it) }
            } catch (e: Exception) {
                App.logger.writeException("DiscordAccount::loadAvatar", e)
                null
            }
            if (bitmap != null) avatarCache = url to bitmap
            main.post { onLoaded(bitmap) }
        }
    }
}
