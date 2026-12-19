package com.chevstrap.rbx.utility

import android.content.Context
import com.chevstrap.rbx.App
import java.security.MessageDigest

/**
 * A notice read from notice.txt in the repository.
 *
 * [kinds] keeps the order Warning, Announcement, Changelog so the dialog title
 * is stable when more than one flag is enabled.
 */
data class Notice(
    val kinds: List<String>,
    val release: String,
    val body: String,
    val fingerprint: String
)

/**
 * Downloads and parses notice.txt, and remembers which version of the file
 * the user has already acknowledged.
 */
object NoticeManager {

    private const val PREFS_NAME = "app_notice"
    private const val KEY_FINGERPRINT = "fingerprint"

    /** Returns null on any fetch/parse problem so the app stays unaffected when offline. */
    fun load(fallbackRelease: String): Notice? = try {
        parse(HTTPFetcher.getRawText(App.NOTICE_URL), fallbackRelease)
    } catch (_: Exception) {
        null
    }

    /**
     * Header lines are read until the first empty line. Supported keys are
     * Warning, Announcement, Changelog (true/false) and Release.
     */
    fun parse(raw: String, fallbackRelease: String): Notice? {
        val lines = raw.lineSequence().map { it.trimEnd('\r') }.toList()
        var warning = false
        var announcement = false
        var changelog = false
        var release = ""
        var bodyStart = lines.size

        for (index in lines.indices) {
            val line = lines[index]
            if (line.isBlank()) {
                bodyStart = index + 1
                break
            }
            val parts = line.split(':', limit = 2)
            if (parts.size != 2) continue
            val value = parts[1].trim()
            when (parts[0].trim().lowercase()) {
                "warning" -> warning = value.equals("true", ignoreCase = true)
                "announcement" -> announcement = value.equals("true", ignoreCase = true)
                "changelog" -> changelog = value.equals("true", ignoreCase = true)
                "release" -> release = value
            }
        }

        val kinds = mutableListOf<String>()
        if (warning) kinds.add("Warning")
        if (announcement) kinds.add("Announcement")
        if (changelog) kinds.add("Changelog")
        if (kinds.isEmpty()) return null

        val body = lines.drop(bodyStart).joinToString("\n").trim()
        if (body.isEmpty()) return null

        return Notice(
            kinds = kinds,
            release = release.ifBlank { fallbackRelease },
            body = body,
            fingerprint = fingerprint(raw)
        )
    }

    /** Stable hash of the whole file, so any edit shows the notice again. */
    fun fingerprint(raw: String): String {
        val normalized = raw.replace("\r\n", "\n").replace('\r', '\n')
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(normalized.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun wasShown(context: Context, fingerprint: String): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_FINGERPRINT, null) == fingerprint

    fun markShown(context: Context, fingerprint: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_FINGERPRINT, fingerprint)
            .apply()
    }
}
