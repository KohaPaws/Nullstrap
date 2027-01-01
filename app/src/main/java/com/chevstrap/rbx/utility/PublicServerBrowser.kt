package com.chevstrap.rbx.utility

import org.json.JSONObject
import java.net.URLEncoder

object PublicServerBrowser {
    data class Server(val id: String, val playing: Int, val maxPlayers: Int, val pingMs: Int?, val fps: Double?)
    data class Page(val servers: List<Server>, val nextCursor: String?)

    fun fetch(placeId: Long, cursor: String? = null): Page {
        require(placeId > 0L) { "A valid place ID is required." }
        val url = buildString {
            append("https://games.roblox.com/v1/games/").append(placeId)
                .append("/servers/Public?sortOrder=Asc&limit=100")
            if (!cursor.isNullOrBlank()) append("&cursor=").append(URLEncoder.encode(cursor, Charsets.UTF_8.name()))
        }
        val response = HTTPFetcher.getJson(url) as? JSONObject ?: throw IllegalStateException("Roblox returned an invalid server list.")
        val data = response.optJSONArray("data") ?: throw IllegalStateException("Roblox returned no server data.")
        val servers = (0 until data.length()).mapNotNull { index ->
            val obj = data.optJSONObject(index) ?: return@mapNotNull null
            val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            Server(
                id = id,
                playing = obj.optInt("playing", 0).coerceAtLeast(0),
                maxPlayers = obj.optInt("maxPlayers", 0).coerceAtLeast(0),
                pingMs = obj.optInt("ping", -1).takeIf { it >= 0 },
                fps = obj.optDouble("fps", -1.0).takeIf { it >= 0.0 }
            )
        }.sortedWith(compareBy<Server> { it.pingMs ?: Int.MAX_VALUE }.thenByDescending { it.playing })
        return Page(servers, response.optString("nextPageCursor").takeIf { it.isNotBlank() && it != "null" })
    }
}
