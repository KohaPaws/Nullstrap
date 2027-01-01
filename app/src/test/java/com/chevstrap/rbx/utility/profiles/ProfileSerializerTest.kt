package com.chevstrap.rbx.utility.profiles

import com.chevstrap.rbx.models.persistable.Profile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileSerializerTest {

    @Test
    fun roundTripsProfilesWithFlagsAndMods() {
        val profiles = listOf(
            Profile(
                id = "p1",
                name = "FPS",
                flags = linkedMapOf("DFIntTaskSchedulerTargetFps" to "240"),
                modFileNames = listOf("font.txt", "sky.txt"),
                virtualSpacePackage = "com.roblox.client.clone",
                region = "EU",
                builtInTweaks = mapOf("fps" to true, "grass" to false),
                enabledMods = listOf("builtin:ai", "custom:example.lua"),
                performanceMode = "balanced",
                fpsUnlockCap = "60"
            ),
            Profile(id = "p2", name = "Default")
        )

        val decoded = ProfileSerializer.decode(ProfileSerializer.encode(profiles))
        assertEquals(profiles, decoded)
    }

    @Test
    fun decodeReturnsEmptyListForInvalidJson() {
        assertTrue(ProfileSerializer.decode("not json").isEmpty())
        assertTrue(ProfileSerializer.decode("").isEmpty())
    }

    @Test
    fun decodeOneHandlesPartialObjects() {
        val decoded = ProfileSerializer.decodeOne("""{"id":"x","name":"Only name"}""")
        assertEquals("x", decoded?.id)
        assertEquals("Only name", decoded?.name)
        assertTrue(decoded?.flags?.isEmpty() == true)

        assertNull(ProfileSerializer.decodeOne("{"))
    }
}
