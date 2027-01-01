package com.chevstrap.rbx.ui.views.settings.pages

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.toColorInt
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.chevstrap.rbx.App
import com.chevstrap.rbx.R
import com.chevstrap.rbx.ui.views.customDialogs.FluentDialog
import com.chevstrap.rbx.ui.components.FluentTheme
import com.chevstrap.rbx.utility.PrivilegeStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.chevstrap.rbx.ui.viewModels.MethodAction
import com.chevstrap.rbx.ui.viewModels.MethodPair
import com.chevstrap.rbx.SettingsActivity
import org.json.JSONArray

class SettingsHomeFragment : Fragment() {

    private val rows = NullSampleRows { context }
    private var textviewDesc: TextView? = null
    private val statusRefreshers = mutableListOf<() -> Unit>()
    private var resumedOnce = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val view = inflater.inflate(R.layout.page_fragment, container, false)
        textviewDesc = view.findViewById(R.id.textview_desc)
        App.savedFragmentActivity = requireActivity()
        return view
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        LauncherSampleUi.styleCompactPage(view)

        try {
            textviewDesc?.text = NullUiRows.label(
                context,
                "nullstrap_settings_description",
                "Manage accounts, appearance, and launcher behavior."
            )
            textviewDesc?.setTextColor(FluentTheme.MUTED.toColorInt())

            val parent = view.findViewById<LinearLayout>(R.id.linear2)
            rows.reset()
            SettingsHome.addPresets(requireContext(), parent, this)
            LauncherSampleUi.addSectionSearch(parent, "Search settings")
        } catch (e: Exception) {
            App.logger.writeException("SettingsHomeFragment::onViewCreated", e)
        }
    }

    override fun onDestroyView() {
        textviewDesc = null
        statusRefreshers.clear()
        resumedOnce = false
        rows.reset()
        super.onDestroyView()
    }

    fun addSection(parent: LinearLayout, text: String?) {
        rows.section(parent, text.orEmpty())
    }

    fun showProfileComparison() {
        val screen = activity ?: return
        val profiles = com.chevstrap.rbx.utility.profiles.ProfileStore.organizedProfiles()
        FluentDialog.showList(screen, "Compare profile", profiles.map { profile ->
            FluentDialog.Item(profile.name, "${profile.flags.size} flags · ${profile.region} · ${profile.virtualSpacePackage.ifBlank { "default space" }}") {
                val current = App.config.data
                val changed = (current.flagTweakFlags.keys + profile.flags.keys).filter { current.flagTweakFlags[it] != profile.flags[it] }
                val detail = "This profile contains ${profile.flags.size} FastFlags.\n" +
                    "Region preference: ${current.preferredRegion} → ${profile.region}\n" +
                    "Virtual space: ${current.virtualSpacePackage.ifBlank { "default" }} → ${profile.virtualSpacePackage.ifBlank { "default" }}\n" +
                    "Flag changes: ${changed.size}\n" + changed.joinToString("\n") { key ->
                        "$key: ${current.flagTweakFlags[key] ?: "(absent)"} → ${profile.flags[key] ?: "(absent)"}"
                    } + "\n\nFastFlags are applied on the next launch when privileged access is available."
                FluentDialog.showText(screen, profile.name, detail, getString(android.R.string.ok))
            }
        }, getString(android.R.string.cancel))
    }

    fun showProfileOrganization() {
        val screen = activity ?: return
        val store = com.chevstrap.rbx.utility.profiles.ProfileStore
        FluentDialog.showList(screen, "Organize profiles", store.organizedProfiles().map { profile ->
            val metadata = buildList {
                if (profile.favorite) add("Favorite")
                if (profile.folder.isNotBlank()) add("Folder: ${profile.folder}")
                if (profile.notes.isNotBlank()) add(profile.notes)
            }.joinToString(" · ").ifBlank { "No notes or folder" }
            FluentDialog.Item(if (profile.favorite) "★ ${profile.name}" else profile.name, metadata) {
                FluentDialog.showList(screen, profile.name, listOf(
                    FluentDialog.Item(if (profile.favorite) "Remove favorite" else "Add favorite") {
                        store.upsert(profile.copy(favorite = !profile.favorite))
                    },
                    FluentDialog.Item("Set folder", profile.folder.ifBlank { "Unfiled" }) {
                        FluentDialog.showInput(screen, "Profile folder", "Folder name", "Save", initial = profile.folder) { value ->
                            store.upsert(profile.copy(folder = value.trim().take(48)))
                        }
                    },
                    FluentDialog.Item("Edit note", profile.notes.ifBlank { "No note" }) {
                        FluentDialog.showInput(screen, "Profile note", "Short note", "Save", initial = profile.notes) { value ->
                            store.upsert(profile.copy(notes = value.trim().take(240)))
                        }
                    }
                ), getString(android.R.string.cancel))
            }
        }, getString(android.R.string.cancel))
    }

    fun showDeviceDiagnostics() {
        val appContext = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            val report = withContext(Dispatchers.IO) { com.chevstrap.rbx.utility.DeviceDiagnostics.report(appContext) }
            if (!isAdded) return@launch
            val body = LauncherSampleUi.label(requireContext(), report, 13f, FluentTheme.TEXT).apply {
                typeface = android.graphics.Typeface.MONOSPACE
                setPadding(LauncherSampleUi.px(context, 24f), 0, LauncherSampleUi.px(context, 24f), LauncherSampleUi.px(context, 18f))
                setTextIsSelectable(true)
            }
            FluentDialog.showContent(requireActivity(), getString(R.string.diagnostics_title), body, getString(R.string.diagnostics_copy), secondaryText = getString(R.string.diagnostics_close), onPrimary = {
                val clipboard = requireContext().getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Nullstrap diagnostics", report))
                android.widget.Toast.makeText(requireContext(), getString(R.string.diagnostics_copied), android.widget.Toast.LENGTH_SHORT).show()
                true
            })
        }
    }

    fun showLanguagePicker() {
        val manager = com.chevstrap.rbx.utility.AppLanguageManager
        FluentDialog.showList(requireActivity(), getString(R.string.language_picker_title), manager.languages.map { language ->
            val name = getString(language.labelId)
            FluentDialog.Item(name, if (language.tag == App.config.data.appLanguage) "Selected" else null, selected = language.tag == App.config.data.appLanguage) {
                App.config.data.appLanguage = language.tag
                App.saveConfigIfChanged()
                manager.apply(requireContext(), language.tag)
            }
        }, getString(android.R.string.cancel), subtitle = getString(R.string.language_picker_description))
    }

    fun addButton(
        name: String?,
        description: String?,
        parent: LinearLayout,
        method: MethodAction,
        icon: Int? = null
    ) {
        val title = name.orEmpty()
        rows.action(title = title, subtitle = description, icon = icon ?: iconFor(title), method = method, chevron = true)
    }

    fun addDropdown(
        name: String?,
        description: String?,
        parent: LinearLayout,
        options: JSONArray,
        method: MethodPair<*, String>
    ) {
        val title = name.orEmpty()
        rows.dropdown(title = title, subtitle = description, options = options, method = method, icon = iconFor(title))
    }

    fun addTextSetting(title: String, description: String, method: MethodPair<*, String>) {
        rows.textValue(title = title, subtitle = description, method = method, inputType = android.text.InputType.TYPE_CLASS_TEXT)
    }

    fun addToggle(
        id: String,
        name: String?,
        description: String?,
        parent: LinearLayout,
        method: MethodPair<*, Boolean>,
        parentId: String? = null,
        parentEnabled: Boolean? = null,
        icon: Int? = null,
        onToggle: ((Boolean) -> Unit)? = null
    ) {
        val title = name.orEmpty()
        rows.toggle(
            id = id,
            title = title,
            subtitle = description,
            method = method,
            icon = icon ?: iconFor(title),
            parentId = parentId,
            parentEnabled = parentEnabled,
            onToggle = onToggle
        )
    }


    fun addCompactGuiBetaToggle() {
        val ctx = context ?: return
        val title = getString(R.string.settings_compact_gui)
        val subtitle = getString(R.string.settings_compact_gui_description) + " Changes apply immediately."
        val holder = LauncherSampleUi.switch(ctx, App.config.data.compactGuiEnabled) { checked ->
            App.config.data.compactGuiEnabled = checked
            App.saveConfigIfChanged()
            (activity as? SettingsActivity)?.refreshCompactGui()
        }
        rows.row(
            title = title,
            subtitle = subtitle,
            icon = R.drawable.lucide_sparkles,
            control = holder.view
        )
    }

    fun refreshStatuses() {
        statusRefreshers.forEach { it() }
    }

    fun addMonitor() {
        val ctx = context ?: return
        var action: () -> Unit = {}
        val button = LauncherSampleUi.smallButton(ctx, "Details") { action() }
        val row = rows.row(title = "Checking", subtitle = "Checking monitor status...", icon = R.drawable.lucide_activity, control = button)
        rows.action("Monitor diagnostics", "View activity and FPS monitor details.", R.drawable.lucide_activity, MethodAction {
            activity?.let { FluentDialog.showText(it, "Monitor diagnostics", com.chevstrap.rbx.integrations.FpsMonitor.diagnostics(), getString(android.R.string.ok)) }
        }, chevron = true)

        fun refresh() {
            viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
                val appCtx = ctx.applicationContext
                val selected = com.chevstrap.rbx.utility.RobloxAppInfo.selectedMode()
                val installed = com.chevstrap.rbx.utility.RobloxAppInfo.all(appCtx).any { it.mode == selected && it.installed }
                val root = App.config.data.useRootAccess && com.chevstrap.rbx.utility.RootShell.isRootGranted()
                val shizuku = com.chevstrap.rbx.utility.PrivilegedShell.isGranted()
                withContext(Dispatchers.Main) {
                    if (view == null) return@withContext
                    val tracking = com.chevstrap.rbx.CustomWatcher.isWatchingEnabled()
                    val watcher = runCatching { com.chevstrap.rbx.CustomWatcher.getInstance().activityWatcher }.getOrNull()
                    val available = watcher?.isLoopRunning == true && !watcher.isStopMonitoring
                    val title = when {
                        !installed -> "Needs setup"
                        !shizuku && !root -> "Access needs attention"
                        !tracking -> "Tracking disabled"
                        !available -> "Tracking unavailable"
                        else -> "Ready"
                    }
                    val rpc = com.chevstrap.rbx.integrations.RpcStatus.current().name.lowercase()
                    val detail = when {
                        !installed -> "The selected Roblox app was not detected."
                        !shizuku && !root -> "Root or Shizuku is unavailable. A supported virtual space may still work."
                        !tracking -> if (com.chevstrap.rbx.ui.components.FluentTheme.compactGuiEnabled) "Activity tracking is disabled. Enable it under Integrations." else "Activity tracking is disabled. Enable it under Integrations on the launcher page."
                        !available -> "Activity tracking is not running. Check access and restart the app."
                        watcher?.isInExperience == true -> "Activity detected. RPC: $rpc."
                        else -> "Tracking is running; no active game detected. RPC: $rpc."
                    }
                    row?.findViewWithTag<TextView>(LauncherSampleUi.TITLE_TAG)?.text = title
                    row?.findViewWithTag<TextView>(LauncherSampleUi.SUBTITLE_TAG)?.text = detail
                    button.text = if (title == "Ready") "Details" else "Fix"
                    action = {
                        when {
                            !installed -> (activity as? SettingsActivity)?.movePage(com.chevstrap.rbx.ui.viewModels.settings.SettingsScreenViewModel.PAGE_LAUNCHER)
                            !shizuku && !root -> com.chevstrap.rbx.ui.Frontend.showMessageBox(activity, "Check Privileged access below for root or Shizuku settings.")
                            !tracking -> {
                                NullUiRows.integrationsViewModel.activityTrackerEnabled = true
                                App.saveConfigIfChanged()
                                com.chevstrap.rbx.WatcherService.start(ctx)
                                button.postDelayed({ if (view != null) refresh() }, 1500L)
                            }
                            !available -> {
                                com.chevstrap.rbx.WatcherService.start(ctx)
                                button.postDelayed({ if (view != null) refresh() }, 1500L)
                            }
                            else -> com.chevstrap.rbx.ui.Frontend.showMessageBox(activity, detail)
                        }
                    }
                }
            }
        }
        statusRefreshers.add(::refresh)
        refresh()
    }

    fun addStatus(title: String, icon: Int, probe: (android.content.Context) -> PrivilegeStatus.Status, background: Boolean = false, onClick: () -> Unit) {
        val ctx = context ?: return
        val badge = LauncherSampleUi.statusBadge(ctx, "Checking", FluentTheme.SUBTLE)
        var row: LinearLayout? = null

        fun refresh() {
            val appCtx = ctx.applicationContext
            viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
                val status = try { probe(appCtx) } catch (e: Exception) { App.logger.writeException("SettingsHomeFragment::addStatus", e); null }
                withContext(Dispatchers.Main) {
                    if (view == null || status == null) return@withContext
                    val color = when (status.level) {
                        PrivilegeStatus.Level.ACTIVE -> FluentTheme.SUCCESS
                        PrivilegeStatus.Level.WARNING -> FluentTheme.WARNING
                        PrivilegeStatus.Level.INACTIVE -> FluentTheme.DANGER
                    }
                    LauncherSampleUi.setStatusBadge(ctx, badge, status.text, color)
                    row?.findViewWithTag<TextView>(LauncherSampleUi.SUBTITLE_TAG)?.text = status.detail
                }
            }
        }

        row = rows.row(title = title, subtitle = "Detecting...", icon = icon, control = badge, onClick = {
            LauncherSampleUi.setStatusBadge(ctx, badge, "Checking", FluentTheme.SUBTLE)
            if (background) {
                viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
                    try { onClick() } catch (e: Exception) { App.logger.writeException("SettingsHomeFragment::addStatus", e) }
                    withContext(Dispatchers.Main) { if (view != null) refresh() }
                }
            } else {
                onClick()
                badge.postDelayed({ if (view != null) refresh() }, 1500L)
            }
        })
        statusRefreshers.add(::refresh)
        refresh()
    }

    override fun onResume() {
        super.onResume()
        if (resumedOnce) statusRefreshers.forEach { it() }
        resumedOnce = true
    }

    fun addThemeCards(
        entries: List<Pair<String, String>>,
        method: MethodPair<*, String>
    ) {
        rows.themeCards(entries = entries, method = method)
    }

    private fun iconFor(title: String): Int {
        return when {
            title.contains("account", true) ||
                    title.contains("discord", true) -> R.drawable.lucide_user

            title.contains("theme", true) ||
                    title.contains("background", true) -> R.drawable.lucide_palette

            title.contains("release", true) ||
                    title.contains("server", true) -> R.drawable.lucide_server

            title.contains("root", true) ||
                    title.contains("shizuku", true) -> R.drawable.lucide_shield_check

            title.contains("log", true) -> R.drawable.lucide_file_text

            title.contains("autoexecute", true) -> R.drawable.lucide_folder_open

            title.contains("about", true) -> R.drawable.lucide_info

            else -> R.drawable.lucide_settings
        }
    }
}
