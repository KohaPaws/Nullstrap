package com.chevstrap.rbx.utility

import com.chevstrap.rbx.enums.ServerType
import org.junit.Assert.assertEquals
import org.junit.Test

class GamesHistoryStoreTest {
    private fun entry(key: String, place: Long, universe: Long, joined: Long, name: String = "") =
        GamesHistoryStore.Entry(key, place, universe, "", ServerType.PUBLIC, name, "", "", joined, joined + 60_000)

    @Test
    fun keepsNewestSessionAndMovesReplayedGameFirst() {
        val games = GamesHistoryStore.uniqueGames(listOf(
            entry("old-a", 1, 10, 100, "Game A"),
            entry("b", 2, 20, 200, "Game B"),
            entry("new-a", 1, 10, 300)
        ), 10)
        assertEquals(listOf("new-a", "b"), games.map { it.key })
        assertEquals("Game A", games.first().name)
        assertEquals(60_300L, games.first().timeLeft)
    }

    @Test
    fun matchesPlaceToKnownUniverseWithoutCollidingWithPlaceIds() {
        val games = GamesHistoryStore.uniqueGames(listOf(
            entry("new", 7, 0, 300),
            entry("old", 7, 42, 100),
            entry("other", 42, 0, 200)
        ), 10)
        assertEquals(listOf("new", "other"), games.map { it.key })
        assertEquals(listOf("new"), GamesHistoryStore.uniqueGames(games, 1).map { it.key })
    }

    @Test
    fun recentActivityKeepsSixDistinctMostRecentGamesWithoutChangingHistory() {
        val history = (1L..7L).map { entry("game-$it", it, it * 10, it * 100) } +
            entry("replayed", 1, 10, 800)

        val recent = GamesHistoryStore.uniqueGames(history, GamesHistoryStore.RECENT_ACTIVITY_LIMIT)
        val allGames = GamesHistoryStore.uniqueGames(history, Int.MAX_VALUE)

        assertEquals(listOf("replayed", "game-7", "game-6", "game-5", "game-4", "game-3"), recent.map { it.key })
        assertEquals(7, allGames.size)
        assertEquals(8, history.size)
        assertEquals("game-2", allGames.last().key)
    }

    @Test
    fun historyShowsUpTo250GamesSeparatelyFromSixRecentGames() {
        val entries = (1L..260L).map { entry("game-$it", it, it * 10, it * 100) }
        val recent = GamesHistoryStore.uniqueGames(entries, GamesHistoryStore.RECENT_ACTIVITY_LIMIT)
        val history = GamesHistoryStore.uniqueGames(entries, GamesHistoryStore.GAME_HISTORY_LIMIT)

        assertEquals(6, recent.size)
        assertEquals(250, history.size)
        assertEquals("game-260", history.first().key)
        assertEquals("game-11", history.last().key)
        assertEquals(260, entries.size)
    }
}
