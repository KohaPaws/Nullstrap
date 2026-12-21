package com.chevstrap.rbx.ui.views.settings.pages

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.text.format.DateUtils
import android.util.LruCache
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.graphics.toColorInt
import com.chevstrap.rbx.App
import com.chevstrap.rbx.CustomWatcher
import com.chevstrap.rbx.R
import com.chevstrap.rbx.enums.ServerType
import com.chevstrap.rbx.ui.components.FluentTheme
import com.chevstrap.rbx.ui.views.customDialogs.FluentDialog
import com.chevstrap.rbx.utility.GameShortcuts
import com.chevstrap.rbx.utility.GamesHistoryStore
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** Shared game tiles for the launcher and the full history screen. */
object RecentGamesGrid {
    private val loader = Executors.newFixedThreadPool(3)
    private val main = Handler(Looper.getMainLooper())
    private val pendingThumbnails = mutableMapOf<String, MutableList<java.lang.ref.WeakReference<ImageView>>>()
    private val cache = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun create(context: Context, entries: List<GamesHistoryStore.Entry>, dense: Boolean, onFavoritesChanged: (() -> Unit)? = null): View {
        val density = context.resources.displayMetrics.density
        fun px(dp: Float) = (dp * density + 0.5f).toInt()
        val availableDp = context.resources.configuration.screenWidthDp.coerceAtLeast(240) - 48
        val columns = if (dense) (availableDp / 90).coerceIn(3, 6) else 3
        val activeKey = runCatching {
            CustomWatcher.getInstance().activityWatcher?.let { watcher ->
                if (watcher.isInExperience) watcher.data?.let(GamesHistoryStore::keyOf) else null
            }
        }.getOrNull()

        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            entries.chunked(columns).forEach { line ->
                val row = EqualHeightRow(context)
                line.forEachIndexed { index, entry ->
                    row.addView(tile(context, entry, entry.key == activeKey, dense, onFavoritesChanged),
                        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                            val start = if (!dense && index == 0) 0 else px(4f)
                            val end = if (!dense && index == columns - 1) 0 else px(4f)
                            setMargins(start, px(6f), end, px(6f))
                        })
                }
                repeat(columns - line.size) {
                    row.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f).apply {
                        setMargins(px(4f), 0, px(4f), 0)
                    })
                }
                addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
        }
    }

    fun isFavorite(context: Context, entry: GamesHistoryStore.Entry): Boolean =
        context.getSharedPreferences("favorite_games", Context.MODE_PRIVATE).getBoolean(favoriteKey(entry), false)

    private fun favoriteKey(entry: GamesHistoryStore.Entry) =
        if (entry.universeId != 0L) "universe:${entry.universeId}" else "place:${entry.placeId}"

    private fun tile(context: Context, entry: GamesHistoryStore.Entry, active: Boolean, dense: Boolean, onFavoritesChanged: (() -> Unit)?): View {
        fun px(dp: Float) = LauncherSampleUi.px(context, dp)
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            isFocusable = true
            contentDescription = "${entry.name.ifBlank { "Place ${entry.placeId}" }}${if (isFavorite(context, entry)) ", favorite" else ""}, ${sessionText(entry, active)}, ${lastPlayed(entry)}. Tap for game actions."
            setOnClickListener { showActions(context, entry, onFavoritesChanged) }
            setOnLongClickListener {
                GameShortcuts.pinAsync(context, entry) { pinned ->
                    Toast.makeText(context, if (pinned) "Shortcut requested" else "Could not pin shortcut", Toast.LENGTH_SHORT).show()
                }
                true
            }
            val image = SquareImage(context).apply {
                setImageResource(R.drawable.lucide_gamepad_2)
                imageTintList = ColorStateList.valueOf(FluentTheme.SUBTLE.toColorInt())
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                background = LauncherSampleUi.rounded(context, FluentTheme.SURFACE_2, FluentTheme.CARD_RADIUS, FluentTheme.BORDER)
                clipToOutline = true
            }
            addView(image, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = android.view.Gravity.CENTER_HORIZONTAL
            })
            loadThumbnail(entry.thumbnailUrl, image)
            addView(LauncherSampleUi.label(context, (if (isFavorite(context, entry)) "★ " else "") + entry.name.ifBlank { "Place ${entry.placeId}" }, 12f, FluentTheme.TEXT, true).apply {
                maxLines = 2
                if (dense && FluentTheme.compactGuiEnabled) minLines = 2
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = px(if (dense) 6f else 4f) })
            addView(LauncherSampleUi.label(context, sessionText(entry, active), 10f, FluentTheme.MUTED).apply { maxLines = 2; if (dense && FluentTheme.compactGuiEnabled) minLines = 2 },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = px(3f) })
            addView(LauncherSampleUi.label(context, lastPlayed(entry), 10f, FluentTheme.SUBTLE).apply { maxLines = 2; if (dense && FluentTheme.compactGuiEnabled) minLines = 2 },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = px(2f) })
            if (FluentTheme.compactGuiEnabled) {
                addView(View(context), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
                addView(LauncherSampleUi.smallButton(context, context.getString(R.string.compact_game_play)) {
                    try {
                        entry.copy(jobId = "", serverType = ServerType.PUBLIC).rejoin(context)
                    } catch (e: Exception) {
                        App.logger.writeException("RecentGamesGrid::launch", e)
                        Toast.makeText(context, "Could not launch game", Toast.LENGTH_SHORT).show()
                    }
                }.apply { contentDescription = context.getString(R.string.compact_game_play_description, entry.name.ifBlank { "Place ${entry.placeId}" }) },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(48f)).apply { topMargin = px(4f) })
            }
        }
    }

    private fun showActions(context: Context, entry: GamesHistoryStore.Entry, onFavoritesChanged: (() -> Unit)?) {
        val activity = FluentDialog.activity(context) ?: return
        fun launch(game: GamesHistoryStore.Entry) {
            try { game.rejoin(context) } catch (e: Exception) {
                App.logger.writeException("RecentGamesGrid::launch", e)
                Toast.makeText(context, "Could not launch game", Toast.LENGTH_SHORT).show()
            }
        }
        val actions = mutableListOf(
            FluentDialog.Item("Join game", "Join an available public server") {
                launch(entry.copy(jobId = "", serverType = ServerType.PUBLIC))
            }
        )
        if (entry.jobId.isNotBlank()) {
            actions.add(FluentDialog.Item("Rejoin server", "Expired or reserved servers may not be joinable") { launch(entry) })
        }
        actions.add(FluentDialog.Item(if (isFavorite(context, entry)) "Remove favorite" else "Add favorite") {
            val preferences = context.getSharedPreferences("favorite_games", Context.MODE_PRIVATE)
            preferences.edit().putBoolean(favoriteKey(entry), !isFavorite(context, entry)).apply()
            onFavoritesChanged?.invoke()
        })
        actions.add(FluentDialog.Item("Pin shortcut") {
            GameShortcuts.pinAsync(context, entry) { pinned ->
                Toast.makeText(context, if (pinned) "Shortcut requested" else "Could not pin shortcut", Toast.LENGTH_SHORT).show()
            }
        })
        FluentDialog.showList(activity, entry.name.ifBlank { "Place ${entry.placeId}" }, actions, context.getString(android.R.string.cancel))
    }

    private fun sessionText(entry: GamesHistoryStore.Entry, active: Boolean): String {
        if (entry.timeJoined <= 0) return "Playtime unavailable"
        val end = if (active) System.currentTimeMillis() else entry.timeLeft
        if (end < entry.timeJoined) return "Playtime unavailable"
        val minutes = (end - entry.timeJoined) / 60_000L
        return if (minutes < 1) "<1 min${if (active) " · playing" else " last session"}"
        else "$minutes min${if (active) " · playing" else " last session"}"
    }

    private fun lastPlayed(entry: GamesHistoryStore.Entry): String {
        val playedAt = if (entry.timeLeft > entry.timeJoined) entry.timeLeft else entry.timeJoined
        if (playedAt <= 0) return "Last played unknown"
        val ago = DateUtils.getRelativeTimeSpanString(playedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
        return "Played $ago"
    }

    private fun loadThumbnail(url: String, target: ImageView) {
        if (url.isBlank()) return
        target.tag = url
        cache.get(url)?.let { target.setImageBitmap(it); target.imageTintList = null; target.scaleType = ImageView.ScaleType.CENTER_CROP; return }
        val pending = pendingThumbnails[url]
        if (pending != null) {
            pending.add(java.lang.ref.WeakReference(target))
            return
        }
        pendingThumbnails[url] = mutableListOf(java.lang.ref.WeakReference(target))
        loader.execute {
            val bitmap = try {
                (URL(url).openConnection() as HttpURLConnection).run {
                    connectTimeout = 5000
                    readTimeout = 5000
                    try {
                        val bytes = inputStream.use { input ->
                            val output = ByteArrayOutputStream()
                            val buffer = ByteArray(8192)
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                if (output.size() + count > 8 * 1024 * 1024) throw IOException("Thumbnail too large")
                                output.write(buffer, 0, count)
                            }
                            output.toByteArray()
                        }
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                        var sample = 1
                        while (bounds.outWidth / (sample * 2) >= 384 && bounds.outHeight / (sample * 2) >= 384) sample *= 2
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                    } finally { disconnect() }
                }
            } catch (_: Exception) { null }
            if (bitmap != null) cache.put(url, bitmap)
            main.post {
                val waiting = pendingThumbnails.remove(url).orEmpty()
                if (bitmap != null) waiting.forEach { reference ->
                    val image = reference.get()
                    if (image != null && image.tag == url) {
                        image.imageTintList = null
                        image.scaleType = ImageView.ScaleType.CENTER_CROP
                        image.setImageBitmap(bitmap)
                    }
                }
            }
        }
    }

    private class EqualHeightRow(context: Context) : LinearLayout(context) {
        init { orientation = HORIZONTAL }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            for (index in 0 until childCount) {
                val child = getChildAt(index)
                if (child.visibility == View.GONE) continue
                val params = child.layoutParams as LayoutParams
                if (params.height != ViewGroup.LayoutParams.WRAP_CONTENT) continue
                val height = (measuredHeight - paddingTop - paddingBottom - params.topMargin - params.bottomMargin).coerceAtLeast(0)
                child.measure(
                    MeasureSpec.makeMeasureSpec(child.measuredWidth, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
                )
            }
        }
    }

    private class SquareImage(context: Context) : androidx.appcompat.widget.AppCompatImageView(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            setMeasuredDimension(measuredWidth, measuredWidth)
        }
    }
}
