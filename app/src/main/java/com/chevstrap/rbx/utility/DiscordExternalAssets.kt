package com.chevstrap.rbx.utility

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

object DiscordExternalAssets {
    /** Only forward HTTPS image URLs without embedded credentials to Discord. */
    fun publicHttpsUrl(value: String): String? {
        val url = value.toHttpUrlOrNull() ?: return null
        return url.takeIf {
            it.scheme == "https" && it.username.isEmpty() && it.password.isEmpty()
        }?.toString()
    }
}
