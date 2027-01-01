package com.chevstrap.rbx.integrations

import android.content.Context
import com.chevstrap.rbx.App
import com.chevstrap.rbx.models.entities.ActivityData
import com.chevstrap.rbx.utility.FlagTweaks

/** Restores the global FFlag file after a per-game profile session finishes. */
object GameProfileRuntime : ExperienceSessionBus.Listener {
    private const val PREFS = "game_profile_runtime"
    private const val PENDING = "pending_restore"
    private const val PLACE = "place_id"
    private const val UNIVERSE = "universe_id"

    init { ExperienceSessionBus.addListener(this) }

    fun arm(context: Context, placeId: Long, universeId: Long) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(PENDING, true)
            .putLong(PLACE, placeId)
            .putLong(UNIVERSE, universeId)
            .apply()
    }

    fun clear(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }

    fun restorePending(context: Context) {
        if (!ExperienceSessionBus.hasActiveSession() && isPending(context)) restore(context)
    }

    override fun onSessionEnded(data: ActivityData, reason: ExperienceSessionBus.EndReason) {
        if (reason == ExperienceSessionBus.EndReason.JOINED_ANOTHER) return
        val context = App.appContext ?: return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(PENDING, false)) return
        val place = prefs.getLong(PLACE, 0L)
        val universe = prefs.getLong(UNIVERSE, 0L)
        if (data.placeId != place && (universe <= 0L || data.universeId != universe)) return
        restore(context)
    }

    private fun isPending(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(PENDING, false)

    private fun restore(context: Context) {
        Thread {
            val result = runCatching { FlagTweaks.undoLastApply() }.getOrNull()
            if (result?.success == true) {
                context.getSharedPreferences("fflag_apply_status", Context.MODE_PRIVATE).edit().remove("fingerprint").apply()
                clear(context)
            }
            else App.logger.writeLine("GameProfileRuntime", "Could not restore previous FFlags: ${result?.output.orEmpty()}")
        }.start()
    }
}
