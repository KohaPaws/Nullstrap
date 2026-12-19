package com.chevstrap.rbx.integrations

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import chevstrap.preference.PrefsManager

/** The selected package is used for app checks; the SDK chooses its own connection. */
object DiscordClientApps {
    data class AppEntry(val packageName: String, val label: String, val likelyClient: Boolean)

    fun selectedPackage(): String = PrefsManager.getDiscordClientPackage()

    fun isSelectedInstalled(context: Context): Boolean = try {
        context.packageManager.getApplicationInfo(selectedPackage(), 0).enabled
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    fun selectedLabel(context: Context): String? = try {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(selectedPackage(), 0)).toString()
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    fun launchable(context: Context): List<AppEntry> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .mapNotNull { result ->
                val info = result.activityInfo ?: return@mapNotNull null
                if (!info.applicationInfo.enabled) return@mapNotNull null
                val label = result.loadLabel(pm).toString().ifBlank { info.packageName }
                val match = "${info.packageName} $label".lowercase()
                val likely = listOf("discord", "aliucord", "raincord", "valence", "valance", "vencord", "vendetta")
                    .any { it in match }
                AppEntry(info.packageName, label, likely)
            }
            .distinctBy { it.packageName }
            .sortedWith(compareByDescending<AppEntry> { it.likelyClient }.thenBy { it.label.lowercase() })
    }
}
