package com.chevstrap.rbx.integrations

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NullstrapFocusedPresenceTest {
    @Test fun payloadContainsRequestedPageImagesAndLink() {
        val payload = NullstrapFocusedPresence.payload("Integrations", true)
        assertEquals("Roblox", payload.getString("name"))
        assertEquals("Editing Nullstrap", payload.getString("details"))
        assertEquals("Integrations", payload.getString("state"))
        assertEquals("https://raw.githubusercontent.com/KohaPaws/Nullstrap/main/images/roblox-rpc.png", payload.getJSONObject("assets").getString("large_image"))
        assertEquals("https://raw.githubusercontent.com/KohaPaws/Nullstrap/main/app/src/main/res/drawable-xhdpi/chevstrap_icon.png", payload.getJSONObject("assets").getString("small_image"))
        assertEquals("Get Nullstrap", payload.getJSONArray("buttons").getString(0))
        assertEquals("https://github.com/KohaPaws/Nullstrap", payload.getJSONObject("metadata").getJSONArray("button_urls").getString(0))
    }

    @Test fun githubButtonIsAbsentWhenDisabled() {
        val payload = NullstrapFocusedPresence.payload("Settings", false)
        assertEquals("Settings", payload.getString("state"))
        assertFalse(payload.has("buttons"))
        assertFalse(payload.has("metadata"))
    }
}
