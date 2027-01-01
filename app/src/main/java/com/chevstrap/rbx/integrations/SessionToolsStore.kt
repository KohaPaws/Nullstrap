package com.chevstrap.rbx.integrations

import android.content.Context
import com.chevstrap.rbx.App
import com.chevstrap.rbx.models.entities.ActivityData

object SessionToolsStore : ExperienceSessionBus.Listener {
    private const val PREFS = "session_tools"
    private const val ACTIVE = "active_session"
    private const val STARTED_AT = "session_started_at"
    private var installed = false

    fun install(context: Context) {
        if (!installed) {
            ExperienceSessionBus.addListener(this)
            installed = true
        }
        if (ExperienceSessionBus.hasActiveSession()) setActive(context, true)
    }

    fun isSessionActive(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(ACTIVE, false)
    fun sessionStartedAt(context: Context): Long = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(STARTED_AT, 0L)

    override fun onSessionStarted(data: ActivityData) { App.appContext?.let { setActive(it, true) } }
    override fun onSessionEnded(data: ActivityData, reason: ExperienceSessionBus.EndReason) { App.appContext?.let { setActive(it, false) } }

    private fun setActive(context: Context, active: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(ACTIVE, active)
            .putLong(STARTED_AT, if (active) System.currentTimeMillis() else 0L)
            .apply()
    }
}
