package com.chevstrap.rbx.ui.views.settings.pages

import android.content.res.ColorStateList
import android.os.Bundle
import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.toColorInt
import androidx.fragment.app.Fragment
import chevstrap.preference.PrefsManager
import com.chevstrap.rbx.integrations.DiscordClientApps
import com.chevstrap.rbx.integrations.DiscordSdkDownload
import com.chevstrap.rbx.integrations.DiscordSocialPresence
import com.chevstrap.rbx.ui.components.FluentTheme
import com.chevstrap.rbx.ui.views.customDialogs.FluentDialog
import com.chevstrap.rbx.utility.DiscordAccount

class DiscordSdkFragment : Fragment() {
    private var details: TextView? = null
    private var clientDetails: TextView? = null
    private var accountDetails: TextView? = null
    private var linkButton: View? = null
    private var unlinkButton: View? = null
    private var progress: ProgressBar? = null
    private var progressText: TextView? = null
    private var downloadButton: View? = null
    private var uninstallButton: View? = null
    private val onDownloadChanged: (DiscordSdkDownload.DownloadState) -> Unit = { render(it) }
    private val onLinkChanged: () -> Unit = { render(DiscordSdkDownload.state) }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(LauncherSampleUi.px(ctx, 16f), LauncherSampleUi.px(ctx, 14f), LauncherSampleUi.px(ctx, 16f), LauncherSampleUi.px(ctx, 14f))
            background = LauncherSampleUi.rounded(ctx, FluentTheme.SURFACE, FluentTheme.OVERLAY_RADIUS, FluentTheme.BORDER)
        }
        fun addText(text: String, size: Float, color: String, top: Float = 0f): TextView {
            val label = LauncherSampleUi.label(ctx, text, size, color).apply { isSingleLine = false }
            card.addView(label, LinearLayout.LayoutParams(-1, -2).apply { topMargin = LauncherSampleUi.px(ctx, top) })
            return label
        }
        fun addButton(text: String, action: () -> Unit): View {
            val button = LauncherSampleUi.smallButton(ctx, text, action)
            card.addView(button, LinearLayout.LayoutParams(-1, LauncherSampleUi.px(ctx, 42f)).apply { topMargin = LauncherSampleUi.px(ctx, 10f) })
            return button
        }
        addText("Discord SDK", 16f, FluentTheme.TEXT)
        addText("Choose the app Nullstrap should check for. Discord's SDK chooses its own connection; selecting an app does not select an account or guarantee compatibility.", 12f, FluentTheme.SUBTLE, 4f)
        clientDetails = addText("", 12f, FluentTheme.TEXT, 12f)
        addButton("Choose Discord client") {
            activity?.let { DiscordClientPicker.show(it) { render(DiscordSdkDownload.state) } }
        }
        accountDetails = addText("", 12f, FluentTheme.TEXT, 12f)
        addText("Link an account using Discord's authorization flow. Discord may reuse the account signed into its app. Choosing a client above does not select the linked account.", 12f, FluentTheme.SUBTLE, 4f)
        linkButton = addButton("Link Discord account") {
            activity?.let { DiscordSocialPresence.linkAccount(it) }
        }
        unlinkButton = addButton("Use Discord app session instead") {
            showDialog("Use the Discord app session?", "The linked account will be removed from Nullstrap. The SDK will use the Discord app session instead.", "Switch", "Cancel") {
                DiscordSocialPresence.unlinkAccount()
            }
        }
        details = addText("", 12f, FluentTheme.SUBTLE, 12f)
        progress = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = ColorStateList.valueOf(FluentTheme.ACCENT.toColorInt())
            progressBackgroundTintList = ColorStateList.valueOf(FluentTheme.SURFACE_2.toColorInt())
            indeterminateTintList = ColorStateList.valueOf(FluentTheme.ACCENT.toColorInt())
            visibility = View.GONE
        }
        card.addView(progress, LinearLayout.LayoutParams(-1, LauncherSampleUi.px(ctx, 8f)).apply { topMargin = LauncherSampleUi.px(ctx, 12f) })
        progressText = addText("", 12f, FluentTheme.SUBTLE, 6f).apply { visibility = View.GONE }
        downloadButton = addButton("Download Discord SDK") {
            if (!DiscordSdkDownload.discordInstalled(ctx)) {
                showDialog("Discord client required", "Choose an installed and enabled app first. The SDK may not support every client.", "OK")
            } else if (DiscordSdkDownload.isInstalled(ctx)) {
                showDialog("Discord SDK installed", "The SDK for this device is already installed.", "OK")
            } else {
                val abi = DiscordSdkDownload.abi()
                val size = DiscordSdkDownload.expectedSize(abi)?.let { Formatter.formatShortFileSize(ctx, it) }
                showDialog("Download Discord SDK?", "Discord SDK ${DiscordSdkDownload.VERSION} · ${abi ?: "Unsupported device"}${size?.let { " · $it" } ?: ""}", "Download", "Cancel") {
                    DiscordSdkDownload.download(ctx) { error ->
                        if (!isAdded || view == null) return@download
                        if (error == null) {
                            DiscordAccount.resetCachedState()
                            render(DiscordSdkDownload.state)
                            if (PrefsManager.isSdkMode() && !DiscordSocialPresence.initialize(requireActivity())) {
                                showDialog("SDK could not start", "The SDK was downloaded but could not be loaded. See the Discord error for details.", "OK")
                            }
                        } else showDialog("SDK download failed", error, "OK")
                    }
                }
            }
        }
        uninstallButton = addButton("Uninstall Discord SDK") {
            showDialog("Uninstall Discord SDK?", "Rich Presence will stop until the SDK is downloaded again.", "Uninstall", "Cancel") {
                val removed = DiscordSdkDownload.uninstall(ctx)
                DiscordAccount.resetCachedState()
                render(DiscordSdkDownload.state)
                if (!removed) showDialog("Could not uninstall SDK", "Try again after the download has finished.", "OK")
            }
        }
        DiscordSdkDownload.addListener(onDownloadChanged)
        DiscordSocialPresence.addLinkListener(onLinkChanged)
        render(DiscordSdkDownload.state)
        if (DiscordSdkDownload.isInstalled(ctx)) activity?.let { DiscordSocialPresence.initialize(it) }
        return ScrollView(ctx).apply { isFillViewport = true; addView(card) }
    }

    override fun onResume() {
        super.onResume()
        render(DiscordSdkDownload.state)
    }

    private fun showDialog(title: String, message: String, primary: String, secondary: String? = null, action: () -> Unit = {}) {
        val host = activity ?: return
        FluentDialog.showContent(activity = host, title = title, subtitle = message, body = View(host), primaryText = primary, secondaryText = secondary, onPrimary = { action(); true })
    }

    private fun render(state: DiscordSdkDownload.DownloadState) {
        val ctx = context ?: return
        val name = DiscordClientApps.selectedLabel(ctx)
        val selected = DiscordClientApps.selectedPackage()
        clientDetails?.text = if (name == null || !DiscordClientApps.isSelectedInstalled(ctx)) {
            "Selected app: $selected\nNot installed or disabled — choose another app."
        } else "Selected app: $name\n$selected"
        val abi = DiscordSdkDownload.abi()
        val installed = DiscordSdkDownload.isInstalled(ctx)
        val linked = DiscordSocialPresence.isAccountLinkEnabled()
        accountDetails?.text = when {
            DiscordSocialPresence.isLinking() -> "Account: authorizing or connecting…"
            DiscordSocialPresence.accountLinkError() != null -> "Account: ${DiscordSocialPresence.accountLinkError()}"
            linked && DiscordSocialPresence.isLinkedReady() -> "Linked account: ${DiscordSocialPresence.linkedUsername().ifBlank { "Connected" }}"
            linked -> "Linked account: reconnecting or waiting for authorization"
            else -> "Account: Discord app session"
        }
        linkButton?.apply { isEnabled = installed && !DiscordSocialPresence.isLinking(); alpha = if (isEnabled) 1f else 0.45f }
        unlinkButton?.apply { visibility = if (linked) View.VISIBLE else View.GONE }
        val bytes = if (installed) DiscordSdkDownload.library(ctx).length() else DiscordSdkDownload.expectedSize(abi)
        val size = bytes?.let { Formatter.formatShortFileSize(ctx, it) } ?: "Unknown size"
        details?.text = if (abi == null) "This device architecture is not supported." else "${if (installed) "Installed" else "Available"}: Discord SDK ${DiscordSdkDownload.VERSION}\n$abi · $size"
        downloadButton?.apply { isEnabled = !state.running && !installed && abi != null; alpha = if (isEnabled) 1f else 0.45f }
        uninstallButton?.apply { isEnabled = !state.running && installed; alpha = if (isEnabled) 1f else 0.45f }
        progress?.apply {
            visibility = if (state.running) View.VISIBLE else View.GONE
            isIndeterminate = state.total <= 0 || state.verifying
            if (!isIndeterminate) progress = ((state.bytes * 100 / state.total).coerceIn(0, 100)).toInt()
        }
        progressText?.apply {
            visibility = if (state.running || state.error != null) View.VISIBLE else View.GONE
            text = when {
                state.verifying -> "Verifying download…"
                state.running && state.total > 0 -> "Downloading ${Formatter.formatShortFileSize(ctx, state.bytes)} / ${Formatter.formatShortFileSize(ctx, state.total)} · ${(state.bytes * 100 / state.total).coerceIn(0, 100)}%"
                state.running -> "Downloading Discord SDK…"
                else -> state.error.orEmpty()
            }
        }
    }

    override fun onDestroyView() {
        DiscordSdkDownload.removeListener(onDownloadChanged)
        DiscordSocialPresence.removeLinkListener(onLinkChanged)
        details = null; clientDetails = null; accountDetails = null; linkButton = null; unlinkButton = null
        progress = null; progressText = null; downloadButton = null; uninstallButton = null
        super.onDestroyView()
    }
}
