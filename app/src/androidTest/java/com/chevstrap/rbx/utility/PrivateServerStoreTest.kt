package com.chevstrap.rbx.utility

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.content.Context
import com.chevstrap.rbx.App
import com.chevstrap.rbx.models.entities.ActivityData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.json.JSONObject
import java.util.Date
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class PrivateServerStoreTest {
    @Test fun olderSavedRecordsWithoutGameNamesRemainReadable() {
        val old = JSONObject().put("id", "old-id").put("name", "Friends")
            .put("link", "https://www.roblox.com/share?code=abcdef123456&type=Server")
            .put("placeId", 123L).put("universeId", 456L).put("savedAt", 1L)
        val saved = PrivateServerStore.parseSaved(old)
        assertEquals("Friends", saved.name)
        assertEquals(123L, saved.placeId)
        assertEquals("", saved.gameName)
    }

    @Test fun acceptsOnlyRobloxPrivateServerLinks() {
        assertNotNull(PrivateServerStore.validateLink("https://www.roblox.com/share?code=abcdef123456&type=Server"))
        assertEquals(123L, PrivateServerStore.validateLink("https://www.roblox.com/games/123/Game?privateServerLinkCode=abcdef123456")?.placeId)
        assertNull(PrivateServerStore.validateLink("https://roblox.com.evil.example/share?code=abcdef123456&type=Server"))
        assertNull(PrivateServerStore.validateLink("http://www.roblox.com/share?code=abcdef123456&type=Server"))
        assertNull(PrivateServerStore.validateLink("https://www.roblox.com/share?code=abcdef123456&type=Experience"))
        assertNull(PrivateServerStore.validateLink("https://www.roblox.com/games/123/Game"))
        assertNull(PrivateServerStore.validateLink("https://www.roblox.com/share?code=abcdef123456&code=other123456&type=Server"))
    }

    @Test fun savesDetectedGameAndSupportsMultipleNamedServers() {
        ApplicationProvider.getApplicationContext<Context>()
        val original = App.config.data.compactPlusEnabled
        val ids = mutableListOf<String>()
        val place = 9876543210123L
        val universe = 9876543210124L
        try {
            App.config.data.compactPlusEnabled = true
            val first = "https://www.roblox.com/games/$place/Test?privateServerLinkCode=${UUID.randomUUID()}"
            val second = "https://www.roblox.com/share?code=${UUID.randomUUID()}&type=Server"
            val session = ActivityData("").apply { placeId = place; universeId = universe; timeJoined = Date() }
            assertTrue(PrivateServerStore.prepare("First server", first))
            PrivateServerStore.recordStarted(session)
            val firstSaved = PrivateServerStore.forGame(place, universe).first { it.link == first }
            ids.add(firstSaved.id)
            assertEquals("First server", firstSaved.name)

            assertTrue(PrivateServerStore.prepare("Second server", second))
            session.timeJoined = Date()
            PrivateServerStore.recordStarted(session)
            val saved = PrivateServerStore.forGame(place, universe)
            val secondSaved = saved.first { it.link == second }
            ids.add(secondSaved.id)
            assertEquals("Second server", secondSaved.name)
            PrivateServerStore.updateGameDetails(firstSaved.id, place, universe, "Example game")
            assertEquals("Example game", PrivateServerStore.all().first { it.id == firstSaved.id }.gameName)
            PrivateServerStore.updateGameDetails(firstSaved.id, place + 1, universe, "Wrong game")
            assertEquals("Example game", PrivateServerStore.all().first { it.id == firstSaved.id }.gameName)
            assertTrue(saved.indexOf(secondSaved) <= saved.indexOf(firstSaved))
            assertTrue(PrivateServerStore.forGame(place + 1, universe).any { it.id == secondSaved.id })
            assertEquals(1, PrivateServerStore.removeMany(setOf(secondSaved.id, "unknown-id")))
            assertFalse(PrivateServerStore.forGame(place, universe).any { it.id == secondSaved.id })
            assertTrue(PrivateServerStore.forGame(place, universe).any { it.id == firstSaved.id })
        } finally {
            ids.forEach { PrivateServerStore.remove(it) }
            PrivateServerStore.clearPending()
            App.config.data.compactPlusEnabled = original
        }
    }

    @Test fun knownPlaceLinkDoesNotAttachToADifferentGame() {
        ApplicationProvider.getApplicationContext<Context>()
        val original = App.config.data.compactPlusEnabled
        val place = 9876543210234L
        val unrelated = place + 1
        val link = "https://www.roblox.com/games/$place/Test?privateServerLinkCode=${UUID.randomUUID()}"
        try {
            App.config.data.compactPlusEnabled = true
            assertTrue(PrivateServerStore.prepare("Private test", link))
            val session = ActivityData("").apply { placeId = unrelated; timeJoined = Date() }
            PrivateServerStore.recordStarted(session)
            assertFalse(PrivateServerStore.forGame(unrelated, 0).any { it.link == link })
            session.placeId = place
            session.timeJoined = Date()
            PrivateServerStore.recordStarted(session)
            val saved = PrivateServerStore.forGame(place, 0).first { it.link == link }
            PrivateServerStore.remove(saved.id)
        } finally {
            PrivateServerStore.clearPending()
            App.config.data.compactPlusEnabled = original
        }
    }
}
