package com.chevstrap.rbx.ui.views.settings.pages

import android.content.Context
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.toColorInt
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.chevstrap.rbx.App
import com.chevstrap.rbx.R
import com.chevstrap.rbx.integrations.RpcStatus
import com.chevstrap.rbx.ui.components.FluentTheme
import com.chevstrap.rbx.utility.DiscordAccount
import com.chevstrap.rbx.utility.PrivilegedShell
import com.chevstrap.rbx.utility.RobloxAppInfo
import com.chevstrap.rbx.utility.RootShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.chevstrap.rbx.ui.components.holders.ToggleResult
import com.chevstrap.rbx.ui.viewModels.MethodAction
import com.chevstrap.rbx.ui.viewModels.MethodPair
import org.json.JSONArray

class LauncherHomeFragment : Fragment() {

    companion object {
        fun integrationsPage() = LauncherHomeFragment().apply {
            arguments = Bundle().apply { putBoolean("integrations_only", true) }
        }
    }

    private val toggles = LauncherToggleRegistry()
    private var rpcToggle: LauncherSampleUi.SwitchHolder? = null
    private var rpcPanel: LinearLayout? = null
    private var rpcExpand: ImageView? = null
    private var currentCard: LinearLayout? = null
    private var currentPanel: LinearLayout? = null
    private var currentPanelId: String? = null
    private var currentParent: LinearLayout? = null
    private var currentSectionTitle: String? = null
    private var rpcBadge: TextView? = null
    private var appBadge: TextView? = null
    private var accessBadge: TextView? = null
    private var discordErrorRow: LinearLayout? = null
    private var appInfoPanel: LinearLayout? = null
    private var resumedOnce = false
    private var recentGamesContainer: LinearLayout? = null
    private var recentGamesGeneration = 0
    private var setupPromptPending = false
    private val rpcListener: () -> Unit = {
        renderRpcBadge()
        renderDiscordError()
    }
    private var discordRow: LinearLayout? = null
    private val discordListener: () -> Unit = {
        renderDiscordRow()
        renderRpcBadge()
        renderDiscordError()
    }

    private val activityListener: (Boolean) -> Unit = { enabled ->
        if (!enabled) setRpcExpanded(false)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val view = inflater.inflate(R.layout.page_fragment, container, false)
        view.findViewById<View>(R.id.linear_desc).visibility = View.GONE
        App.savedFragmentActivity = requireActivity()
        return view
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        LauncherSampleUi.styleCompactPage(view)
        try {
            currentParent = view.findViewById(R.id.linear2)
            toggles.addListener("activity_tracking", activityListener)
            RpcStatus.addListener(rpcListener)
            LauncherHome.addPresets(requireContext(), requireCurrentParent(), this, arguments?.getBoolean("integrations_only") == true)
        } catch (e: Exception) {
            App.logger.writeException("LauncherHomeFragment::onViewCreated", e)
        }
    }

    override fun onResume() {
        super.onResume()
        refreshRecentGames()
        if (resumedOnce && rpcBadge != null) {
            renderDiscordRow()
            renderRpcBadge()
            refreshHeroBadges()
        }
        resumedOnce = true
    }

    override fun onDestroyView() {
        RpcStatus.removeListener(rpcListener)
        DiscordAccount.removeListener(discordListener)
        discordRow = null
        rpcBadge = null
        appBadge = null
        accessBadge = null
        discordErrorRow = null
        appInfoPanel = null
        resumedOnce = false
        rpcToggle = null
        rpcPanel = null
        rpcExpand = null
        currentCard = null
        currentPanel = null
        currentPanelId = null
        currentParent = null
        currentSectionTitle = null
        recentGamesContainer = null
        super.onDestroyView()
    }

    private fun requireCurrentParent(): LinearLayout = currentParent ?: throw IllegalStateException("Launcher parent is not attached")

    private fun ensureCard(): LinearLayout {
        currentCard?.let { return it }
        val group = LauncherSampleUi.group(requireContext())
        currentParent?.addView(group)
        currentCard = group
        return group
    }

    private fun attach(row: View) {
        val panel = currentPanel
        if (panel != null) LauncherSampleUi.addCardRow(panel, row) else LauncherSampleUi.addCardRow(ensureCard(), row)
    }

    private fun setRpcExpanded(expanded: Boolean) {
        rpcPanel?.visibility = if (expanded) View.VISIBLE else View.GONE
        rpcExpand?.animate()?.rotation(if (expanded) 180f else 0f)?.setDuration(150L)?.start()
    }

    fun addHero(parent: LinearLayout, title: String, method: MethodAction) {
        val ctx = requireContext()
        val rpc = LauncherSampleUi.statusBadge(ctx, "RPC", FluentTheme.SUBTLE)
        val app = LauncherSampleUi.statusBadge(ctx, RobloxAppInfo.selectedMode().displayName, FluentTheme.SUBTLE)
        val access = LauncherSampleUi.statusBadge(ctx, "Access", FluentTheme.SUBTLE)
        rpcBadge = rpc
        appBadge = app
        accessBadge = access
        parent.addView(LauncherSampleUi.hero(ctx, title, listOf(rpc, app, access)) { method.invoke() })
        currentCard = null
        currentPanel = null
        currentPanelId = null
        currentSectionTitle = null
        renderRpcBadge()
        refreshHeroBadges()
    }

    private fun renderRpcBadge() {
        val ctx = context ?: return
        val badge = rpcBadge ?: return
        val state = RpcStatus.current()
        val hasError = !RpcStatus.displayError.isNullOrBlank()
        val (text, color) = when {
            hasError && state != RpcStatus.State.CONNECTED && state != RpcStatus.State.DISABLED ->
                "RPC error" to FluentTheme.DANGER
            state == RpcStatus.State.DISABLED -> "RPC off" to FluentTheme.SUBTLE
            state == RpcStatus.State.SIGNED_OUT -> "RPC signed out" to FluentTheme.WARNING
            state == RpcStatus.State.IDLE || state == RpcStatus.State.CHECKING -> "RPC checking" to FluentTheme.SUBTLE
            state == RpcStatus.State.CONNECTING -> "RPC connecting" to FluentTheme.WARNING
            state == RpcStatus.State.CONNECTED -> "RPC ready" to FluentTheme.SUCCESS
            else -> "RPC offline" to FluentTheme.DANGER
        }
        LauncherSampleUi.setStatusBadge(ctx, badge, text, color)
    }

    private fun renderDiscordError() {
        val row = discordErrorRow ?: return
        val error = RpcStatus.displayError
        row.visibility = if (error.isNullOrBlank()) View.GONE else View.VISIBLE
        row.findViewWithTag<TextView>(LauncherSampleUi.SUBTITLE_TAG)?.text = error.orEmpty()
    }

    private fun refreshHeroBadges() {
        val appCtx = context?.applicationContext ?: return
        RpcStatus.probe()
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            val selected = RobloxAppInfo.selectedMode()
            val apps = RobloxAppInfo.all(appCtx)
            val entry = apps.firstOrNull { it.mode == selected }
            val installed = apps.filter { it.installed }
            val root = App.config.data.useRootAccess && RootShell.isRootGranted()
            val shizuku = PrivilegedShell.isGranted()
            val notifications = androidx.core.app.NotificationManagerCompat.from(appCtx).areNotificationsEnabled()
            val overlay = android.provider.Settings.canDrawOverlays(appCtx)
            withContext(Dispatchers.Main) {
                val ctx = context ?: return@withContext
                appBadge?.let { LauncherSampleUi.setStatusBadge(ctx, it, if (entry?.installed == true) "${selected.displayName} ${entry.versionName}" else "${selected.displayName} missing", if (entry?.installed == true) FluentTheme.SUCCESS else FluentTheme.DANGER) }
                accessBadge?.let {
                    val (text, color) = when {
                        shizuku -> "Shizuku" to FluentTheme.SUCCESS
                        root -> "Root" to FluentTheme.SUCCESS
                        else -> "No root" to FluentTheme.SUBTLE
                    }
                    LauncherSampleUi.setStatusBadge(ctx, it, text, color)
                }
                val prefs = ctx.getSharedPreferences("first_run_setup", Context.MODE_PRIVATE)
                if (!FluentTheme.compactGuiEnabled && !prefs.getBoolean("shown", false) && !setupPromptPending) {
                    val screen = activity as? androidx.fragment.app.FragmentActivity
                    if (screen != null) {
                        setupPromptPending = true
                        val apps = installed.joinToString { it.mode.displayName }.ifBlank { "None detected" }
                        val summary = "Roblox apps: $apps\nRoot: ${if (root) "available" else "unavailable"}\nShizuku: ${if (shizuku) "available" else "unavailable"}\nNotifications: ${if (notifications) "enabled" else "disabled"}\nOverlay: ${if (overlay) "allowed" else "not allowed"}"
                        val actions = mutableListOf(
                            com.chevstrap.rbx.ui.views.customDialogs.FluentDialog.Item("Review settings", "Configure access and permissions") {
                                (activity as? com.chevstrap.rbx.SettingsActivity)?.movePage(com.chevstrap.rbx.ui.viewModels.settings.SettingsScreenViewModel.PAGE_SETTINGS)
                            }
                        )
                        if (!shizuku) actions.add(com.chevstrap.rbx.ui.views.customDialogs.FluentDialog.Item("Request Shizuku access", "Requires Shizuku to be installed and running") {
                            NullUiRows.behaviourViewModel.requestShizukuPermission()
                        })
                        if (!notifications) actions.add(com.chevstrap.rbx.ui.views.customDialogs.FluentDialog.Item("Notification settings", "Allow activity tracking notifications") {
                            val intent = android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                            runCatching { startActivity(intent) }
                        })
                        if (!overlay) actions.add(com.chevstrap.rbx.ui.views.customDialogs.FluentDialog.Item("Overlay settings", "Optional: allow the FPS overlay") {
                            val intent = android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                android.net.Uri.parse("package:${ctx.packageName}"))
                            runCatching { startActivity(intent) }
                        })
                        com.chevstrap.rbx.ui.views.customDialogs.FluentDialog.showList(screen, "Set up Nullstrap", actions, getString(android.R.string.ok), subtitle = summary)
                        prefs.edit().putBoolean("shown", true).apply()
                    }
                }
                renderAppInfo()
            }
        }
    }

    fun addAppInfoCard() {
        val ctx = requireContext()
        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(LauncherSampleUi.px(ctx, 16f), LauncherSampleUi.px(ctx, 12f), LauncherSampleUi.px(ctx, 16f), LauncherSampleUi.px(ctx, 12f))
            background = LauncherSampleUi.rounded(ctx, FluentTheme.SURFACE, FluentTheme.CARD_RADIUS, FluentTheme.BORDER)
        }
        ensureCard().addView(panel, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, LauncherSampleUi.px(ctx, 4f), 0, LauncherSampleUi.px(ctx, 4f)) })
        appInfoPanel = panel
        renderAppInfo()
    }

    private fun renderAppInfo() {
        val ctx = context ?: return
        val panel = appInfoPanel ?: return
        val selected = RobloxAppInfo.selectedMode()
        val entries = RobloxAppInfo.all(ctx)
        panel.removeAllViews()

        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(ImageView(ctx).apply {
            setImageResource(R.drawable.lucide_smartphone)
            imageTintList = ColorStateList.valueOf(FluentTheme.TEXT.toColorInt())
        }, LinearLayout.LayoutParams(LauncherSampleUi.px(ctx, 20f), LauncherSampleUi.px(ctx, 20f)).apply { marginEnd = LauncherSampleUi.px(ctx, 16f) })
        header.addView(LauncherSampleUi.label(ctx, "Installed Roblox apps", 14f, FluentTheme.TEXT, true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        panel.addView(header)

        entries.forEach { entry ->
            val isSelected = entry.mode == selected
            val line = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(LauncherSampleUi.px(ctx, 36f), LauncherSampleUi.px(ctx, 10f), 0, 0)
            }
            val copy = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            copy.addView(LauncherSampleUi.label(ctx, entry.mode.displayName, 13f, if (entry.installed) FluentTheme.TEXT else FluentTheme.SUBTLE, isSelected))
            copy.addView(LauncherSampleUi.label(ctx, if (entry.installed) "${entry.versionName} (${entry.versionCode})" else "Not installed", 12f, FluentTheme.SUBTLE))
            line.addView(copy, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            if (isSelected) {
                line.addView(LauncherSampleUi.statusBadge(ctx, if (entry.installed) "In use" else "Selected, missing", if (entry.installed) FluentTheme.ACCENT else FluentTheme.DANGER))
            }
            panel.addView(line)
        }
    }

    fun addSection(parent: LinearLayout, text: String?, trailing: String? = null, compactCollapsed: Boolean = false) {
        val title = text.orEmpty()
        currentCard = LauncherSampleUi.collapsibleSection(requireContext(), parent, title, trailing, defaultCollapsed = FluentTheme.compactGuiEnabled && compactCollapsed)
        currentPanel = null
        currentPanelId = null
        currentSectionTitle = title
    }

    private fun iconFor(title: String): Int {
        return when {
            title.contains("verified", true) -> R.drawable.lucide_shield_check
            title.contains("joining", true) -> R.drawable.lucide_user
            title.contains("fps", true) -> R.drawable.lucide_zap
            title.contains("anti lag", true) -> R.drawable.lucide_activity
            title.contains("overlay", true) -> R.drawable.lucide_layers
            title.contains("history", true) || title.contains("played", true) || title.contains("recent", true) -> R.drawable.lucide_clock
            title.contains("custom presence", true) -> R.drawable.lucide_sparkles
            title.contains("query server", true) -> R.drawable.lucide_server
            title.contains("online status", true) -> R.drawable.lucide_user
            title.contains("activity", true) || title.contains("presence", true) || title.contains("rpc", true) -> R.drawable.lucide_activity
            title.contains("launch", true) || title.contains("roblox type", true) -> R.drawable.lucide_play
            else -> R.drawable.lucide_settings
        }
    }

    fun onRobloxAppChanged() {
        renderAppInfo()
        refreshHeroBadges()
    }

    fun addInfoRow(title: String, subtitle: String?, icon: Int) {
        attach(LauncherSampleUi.row(requireContext(), title, subtitle, icon, null))
    }

    fun addRecentGamesGrid() {
        val container = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL }
        recentGamesContainer = container
        attach(container)
        refreshRecentGames()
    }

    private fun refreshRecentGames() {
        val container = recentGamesContainer ?: return
        val generation = ++recentGamesGeneration
        viewLifecycleOwner.lifecycleScope.launch {
            val entries = withContext(Dispatchers.IO) { com.chevstrap.rbx.utility.GamesHistoryStore.recentActivity() }
            val ctx = context ?: return@launch
            if (generation != recentGamesGeneration || recentGamesContainer !== container) return@launch
            container.removeAllViews()
            if (entries.isEmpty()) {
                container.addView(LauncherSampleUi.row(ctx, NullUiRows.label(ctx, "nullstrap_recent_activity_empty", "No recent games yet"), if (FluentTheme.compactGuiEnabled) ctx.getString(R.string.compact_recent_empty_description) else null, R.drawable.lucide_gamepad_2, null))
            } else {
                container.addView(RecentGamesGrid.create(ctx, entries, dense = false) { refreshRecentGames() })
            }
        }
    }

    fun addDiscordAccountRow(method: MethodAction) {
        val ctx = requireContext()
        val identity = NullUiRows.discordIdentity(ctx)
        val row = LauncherSampleUi.row(ctx, identity.first, identity.second, R.drawable.lucide_user, LauncherSampleUi.chevron(ctx), { method.invoke() })
        discordRow = row
        attach(row)
        DiscordAccount.addListener(discordListener)
        DiscordAccount.ensureLoaded()
    }

    fun addDiscordErrorRow() {
        val ctx = requireContext()
        val error = RpcStatus.displayError
        val row = LauncherSampleUi.row(
            ctx,
            ctx.getString(R.string.menu_integrations_discord_error_title),
            error?.takeIf { it.isNotBlank() } ?: " ",
            R.drawable.lucide_triangle_alert,
            null,
            iconColor = FluentTheme.DANGER
        )
        row.visibility = if (error.isNullOrBlank()) View.GONE else View.VISIBLE
        discordErrorRow = row
        attach(row)
    }

    private fun renderDiscordRow() {
        val row = discordRow ?: return
        val identity = NullUiRows.discordIdentity(row.context)
        row.findViewWithTag<TextView>(LauncherSampleUi.TITLE_TAG)?.text = identity.first
        row.findViewWithTag<TextView>(LauncherSampleUi.SUBTITLE_TAG)?.text = identity.second
    }

    fun addButton(name: String?, description: String?, parent: LinearLayout, method: MethodAction, icon: Int? = null) {
        val title = name.orEmpty()
        attach(LauncherSampleUi.row(requireContext(), title, description, icon ?: iconFor(title), LauncherSampleUi.chevron(requireContext()), { method.invoke() }))
    }

    fun addDropdown(name: String?, description: String?, parent: LinearLayout, options: JSONArray, method: MethodPair<*, String>, parentId: String? = null, onChange: ((String) -> Unit)? = null) {
        val title = name.orEmpty()
        if (onChange != null) method.addListener(onChange)
        val holder = LauncherSampleUi.pill(requireContext(), options, method, title)
        toggles.addPill(holder, parentId ?: currentPanelId)
        attach(LauncherSampleUi.row(requireContext(), title, description, iconFor(title), holder.view))
    }

    fun addToggle(id: String, name: String?, description: String?, parent: LinearLayout, method: MethodPair<*, Boolean>, parentId: String? = null, parentEnabled: Boolean? = null): ToggleResult? {
        val title = name.orEmpty()
        val holder = LauncherSampleUi.switch(requireContext(), try { method.get() } catch (_: Exception) { false }) { checked ->
            try { method.set(checked) } catch (_: Exception) {}
            toggles.notify(id, checked)
        }
        toggles.addSwitch(id, holder, currentPanelId ?: parentId, parentEnabled)
        attach(LauncherSampleUi.row(requireContext(), title, description, iconFor(title), holder.view))
        return null
    }

    fun addRpcRowWithSettings(name: String?, description: String?, parent: LinearLayout, toggleMethod: MethodPair<*, Boolean>, settingsBuilder: (LinearLayout) -> Unit): ToggleResult? {
        val ctx = requireContext()
        val title = name.orEmpty()
        val panel = LauncherSampleUi.expanderPanel(ctx)
        rpcPanel = panel

        lateinit var holder: LauncherSampleUi.SwitchHolder
        holder = LauncherSampleUi.switch(ctx, try { toggleMethod.get() } catch (_: Exception) { false }) { checked ->
            if (checked && !NullUiRows.integrationsViewModel.activityTrackerEnabled) {
                holder.setChecked(false, notify = false)
                com.chevstrap.rbx.ui.views.customDialogs.FluentDialog.showContent(
                    activity = requireActivity(),
                    title = "Enable activity tracking?",
                    subtitle = "Show Game Activity requires activity tracking. Enable it now?",
                    body = View(ctx),
                    primaryText = "Enable",
                    secondaryText = "Cancel",
                    onPrimary = {
                        NullUiRows.integrationsViewModel.activityTrackerEnabled = true
                        toggles.get("activity_tracking")?.setChecked(true, notify = false)
                        toggles.notify("activity_tracking", true)
                        toggleMethod.set(true)
                        App.saveConfigIfChanged()
                        holder.setChecked(toggleMethod.get(), notify = false)
                        toggles.notify("discord_show_game_activity", toggleMethod.get())
                        RpcStatus.probe()
                        renderRpcBadge()
                        true
                    }
                )
                return@switch
            }
            try { toggleMethod.set(checked) } catch (_: Exception) {}
            holder.setChecked(toggleMethod.get(), notify = false)
            toggles.notify("discord_show_game_activity", toggleMethod.get())
            if (!toggleMethod.get()) setRpcExpanded(false)
            RpcStatus.probe()
            renderRpcBadge()
        }
        toggles.addSwitch("discord_show_game_activity", holder, null)
        rpcToggle = holder

        val expand = LauncherSampleUi.iconButton(ctx, R.drawable.lucide_chevron_down, FluentTheme.MUTED) { setRpcExpanded(panel.visibility != View.VISIBLE) }
        rpcExpand = expand

        val controls = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        controls.addView(holder.view)
        controls.addView(expand)

        val card = ensureCard()
        LauncherSampleUi.addCardRow(card, LauncherSampleUi.row(ctx, title, description, iconFor(title), controls))
        card.addView(panel)

        val previousPanel = currentPanel
        val previousPanelId = currentPanelId
        currentPanel = panel
        currentPanelId = "discord_show_game_activity"
        settingsBuilder(panel)
        currentPanel = previousPanel
        currentPanelId = previousPanelId
        return null
    }

    fun addExpandableRow(
        id: String,
        name: String,
        description: String?,
        method: MethodPair<*, Boolean>,
        icon: Int,
        settingsBuilder: (LinearLayout) -> Unit
    ) {
        val ctx = requireContext()
        val panel = LauncherSampleUi.expanderPanel(ctx)
        lateinit var expand: ImageView
        lateinit var holder: LauncherSampleUi.SwitchHolder
        holder = LauncherSampleUi.switch(ctx, try { method.get() } catch (_: Exception) { false }) { checked ->
            try { method.set(checked) } catch (_: Exception) {}
            val actual = try { method.get() } catch (_: Exception) { false }
            holder.setChecked(actual, notify = false)
            toggles.notify(id, actual)
            panel.alpha = if (actual) 1f else 0.55f
            setChildrenEnabled(panel, actual)
            if (!actual) setExpanded(panel, expand, false)
        }
        toggles.addSwitch(id, holder)

        expand = LauncherSampleUi.iconButton(ctx, R.drawable.lucide_chevron_down, FluentTheme.MUTED) {
            setExpanded(panel, expand, panel.visibility != View.VISIBLE)
        }
        val controls = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(holder.view)
            addView(expand)
        }

        LauncherSampleUi.addCardRow(
            ensureCard(),
            LauncherSampleUi.row(ctx, name, description, icon, controls)
        )
        ensureCard().addView(panel)

        val previousPanel = currentPanel
        val previousPanelId = currentPanelId
        currentPanel = panel
        currentPanelId = id
        try {
            settingsBuilder(panel)
        } finally {
            currentPanel = previousPanel
            currentPanelId = previousPanelId
        }
        panel.alpha = if (holder.isChecked) 1f else 0.55f
        setChildrenEnabled(panel, holder.isChecked)
    }

    private fun setExpanded(panel: LinearLayout, button: ImageView, expanded: Boolean) {
        panel.visibility = if (expanded) View.VISIBLE else View.GONE
        button.animate().rotation(if (expanded) 180f else 0f).setDuration(150L).start()
    }

    private fun setChildrenEnabled(view: View, enabled: Boolean) {
        view.isEnabled = enabled
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) setChildrenEnabled(view.getChildAt(index), enabled)
        }
    }

    fun addTextSetting(name: String, description: String?, method: MethodPair<*, String>) {
        val ctx = requireContext()
        val field = EditText(ctx).apply {
            setText(method.get())
            inputType = InputType.TYPE_CLASS_NUMBER
            isSingleLine = true
            textSize = 14f
            setTextColor(FluentTheme.TEXT.toColorInt())
            setHintTextColor(FluentTheme.SUBTLE.toColorInt())
            setPadding(LauncherSampleUi.px(ctx, 10f), 0, LauncherSampleUi.px(ctx, 10f), 0)
            background = LauncherSampleUi.rounded(ctx, FluentTheme.SURFACE_2, FluentTheme.CONTROL_RADIUS, FluentTheme.BORDER_STRONG)
            minWidth = LauncherSampleUi.px(ctx, 84f)
            layoutParams = LinearLayout.LayoutParams(LauncherSampleUi.px(ctx, 84f), LauncherSampleUi.px(ctx, 48f))
        }
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                try { method.set(s?.toString().orEmpty()) } catch (_: Exception) {}
            }
        }
        field.addTextChangedListener(watcher)
        val listener: (String) -> Unit = { value ->
            if (!field.hasFocus() && field.text.toString() != value) field.setText(value)
        }
        method.addListener(listener)
        field.setOnFocusChangeListener { _, focused ->
            if (!focused && field.text.toString() != method.get()) field.setText(method.get())
        }
        field.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) {
                method.removeListener(listener)
                field.removeTextChangedListener(watcher)
            }
        })
        attach(LauncherSampleUi.row(ctx, name, description, iconFor(name), field))
    }
}
