package com.chevstrap.rbx.utility.profiles

import com.chevstrap.rbx.models.persistable.Profile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ProfileShareCodeTest {
    @Test fun compressedShareCodeRoundTripsProfiles() {
        val profile = Profile(
            id = "shared",
            name = "Arena",
            flags = mapOf("DFIntTaskSchedulerTargetFps" to "244"),
            region = "EU",
            virtualSpacePackage = "com.example.clone",
            modFileNames = listOf("unsafe.mod"),
            enabledMods = listOf("unsafe.mod"),
            performanceMode = "quality",
            fpsUnlockCap = "244",
            folder = "Games",
            favorite = true,
            notes = "Tested on device"
        )
        val decoded = ProfileShareCode.decode(ProfileShareCode.encode(listOf(profile)))
        assertEquals(profile.name, decoded.single().name)
        assertEquals(profile.flags, decoded.single().flags)
        assertEquals("auto", decoded.single().region)
        assertEquals("", decoded.single().virtualSpacePackage)
        assertEquals(emptyList<String>(), decoded.single().modFileNames)
        assertEquals(null, decoded.single().enabledMods)
    }

    @Test fun malformedAndForeignCodesAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { ProfileShareCode.decode("not-a-nullstrap-code") }
        assertThrows(IllegalArgumentException::class.java) { ProfileShareCode.decode("NSP1:@@@") }
    }
}
