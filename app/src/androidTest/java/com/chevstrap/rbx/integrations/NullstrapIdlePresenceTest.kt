package com.chevstrap.rbx.integrations

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NullstrapIdlePresenceTest {
    @Test fun payloadContainsOnlyRequestedIdleDetailsAndLink() {
        val payload = NullstrapIdlePresence.payload(true)
        assertEquals("Roblox", payload.getString("name"))
        assertEquals("In the Roblox app", payload.getString("details"))
        assertFalse(payload.has("state"))
        assertEquals("https://raw.githubusercontent.com/KohaPaws/Nullstrap/main/images/roblox-rpc.png", payload.getJSONObject("assets").getString("large_image"))
        assertFalse(payload.getJSONObject("assets").has("small_image"))
        assertEquals("Get Nullstrap", payload.getJSONArray("buttons").getString(0))
        assertEquals("https://github.com/KohaPaws/Nullstrap", payload.getJSONObject("metadata").getJSONArray("button_urls").getString(0))
    }

    @Test fun githubButtonIsAbsentWhenDisabled() {
        val payload = NullstrapIdlePresence.payload(false)
        assertFalse(payload.has("buttons"))
        assertFalse(payload.has("metadata"))
    }
}
