package com.chevstrap.rbx.ui.views.settings.pages

import android.graphics.Color
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.toColorInt
import androidx.fragment.app.FragmentActivity
import chevstrap.preference.PrefsManager
import com.chevstrap.rbx.integrations.DiscordClientApps
import com.chevstrap.rbx.integrations.RpcStatus
import com.chevstrap.rbx.ui.components.FluentTheme
import com.chevstrap.rbx.ui.views.customDialogs.FluentDialog

object DiscordClientPicker {
    fun show(activity: FragmentActivity, onSelected: () -> Unit) {
        val apps = DiscordClientApps.launchable(activity)
        val ctx = activity
        val body = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(LauncherSampleUi.px(ctx, 16f), 0, LauncherSampleUi.px(ctx, 16f), 0)
        }
        val search = FluentDialog.inputField(ctx, "Search apps or package IDs", "")
        body.addView(search)
        val rows = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        body.addView(rows, LinearLayout.LayoutParams(-1, -2).apply { topMargin = LauncherSampleUi.px(ctx, 8f) })
        var dialog: android.app.Dialog? = null

        fun render(query: String) {
            rows.removeAllViews()
            val filtered = apps.filter {
                it.label.contains(query, ignoreCase = true) || it.packageName.contains(query, ignoreCase = true)
            }
            if (filtered.isEmpty()) {
                rows.addView(LauncherSampleUi.label(ctx, "No matching launchable apps.", 13f, FluentTheme.SUBTLE))
                return
            }
            filtered.forEach { app ->
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(LauncherSampleUi.px(ctx, 8f), LauncherSampleUi.px(ctx, 8f), LauncherSampleUi.px(ctx, 8f), LauncherSampleUi.px(ctx, 8f))
                    minimumHeight = LauncherSampleUi.px(ctx, 56f)
                    isClickable = true
                    isFocusable = true
                    setBackgroundColor(Color.TRANSPARENT)
                    setOnClickListener {
                        PrefsManager.setDiscordClientPackage(app.packageName)
                        RpcStatus.resetSessionState()
                        RpcStatus.probe()
                        dialog?.dismiss()
                        onSelected()
                    }
                }
                val icon = ImageView(ctx).apply {
                    setImageDrawable(runCatching { ctx.packageManager.getApplicationIcon(app.packageName) }.getOrNull())
                    contentDescription = null
                }
                row.addView(icon, LinearLayout.LayoutParams(LauncherSampleUi.px(ctx, 40f), LauncherSampleUi.px(ctx, 40f)))
                val labels = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                labels.addView(LauncherSampleUi.label(ctx, app.label, 14f, FluentTheme.TEXT))
                labels.addView(LauncherSampleUi.label(ctx, app.packageName, 11f, FluentTheme.SUBTLE))
                row.addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = LauncherSampleUi.px(ctx, 12f) })
                if (app.packageName == DiscordClientApps.selectedPackage()) {
                    row.addView(TextView(ctx).apply { text = "Selected"; textSize = 11f; setTextColor(FluentTheme.ACCENT.toColorInt()) })
                }
                rows.addView(row)
            }
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = render(s?.toString()?.trim().orEmpty())
            override fun afterTextChanged(s: Editable?) = Unit
        })
        render("")
        dialog = FluentDialog.showContent(
            activity = activity,
            title = "Choose Discord client",
            subtitle = "Likely Discord clients appear first. Selection does not control which account the SDK uses.",
            body = body,
            primaryText = "Close"
        )
    }
}
