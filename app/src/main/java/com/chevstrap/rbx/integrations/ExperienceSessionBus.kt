package com.chevstrap.rbx.integrations

import android.os.SystemClock
import com.chevstrap.rbx.models.entities.ActivityData
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Decoupled notifications for Roblox experience sessions. ActivityWatcher is the producer;
 * playtime recording and AFK auto-rejoin are consumers.
 */
object ExperienceSessionBus {

    enum class EndReason {
        DISCONNECT,
        ROBLOX_CLOSED,
        JOINED_ANOTHER,
        DISPOSED,
        UNKNOWN
    }

    interface Listener {
        fun onSessionStarted(data: ActivityData) {}
        fun onSessionEnded(data: ActivityData, reason: EndReason) {}
    }

    private val listeners = CopyOnWriteArrayList<Listener>()
    @Volatile private var activeSession = false
    @Volatile private var activeSessionStartedAtElapsed = 0L

    fun hasActiveSession(): Boolean = activeSession

    fun activeSessionElapsedMillis(nowElapsed: Long = SystemClock.elapsedRealtime()): Long? {
        if (!activeSession) return null
        val startedAt = activeSessionStartedAtElapsed
        if (startedAt <= 0L) return null
        return (nowElapsed - startedAt).coerceAtLeast(0L)
    }

    fun addListener(listener: Listener) {
        listeners.addIfAbsent(listener)
    }

    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    fun sessionStarted(data: ActivityData) {
        activeSessionStartedAtElapsed = SystemClock.elapsedRealtime()
        activeSession = true
        listeners.forEach { runCatching { it.onSessionStarted(data) } }
    }

    fun sessionEnded(data: ActivityData, reason: EndReason) {
        activeSession = false
        activeSessionStartedAtElapsed = 0L
        listeners.forEach { runCatching { it.onSessionEnded(data, reason) } }
    }
}
