package com.chevstrap.rbx.integrations

internal object IdlePresenceRules {
    fun shouldShow(enabled: Boolean, appOpen: Boolean, foreground: Boolean, gameDetected: Boolean): Boolean =
        enabled && appOpen && !foreground && !gameDetected
}
