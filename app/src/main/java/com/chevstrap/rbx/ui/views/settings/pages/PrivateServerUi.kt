package com.chevstrap.rbx.ui.views.settings.pages

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.widget.LinearLayout
import android.widget.Toast
import com.chevstrap.rbx.CustomWatcher
import com.chevstrap.rbx.WatcherService
import com.chevstrap.rbx.appDirectories.RobloxClientData
import com.chevstrap.rbx.ui.views.customDialogs.FluentDialog
import com.chevstrap.rbx.utility.GamesHistoryStore
import com.chevstrap.rbx.utility.PrivateServerStore

object PrivateServerUi {
    fun showJoinPrompt(context: Context) {
        val activity = FluentDialog.activity(context) ?: return
        val name = FluentDialog.inputField(activity, "Server name")
        val link = FluentDialog.inputField(activity, "Roblox private server link", inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val padding = LauncherSampleUi.px(activity, 24f)
            setPadding(padding, 0, padding, padding)
            addView(name, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(link, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = LauncherSampleUi.px(activity, 12f)
            })
        }
        FluentDialog.showContent(
            activity, "Join private server", body, "Join",
            subtitle = "Enter a name and Roblox private server link. The next detected game will be associated with it; activity tracking requires Roblox access.",
            secondaryText = activity.getString(android.R.string.cancel), showKeyboard = true,
            onPrimary = {
                val serverName = name.text.toString().trim()
                val url = link.text.toString().trim()
                when {
                    serverName.isEmpty() || serverName.length > 80 -> { name.error = "Enter a name of up to 80 characters"; false }
                    PrivateServerStore.validateLink(url) == null -> { link.error = "Enter a valid Roblox private server link"; false }
                    else -> {
                        try {
                            if (!PrivateServerStore.prepare(serverName, url)) {
                                link.error = "Could not save this link"
                                false
                            } else {
                                launchPending(context, url)
                                true
                            }
                        } catch (_: Exception) {
                            Toast.makeText(context, "Could not save the private server", Toast.LENGTH_SHORT).show()
                            false
                        }
                    }
                }
            }
        )
    }

    private fun launchPending(context: Context, link: String) {
        val appContext = context.applicationContext
        WatcherService.start(appContext)
        Toast.makeText(context, "Opening Roblox; waiting to detect the game", Toast.LENGTH_LONG).show()
        Thread {
            runCatching { CustomWatcher.getInstance().ensureRunning() }
            Handler(Looper.getMainLooper()).post {
                if (!open(appContext, link)) {
                    runCatching { PrivateServerStore.cancelPending(link) }
                    Toast.makeText(appContext, "Could not open the private server link", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    fun joinLast(context: Context, entry: GamesHistoryStore.Entry) {
        val saved = try { PrivateServerStore.forGame(entry.placeId, entry.universeId).firstOrNull() } catch (_: Exception) {
            Toast.makeText(context, "Could not load saved private servers", Toast.LENGTH_SHORT).show()
            return
        }
        if (saved == null) Toast.makeText(context, "No saved private server for this game", Toast.LENGTH_SHORT).show()
        else if (!open(context, saved.link)) Toast.makeText(context, "Could not open the private server link", Toast.LENGTH_SHORT).show()
    }

    fun showSaved(context: Context, entry: GamesHistoryStore.Entry) {
        val activity = FluentDialog.activity(context) ?: return
        val servers = try { PrivateServerStore.forGame(entry.placeId, entry.universeId) } catch (_: Exception) {
            Toast.makeText(context, "Could not load saved private servers", Toast.LENGTH_SHORT).show()
            return
        }
        if (servers.isEmpty()) {
            FluentDialog.showText(activity, "Saved private servers", "No private servers saved for this game yet.", activity.getString(android.R.string.ok))
            return
        }
        FluentDialog.showList(activity, "Saved private servers", servers.map { server ->
            FluentDialog.Item(server.name, "Join or remove") { showServerActions(context, entry, server) }
        }, activity.getString(android.R.string.cancel))
    }

    private fun showServerActions(context: Context, entry: GamesHistoryStore.Entry, server: PrivateServerStore.Saved) {
        val activity = FluentDialog.activity(context) ?: return
        FluentDialog.showList(activity, server.name, listOf(
            FluentDialog.Item("Join private server") {
                if (!open(context, server.link)) Toast.makeText(context, "Could not open the private server link", Toast.LENGTH_SHORT).show()
            },
            FluentDialog.Item("Remove saved server") {
                try { PrivateServerStore.remove(server.id); showSaved(context, entry) }
                catch (_: Exception) { Toast.makeText(context, "Could not remove the saved server", Toast.LENGTH_SHORT).show() }
            }
        ), activity.getString(android.R.string.cancel))
    }

    private fun open(context: Context, link: String): Boolean {
        val valid = PrivateServerStore.validateLink(link) ?: return false
        fun intent() = Intent(Intent.ACTION_VIEW, Uri.parse(valid.url)).addCategory(Intent.CATEGORY_BROWSABLE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent().setPackage(RobloxClientData().executablePackage))
            true
        } catch (_: ActivityNotFoundException) {
            try { context.startActivity(intent()); true } catch (_: Exception) { false }
        } catch (_: Exception) { false }
    }
}
