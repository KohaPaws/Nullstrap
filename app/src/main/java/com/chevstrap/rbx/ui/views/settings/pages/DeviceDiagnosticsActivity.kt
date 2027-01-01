package com.chevstrap.rbx.ui.views.settings.pages

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.os.Bundle
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.toColorInt
import androidx.lifecycle.lifecycleScope
import com.chevstrap.rbx.R
import com.chevstrap.rbx.ui.components.FluentTheme
import com.chevstrap.rbx.utility.DeviceDiagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DeviceDiagnosticsActivity : AppCompatActivity() {
    private lateinit var rows: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = getString(R.string.diagnostics_title)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            setBackgroundColor(FluentTheme.SURFACE.toColorInt())
        }
        root.addView(LauncherSampleUi.label(this, getString(R.string.diagnostics_title), 20f, FluentTheme.TEXT, true))
        root.addView(LauncherSampleUi.label(this, getString(R.string.diagnostics_copy_hint), 12f, FluentTheme.SUBTLE))
        rows = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = LauncherSampleUi.rounded(this@DeviceDiagnosticsActivity, FluentTheme.SURFACE_2, FluentTheme.CARD_RADIUS, FluentTheme.BORDER_STRONG)
        }
        root.addView(rows, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
        val actions = LinearLayout(this).apply { gravity = android.view.Gravity.CENTER_VERTICAL }
        actions.addView(LauncherSampleUi.accentButton(this, getString(R.string.diagnostics_copy), R.drawable.lucide_copy) { copyReport() }, LinearLayout.LayoutParams(0, dp(48), 1f))
        actions.addView(LauncherSampleUi.smallButton(this, getString(R.string.diagnostics_close)) { finish() }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(8) })
        root.addView(actions, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) })
        setContentView(root)
        loadReport()
    }

    private fun loadReport() {
        lifecycleScope.launch {
            val report = withContext(Dispatchers.IO) { DeviceDiagnostics.report(applicationContext) }
            rows.removeAllViews()
            report.lines().forEachIndexed { index, line ->
                val value = TextView(this@DeviceDiagnosticsActivity).apply {
                    text = line
                    textSize = 13f
                    typeface = Typeface.MONOSPACE
                    setTextColor(FluentTheme.TEXT.toColorInt())
                    setTextIsSelectable(true)
                    maxLines = 2
                    setPadding(dp(4), dp(7), dp(4), dp(7))
                }
                rows.addView(value, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                if (index < report.lines().lastIndex) rows.addView(android.view.View(this@DeviceDiagnosticsActivity).apply {
                    setBackgroundColor(FluentTheme.BORDER_STRONG.toColorInt())
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
            }
        }
    }

    private fun copyReport() {
        val report = (0 until rows.childCount).mapNotNull { (rows.getChildAt(it) as? TextView)?.text?.toString() }.joinToString("\n")
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Nullstrap diagnostics", report))
        android.widget.Toast.makeText(this, getString(R.string.diagnostics_copied), android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()
}
