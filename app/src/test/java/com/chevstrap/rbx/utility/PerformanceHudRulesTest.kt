package com.chevstrap.rbx.utility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PerformanceHudRulesTest {
    @Test fun formatsSessionTimeAcrossMinutesAndHours() {
        assertNull(PerformanceHudRules.formatSessionDuration(null))
        assertNull(PerformanceHudRules.formatSessionDuration(-1))
        assertEquals("0:00", PerformanceHudRules.formatSessionDuration(0))
        assertEquals("12:34", PerformanceHudRules.formatSessionDuration(754_000))
        assertEquals("1:02:03", PerformanceHudRules.formatSessionDuration(3_723_000))
    }

    @Test fun formatsOnlyAvailableBatteryAndSessionValues() {
        assertEquals("84% · 12:00", PerformanceHudRules.formatDetails(84, 720_000))
        assertEquals("12:00", PerformanceHudRules.formatDetails(null, 720_000))
        assertEquals("84%", PerformanceHudRules.formatDetails(84, null))
        assertNull(PerformanceHudRules.formatDetails(101, null))
    }
}
