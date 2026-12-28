package com.chevstrap.rbx.utility

import android.content.Context
import android.net.Uri
import chevstrap.extensions.FileTool
import com.chevstrap.rbx.App
import com.chevstrap.rbx.integrations.ExperienceSessionBus
import com.chevstrap.rbx.models.entities.ActivityData
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

/** Private server links are credentials; keep them in app-private, non-backed-up storage. */
object PrivateServerStore {
    private const val PENDING_LIFETIME_MS = 10 * 60 * 1000L
    private const val FILE_NAME = "private_servers.json"
    private val lock = Any()
    private var installed = false

    data class Saved(val id: String, val name: String, val link: String, val placeId: Long, val universeId: Long, val savedAt: Long, val gameName: String = "")
    internal data class ValidLink(val url: String, val placeId: Long?)
    private data class Pending(val name: String, val link: String, val placeId: Long?, val requestedAt: Long)
    private data class State(val saved: List<Saved>, val pending: Pending?)

    fun install() = synchronized(lock) {
        if (installed) return@synchronized
        installed = true
        ExperienceSessionBus.addListener(object : ExperienceSessionBus.Listener {
            override fun onSessionStarted(data: ActivityData) {
                try { recordStarted(data) } catch (_: Exception) { App.logger.writeLine("PrivateServerStore", "Could not save the detected private server") }
            }
            override fun onSessionEnded(data: ActivityData, reason: ExperienceSessionBus.EndReason) {
                try { recordUniverse(data) } catch (_: Exception) { App.logger.writeLine("PrivateServerStore", "Could not update the detected game") }
            }
        })
    }

    internal fun validateLink(text: String): ValidLink? {
        val value = text.trim()
        if (value.length !in 1..2048) return null
        val uri = try { Uri.parse(value) } catch (_: Exception) { return null }
        if (!uri.isHierarchical || !uri.scheme.equals("https", ignoreCase = true) || uri.encodedUserInfo != null ||
            uri.port !in listOf(-1, 443) || uri.host?.lowercase(Locale.ROOT) !in setOf("roblox.com", "www.roblox.com", "m.roblox.com")
        ) return null
        val segments = uri.pathSegments
        val codePattern = Regex("[A-Za-z0-9_-]{6,512}")
        return try {
            when {
                segments.size == 1 && segments[0].equals("share", true) -> {
                    val codes = uri.getQueryParameters("code")
                    val types = uri.getQueryParameters("type")
                    if (codes.size != 1 || types.size != 1 || !codePattern.matches(codes[0]) || !types[0].equals("Server", true)) null
                    else ValidLink(value, null)
                }
                segments.size >= 2 && segments[0].equals("games", true) -> {
                    val placeId = segments[1].toLongOrNull()?.takeIf { it > 0 } ?: return null
                    val codes = uri.getQueryParameters("privateServerLinkCode")
                    if (codes.size != 1 || !codePattern.matches(codes[0])) null else ValidLink(value, placeId)
                }
                else -> null
            }
        } catch (_: Exception) { null }
    }

    fun prepare(name: String, link: String): Boolean = synchronized(lock) {
        val valid = validateLink(link) ?: return@synchronized false
        val cleanName = name.trim()
        if (cleanName.isEmpty() || cleanName.length > 80) return@synchronized false
        val state = read()
        write(state.copy(pending = Pending(cleanName, valid.url, valid.placeId, System.currentTimeMillis())))
        true
    }

    fun cancelPending(link: String): Unit = synchronized(lock) {
        val state = read()
        if (state.pending?.link == link.trim()) write(state.copy(pending = null))
    }

    fun clearPending(): Unit = synchronized(lock) {
        val state = read()
        if (state.pending != null) write(state.copy(pending = null))
    }

    fun forGame(placeId: Long, universeId: Long): List<Saved> = synchronized(lock) {
        read().saved.filter { it.placeId == placeId || (universeId > 0 && it.universeId == universeId) }
            .sortedByDescending { it.savedAt }
    }

    fun all(): List<Saved> = synchronized(lock) { read().saved.sortedByDescending { it.savedAt } }

    fun remove(id: String) = synchronized(lock) {
        val state = read()
        write(state.copy(saved = state.saved.filterNot { it.id == id }))
    }

    fun removeMany(ids: Set<String>): Int = synchronized(lock) {
        if (ids.isEmpty()) return@synchronized 0
        val state = read()
        val remaining = state.saved.filterNot { it.id in ids }
        val removed = state.saved.size - remaining.size
        if (removed > 0) write(state.copy(saved = remaining))
        removed
    }

    internal fun updateGameDetails(id: String, placeId: Long, universeId: Long, gameName: String): Unit = synchronized(lock) {
        val state = read()
        val updated = state.saved.map { saved ->
            if (saved.id != id || saved.placeId != placeId) saved else saved.copy(
                universeId = if (universeId > 0) universeId else saved.universeId,
                gameName = gameName.trim().takeIf { it.isNotEmpty() } ?: saved.gameName
            )
        }
        if (updated != state.saved) write(state.copy(saved = updated))
    }

    internal fun recordStarted(data: ActivityData) = synchronized(lock) {
        if (!App.config.data.compactPlusEnabled || data.placeId <= 0) return@synchronized
        val state = read()
        val pending = state.pending ?: return@synchronized
        val now = System.currentTimeMillis()
        val age = now - pending.requestedAt
        if (age < 0L || age > PENDING_LIFETIME_MS) {
            write(state.copy(pending = null))
            return@synchronized
        }
        if ((data.timeJoined?.time ?: return@synchronized) + 2_000L < pending.requestedAt) return@synchronized
        if (pending.placeId != null && pending.placeId != data.placeId && pending.placeId != data.rootPlaceId) return@synchronized
        val existing = state.saved.firstOrNull { it.link == pending.link }
        val savedAt = maxOf(now, (state.saved.maxOfOrNull { it.savedAt } ?: 0L) + 1L)
        val gameName = data.universeDetails?.data?.name.orEmpty().ifBlank { existing?.gameName.orEmpty() }
        val saved = Saved(existing?.id ?: UUID.randomUUID().toString(), pending.name, pending.link, data.placeId, data.universeId, savedAt, gameName)
        write(State(state.saved.filterNot { it.link == pending.link } + saved, null))
    }

    internal fun recordUniverse(data: ActivityData): Unit = synchronized(lock) {
        if (!App.config.data.compactPlusEnabled || data.placeId <= 0 || data.universeId <= 0) return@synchronized
        val state = read()
        val gameName = data.universeDetails?.data?.name.orEmpty()
        val changed = state.saved.map {
            if (it.placeId == data.placeId) it.copy(universeId = data.universeId, gameName = gameName.ifBlank { it.gameName }) else it
        }
        if (changed != state.saved) write(state.copy(saved = changed))
    }

    private fun file(): File {
        val context: Context = App.appContext ?: throw IllegalStateException("Application is not initialized")
        return File(context.noBackupFilesDir, FILE_NAME)
    }

    private fun read(): State {
        val file = file()
        if (!file.exists() && !File(file.path + ".bak").exists()) return State(emptyList(), null)
        val json = JSONObject(FileTool.safeRead(file))
        val array = json.optJSONArray("saved") ?: JSONArray()
        val saved = (0 until array.length()).map { index -> parseSaved(array.getJSONObject(index)) }
        val p = json.optJSONObject("pending")
        val pending = p?.let { Pending(it.getString("name"), it.getString("link"), it.optLong("placeId").takeIf { id -> id > 0 }, it.getLong("requestedAt")) }
        return State(saved, pending)
    }

    internal fun parseSaved(item: JSONObject): Saved = Saved(
        item.getString("id"), item.getString("name"), item.getString("link"), item.getLong("placeId"),
        item.optLong("universeId"), item.getLong("savedAt"), item.optString("gameName")
    )

    private fun write(state: State) {
        val saved = JSONArray()
        state.saved.forEach { item ->
            saved.put(JSONObject().put("id", item.id).put("name", item.name).put("link", item.link)
                .put("placeId", item.placeId).put("universeId", item.universeId).put("savedAt", item.savedAt).put("gameName", item.gameName))
        }
        val json = JSONObject().put("saved", saved)
        state.pending?.let { pending ->
            json.put("pending", JSONObject().put("name", pending.name).put("link", pending.link)
                .put("placeId", pending.placeId ?: 0L).put("requestedAt", pending.requestedAt))
        }
        FileTool.safeWrite(file(), json.toString())
    }
}
