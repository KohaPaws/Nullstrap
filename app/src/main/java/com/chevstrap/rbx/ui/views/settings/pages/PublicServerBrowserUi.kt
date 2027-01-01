package com.chevstrap.rbx.ui.views.settings.pages

import android.content.Context
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.chevstrap.rbx.models.entities.ActivityData
import com.chevstrap.rbx.ui.views.customDialogs.FluentDialog
import com.chevstrap.rbx.utility.PublicServerBrowser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object PublicServerBrowserUi {
    fun show(context: Context, placeId: Long, universeId: Long, title: String) {
        val activity = FluentDialog.activity(context) ?: return
        Toast.makeText(activity, activity.getString(com.chevstrap.rbx.R.string.server_browser_loading), Toast.LENGTH_SHORT).show()
        activity.lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { PublicServerBrowser.fetch(placeId) } }
            result.onSuccess { page ->
                showPage(activity, placeId, universeId, title, page.servers, page.nextCursor)
            }.onFailure { FluentDialog.showText(activity, activity.getString(com.chevstrap.rbx.R.string.server_browser_title, title), it.message.orEmpty(), "OK") }
        }
    }

    private fun showPage(activity: FragmentActivity, placeId: Long, universeId: Long, title: String,
                         servers: List<PublicServerBrowser.Server>, nextCursor: String?) {
        val items = servers.map { server ->
            val ping = server.pingMs?.let { activity.getString(com.chevstrap.rbx.R.string.server_browser_ping, it) } ?: activity.getString(com.chevstrap.rbx.R.string.server_browser_ping_unknown)
            val fps = server.fps?.let { " · ${it.toInt()} FPS" }.orEmpty()
            FluentDialog.Item(activity.getString(com.chevstrap.rbx.R.string.server_browser_players, server.playing, server.maxPlayers), "$ping$fps · ${server.id.take(8)}") {
                GameProfileLauncher.launch(activity, placeId, universeId, title) {
                    ActivityData("").apply { this.placeId = placeId; this.universeId = universeId; this.jobId = server.id }.rejoinServer(activity)
                    true
                }
            }
        }.toMutableList()
        val best = servers.firstOrNull { it.pingMs != null }
        if (best != null) {
            items.add(0, FluentDialog.Item(activity.getString(com.chevstrap.rbx.R.string.server_browser_best_join, best.pingMs)) {
                GameProfileLauncher.launch(activity, placeId, universeId, title) {
                    ActivityData("").apply { this.placeId = placeId; this.universeId = universeId; this.jobId = best.id }.rejoinServer(activity)
                    true
                }
            })
        }
        if (nextCursor != null) {
            items += FluentDialog.Item(activity.getString(com.chevstrap.rbx.R.string.server_browser_load_more), activity.getString(com.chevstrap.rbx.R.string.server_browser_next_page_description)) {
                activity.lifecycleScope.launch {
                    val result = withContext(Dispatchers.IO) { runCatching { PublicServerBrowser.fetch(placeId, nextCursor) } }
                    result.onSuccess { next -> showPage(activity, placeId, universeId, title, servers + next.servers, next.nextCursor) }
                        .onFailure { FluentDialog.showText(activity, "Public servers", it.message.orEmpty(), "OK") }
                }
            }
        }
        val bestPing = best?.pingMs
        val subtitle = if (bestPing == null) activity.getString(com.chevstrap.rbx.R.string.server_browser_ping_unavailable_subtitle)
            else activity.getString(com.chevstrap.rbx.R.string.server_browser_ping_available_subtitle, bestPing)
        FluentDialog.showList(activity, activity.getString(com.chevstrap.rbx.R.string.server_browser_title, title), items, activity.getString(android.R.string.cancel), subtitle = subtitle)
    }
}
