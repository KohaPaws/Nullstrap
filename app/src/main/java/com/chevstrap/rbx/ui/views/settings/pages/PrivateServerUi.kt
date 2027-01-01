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
            isFocusableInTouchMode = true
            val padding = LauncherSampleUi.px(activity, 24f)
            setPadding(padding, 0, padding, padding)
            addView(name, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(link, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = LauncherSampleUi.px(activity, 12f)
            })
            addView(PrivateServerListUi.create(activity), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = LauncherSampleUi.px(activity, 20f)
            })
            requestFocus()
        }
        FluentDialog.showContent(
            activity, "Join private server", body, "Join",
            subtitle = "Enter a name and Roblox private server link. The next detected game will be associated with it; activity tracking requires Roblox access.",
            secondaryText = activity.getString(android.R.string.cancel),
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
                val valid = PrivateServerStore.validateLink(link)
                val placeId = valid?.placeId
                if (placeId != null) {
                    val universeId = runCatching { GamesHistoryStore.read(250).firstOrNull { it.placeId == placeId }?.universeId ?: 0L }.getOrDefault(0L)
                    GameProfileLauncher.launch(appContext, placeId, universeId, "Private server") {
                        val opened = open(appContext, link)
                        if (!opened) {
                            runCatching { PrivateServerStore.cancelPending(link) }
                            Toast.makeText(appContext, "Could not open the private server link", Toast.LENGTH_LONG).show()
                        }
                        opened
                    }
                } else if (!open(appContext, link)) {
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
        else confirmJoin(context, saved)
    }

    fun showSaved(context: Context, entry: GamesHistoryStore.Entry) {
        val activity = FluentDialog.activity(context) ?: return
        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val inset = LauncherSampleUi.px(activity, 24f)
            setPadding(inset, 0, inset, inset)
            addView(PrivateServerListUi.create(activity, entry))
        }
        FluentDialog.showContent(activity, "Saved private servers", body, activity.getString(android.R.string.ok))
    }

    fun confirmJoin(context: Context, server: PrivateServerStore.Saved) {
        val activity = FluentDialog.activity(context) ?: return
        val body = LauncherSampleUi.label(activity, "Join ${server.name}?", 14f, com.chevstrap.rbx.ui.components.FluentTheme.TEXT).apply {
            maxLines = 4
            val inset = LauncherSampleUi.px(activity, 24f)
            setPadding(inset, 0, inset, inset)
        }
        FluentDialog.showContent(activity, "Join private server?", body, "Join", secondaryText = activity.getString(android.R.string.cancel), onPrimary = {
            GameProfileLauncher.launch(context, server.placeId, server.universeId, server.gameName.ifBlank { server.name }) {
                open(context, server.link)
            }
            true
        })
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
