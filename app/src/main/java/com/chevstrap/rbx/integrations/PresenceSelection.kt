package com.chevstrap.rbx.integrations

/** A detected game always takes priority over the optional idle activity. */
internal class PresenceSelection {
    var game: String? = null
    var idle: String? = null
    fun current(): String? = game ?: idle
}
