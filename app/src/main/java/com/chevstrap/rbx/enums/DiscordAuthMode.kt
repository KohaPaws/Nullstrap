package com.chevstrap.rbx.enums

import android.content.Context
import androidx.annotation.StringRes
import chevstrap.preference.PrefsManager
import com.chevstrap.rbx.R

enum class DiscordAuthMode(
    @JvmField val key: String,
    @StringRes val labelRes: Int
) {
    SDK(
        PrefsManager.AUTH_MODE_SDK,
        R.string.enum_discord_auth_mode_oauth2
    );

    fun label(context: Context?): String =
        "Discord SDK"

    companion object {
        fun fromKey(key: String?): DiscordAuthMode =
            SDK

        fun normalizeKey(key: String?): String =
            SDK.key
    }
}
