package com.chevstrap.rbx.integrations

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IdlePresenceRulesTest {
    @Test fun onlyShowsWhenEnabledOpenBackgroundedAndNoGameDetected() {
        assertTrue(IdlePresenceRules.shouldShow(true, true, false, false))
        assertFalse(IdlePresenceRules.shouldShow(false, true, false, false))
        assertFalse(IdlePresenceRules.shouldShow(true, false, false, false))
        assertFalse(IdlePresenceRules.shouldShow(true, true, true, false))
        assertFalse(IdlePresenceRules.shouldShow(true, true, false, true))
    }
}
