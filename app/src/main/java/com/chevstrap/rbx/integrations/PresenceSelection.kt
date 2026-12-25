package com.chevstrap.rbx.integrations

/** Keeps game updates available while a focused Nullstrap page takes priority. */
internal class PresenceSelection {
    var game: String? = null
    var focused: String? = null
    fun current(): String? = focused ?: game
}
