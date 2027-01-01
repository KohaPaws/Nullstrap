package com.chevstrap.rbx.utility

import java.util.Locale

internal object PerformanceHudRules {
    fun parseFps(raw: String?): Double? = raw?.toDoubleOrNull()?.takeIf { it.isFinite() && it in 1.0..300.0 }

    fun formatFps(raw: String?): String? = parseFps(raw)?.let { String.format(Locale.ROOT, "%.0f", it) }

    fun formatSessionDuration(elapsedMillis: Long?): String? {
        if (elapsedMillis == null || elapsedMillis < 0L) return null
        val totalSeconds = elapsedMillis / 1_000L
        val seconds = totalSeconds % 60L
        val minutes = (totalSeconds / 60L) % 60L
        val hours = totalSeconds / 3_600L
        return if (hours > 0L) {
            String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.ROOT, "%d:%02d", totalSeconds / 60L, seconds)
        }
    }

    fun formatDetails(batteryPercent: Int?, elapsedMillis: Long?): String? {
        val details = buildList {
            batteryPercent?.takeIf { it in 0..100 }?.let { add("$it%") }
            formatSessionDuration(elapsedMillis)?.let(::add)
        }
        return details.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }
}
