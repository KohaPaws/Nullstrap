package com.chevstrap.rbx.ui.views.settings.pages

import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.graphics.toColorInt
import androidx.fragment.app.Fragment
import chevstrap.preference.PrefsManager
import com.chevstrap.rbx.R
import com.chevstrap.rbx.SettingsActivity
import com.chevstrap.rbx.ui.components.FluentTheme
import com.chevstrap.rbx.ui.viewModels.settings.SettingsScreenViewModel
import com.chevstrap.rbx.utility.DiscordOAuth

class DiscordOAuthCallbackFragment : Fragment() {

    private var parent: LinearLayout? = null
    private var titleView: TextView? = null
    private var messageView: TextView? = null
    private var spinner: ProgressBar? = null
    private var actions: LinearLayout? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val view = inflater.inflate(R.layout.page_fragment, container, false)
        view.findViewById<View>(R.id.linear_desc).visibility = View.GONE
        parent = view.findViewById(R.id.linear2)
        return view
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {
        super.onViewCreated(view, savedInstanceState)
        renderLoading()

        val uriString = arguments?.getString(ARG_URI).orEmpty()
        if (uriString.isBlank()) {
            renderFailure("Discord did not return a sign-in response.")
            return
        }

        DiscordOAuth.handleCallback(android.net.Uri.parse(uriString)) { result ->
            if (!isAdded || activity?.isFinishing == true || activity?.isDestroyed == true) return@handleCallback

            when (result) {
                is DiscordOAuth.Result.Success ->
                    renderSuccess(result.user.displayName, result.warning)

                is DiscordOAuth.Result.Failure ->
                    renderFailure(result.message)
            }
        }
    }

    override fun onDestroyView() {
        parent = null
        titleView = null
        messageView = null
        spinner = null
        actions = null
        super.onDestroyView()
    }

    private fun renderLoading() {
        buildCard(
            title = "Completing Discord sign-in…",
            message = "Exchanging the authorization code and loading your account.",
            color = FluentTheme.SUBTLE,
            showSpinner = true
        )
    }

    private fun renderSuccess(
        username: String,
        warning: String?
    ) {
        val message = if (warning.isNullOrBlank()) {
            "Signed in as $username. Nullstrap is ready."
        } else {
            "Signed in as $username.\n\n$warning"
        }
        buildCard(
            title = "Connected to Discord",
            message = message,
            color = if (warning.isNullOrBlank()) FluentTheme.SUCCESS else FluentTheme.WARNING,
            showSpinner = false
        )

        addAction("Open account") {
            (activity as? SettingsActivity)?.movePage(SettingsScreenViewModel.PAGE_LOGGED)
        }
        addAction("Back to launcher") {
            (activity as? SettingsActivity)?.movePage(SettingsScreenViewModel.PAGE_LAUNCHER)
        }
    }

    private fun renderFailure(message: String) {
        val permissionIssue = message.contains("scope", ignoreCase = true) ||
                message.contains("permission", ignoreCase = true)

        buildCard(
            title = if (permissionIssue) {
                "Rich Presence permissions unavailable"
            } else {
                "Discord sign-in failed"
            },
            message = message,
            color = if (permissionIssue) FluentTheme.WARNING else FluentTheme.DANGER,
            showSpinner = false
        )

        if (!permissionIssue) {
            addAction("Try again") {
                context?.let { ctx ->
                    DiscordOAuth.beginLogin(ctx)?.let { error ->
                        android.widget.Toast.makeText(ctx, error, android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
        addAction("Open WebView login") {
            openWebViewLogin()
        }
        addAction("Back to launcher") {
            (activity as? SettingsActivity)?.movePage(SettingsScreenViewModel.PAGE_LAUNCHER)
        }
    }

    private fun openWebViewLogin() {
        if (context == null) return

        NullUiRows.integrationsViewModel.discordAuthMode = PrefsManager.AUTH_MODE_SDK
        (activity as? SettingsActivity)?.movePage(SettingsScreenViewModel.PAGE_LOGIN_WEB)
    }

    private fun buildCard(
        title: String,
        message: String,
        color: String,
        showSpinner: Boolean
    ) {
        val root = parent ?: return
        val ctx = context ?: return
        root.removeAllViews()

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(px(20f), px(26f), px(20f), px(22f))
            background = LauncherSampleUi.rounded(
                ctx,
                FluentTheme.SURFACE,
                FluentTheme.OVERLAY_RADIUS,
                FluentTheme.BORDER
            )
        }

        titleView = LauncherSampleUi.label(ctx, title, 19f, color, true).apply {
            gravity = Gravity.CENTER
            isSingleLine = false
            maxLines = 0
            ellipsize = null
        }
        card.addView(titleView, wrap())

        messageView = TextView(ctx).apply {
            text = message
            textSize = 13f
            setTextColor(FluentTheme.SUBTLE.toColorInt())
            gravity = Gravity.CENTER
            isSingleLine = false
        }
        card.addView(messageView, wrap().apply { topMargin = px(8f) })

        spinner = ProgressBar(ctx).apply {
            isIndeterminate = true
            visibility = if (showSpinner) View.VISIBLE else View.GONE
        }
        card.addView(spinner, LinearLayout.LayoutParams(px(34f), px(34f)).apply { topMargin = px(22f) })

        actions = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
        }
        card.addView(
            actions,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = px(20f) }
        )

        root.addView(
            card,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = px(6f) }
        )
    }

    private fun addAction(
        label: String,
        onClick: () -> Unit
    ) {
        val container = actions ?: return
        val ctx = context ?: return
        val count = container.childCount
        val button = LauncherSampleUi.smallButton(ctx, label, onClick)
        container.addView(
            button,
            LinearLayout.LayoutParams(0, px(40f), 1f).apply {
                if (count > 0) marginStart = px(8f)
            }
        )
        container.visibility = View.VISIBLE
    }

    private fun wrap() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )

    private fun px(value: Float): Int = LauncherSampleUi.px(requireContext(), value)

    companion object {
        private const val ARG_URI = "uri"

        fun newInstance(uri: String): DiscordOAuthCallbackFragment =
            DiscordOAuthCallbackFragment().apply {
                arguments = Bundle().apply { putString(ARG_URI, uri) }
            }
    }
}
