package com.chevstrap.rbx.utility

import com.chevstrap.rbx.models.persistable.ConfigData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PerformanceLaunchProfilesTest {
    @Test fun lowProfileSetsConservativeFrameAndVisualTargets() {
        val config = ConfigData(flagTweakFlags = mapOf("DFFlagCustom" to "true"))
        PerformanceLaunchProfiles.apply("low", config)

        assertEquals("low", config.performanceMode)
        assertEquals("244", config.fpsUnlockCap)
        assertTrue(config.flagTweakFps)
        assertTrue(config.flagTweakGrass)
        assertTrue(config.flagTweakShadows)
        assertTrue(config.flagTweakTextures)
        assertEquals("true", config.flagTweakFlags["DFFlagCustom"])
    }

    @Test fun balancedAndQualityUseTheirAdvertisedTargets() {
        val config = ConfigData()
        PerformanceLaunchProfiles.apply("balanced", config)
        assertEquals("244", config.fpsUnlockCap)
        assertTrue(config.flagTweakGrass)
        assertFalse(config.flagTweakTextures)

        PerformanceLaunchProfiles.apply("quality", config)
        assertEquals("244", config.fpsUnlockCap)
        assertFalse(config.flagTweakGrass)
        assertFalse(config.flagTweakShadows)
        assertFalse(config.flagTweakTextures)
    }

    @Test fun customKeepsCurrentSettingsAndUnknownCapsAreClamped() {
        val config = ConfigData(flagTweakGrass = true, fpsUnlockCap = "60", flagTweakFps = false)
        PerformanceLaunchProfiles.apply("custom", config)
        assertTrue(config.flagTweakGrass)
        assertEquals("244", config.fpsUnlockCap)
        assertTrue(config.flagTweakFps)
        assertEquals(244, PerformanceLaunchProfiles.targetFps("invalid"))
        assertEquals(244, PerformanceLaunchProfiles.targetFps("999"))
    }

    @Test fun configDefaultsToThe244FpsTarget() {
        val config = ConfigData()
        assertTrue(config.flagTweakFps)
        assertEquals("244", config.fpsUnlockCap)
    }

    @Test fun migratesThePreviousDefaultOnExistingInstalls() {
        val config = ConfigData(performanceMode = "fps_unlock", fpsUnlockCap = "120", flagTweakFps = false)
        assertTrue(PerformanceLaunchProfiles.migrateLegacyDefault(config))
        assertEquals("custom", config.performanceMode)
        assertEquals("244", config.fpsUnlockCap)
        assertTrue(config.flagTweakFps)
        assertFalse(PerformanceLaunchProfiles.migrateLegacyDefault(config))
    }
}
