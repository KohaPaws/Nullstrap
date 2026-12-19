package com.chevstrap.rbx.integrations

import chevstrap.gateway.DiscordWsImplementation
import chevstrap.gateway.DiscordWsManager
import chevstrap.preference.PrefsManager
import com.chevstrap.rbx.App
import com.chevstrap.rbx.enums.ServerType
import com.chevstrap.rbx.models.apis.roblox.ThumbnailRequest
import com.chevstrap.rbx.models.chevstrapRPC.Activity
import com.chevstrap.rbx.models.chevstrapRPC.Assets
import com.chevstrap.rbx.models.chevstrapRPC.Buttons
import com.chevstrap.rbx.models.chevstrapRPC.Metadata
import com.chevstrap.rbx.models.chevstrapRPC.Timestamps
import com.chevstrap.rbx.models.entities.ActivityData
import com.chevstrap.rbx.models.entities.ExternalAssetFetcher
import com.chevstrap.rbx.models.entities.UserDetails
import com.chevstrap.rbx.utility.Thumbnails
import com.chevstrap.rbx.utility.DiscordExternalAssets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlin.concurrent.Volatile
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentMap
import kotlin.time.Duration.Companion.milliseconds

class RobloxDiscordRPC(private val activityWatcher: ActivityWatcher) {
    private val externalAssetFetcher = ExternalAssetFetcher()
    private val gateway = DiscordWsManager().apply {
        setListener(object : DiscordWsImplementation.DiscordWsListener {
            override fun onReady(user: JSONObject?) {
                App.logger.writeLine("RobloxDiscordRPC::gateway", "Gateway ready")
                if (!PrefsManager.isSdkMode() && !PrefsManager.isOAuth2Mode() && user != null) {
                    com.chevstrap.rbx.utility.DiscordAccount.applyGatewayProfile(user)
                }
                RpcStatus.setLive(RpcStatus.State.CONNECTED)
            }
            override fun onDiagnostic(message: String) {
                App.logger.writeLine("RobloxDiscordRPC::gateway", message)
            }
            override fun matchesAuthenticatedProfileToken(token: String): Boolean? =
                com.chevstrap.rbx.utility.DiscordAccount.matchesLastGatewayProfileToken(token)
            override fun onPresenceUpdate() {
                App.logger.writeLine("RobloxDiscordRPC::gateway", "Presence update sent to gateway")
            }
            override fun onError(message: String, throwable: Throwable?) {
                val detail = message.ifBlank { throwable?.message.orEmpty() }
                App.logger.writeLine("RobloxDiscordRPC::gateway", "Gateway error: $detail")
                RpcStatus.setErrorMessage(
                    "Discord gateway error: ${detail.ifBlank { "Unknown error" }}"
                )
                RpcStatus.setLive(RpcStatus.State.FAILED)
            }
            override fun onConnectionEstablished() {
                App.logger.writeLine("RobloxDiscordRPC::gateway", "Gateway connection established")
                RpcStatus.setLive(RpcStatus.State.CONNECTING)
            }
            override fun onConnectionFailed() {
                App.logger.writeLine("RobloxDiscordRPC::gateway", "Gateway connection failed")
                RpcStatus.reportFailure("Could not connect to Discord.")
            }
            override fun onClose(reason: String, code: Int) {
                App.logger.writeLine("RobloxDiscordRPC::gateway", "Gateway closed: code=$code, reason=$reason")
                if (code == 4004) RpcStatus.reportFailure(reason, code)
                else RpcStatus.setLive(RpcStatus.State.CONNECTING)
            }
        })
    }
    private val presenceScope =
        CoroutineScope(
            SupervisorJob() + Dispatchers.IO
        )

    private val visibilityScope =
        CoroutineScope(
            SupervisorJob() + Dispatchers.IO
        )

    private var presenceJob: Job? = null
    private var visibilityJob: Job? = null

    private var isDisposed = false

    @Volatile
    private var isStopped = false
    private var isVisible = true

    private var currentPresence: String? = null
    private var currentGameStartTime: Long? = null

    @Volatile
    private var cachedIcons: Pair<ActivityData, PresenceImages>? = null
    private val assetUrlCache = ConcurrentHashMap<String, String>()

    private val rpcLock = Any()
    private val messageQueue = ArrayDeque<JSONObject>()

    private var overrideDetails: String? = null
    private var overrideState: String? = null
    private var overrideSmallImage: String? = null
    private var overrideSmallText: String? = null
    private var overrideLargeImage: String? = null
    private var overrideLargeText: String? = null
    private var overrideTimestampStart: Long? = null
    private var overrideTimestampEnd: Long? = null

    private val thumbnailCache:
            ConcurrentMap<String, String> =
        ConcurrentHashMap()

    private val lastRPCSignatures =
        HashMap<String, String>()

    private val jsonFormatter =
        Json {
            encodeDefaults = true
            ignoreUnknownKeys = true
            coerceInputValues = true
        }

    companion object {
        const val APPLICATION_ID =
            "1583574915775332394"
        private const val GATEWAY_APPLICATION_ID =
            "1530730297967120534"

        private const val MAX_THUMBNAIL_CACHE_SIZE =
            100

        private const val MAX_TEXT_LENGTH =
            128

        private const val RESET_VALUE =
            "<reset>"
    }

    data class PresenceImages(
        val large: String? = null,
        val small: String? = null
    )

    private data class CustomPresence(
        val details: String? = null,
        val state: String? = null,
        val smallImage: String? = null,
        val smallText: String? = null,
        val largeImage: String? = null,
        val largeText: String? = null,
        val timestampStart: Long? = null,
        val timestampEnd: Long? = null
    )

    private data class ButtonResult(
        val buttons: Buttons? = null,
        val metadata: Metadata? = null
    )

    fun isVisibleState(): Boolean =
        isVisible

    private fun presenceApplicationId(): String =
        if (PrefsManager.isSdkMode() || PrefsManager.isOAuth2Mode()) APPLICATION_ID
        else GATEWAY_APPLICATION_ID

    fun setCurrentGame() {
        if (
            isDisposed ||
            isStopped ||
            !App.config.data.showGameActivity
        ) {
            App.logger.writeLine(
                "RobloxDiscordRPC::setCurrentGame",
                "Skipped (disposed=$isDisposed, stopped=$isStopped, enabled=${App.config.data.showGameActivity})"
            )
            return
        }

        if (!activityWatcher.isInExperienceState()) {
            App.logger.writeLine("RobloxDiscordRPC::setCurrentGame", "Not in an experience, clearing game presence")
            presenceJob?.cancel()
            presenceJob = null
            resetCustomPresence()
            currentPresence = null
            currentGameStartTime = null
            cachedIcons = null
            updatePresence()
            return
        }

        presenceJob?.cancel()

        presenceJob =
            presenceScope.launch {
                try {
                    ensureActive()

                    val activityData =
                        activityWatcher.getActivityData()
                            ?: return@launch

                    App.logger.writeLine("RobloxDiscordRPC::setCurrentGame", "Switching presence to placeId=${activityData.placeId}, universeId=${activityData.universeId}, jobId=${activityData.jobId}, serverType=${activityData.serverType}")

                    drainMessageQueue()

                    val custom = snapshotCustomPresence()

                    val detailsData =
                        activityData.universeDetails?.data

                    val gameName =
                        detailsData?.name.orEmpty()

                    val details =
                        custom.details
                            ?: gameName.ifBlank {
                                "Playing Roblox"
                            }

                    val icons = cachedIcons?.takeIf { it.first === activityData }?.second ?: updatePresenceIconsAsync(activityData).also { cachedIcons = activityData to it }

                    ensureActive()

                    val smallImage: String?
                    val smallText: String?

                    if (
                        App.config.data.showRobloxAccount
                    ) {
                        val userDetails =
                            UserDetails.fetch(
                                activityData.userId
                            )

                        val displayName =
                            userDetails.data?.displayName

                        val userName =
                            userDetails.data?.name

                        smallImage =
                            icons.small

                        smallText =
                            if (
                                displayName.isNullOrBlank() ||
                                displayName == userName
                            ) {
                                "Playing on @$userName"
                            } else {
                                "Playing on $displayName @$userName"
                            }
                    } else {
                        smallImage =
                            resolveOverrideImage(custom.smallImage, icons.small)

                        smallText =
                            custom.smallText
                    }

                    val largeImage =
                        resolveOverrideImage(custom.largeImage, icons.large)

                    val assets =
                        Assets(
                            largeImage =
                                largeImage,
                            largeText =
                                custom.largeText,
                            smallImage =
                                smallImage,
                            smallText =
                                smallText
                        )

                    val creatorName =
                        detailsData?.creator?.name
                            ?.takeIf {
                                it.isNotBlank()
                            }
                            ?: "N/A"

                    val verifiedSuffix =
                        if (
                            detailsData?.creator
                                ?.hasVerifiedBadge == true
                        ) {
                            " ☑️"
                        } else {
                            ""
                        }

                    val reserved =
                        activityData.serverType ==
                                ServerType.RESERVED &&
                                activityData.rpcLaunchData
                                    .isNullOrEmpty()

                    val state =
                        custom.state
                            ?: if (reserved) {
                                "In a Reserved server"
                            } else {
                                "By $creatorName$verifiedSuffix"
                            }

                    if (currentGameStartTime == null) {
                        currentGameStartTime =
                            System.currentTimeMillis() / 1000L
                    }

                    val timestampStart = when (custom.timestampStart) {
                        null -> currentGameStartTime!! * 1000L
                        0L -> null
                        else -> custom.timestampStart
                    }

                    val timestampEnd = custom.timestampEnd?.takeIf { it != 0L }

                    val timestamps =
                        if (timestampStart == null && timestampEnd == null) {
                            null
                        } else {
                            Timestamps(
                                start = timestampStart,
                                end = timestampEnd
                            )
                        }

                    val buttons =
                        getButtonsInfo(
                            activityData
                        )

                    val presence =
                        Activity(
                            name = "Roblox",
                            type = 0,
                            applicationId =
                                presenceApplicationId(),
                            createdAt =
                                System.currentTimeMillis(),
                            details =
                                details,
                            state =
                                state,
                            timestamps =
                                timestamps,
                            assets =
                                assets,
                            buttons =
                                buttons.buttons?.items,
                            metadata =
                                buttons.metadata
                        )

                    ensureActive()

                    currentPresence =
                        jsonFormatter.encodeToString(
                            presence
                        )

                    App.logger.writeLine(
                        "RobloxDiscordRPC::setCurrentGame",
                        "Prepared Rich Presence: $currentPresence"
                    )

                    updatePresence()
                } catch (
                    e: CancellationException
                ) {
                    throw e
                } catch (
                    e: Exception
                ) {
                    App.logger.writeException(
                        "Failed to update Discord presence",
                        e
                    )
                }
            }
    }

    private suspend fun resolveOverrideImage(override: String?, original: String?): String? {
        if (override == null) return original
        if (override.isEmpty()) return null
        val url = if (override.all { it.isDigit() }) resolveAssetThumbnail(override) else override
        return url?.let { fetchCachedThumbnail(it) } ?: original
    }

    private fun resolveAssetThumbnail(assetId: String): String? {
        assetUrlCache[assetId]?.let { return it }
        return try {
            Thumbnails.getThumbnailUrl(ThumbnailRequest(targetId = assetId.toLong(), type = "Asset", size = "512x512", isCircular = false))?.also { assetUrlCache[assetId] = it }
        } catch (e: Exception) {
            App.logger.writeException("RobloxDiscordRPC::resolveAssetThumbnail", e)
            null
        }
    }

    private fun snapshotCustomPresence(): CustomPresence {
        synchronized(rpcLock) {
            return CustomPresence(
                details = overrideDetails,
                state = overrideState,
                smallImage = overrideSmallImage,
                smallText = overrideSmallText,
                largeImage = overrideLargeImage,
                largeText = overrideLargeText,
                timestampStart = overrideTimestampStart,
                timestampEnd = overrideTimestampEnd
            )
        }
    }

    private fun resetCustomPresence() {
        synchronized(rpcLock) {
            messageQueue.clear()
            lastRPCSignatures.clear()
            overrideDetails = null
            overrideState = null
            overrideSmallImage = null
            overrideSmallText = null
            overrideLargeImage = null
            overrideLargeText = null
            overrideTimestampStart = null
            overrideTimestampEnd = null
        }
    }

    private fun drainMessageQueue() {
        val pending = synchronized(rpcLock) {
            val items = messageQueue.toList()
            messageQueue.clear()
            items
        }

        if (pending.isEmpty()) {
            return
        }

        App.logger.writeLine(
            "RobloxDiscordRPC::drainMessageQueue",
            "Processing ${pending.size} queued RPC message(s)"
        )

        for (message in pending) {
            applyRichPresence(message)
        }
    }

    private fun resolveAsset(assetId: String): String {
        val value = assetId.trim()
        if (value.isBlank() || value == "null") {
            return value
        }
        if (value.startsWith("http://") || value.startsWith("https://")) {
            return value
        }
        val id = value.removePrefix("rbxassetid://").removePrefix("asset:")
        return if (id.isNotEmpty() && id.all { it.isDigit() }) id else value
    }

    private suspend fun updatePresenceIconsAsync(
        activityData: ActivityData
    ): PresenceImages {
        currentCoroutineContext().ensureActive()

        val gameThumbnail =
            Thumbnails.getThumbnailUrl(
                ThumbnailRequest(
                    targetId =
                        activityData.universeId,
                    type =
                        "GameIcon",
                    size =
                        "512x512",
                    isCircular =
                        false
                )
            )

        val profileThumbnail =
            if (
                App.config.data.showRobloxAccount
            ) {
                try {
                    val userDetails =
                        UserDetails.fetch(
                            activityData.userId
                        )

                    userDetails.thumbnail
                        ?.imageUrl
                        ?.let {
                            fetchCachedThumbnail(it)
                        }
                } catch (
                    e: CancellationException
                ) {
                    throw e
                } catch (
                    _: Exception
                ) {
                    null
                }
            } else {
                null
            }

        val large =
            gameThumbnail?.let {
                fetchCachedThumbnail(it)
            }

        return PresenceImages(
            large =
                large,
            small =
                profileThumbnail
        )
    }

    private fun getButtonsInfo(
        activityData: ActivityData
    ): ButtonResult {
        if (
            !App.config.data.allowActivityJoining
        ) {
            return ButtonResult()
        }

        val reserved =
            activityData.serverType ==
                    ServerType.RESERVED

        val hideJoin =
            reserved &&
                    activityData.rpcLaunchData
                        .isNullOrEmpty()

        val buttons =
            mutableListOf<String>()

        val urls =
            mutableListOf<String>()

        if (!hideJoin) {
            buttons += "Join Server"

            val deeplink = activityData.getInviteDeeplink("")
            urls += if (PrefsManager.isSdkMode() || PrefsManager.isOAuth2Mode()) {
                deeplink.replaceFirst("roblox://experiences/start", "https://www.roblox.com/games/start")
            } else deeplink
        }

        buttons += "See game page"

        urls +=
            "https://www.roblox.com/games/" +
                    activityData.rootPlaceId

        return ButtonResult(
            buttons =
                Buttons(buttons),
            metadata =
                Metadata(urls)
        )
    }

    fun processRPCMessage(
        message: JSONObject
    ) {
        if (isDisposed) {
            return
        }

        val command =
            message.optString("command")

        App.logger.writeLine(
            "RobloxDiscordRPC::processRPCMessage",
            "Received RPC command: '$command'"
        )

        when (command) {
            "SetRichPresence" ->
                processSetRichPresence(message)

            "SetLaunchData" ->
                processSetLaunchData(message)
        }
    }

    private fun processSetRichPresence(
        message: JSONObject
    ) {
        if (
            isDisposed ||
            !App.config.data.discordAllowCustomPresence
        ) {
            return
        }

        val data =
            message.optJSONObject("data")
                ?: return

        if (isDuplicateMessage("SetRichPresence", data)) {
            return
        }

        val queued = synchronized(rpcLock) {
            if (activityWatcher.getActivityData()?.universeDetails?.data == null) {
                messageQueue.addLast(message)
                true
            } else {
                false
            }
        }

        if (queued) {
            App.logger.writeLine(
                "RobloxDiscordRPC::processSetRichPresence",
                "Presence is not set, enqueuing message"
            )
            return
        }

        if (!applyRichPresence(message)) {
            return
        }

        if (
            activityWatcher.isInExperienceState()
        ) {
            setCurrentGame()
        }
    }

    private fun applyRichPresence(
        message: JSONObject
    ): Boolean {
        val tag = "RobloxDiscordRPC::applyRichPresence"

        if (!App.config.data.discordAllowCustomPresence) {
            return false
        }

        val data =
            message.optJSONObject("data")
                ?: return false

        val creator =
            activityWatcher.getActivityData()
                ?.universeDetails
                ?.data
                ?.creator

        if (
            App.config.data
                .discordVerifiedCustomPresenceOnly &&
            creator?.hasVerifiedBadge != true
        ) {
            App.logger.writeLine(tag, "Creator is not verified, ignoring custom presence")
            return false
        }

        synchronized(rpcLock) {
            readText(data, "details")?.let {
                overrideDetails = if (it == RESET_VALUE) null else it
            }

            readText(data, "state")?.let {
                overrideState = if (it == RESET_VALUE) null else it
            }

            readTimestamp(data, "timeStart", "timestampStart")?.let { overrideTimestampStart = if (it == 0L) 0L else it * 1000L }
            readTimestamp(data, "timeEnd", "timestampEnd")?.let { overrideTimestampEnd = if (it == 0L) 0L else it * 1000L }

            if (!App.config.data.showRobloxAccount) {
                data.optJSONObject("smallImage")?.let { image ->
                    when {
                        image.optBoolean("clear") -> overrideSmallImage = ""
                        image.optBoolean("reset") -> {
                            overrideSmallImage = null
                            overrideSmallText = null
                        }
                        else -> {
                            readAssetId(image)?.let { overrideSmallImage = it }
                            readText(image, "hoverText")?.let { overrideSmallText = it }
                        }
                    }
                }
            }

            data.optJSONObject("largeImage")?.let { image ->
                when {
                    image.optBoolean("clear") -> overrideLargeImage = ""
                    image.optBoolean("reset") -> {
                        overrideLargeImage = null
                        overrideLargeText = null
                    }
                    else -> {
                        readAssetId(image)?.let { overrideLargeImage = it }
                        readText(image, "hoverText")?.let { overrideLargeText = it }
                    }
                }
            }
        }

        App.logger.writeLine(tag, "Applied custom Rich Presence: $data")
        return true
    }

    private fun readTimestamp(data: JSONObject, vararg keys: String): Long? {
        val key = keys.firstOrNull { data.has(it) && !data.isNull(it) } ?: return null
        return data.optLong(key)
    }

    private fun readText(
        data: JSONObject,
        key: String
    ): String? {
        if (!data.has(key) || data.isNull(key)) {
            return null
        }

        val value =
            data.optString(key)

        if (value.length > MAX_TEXT_LENGTH) {
            App.logger.writeLine(
                "RobloxDiscordRPC::readText",
                "Value for '$key' cannot be longer than $MAX_TEXT_LENGTH characters"
            )
            return null
        }

        return value
    }

    private fun readAssetId(
        image: JSONObject
    ): String? {
        if (!image.has("assetId") || image.isNull("assetId")) {
            return null
        }

        return image.optString("assetId")
            .takeIf {
                it.isNotBlank() &&
                        it != "null"
            }
            ?.let(::resolveAsset)
    }

    private fun processSetLaunchData(
        message: JSONObject
    ) {
        if (isDisposed) {
            return
        }

        val data =
            message.optString("data")
                .takeIf {
                    it.isNotBlank()
                }
                ?: return

        if (data.length > 200) {
            return
        }

        activityWatcher.getActivityData()
            ?.rpcLaunchData = data

        if (
            activityWatcher.isInExperienceState()
        ) {
            setCurrentGame()
        }
    }

    private suspend fun fetchCachedThumbnail(
        url: String
    ): String? {
        thumbnailCache[url]?.let {
            return it
        }

        currentCoroutineContext().ensureActive()

        val externalUrl = DiscordExternalAssets.publicHttpsUrl(url)
        val result = if (externalUrl != null) {
            // Discord accepts external image URLs directly and proxies them.
            // This avoids the separate external-assets endpoint, which can
            // reject an otherwise working WebView session.
            externalUrl
        } else if (url.startsWith("http://", ignoreCase = true) ||
            url.startsWith("https://", ignoreCase = true)
        ) {
            null
        } else if (PrefsManager.isSdkMode() || PrefsManager.isOAuth2Mode()) {
            url
        } else {
            externalAssetFetcher.fetchMPOfUrl(presenceApplicationId(), url)
        }

        if (!result.isNullOrBlank()) {
            addToThumbnailCache(
                url,
                result
            )
        }

        return result
    }

    private fun isDuplicateMessage(
        command: String,
        data: JSONObject
    ): Boolean {
        synchronized(rpcLock) {
            val signature =
                data.toString()

            if (
                lastRPCSignatures[command] ==
                signature
            ) {
                return true
            }

            lastRPCSignatures[command] =
                signature

            return false
        }
    }

    fun setVisibility(
        visible: Boolean
    ) {
        if (isDisposed) {
            return
        }

        visibilityJob?.cancel()

        visibilityJob =
            visibilityScope.launch {
                delay(1000.milliseconds)

                if (isDisposed) {
                    return@launch
                }

                isVisible =
                    visible

                if (visible) {
                    setCurrentGame()
                } else {
                    clearRPC()
                }
            }
    }

    private fun updatePresence() {
        if (
            isDisposed ||
            !isVisible
        ) {
            return
        }

        if (
            currentPresence.isNullOrEmpty() ||
            !activityWatcher.isInExperienceState()
        ) {
            clearRPC()
            return
        }

        val presence =
            currentPresence
                ?: return

        App.logger.writeLine(
            "RobloxDiscordRPC::updatePresence",
            "Sending Rich Presence: $presence"
        )

        sendPresence(presence)
    }

    private fun sendPresence(presence: String) {
        if (!PrefsManager.hasDiscordSession()) {
            return
        }
        if (PrefsManager.isSdkMode() || PrefsManager.isOAuth2Mode()) {
            DiscordSocialPresence.update(presence)
        } else {
            val token = PrefsManager.getToken()
            val matchesProfile = com.chevstrap.rbx.utility.DiscordAccount.matchesLastGatewayProfileToken(token)
            App.logger.writeLine("RobloxDiscordRPC::gateway", "Gateway token matches successful profile login: ${matchesProfile ?: "unknown"}")
            gateway.setSession(token, PrefsManager.getStatus())
            gateway.setRPC(presence)
        }
    }

    private fun clearRPC() {
        currentPresence = null
        DiscordSocialPresence.clear()
        gateway.clearRPC()
    }

    fun stopRPC() {
        if (isDisposed) {
            return
        }

        isStopped = true

        App.logger.writeLine(
            "RobloxDiscordRPC::stopRPC",
            "Discord Rich Presence stopped"
        )

        visibilityJob?.cancel()
        presenceJob?.cancel()

        presenceJob = null
        visibilityJob = null

        currentPresence = null
        currentGameStartTime = null
        cachedIcons = null
        thumbnailCache.clear()

        resetCustomPresence()
        RpcStatus.setLive(RpcStatus.State.IDLE)

        DiscordSocialPresence.clear()
        gateway.clearRPC()
        gateway.stopRPC()
    }

    fun resumeRPC() {
        if (
            isDisposed ||
            !isStopped
        ) {
            App.logger.writeLine(
                "RobloxDiscordRPC::resumeRPC",
                "Skipped (disposed=$isDisposed, stopped=$isStopped)"
            )
            return
        }

        isStopped = false

        App.logger.writeLine(
            "RobloxDiscordRPC::resumeRPC",
            "Discord Rich Presence resumed"
        )

        if (
            activityWatcher.isInExperienceState() &&
            activityWatcher.getActivityData()?.universeDetails?.data != null
        ) {
            setCurrentGame()
        }
    }

    private fun addToThumbnailCache(
        key: String,
        value: String
    ) {
        synchronized(thumbnailCache) {
            if (
                thumbnailCache.size >=
                MAX_THUMBNAIL_CACHE_SIZE
            ) {
                thumbnailCache.keys
                    .firstOrNull()
                    ?.let {
                        if (it != key) {
                            thumbnailCache.remove(it)
                        }
                    }
            }

            thumbnailCache[key] =
                value
        }
    }

    fun dispose() {
        if (isDisposed) {
            return
        }

        stopRPC()

        isDisposed = true
        isVisible = false

        thumbnailCache.clear()

        presenceScope.cancel()
        visibilityScope.cancel()
    }
}
