package com.chevstrap.rbx.ui.views.settings.pages

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory
import androidx.core.graphics.toColorInt
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.chevstrap.rbx.App
import com.chevstrap.rbx.CustomWatcher
import com.chevstrap.rbx.R
import com.chevstrap.rbx.enums.ServerType
import com.chevstrap.rbx.extensions.ResourceManagerEx
import com.chevstrap.rbx.ui.components.FluentTheme
import com.chevstrap.rbx.ui.views.customDialogs.FluentDialog
import com.chevstrap.rbx.utility.GameShortcuts
import com.chevstrap.rbx.utility.GamesHistoryStore
import com.chevstrap.rbx.utility.playtime.PlaytimeStore
import java.net.HttpURLConnection
import java.net.URL
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class GamesHistoryFragment : Fragment() {
    private val main = Handler(Looper.getMainLooper())

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val view = inflater.inflate(R.layout.page_fragment, container, false)
        view.findViewById<View>(R.id.linear_desc).visibility = View.GONE
        return view
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val root = view.findViewById<LinearLayout>(R.id.linear2)
        viewLifecycleOwner.lifecycleScope.launch {
            val (history, totals) = withContext(Dispatchers.IO) {
                GamesHistoryStore.gameHistory() to PlaytimeStore.summary().experiences.associate { it.key to it.totalMillis }
            }
            render(root, history, totals)
        }
    }

    private fun render(root: LinearLayout, history: List<GamesHistoryStore.Entry>, totals: Map<String, Long>) {
        val ctx = requireContext()

        root.addView(toolbar(ctx))

        if (history.isEmpty()) {
            root.addView(emptyState(ctx))
            return
        }

        root.addView(LauncherSampleUi.label(ctx, "Tap a game for join, rejoin and shortcut options", 12f, FluentTheme.MUTED).apply {
            maxLines = 2
            setPadding(0, px(4f), 0, px(6f))
        })
        var query = ""
        var sort = 0
        var visibleCount = 100
        val results = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        fun refreshResults() {
            val filtered = history.filter { it.name.contains(query, true) || it.creator.contains(query, true) || it.placeId.toString().contains(query) }
            val ordered = when (sort) {
                1 -> filtered.filter { RecentGamesGrid.isFavorite(ctx, it) }
                2 -> filtered.sortedByDescending { totals[if (it.universeId != 0L) "u:${it.universeId}" else "p:${it.placeId}"] ?: 0L }
                else -> filtered.sortedByDescending { maxOf(it.timeJoined, it.timeLeft) }
            }
            results.removeAllViews()
            if (ordered.isEmpty()) results.addView(LauncherSampleUi.label(ctx, "No matching games", 13f, FluentTheme.MUTED))
            else {
                results.addView(RecentGamesGrid.create(ctx, ordered.take(visibleCount), dense = true) { refreshResults() })
                if (ordered.size > visibleCount) {
                    results.addView(LauncherSampleUi.smallButton(ctx, "Show more (${ordered.size - visibleCount} remaining)") {
                        visibleCount += 100
                        refreshResults()
                    })
                }
            }
        }
        root.addView(LauncherSampleUi.searchField(ctx, "Search games") { query = it.trim(); visibleCount = 100; refreshResults() })
        val sortButton = LauncherSampleUi.smallButton(ctx, "Sort: recent") {
            sort = (sort + 1) % 3
            refreshResults()
        }
        sortButton.setOnClickListener {
            sort = (sort + 1) % 3
            visibleCount = 100
            sortButton.text = when (sort) { 1 -> "Favorites"; 2 -> "Sort: playtime"; else -> "Sort: recent" }
            refreshResults()
        }
        root.addView(sortButton)
        root.addView(results)
        refreshResults()
    }

    private fun toolbar(ctx: Context): View {
        val bar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, px(4f), 0, px(8f))
        }
        bar.addView(
            LauncherSampleUi.accentButton(ctx, "Playtime stats", R.drawable.lucide_activity) {
                (activity as? com.chevstrap.rbx.SettingsActivity)?.movePage(
                    com.chevstrap.rbx.ui.viewModels.settings.SettingsScreenViewModel.PAGE_PLAYTIME
                )
            },
            LinearLayout.LayoutParams(0, px(48f), 1f).apply { marginEnd = px(6f) }
        )
        bar.addView(
            LauncherSampleUi.smallButton(ctx, "Pin by Place ID") { pinPlaceDialog(ctx) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, px(48f))
        )
        return bar
    }

    private fun pinPlaceDialog(ctx: Context) {
        val activity = FluentDialog.activity(ctx) ?: return
        FluentDialog.showInput(
            activity = activity,
            title = "Pin game shortcut",
            subtitle = "Enter a Roblox Place ID to pin it to the home screen.",
            icon = R.drawable.lucide_house,
            hint = "Place ID",
            initial = "",
            inputType = android.text.InputType.TYPE_CLASS_NUMBER,
            positiveText = activity.getString(android.R.string.ok),
            secondaryText = activity.getString(android.R.string.cancel),
            onSubmit = { value ->
                val placeId = value.trim().toLongOrNull()
                if (placeId != null) {
                    GameShortcuts.pinPlaceAsync(ctx, placeId, "Place $placeId") { ok ->
                        android.widget.Toast.makeText(ctx, if (ok) "Shortcut requested" else "Could not pin shortcut", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }

    private fun activeSessionKey(): String? {
        return try {
            val watcher = CustomWatcher.getInstance().activityWatcher ?: return null
            if (!watcher.isInExperience) return null
            watcher.data?.let(GamesHistoryStore::keyOf)
        } catch (_: Exception) {
            null
        }
    }

    private fun dayLabel(millis: Long): String {
        val day = Calendar.getInstance().apply { timeInMillis = millis }
        val today = Calendar.getInstance()
        val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        fun same(a: Calendar, b: Calendar) = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
        return when {
            same(day, today) -> "Today"
            same(day, yesterday) -> "Yesterday"
            else -> DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault()).format(Date(millis))
        }
    }

    private fun emptyState(ctx: Context): View {
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(px(16f), px(32f), px(16f), px(32f))
            background = LauncherSampleUi.rounded(ctx, FluentTheme.SURFACE, FluentTheme.CONTROL_RADIUS, FluentTheme.BORDER)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = px(6f) }
            addView(ImageView(ctx).apply {
                setImageResource(R.drawable.lucide_gamepad_2)
                imageTintList = ColorStateList.valueOf(FluentTheme.SUBTLE.toColorInt())
            }, LinearLayout.LayoutParams(px(32f), px(32f)))
            addView(LauncherSampleUi.label(ctx, "No games yet", 15f, FluentTheme.TEXT, true), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = px(12f) })
        }
    }

    private fun card(ctx: Context, entry: GamesHistoryStore.Entry, active: Boolean): View {
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(12f), px(12f), px(12f), px(12f))
            background = LauncherSampleUi.rounded(ctx, FluentTheme.SURFACE, FluentTheme.CONTROL_RADIUS, FluentTheme.BORDER)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, px(3f), 0, px(3f)) }
        }

        val thumbnail = ImageView(ctx).apply {
            scaleType = ImageView.ScaleType.CENTER
            setImageResource(R.drawable.lucide_gamepad_2)
            imageTintList = ColorStateList.valueOf(FluentTheme.SUBTLE.toColorInt())
            background = LauncherSampleUi.rounded(ctx, FluentTheme.SUBTLE_FILL, FluentTheme.OVERLAY_RADIUS)
            clipToOutline = true
        }
        card.addView(thumbnail, LinearLayout.LayoutParams(px(56f), px(56f)).apply { marginEnd = px(12f) })
        loadThumbnail(entry.thumbnailUrl, thumbnail)

        val copy = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        copy.addView(LauncherSampleUi.label(ctx, entry.name.ifBlank { "Place ${entry.placeId}" }, 14f, FluentTheme.TEXT, true))
        if (entry.creator.isNotBlank()) copy.addView(LauncherSampleUi.label(ctx, "By ${entry.creator}", 12f, FluentTheme.MUTED).apply { setPadding(0, px(2f), 0, 0) })

        val meta = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, px(6f), 0, 0)
        }
        meta.addView(ImageView(ctx).apply {
            setImageResource(R.drawable.lucide_clock)
            imageTintList = ColorStateList.valueOf(FluentTheme.SUBTLE.toColorInt())
        }, LinearLayout.LayoutParams(px(12f), px(12f)).apply { marginEnd = px(4f) })
        meta.addView(LauncherSampleUi.label(ctx, timeText(entry, active), 12f, FluentTheme.SUBTLE), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (active) meta.addView(LauncherSampleUi.statusBadge(ctx, "Playing", FluentTheme.SUCCESS).apply { layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, px(22f)).apply { marginStart = px(6f) } })
        if (entry.serverType == ServerType.RESERVED) meta.addView(LauncherSampleUi.statusBadge(ctx, "Reserved", FluentTheme.WARNING).apply { layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, px(22f)).apply { marginStart = px(6f) } })
        copy.addView(meta)
        card.addView(copy, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        card.addView(LauncherSampleUi.iconButton(ctx, R.drawable.lucide_house, LauncherSampleUi.MUTED) {
            GameShortcuts.pinAsync(ctx, entry) { ok ->
                android.widget.Toast.makeText(ctx, if (ok) "Shortcut requested" else "Could not pin shortcut", android.widget.Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(px(34f), px(34f)).apply { marginStart = px(6f) })

        card.addView(LauncherSampleUi.accentButton(ctx, ResourceManagerEx.getStringOrEmpty(ctx, R.string.context_menu_game_history_rejoin), R.drawable.lucide_play) {
            try {
                GameProfileLauncher.launch(ctx, entry.placeId, entry.universeId, entry.name.ifBlank { "Place ${entry.placeId}" }) {
                    entry.rejoin(ctx)
                    true
                }
            } catch (e: Exception) {
                App.logger.writeException("GamesHistoryFragment::rejoin", e)
            }
        }.apply {
            textSize = 13f
            setPadding(px(12f), 0, px(14f), 0)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, px(34f)).apply { marginStart = px(10f) })

        return card
    }

    private fun timeText(entry: GamesHistoryStore.Entry, active: Boolean): String {
        val format = DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault())
        if (entry.timeJoined <= 0L) return "Unknown time"
        val joined = format.format(Date(entry.timeJoined))
        val end = when {
            entry.timeLeft > 0L -> entry.timeLeft
            active -> System.currentTimeMillis()
            else -> return "Joined $joined"
        }
        val minutes = ((end - entry.timeJoined) / 60_000L).coerceAtLeast(0L)
        val duration = when {
            minutes < 1 -> "<1m"
            minutes < 60 -> "${minutes}m"
            else -> "${minutes / 60}h ${minutes % 60}m"
        }
        return "$joined - ${if (entry.timeLeft > 0L) format.format(Date(entry.timeLeft)) else "now"}, $duration"
    }

    private fun loadThumbnail(url: String, target: ImageView) {
        if (url.isEmpty()) return
        thumbnailCache[url]?.let { applyThumbnail(target, it); return }
        target.tag = url
        loader.execute {
            val bitmap = try {
                (URL(url).openConnection() as HttpURLConnection).run {
                    connectTimeout = 5000
                    readTimeout = 5000
                    inputStream.use { BitmapFactory.decodeStream(it) }
                }
            } catch (e: Exception) {
                App.logger.writeException("GamesHistoryFragment::loadThumbnail", e)
                null
            } ?: return@execute
            thumbnailCache[url] = bitmap
            main.post { if (target.tag == url && isAdded) applyThumbnail(target, bitmap) }
        }
    }

    private fun applyThumbnail(target: ImageView, bitmap: Bitmap) {
        target.imageTintList = null
        target.scaleType = ImageView.ScaleType.CENTER_CROP
        target.setImageDrawable(RoundedBitmapDrawableFactory.create(target.resources, bitmap).apply { cornerRadius = px(FluentTheme.OVERLAY_RADIUS).toFloat() })
    }

    private fun px(value: Float): Int = LauncherSampleUi.px(requireContext(), value)

    companion object {
        private val loader = Executors.newFixedThreadPool(3)
        private val thumbnailCache = mutableMapOf<String, Bitmap>()
    }
}
