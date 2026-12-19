package com.chevstrap.rbx.ui.views.settings.pages

import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory
import androidx.core.graphics.toColorInt
import androidx.fragment.app.Fragment
import com.chevstrap.rbx.App
import com.chevstrap.rbx.R
import com.chevstrap.rbx.SettingsActivity
import com.chevstrap.rbx.integrations.RpcStatus
import com.chevstrap.rbx.ui.components.FluentTheme
import com.chevstrap.rbx.ui.viewModels.settings.SettingsScreenViewModel
import com.chevstrap.rbx.utility.DiscordAccount

class AccountFragment : Fragment() {

    private var parent: LinearLayout? = null
    private val accountListener: () -> Unit = { render() }
    private val rpcListener: () -> Unit = { render() }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val view = inflater.inflate(R.layout.page_fragment, container, false)
        view.findViewById<View>(R.id.linear_desc).visibility = View.GONE
        parent = view.findViewById(R.id.linear2)
        return view
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        DiscordAccount.addListener(accountListener)
        RpcStatus.addListener(rpcListener)
        render()
        DiscordAccount.ensureLoaded()
    }

    override fun onDestroyView() {
        DiscordAccount.removeListener(accountListener)
        RpcStatus.removeListener(rpcListener)
        parent = null
        super.onDestroyView()
    }

    private fun render() {
        val root = parent ?: return
        val ctx = context ?: return
        if (!DiscordAccount.isSignedIn) {
            (activity as? SettingsActivity)?.movePage(SettingsScreenViewModel.PAGE_LAUNCHER)
            return
        }
        root.removeAllViews()

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(px(20f), px(24f), px(20f), px(20f))
            background = LauncherSampleUi.rounded(ctx, FluentTheme.SURFACE, FluentTheme.OVERLAY_RADIUS, FluentTheme.BORDER)
        }
        root.addView(card, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = px(6f) })

        val avatar = ImageView(ctx).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(FluentTheme.SUBTLE_FILL.toColorInt()) }
            setImageResource(R.drawable.lucide_user)
            imageTintList = ColorStateList.valueOf(FluentTheme.ACCENT.toColorInt())
            setPadding(px(18f), px(18f), px(18f), px(18f))
        }
        card.addView(avatar, LinearLayout.LayoutParams(px(72f), px(72f)))

        val user = DiscordAccount.current()
        card.addView(LauncherSampleUi.label(ctx, user?.displayName ?: if (DiscordAccount.profileLoadFailed) "Profile unavailable" else "Loading account...", 20f, FluentTheme.TEXT, true).apply { gravity = Gravity.CENTER }, wrap().apply { topMargin = px(14f) })
        val statusText = when {
            DiscordAccount.isSessionExpired -> "Discord session expired — sign in again"
            DiscordAccount.profileLoadFailed -> "Could not load your profile. Tap Refresh to retry."
            DiscordAccount.profileFromCache -> "Saved profile · connection not checked"
            user != null -> "Connected to Discord"
            else -> "Fetching your Discord profile"
        }
        val statusColor = if (user != null && !DiscordAccount.isSessionExpired) FluentTheme.SUCCESS else FluentTheme.SUBTLE
        card.addView(LauncherSampleUi.label(ctx, statusText, 13f, statusColor).apply { gravity = Gravity.CENTER }, wrap().apply { topMargin = px(2f) })

        val error = RpcStatus.displayError
        if (!error.isNullOrBlank()) {
            card.addView(
                TextView(ctx).apply {
                    text = error
                    textSize = 12f
                    setTextColor(FluentTheme.DANGER.toColorInt())
                    gravity = Gravity.CENTER
                    setLineSpacing(px(1f).toFloat(), 1f)
                    setPadding(px(12f), px(10f), px(12f), px(10f))
                    background = LauncherSampleUi.rounded(
                        ctx,
                        FluentTheme.SURFACE_2,
                        FluentTheme.CONTROL_RADIUS,
                        FluentTheme.BORDER_STRONG
                    )
                },
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = px(12f) }
            )
        }

        val actions = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(LauncherSampleUi.smallButton(ctx, "Refresh") {
            render()
            DiscordAccount.ensureLoaded(force = true)
        }, LinearLayout.LayoutParams(0, px(40f), 1f))
        actions.addView(LauncherSampleUi.label(ctx, "Disconnect", 14f, FluentTheme.DANGER, true).apply {
            gravity = Gravity.CENTER
            background = LauncherSampleUi.pressable(ctx, LauncherSampleUi.rounded(ctx, FluentTheme.DANGER_FILL, FluentTheme.CONTROL_RADIUS, FluentTheme.BORDER_STRONG))
            setOnClickListener { DiscordAccount.logout() }
        }, LinearLayout.LayoutParams(0, px(40f), 1f).apply { marginStart = px(8f) })
        card.addView(actions, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = px(18f) })

        val url = user?.avatarUrl.orEmpty()
        if (url.isNotEmpty()) {
            DiscordAccount.loadAvatar(url, 256) { bitmap ->
                if (bitmap == null || parent == null || !isAdded) return@loadAvatar
                avatar.setPadding(0, 0, 0, 0)
                avatar.imageTintList = null
                avatar.scaleType = ImageView.ScaleType.CENTER_CROP
                avatar.setImageDrawable(RoundedBitmapDrawableFactory.create(resources, bitmap).apply { isCircular = true })
            }
        }
    }

    private fun wrap() = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)

    private fun px(value: Float): Int = LauncherSampleUi.px(requireContext(), value)
}
