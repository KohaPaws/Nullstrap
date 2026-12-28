package com.chevstrap.rbx.ui.views.settings.pages

import android.content.Context
import android.content.res.ColorStateList
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.graphics.toColorInt
import androidx.fragment.app.FragmentActivity
import com.chevstrap.rbx.R
import com.chevstrap.rbx.ui.components.FluentTheme
import com.chevstrap.rbx.ui.views.customDialogs.FluentDialog
import com.chevstrap.rbx.utility.GamesHistoryStore
import com.chevstrap.rbx.utility.HTTPFetcher
import com.chevstrap.rbx.utility.PrivateServerStore
import org.json.JSONObject
import java.util.concurrent.Executors

object PrivateServerListUi {
    private val worker = Executors.newSingleThreadExecutor()
    private val resolver = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    fun create(activity: FragmentActivity, game: GamesHistoryStore.Entry? = null): View = ServerList(activity, game)

    private class ServerList(private val activity: FragmentActivity, private val game: GamesHistoryStore.Entry?) : LinearLayout(activity) {
        @Volatile private var generation = 0

        init { orientation = VERTICAL }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            refresh()
        }

        override fun onDetachedFromWindow() {
            generation++
            super.onDetachedFromWindow()
        }

        private fun refresh() {
            val current = ++generation
            removeAllViews()
            addView(LauncherSampleUi.label(activity, "Loading saved private servers…", 13f, FluentTheme.MUTED).apply { maxLines = 2 })
            worker.execute {
                val servers = try {
                    if (game == null) PrivateServerStore.all() else PrivateServerStore.forGame(game.placeId, game.universeId)
                } catch (_: Exception) {
                    main.post { if (current == generation && isAttachedToWindow) showError() }
                    return@execute
                }
                val history = try { GamesHistoryStore.read(Int.MAX_VALUE) } catch (_: Exception) { emptyList() }
                val names = servers.associate { server -> server.id to localGameName(server, history) }
                main.post {
                    if (current == generation && isAttachedToWindow) render(servers, names)
                }
                resolver.execute resolve@{
                    val cache = mutableMapOf<Long, Pair<Long, String>?>()
                    servers.forEach { server ->
                        if (current != generation) return@resolve
                        val knownName = names[server.id].orEmpty()
                        val knownUniverse = server.universeId.takeIf { it > 0 } ?: history.firstOrNull {
                            it.placeId == server.placeId && it.universeId > 0
                        }?.universeId ?: 0L
                        val details = if (knownName.isNotBlank()) {
                            knownUniverse to knownName
                        } else if (cache.containsKey(server.placeId)) {
                            cache[server.placeId]
                        } else {
                            resolveGame(server.copy(universeId = knownUniverse)).also { cache[server.placeId] = it }
                        }
                        if (details != null && (server.gameName != details.second || (details.first > 0 && server.universeId != details.first))) {
                            runCatching { PrivateServerStore.updateGameDetails(server.id, server.placeId, details.first, details.second) }
                        }
                        if (details != null) {
                            main.post {
                                if (current == generation && isAttachedToWindow) {
                                    findViewWithTag<TextView>("private-server-game-${server.id}")?.text = details.second
                                }
                            }
                        }
                    }
                }
            }
        }

        private fun showError() {
            removeAllViews()
            addView(LauncherSampleUi.label(activity, "Could not load saved private servers.", 13f, FluentTheme.DANGER).apply { maxLines = 2 })
        }

        private fun render(servers: List<PrivateServerStore.Saved>, names: Map<String, String>) {
            removeAllViews()
            val heading = LinearLayout(activity).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            heading.addView(LauncherSampleUi.label(activity, "Saved private servers", 15f, FluentTheme.TEXT, true).apply { maxLines = 2 }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            if (servers.isNotEmpty()) {
                heading.addView(LauncherSampleUi.smallButton(activity, "Delete all") {
                    confirm(activity, "Delete saved servers?", "Remove ${servers.size} saved private server(s)?", "Delete") {
                        worker.execute {
                            val ok = runCatching { PrivateServerStore.removeMany(servers.map { it.id }.toSet()) }.isSuccess
                            main.post {
                                if (isAttachedToWindow) {
                                    if (!ok) Toast.makeText(activity, "Could not remove saved private servers", Toast.LENGTH_SHORT).show()
                                    refresh()
                                }
                            }
                        }
                    }
                }.apply { setTextColor(FluentTheme.DANGER.toColorInt()) })
            }
            addView(heading, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            if (servers.isEmpty()) {
                addView(LauncherSampleUi.label(activity, "No saved private servers yet.", 13f, FluentTheme.MUTED).apply {
                    maxLines = 2
                    setPadding(0, LauncherSampleUi.px(activity, 8f), 0, LauncherSampleUi.px(activity, 8f))
                })
                return
            }
            servers.forEach { server ->
                val gameName = names[server.id].orEmpty().ifBlank { "Game ${server.placeId}" }
                addView(serverRow(activity, server, gameName,
                    onJoin = { PrivateServerUi.confirmJoin(activity, server) },
                    onDelete = {
                        confirm(activity, "Delete saved server?", "Remove ${server.name} from saved private servers?", "Delete") {
                            worker.execute {
                                val ok = runCatching { PrivateServerStore.remove(server.id) }.isSuccess
                                main.post {
                                    if (isAttachedToWindow) {
                                        if (!ok) Toast.makeText(activity, "Could not remove the saved server", Toast.LENGTH_SHORT).show()
                                        refresh()
                                    }
                                }
                            }
                        }
                    }
                ))
            }
        }
    }

    internal fun serverRow(context: Context, server: PrivateServerStore.Saved, gameName: String, onJoin: () -> Unit, onDelete: () -> Unit): LinearLayout {
        fun px(value: Float) = LauncherSampleUi.px(context, value)
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = px(64f)
            setPadding(px(12f), px(8f), px(4f), px(8f))
            background = LauncherSampleUi.pressable(context, LauncherSampleUi.rounded(context, FluentTheme.SURFACE, FluentTheme.CONTROL_RADIUS, FluentTheme.BORDER))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, px(3f), 0, px(3f)) }
            isClickable = true
            isFocusable = true
            setOnClickListener { onJoin() }
            val tile = FrameLayout(context).apply { background = LauncherSampleUi.rounded(context, FluentTheme.SUBTLE_FILL, FluentTheme.OVERLAY_RADIUS) }
            tile.addView(ImageView(context).apply {
                setImageResource(R.drawable.lucide_gamepad_2)
                imageTintList = ColorStateList.valueOf(FluentTheme.MUTED.toColorInt())
            }, FrameLayout.LayoutParams(px(20f), px(20f), Gravity.CENTER))
            addView(tile, LinearLayout.LayoutParams(px(40f), px(40f)).apply { marginEnd = px(12f) })
            val copy = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            copy.addView(LauncherSampleUi.label(context, server.name, 14f, FluentTheme.TEXT, true).apply {
                tag = "private-server-name-${server.id}"; maxLines = 2; ellipsize = TextUtils.TruncateAt.END
            })
            copy.addView(LauncherSampleUi.label(context, gameName, 12f, FluentTheme.MUTED).apply {
                tag = "private-server-game-${server.id}"; maxLines = 2; ellipsize = TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = px(4f) })
            addView(copy, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(LauncherSampleUi.iconButton(context, R.drawable.lucide_trash_2, FluentTheme.DANGER, onDelete).apply {
                tag = "private-server-delete-${server.id}"; contentDescription = "Delete ${server.name}"
            })
        }
    }

    private fun localGameName(server: PrivateServerStore.Saved, history: List<GamesHistoryStore.Entry>): String {
        if (server.gameName.isNotBlank()) return server.gameName
        return history.firstOrNull {
            (it.placeId == server.placeId || (server.universeId > 0 && it.universeId == server.universeId)) &&
                it.name.isNotBlank() && it.name != "Place ${it.placeId}"
        }?.name.orEmpty()
    }

    private fun resolveGame(server: PrivateServerStore.Saved): Pair<Long, String>? = try {
        val universeId = if (server.universeId > 0) server.universeId else {
            (HTTPFetcher.getJson("https://apis.roblox.com/universes/v1/places/${server.placeId}/universe") as? JSONObject)?.optLong("universeId") ?: 0L
        }
        if (universeId <= 0) null else {
            val data = (HTTPFetcher.getJson("https://games.roblox.com/v1/games?universeIds=$universeId") as? JSONObject)?.optJSONArray("data")
            val game = data?.optJSONObject(0)
            val name = game?.optString("name").orEmpty().trim()
            if (game?.optLong("id") != universeId || name.isBlank()) null else universeId to name
        }
    } catch (_: Exception) { null }

    private fun confirm(activity: FragmentActivity, title: String, message: String, action: String, onConfirm: () -> Unit) {
        val body = LauncherSampleUi.label(activity, message, 14f, FluentTheme.TEXT).apply {
            maxLines = 4
            val inset = LauncherSampleUi.px(activity, 24f)
            setPadding(inset, 0, inset, inset)
        }
        FluentDialog.showContent(activity, title, body, action, secondaryText = activity.getString(android.R.string.cancel), onPrimary = { onConfirm(); true })
    }
}
