package com.chevstrap.rbx.ui.views.settings.pages

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.Size
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.toColorInt
import androidx.lifecycle.lifecycleScope
import com.chevstrap.rbx.R
import com.chevstrap.rbx.ui.components.FluentTheme
import com.chevstrap.rbx.ui.views.customDialogs.FluentDialog
import com.chevstrap.rbx.utility.ScreenshotStore
import com.chevstrap.rbx.utility.StoredScreenshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

class ScreenshotGalleryActivity : AppCompatActivity() {
    private lateinit var content: LinearLayout
    private val selected = LinkedHashSet<String>()
    private val thumbnails = Executors.newFixedThreadPool(2)
    private var screenshots: List<StoredScreenshot> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = getString(R.string.settings_screenshots_title)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
            setBackgroundColor(FluentTheme.SURFACE.toColorInt())
        }
        setContentView(ScrollView(this).apply { addView(content) })
        refresh()
    }

    override fun onDestroy() { thumbnails.shutdownNow(); super.onDestroy() }

    private fun refresh() {
        content.removeAllViews()
        content.addView(LauncherSampleUi.label(this, getString(R.string.settings_screenshots_title), 20f, FluentTheme.TEXT, true))
        content.addView(LauncherSampleUi.smallButton(this, getString(android.R.string.cancel)) { finish() })
        content.addView(LauncherSampleUi.smallButton(this, getString(R.string.screenshots_delete_all)) { confirmDeleteAll() })
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { ScreenshotStore.list(applicationContext) }.getOrDefault(emptyList()) }
            screenshots = result
            if (result.isEmpty()) {
                content.addView(LauncherSampleUi.label(this@ScreenshotGalleryActivity, getString(R.string.screenshots_empty), 14f, FluentTheme.SUBTLE))
                return@launch
            }
            val selectedCount = selected.count { chosen -> result.any { it.uri.toString() == chosen } }
            val actionRow = LinearLayout(this@ScreenshotGalleryActivity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            actionRow.addView(LauncherSampleUi.smallButton(this@ScreenshotGalleryActivity, getString(if (selectedCount == result.size) R.string.screenshots_select_none else R.string.screenshots_select_all)) {
                if (selectedCount == result.size) selected.clear() else selected.addAll(result.map { it.uri.toString() })
                refresh()
            }, LinearLayout.LayoutParams(0, dp(44), 1f))
            actionRow.addView(LauncherSampleUi.smallButton(this@ScreenshotGalleryActivity, getString(R.string.screenshots_delete_selected, selectedCount)) {
                confirmDeleteSelected()
            }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginStart = dp(6) })
            content.addView(actionRow)
            val grid = GridLayout(this@ScreenshotGalleryActivity).apply { columnCount = 2; useDefaultMargins = true }
            result.forEach { screenshot -> grid.addView(makeTile(screenshot), GridLayout.LayoutParams().apply {
                width = (resources.displayMetrics.widthPixels - dp(54)) / 2
                height = dp(250)
                setMargins(dp(3), dp(6), dp(3), dp(6))
            }) }
            content.addView(grid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
    }

    private fun makeTile(item: StoredScreenshot): ViewGroup {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = LauncherSampleUi.rounded(this@ScreenshotGalleryActivity, FluentTheme.SURFACE_2, FluentTheme.CARD_RADIUS, FluentTheme.BORDER_STRONG)
        }
        val image = ImageView(this).apply {
            tag = item.uri.toString()
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = item.name
            setBackgroundColor(FluentTheme.SUBTLE_FILL.toColorInt())
            setOnClickListener { showPreview(item) }
            setOnLongClickListener { toggleSelected(item); true }
        }
        card.addView(image, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(155)))
        val title = LauncherSampleUi.label(this, item.name, 11f, FluentTheme.TEXT, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        card.addView(title)
        val isSelected = item.uri.toString() in selected
        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        controls.addView(LauncherSampleUi.smallButton(this, getString(if (isSelected) R.string.screenshots_selected else R.string.screenshots_select)) {
            toggleSelected(item)
        }, LinearLayout.LayoutParams(0, dp(40), 1f))
        controls.addView(LauncherSampleUi.smallButton(this, getString(R.string.screenshots_crop)) {
            openCrop(item)
        }, LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginStart = dp(4) })
        controls.addView(LauncherSampleUi.smallButton(this, getString(R.string.screenshots_delete)) {
            confirmDelete(item)
        }, LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginStart = dp(4) })
        card.addView(controls)
        thumbnails.execute {
            val bitmap = loadBitmap(item.uri, sample = 4)
            runOnUiThread { if (image.tag == item.uri.toString()) bitmap?.let(image::setImageBitmap) }
        }
        return card
    }

    private fun loadBitmap(uri: Uri, sample: Int): Bitmap? = runCatching {
        ScreenshotStore.open(applicationContext, uri)?.use { input ->
            BitmapFactory.Options().apply { inSampleSize = sample.coerceAtLeast(1); inPreferredConfig = Bitmap.Config.ARGB_8888 }
                .let { BitmapFactory.decodeStream(input, null, it) }
        }
    }.getOrNull()

    private fun toggleSelected(item: StoredScreenshot) {
        val key = item.uri.toString()
        if (!selected.add(key)) selected.remove(key)
        refresh()
    }

    private fun showPreview(item: StoredScreenshot) {
        thumbnails.execute {
            val bitmap = loadBitmap(item.uri, sample = 2)
            runOnUiThread {
                if (bitmap == null) { showError(getString(R.string.screenshots_preview_failed)); return@runOnUiThread }
                val image = ImageView(this).apply { setImageBitmap(bitmap); adjustViewBounds = true; maxHeight = dp(520); maxWidth = resources.displayMetrics.widthPixels - dp(48) }
                FluentDialog.showContent(this, item.name, image, getString(R.string.screenshots_crop), secondaryText = getString(R.string.screenshots_close), onPrimary = { openCrop(item); true })
            }
        }
    }

    private fun openCrop(item: StoredScreenshot) {
        startActivity(android.content.Intent(this, ScreenshotCropActivity::class.java).putExtra(ScreenshotCropActivity.EXTRA_SCREENSHOT_URI, item.uri.toString()))
    }

    private fun confirmDelete(item: StoredScreenshot) {
        val body = LauncherSampleUi.label(this, getString(R.string.screenshots_delete_one_confirm, item.name), 14f, FluentTheme.TEXT)
        FluentDialog.showContent(this, getString(R.string.screenshots_delete), body, getString(R.string.screenshots_delete), secondaryText = getString(android.R.string.cancel), onPrimary = {
            deleteItems(listOf(item))
            true
        })
    }

    private fun confirmDeleteSelected() {
        val items = screenshots.filter { it.uri.toString() in selected }
        if (items.isEmpty()) return
        val body = LauncherSampleUi.label(this, getString(R.string.screenshots_delete_selected_confirm, items.size), 14f, FluentTheme.TEXT)
        FluentDialog.showContent(this, getString(R.string.screenshots_delete), body, getString(R.string.screenshots_delete), secondaryText = getString(android.R.string.cancel), onPrimary = {
            deleteItems(items)
            true
        })
    }

    private fun confirmDeleteAll() {
        if (screenshots.isEmpty()) return
        val body = LauncherSampleUi.label(this, getString(R.string.screenshots_delete_all_confirm, screenshots.size), 14f, FluentTheme.TEXT)
        FluentDialog.showContent(this, getString(R.string.screenshots_delete_all), body, getString(R.string.screenshots_delete_all), secondaryText = getString(android.R.string.cancel), onPrimary = {
            deleteItems(screenshots)
            true
        })
    }

    private fun deleteItems(items: List<StoredScreenshot>) {
        lifecycleScope.launch {
            val deleted = withContext(Dispatchers.IO) { items.count { ScreenshotStore.delete(applicationContext, it.uri) } }
            selected.clear()
            android.widget.Toast.makeText(this@ScreenshotGalleryActivity, getString(R.string.screenshots_deleted_count, deleted), android.widget.Toast.LENGTH_SHORT).show()
            refresh()
        }
    }

    private fun showError(message: String) { FluentDialog.showText(this, getString(R.string.screenshots_title), message, getString(android.R.string.ok)) }
    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()
}
