package com.chevstrap.rbx.ui.views.settings.pages

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.toColorInt
import androidx.lifecycle.lifecycleScope
import com.chevstrap.rbx.R
import com.chevstrap.rbx.ui.components.FluentTheme
import com.chevstrap.rbx.ui.views.customDialogs.FluentDialog
import com.chevstrap.rbx.utility.ScreenshotStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ScreenshotCropActivity : AppCompatActivity() {
    private lateinit var cropView: ScreenshotCropView
    private var sourceBitmap: Bitmap? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = getString(R.string.screenshots_crop_title)
        val uri = intent.getStringExtra(EXTRA_SCREENSHOT_URI)?.let(Uri::parse)
        if (uri == null) { finish(); return }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
            setBackgroundColor(FluentTheme.SURFACE.toColorInt())
        }
        root.addView(LauncherSampleUi.label(this, getString(R.string.screenshots_crop_title), 18f, FluentTheme.TEXT, true))
        root.addView(LauncherSampleUi.label(this, getString(R.string.screenshots_crop_hint), 12f, FluentTheme.SUBTLE))
        cropView = ScreenshotCropView(this)
        root.addView(cropView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(480)).apply { topMargin = dp(10); bottomMargin = dp(12) })
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        buttons.addView(LauncherSampleUi.smallButton(this, getString(R.string.screenshots_close)) { finish() }, LinearLayout.LayoutParams(0, dp(48), 1f))
        buttons.addView(LauncherSampleUi.accentButton(this, getString(R.string.screenshots_crop_save), R.drawable.lucide_image) { saveCrop(uri) }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(8) })
        root.addView(buttons)
        setContentView(root)
        load(uri)
    }

    override fun onDestroy() { sourceBitmap?.recycle(); super.onDestroy() }

    private fun load(uri: Uri) {
        lifecycleScope.launch {
            val bitmap = withContext(Dispatchers.IO) { loadScaled(uri) }
            if (bitmap == null) {
                FluentDialog.showText(this@ScreenshotCropActivity, getString(R.string.screenshots_crop_title), getString(R.string.screenshots_preview_failed), getString(android.R.string.ok))
                return@launch
            }
            sourceBitmap = bitmap
            cropView.setBitmap(bitmap)
        }
    }

    private fun loadScaled(uri: Uri): Bitmap? {
        val bytes = ScreenshotStore.open(applicationContext, uri)?.use { it.readBytes() } ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        val maxDimension = maxOf(bounds.outWidth, bounds.outHeight)
        while (maxDimension / sample > 2800) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    private fun saveCrop(source: Uri) {
        val cropped = cropView.croppedBitmap()
        if (cropped == null) { toast(getString(R.string.screenshots_crop_failed)); return }
        lifecycleScope.launch {
            val uri = withContext(Dispatchers.IO) { runCatching { ScreenshotStore.saveBitmap(applicationContext, cropped, cropped = true) }.getOrNull() }
            cropped.recycle()
            if (uri == null) toast(getString(R.string.screenshots_crop_failed))
            else {
                toast(getString(R.string.screenshots_crop_saved))
                finish()
            }
        }
    }

    private fun toast(text: String) = android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_SHORT).show()
    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()

    companion object { const val EXTRA_SCREENSHOT_URI = "screenshot_uri" }
}
