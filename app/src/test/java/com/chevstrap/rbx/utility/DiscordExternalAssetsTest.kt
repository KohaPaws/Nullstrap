package com.chevstrap.rbx.utility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DiscordExternalAssetsTest {
    @Test fun acceptsPublicHttpsImageUrls() {
        val url = "https://tr.rbxcdn.com/image.png?width=512"
        assertEquals(url, DiscordExternalAssets.publicHttpsUrl(url))
    }

    @Test fun rejectsNonHttpsAndEmbeddedCredentials() {
        assertNull(DiscordExternalAssets.publicHttpsUrl("http://example.com/image.png"))
        assertNull(DiscordExternalAssets.publicHttpsUrl("https://user:secret@example.com/image.png"))
        assertNull(DiscordExternalAssets.publicHttpsUrl("not a URL"))
    }
}
