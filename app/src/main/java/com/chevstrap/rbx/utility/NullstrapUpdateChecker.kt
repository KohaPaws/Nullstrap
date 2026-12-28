package com.chevstrap.rbx.utility

import com.chevstrap.rbx.BuildConfig
import org.json.JSONObject

object NullstrapUpdateChecker {
    const val RELEASE_URL = "https://github.com/KohaPaws/Nullstrap/releases/latest"
    private const val API = "https://api.github.com/repos/KohaPaws/Nullstrap"

    fun latestRelease(): String? {
        val release = HTTPFetcher.getJson("$API/releases/latest", mapOf("User-Agent" to "Nullstrap/${BuildConfig.VERSION_NAME}")) as? JSONObject ?: return null
        return stableTag(release)
    }

    internal fun stableTag(release: JSONObject): String? {
        if (!release.has("draft") || release.optBoolean("draft", true) || !release.has("prerelease") || release.optBoolean("prerelease", true)) return null
        return release.optString("tag_name").takeIf { it.isNotBlank() }
    }

    fun latestNewerRelease(): String? = latestRelease()?.takeIf { isNewer(it, BuildConfig.VERSION_NAME) }

    fun isUpdateAvailable(): Boolean = latestNewerRelease() != null

    internal fun shouldNotify(release: String, installed: String, lastNotified: String?): Boolean =
        isNewer(release, installed) && (lastNotified.isNullOrBlank() || isNewer(release, lastNotified))

    internal fun shouldShowWarning(release: String, ignoredRelease: String?, ignoreCount: Int): Boolean =
        release != ignoredRelease || ignoreCount < 3

    internal fun isPreviewTester(id: String): Boolean = id in setOf(
        "552862591286771724", "567808001763704853", "1098248637789786165"
    )

    internal fun isNewer(release: String, installed: String): Boolean {
        fun parse(value: String): List<Int>? {
            val match = Regex("^[vV]?\\.?([0-9]+)\\.([0-9]+)\\.([0-9]+)$").matchEntire(value.trim()) ?: return null
            return match.groupValues.drop(1).map { it.toIntOrNull() ?: return null }
        }
        val latest = parse(release) ?: return false
        val current = parse(installed) ?: return false
        for (index in latest.indices) {
            if (latest[index] != current[index]) return latest[index] > current[index]
        }
        return false
    }
}
