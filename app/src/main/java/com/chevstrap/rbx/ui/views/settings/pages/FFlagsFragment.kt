package com.chevstrap.rbx.ui.views.settings.pages

import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.graphics.toColorInt
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.chevstrap.rbx.App
import com.chevstrap.rbx.R
import com.chevstrap.rbx.extensions.ResourceManagerEx
import com.chevstrap.rbx.ui.Frontend
import com.chevstrap.rbx.ui.components.FluentTheme
import com.chevstrap.rbx.ui.viewModels.MethodAction
import com.chevstrap.rbx.ui.viewModels.MethodPair
import com.chevstrap.rbx.ui.viewModels.settings.pages.FFlagsViewModel
import com.chevstrap.rbx.ui.views.customDialogs.FluentDialog
import com.chevstrap.rbx.utility.FlagTweaks
import com.chevstrap.rbx.utility.fflags.FastFlagAllowlist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class FFlagsFragment : Fragment() {

    private val viewModel = FFlagsViewModel()
    private val rows = NullSampleRows { context }
    private var privilegeMode: FlagTweaks.Mode? = null
    private var privilegeProbe = 0
    private var allowlist: Set<String> = FastFlagAllowlist.FALLBACK
    private var allowlistRefreshRequested = false
    private var activeFlagsText: TextView? = null
    private var activeFlagsProbe = 0
    private var warningShown = false

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        App.savedFragmentActivity = requireActivity()
        return inflater.inflate(R.layout.page_fragment, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        LauncherSampleUi.styleCompactPage(view)

        view.findViewById<TextView>(R.id.textview_desc)?.apply {
            text = str(R.string.menu_fflags_description)
            setTextColor(FluentTheme.MUTED.toColorInt())
        }

        allowlist = FastFlagAllowlist.cached(requireContext())

        val parent = view.findViewById<LinearLayout>(R.id.linear2) ?: return
        render(parent)

        if (!allowlistRefreshRequested) {
            allowlistRefreshRequested = true
            refreshAllowlist()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPrivilege()
    }

    override fun onDestroyView() {
        warningShown = false
        allowlistRefreshRequested = false
        privilegeMode = null
        activeFlagsText = null
        activeFlagsProbe++
        rows.reset()
        super.onDestroyView()
    }

    private fun render(parent: LinearLayout) {
        val ctx = requireContext()
        rows.reset()

        rows.section(parent, str(R.string.menu_fflags_section_actions))
        val lastApplied = ctx.getSharedPreferences("fflag_apply_status", android.content.Context.MODE_PRIVATE).getString("fingerprint", null)
        val state = when {
            lastApplied == null -> "Saved locally; no successful apply recorded"
            lastApplied == flagsFingerprint() -> "Matches the last successful apply; runtime state is not verified"
            else -> "Saved changes differ from the last successful apply"
        }
        val target = com.chevstrap.rbx.appDirectories.RobloxClientData().executablePackage
        rows.row(title = "Saved / applied", subtitle = "$state. Target: $target; Roblox is force-stopped after applying.", icon = R.drawable.lucide_info)
        rows.action(str(R.string.menu_fflags_add_fast_flag_title), str(R.string.menu_fflags_add_fast_flag_description), R.drawable.lucide_plus, MethodAction { showEditor(null, null) }, true)
        rows.action("Add multiple FastFlags", "Paste a JSON object to save and apply several flags at once.", R.drawable.lucide_plus, MethodAction { showBulkEditor() }, true)

        rows.section(
            parent,
            str(R.string.menu_fflags_section_tweaks),
            getString(R.string.menu_fflags_tweaks_count, FlagTweaks.currentTweaks().selectedCount),
            defaultCollapsed = FluentTheme.compactGuiEnabled,
            stateKey = if (FluentTheme.compactGuiEnabled) "fflags_quick_tweaks_compact" else null
        )
        rows.toggle("tweaks_fps", str(R.string.menu_fflags_tweaks_fps_title), str(R.string.menu_fflags_tweaks_fps_description), MethodPair(viewModel, FFlagsViewModel::flagTweakFps), R.drawable.lucide_zap, onToggle = { refresh() })
        rows.toggle("tweaks_fps_counter", str(R.string.menu_fflags_tweaks_fps_counter_title), str(R.string.menu_fflags_tweaks_fps_counter_description), MethodPair(viewModel, FFlagsViewModel::flagTweakFpsCounter), R.drawable.lucide_activity, onToggle = { refresh() })
        rows.toggle("tweaks_sky", str(R.string.menu_fflags_tweaks_sky_title), str(R.string.menu_fflags_tweaks_sky_description), MethodPair(viewModel, FFlagsViewModel::flagTweakSky), R.drawable.lucide_palette, onToggle = { refresh() })
        rows.toggle("tweaks_grass", str(R.string.menu_fflags_tweaks_grass_title), str(R.string.menu_fflags_tweaks_grass_description), MethodPair(viewModel, FFlagsViewModel::flagTweakGrass), R.drawable.lucide_activity, onToggle = { refresh() })
        rows.toggle("tweaks_shadows", str(R.string.menu_fflags_tweaks_shadows_title), str(R.string.menu_fflags_tweaks_shadows_description), MethodPair(viewModel, FFlagsViewModel::flagTweakShadows), R.drawable.lucide_layers, onToggle = { refresh() })
        rows.toggle("tweaks_textures", str(R.string.menu_fflags_tweaks_textures_title), str(R.string.menu_fflags_tweaks_textures_description), MethodPair(viewModel, FFlagsViewModel::flagTweakTextures), R.drawable.lucide_image, onToggle = { refresh() })
        rows.action(str(R.string.menu_fflags_tweaks_apply_title), str(R.string.menu_fflags_tweaks_apply_description), R.drawable.lucide_play, MethodAction { requirePrivilege { applyTweaks() } }, true)
        rows.action(str(R.string.menu_fflags_tweaks_view_title), str(R.string.menu_fflags_tweaks_view_description), R.drawable.lucide_activity, MethodAction { requirePrivilege { viewTweaks() } }, true)
        rows.action(str(R.string.menu_fflags_tweaks_remove_title), str(R.string.menu_fflags_tweaks_remove_description), R.drawable.lucide_trash_2, MethodAction { requirePrivilege { confirmTweaksRemove() } }, true, LauncherSampleUi.DANGER)
        rows.section(parent, "Applied FastFlags")
        rows.row(title = "On-device flags file", subtitle = "Red flags are missing from the PC settings reference and may not apply. Android compatibility is not verified.", icon = R.drawable.lucide_info)
        val code = TextView(ctx).apply {
            text = "Checking applied flags…"
            typeface = android.graphics.Typeface.MONOSPACE
            textSize = 12f
            setTextColor(FluentTheme.TEXT.toColorInt())
            setTextIsSelectable(true)
            setPadding(LauncherSampleUi.px(ctx, 14f), LauncherSampleUi.px(ctx, 12f), LauncherSampleUi.px(ctx, 14f), LauncherSampleUi.px(ctx, 12f))
            background = LauncherSampleUi.rounded(ctx, FluentTheme.SURFACE_2, FluentTheme.CARD_RADIUS, FluentTheme.BORDER_STRONG)
        }
        activeFlagsText = code
        rows.panel { panel ->
            panel.visibility = View.VISIBLE
            panel.addView(code, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        if (privilegeMode != null) refreshActiveFlags()

        LauncherSampleUi.addSectionSearch(parent, "Search flags and settings")
    }

    private fun refresh() {
        val parent = view?.findViewById<LinearLayout>(R.id.linear2) ?: return
        parent.removeAllViews()
        render(parent)
    }

    private fun refreshAllowlist() {
        viewLifecycleOwner.lifecycleScope.launch {
            val updated = FastFlagAllowlist.refresh(requireContext())
            allowlist = updated
            if (!isAdded) return@launch
            refreshActiveFlags()
        }
    }

    private fun showEditor(name: String?, value: String?) {
        val ctx = requireContext()
        val nameInput = FluentDialog.inputField(
            ctx,
            str(R.string.menu_fflags_name_hint),
            name.orEmpty()
        )
        val valueInput = FluentDialog.inputField(
            ctx,
            str(R.string.menu_fflags_value_hint),
            value.orEmpty()
        )
        val layout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                LauncherSampleUi.px(ctx, 24f),
                0,
                LauncherSampleUi.px(ctx, 24f),
                LauncherSampleUi.px(ctx, 20f)
            )
            addView(nameInput)
            addView(
                valueInput,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = LauncherSampleUi.px(ctx, 10f) }
            )
        }

        FluentDialog.showContent(
            activity = requireActivity(),
            title = if (name == null) str(R.string.menu_fflags_add_fast_flag_title) else name,
            icon = R.drawable.lucide_flag,
            body = layout,
            primaryText = getString(android.R.string.ok),
            secondaryText = getString(android.R.string.cancel),
            showKeyboard = true,
            onShown = { nameInput.requestFocus() },
            onPrimary = {
                val newName = nameInput.text.toString().trim()
                if (newName.isEmpty()) {
                    nameInput.error = str(R.string.menu_mods_name_required)
                    false
                } else {
                    viewModel.setTweakFlag(newName, valueInput.text.toString(), name)
                    refresh()
                    requirePrivilege(
                        onNoPrivilege = {
                            showDarkToast(str(R.string.menu_fflags_fast_flag_saved_unapplied), Toast.LENGTH_LONG)
                        }
                    ) {
                        applyTweaks {
                            showDarkToast(str(R.string.menu_fflags_fast_flag_saved), Toast.LENGTH_SHORT)
                        }
                    }
                    true
                }
            }
        )
    }

    private fun showBulkEditor() {
        val ctx = requireContext()
        val input = FluentDialog.inputField(ctx, "Paste a JSON object", "").apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            typeface = android.graphics.Typeface.MONOSPACE
            minLines = 8
            maxLines = 14
            gravity = Gravity.TOP or Gravity.START
            setHorizontallyScrolling(false)
        }
        val body = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(LauncherSampleUi.px(ctx, 24f), 0, LauncherSampleUi.px(ctx, 24f), LauncherSampleUi.px(ctx, 20f))
            addView(input, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        FluentDialog.showContent(
            activity = requireActivity(), title = "Add multiple FastFlags", icon = R.drawable.lucide_flag,
            body = body, primaryText = "Apply flags", secondaryText = getString(android.R.string.cancel),
            onPrimary = {
                val flags = try {
                    com.chevstrap.rbx.utility.fflags.FastFlagImport.parse(input.text.toString())
                } catch (e: IllegalArgumentException) {
                    input.error = e.message
                    null
                }
                if (flags == null) false else {
                    viewModel.mergeTweakFlags(flags)
                    refresh()
                    requirePrivilege(onNoPrivilege = {
                        showDarkToast("Flags saved but not applied. Grant root or Shizuku access first.", Toast.LENGTH_LONG)
                    }) {
                        applyTweaks { showDarkToast("${flags.size} flags saved and applied.", Toast.LENGTH_SHORT) }
                    }
                    true
                }
            }
        )
    }

    private fun deleteTweakFlag(name: String) {
        viewModel.removeTweakFlag(name)
        refresh()
        requirePrivilege(
            onNoPrivilege = {
                showDarkToast(str(R.string.menu_fflags_fast_flag_removed_unapplied), Toast.LENGTH_LONG)
            }
        ) {
            applyTweaks {
                showDarkToast(str(R.string.menu_fflags_fast_flag_removed), Toast.LENGTH_SHORT)
            }
        }
    }

    private fun refreshPrivilege() {
        if (!isAdded) return
        privilegeMode = null
        probePrivilege()
    }

    private fun probePrivilege(onDetected: ((FlagTweaks.Mode) -> Unit)? = null) {
        if (!isAdded) return
        val request = ++privilegeProbe
        viewLifecycleOwner.lifecycleScope.launch {
            val detected = withContext(Dispatchers.IO) {
                try {
                    FlagTweaks.refreshMode()
                } catch (_: Exception) {
                    FlagTweaks.Mode.NONE
                }
            }
            if (!isAdded || request != privilegeProbe) return@launch

            privilegeMode = detected
            refreshActiveFlags()
            onDetected?.invoke(detected)
        }
    }

    private fun requirePrivilege(onNoPrivilege: (() -> Unit)? = null, action: () -> Unit) {
        when (privilegeMode) {
            FlagTweaks.Mode.NATIVE_ROOT,
            FlagTweaks.Mode.SHIZUKU -> action()

            FlagTweaks.Mode.NONE -> {
                if (onNoPrivilege != null) {
                    onNoPrivilege()
                } else {
                    Frontend.showMessageBox(requireActivity(), str(R.string.menu_fflags_tweaks_no_privilege))
                }
            }

            null -> probePrivilege { mode ->
                if (mode == FlagTweaks.Mode.NONE) {
                    if (onNoPrivilege != null) {
                        onNoPrivilege()
                    } else {
                        Frontend.showMessageBox(requireActivity(), str(R.string.menu_fflags_tweaks_no_privilege))
                    }
                } else {
                    action()
                }
            }
        }
    }

    private fun flagsFingerprint(): String = FlagTweaks.currentTweaks().toString() + "|" + viewModel.tweakFlags.toSortedMap().toString()

    private fun refreshActiveFlags() {
        val target = activeFlagsText ?: return
        val request = ++activeFlagsProbe
        if (privilegeMode == FlagTweaks.Mode.NONE) {
            target.text = "Unavailable: grant Shizuku or root access to read the applied flags."
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { FlagTweaks.view() }
            if (!isAdded || request != activeFlagsProbe || target !== activeFlagsText) return@launch
            val file = result.output.substringAfter("== flags file ==", "").substringBefore("== fps ==").trim()
            target.text = when {
                !result.success -> "Could not read applied flags: ${result.output}"
                file == "(no flags file)" -> "{}\n\nNo flags file found."
                file.isBlank() -> "Could not read applied flags."
                else -> runCatching { formatAppliedFlags(org.json.JSONObject(file)) }.getOrDefault(file)
            }
        }
    }

    private fun formatAppliedFlags(flags: org.json.JSONObject): CharSequence {
        val hasReference = FastFlagAllowlist.hasReference(context)
        val text = android.text.SpannableStringBuilder("{\n")
        val names = flags.keys().asSequence().toList()
        var unmatched = 0
        names.forEachIndexed { index, name ->
            val start = text.length
            val value = org.json.JSONObject().put("value", flags.opt(name)).toString()
                .removePrefix("{\"value\":").removeSuffix("}")
            text.append("  ").append(org.json.JSONObject.quote(name)).append(": ")
                .append(value)
            if (index < names.lastIndex) text.append(",")
            if (hasReference && name !in allowlist) {
                unmatched++
                val red = if (FluentTheme.isDark) "#F87171" else "#B91C1C"
                text.setSpan(android.text.style.ForegroundColorSpan(red.toColorInt()), start, text.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            text.append("\n")
        }
        text.append("}")
        if (!hasReference && names.isNotEmpty()) text.append("\n\nReference list unavailable; flags cannot be checked yet.")
        if (unmatched > 0) showUnmatchedWarning()
        return text
    }

    private fun showUnmatchedWarning() {
        val ctx = context ?: return
        val preferences = ctx.getSharedPreferences("fflag_warnings", android.content.Context.MODE_PRIVATE)
        if (warningShown || preferences.getBoolean("hide_unmatched_warning", false)) return
        warningShown = true
        val body = LauncherSampleUi.label(ctx,
            "Some applied flags are shown in red because they are missing from the PC settings reference. They may not apply. This reference does not confirm Android compatibility.",
            14f, FluentTheme.TEXT).apply {
            setPadding(LauncherSampleUi.px(ctx, 24f), 0, LauncherSampleUi.px(ctx, 24f), LauncherSampleUi.px(ctx, 20f))
        }
        FluentDialog.showContent(
            activity = requireActivity(), title = "Some flags may not apply", body = body,
            primaryText = "OK", secondaryText = "Don't show this again",
            onPrimary = { true },
            onSecondary = { preferences.edit().putBoolean("hide_unmatched_warning", true).apply() }
        )
    }

    private fun applyTweaks(onSuccess: (() -> Unit)? = null) {
        val fingerprint = flagsFingerprint()
        runShell(str(R.string.menu_fflags_tweaks_apply_title), showSuccessOutput = !FluentTheme.compactGuiEnabled, onSuccess = {
            context?.getSharedPreferences("fflag_apply_status", android.content.Context.MODE_PRIVATE)?.edit()?.putString("fingerprint", fingerprint)?.apply()
            onSuccess?.invoke()
            refresh()
        }) {
            FlagTweaks.apply(FlagTweaks.currentTweaks(), viewModel.tweakFlags)
        }
    }

    private fun viewTweaks() {
        runShell(str(R.string.menu_fflags_tweaks_view_title)) { FlagTweaks.view() }
    }

    private fun confirmTweaksRemove() {
        Frontend.showMessageBoxWithRunnable(
            requireActivity(),
            str(R.string.menu_fflags_tweaks_remove_confirm),
            true,
            {
                runShell(
                    str(R.string.menu_fflags_tweaks_remove_title),
                    onSuccess = {
                        FlagTweaks.resetTweaks()
                        viewModel.clearTweakFlags()
                        context?.getSharedPreferences("fflag_apply_status", android.content.Context.MODE_PRIVATE)?.edit()?.remove("fingerprint")?.apply()
                        refresh()
                    }
                ) { FlagTweaks.remove() }
            },
            null
        )
    }

    private fun runShell(
        title: String,
        showSuccessOutput: Boolean = true,
        onSuccess: (() -> Unit)? = null,
        command: () -> FlagTweaks.ShellResult
    ) {
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            val result = try {
                command()
            } catch (e: Exception) {
                FlagTweaks.ShellResult(false, e.message.orEmpty())
            }

            withContext(Dispatchers.Main) {
                if (!isAdded) return@withContext

                if (result.success) {
                    onSuccess?.invoke()
                    if (showSuccessOutput) showOutput(title, result.output)
                } else {
                    Frontend.showMessageBox(
                        requireActivity(),
                        getString(R.string.menu_fflags_tweaks_failed, result.output.take(400))
                    )
                }
            }
        }
    }

    private fun showDarkToast(message: CharSequence, duration: Int) {
        val ctx = context ?: return
        val density = resources.displayMetrics.density
        val horizontal = (16f * density).toInt()
        val vertical = (10f * density).toInt()
        val text = TextView(ctx).apply {
            this.text = message
            textSize = 13f
            setTextColor(FluentTheme.TEXT.toColorInt())
            setPadding(horizontal, vertical, horizontal, vertical)
            background = LauncherSampleUi.rounded(ctx, FluentTheme.SURFACE_2, FluentTheme.CARD_RADIUS, FluentTheme.BORDER_STRONG)
        }

        Toast(ctx).apply {
            this.duration = duration
            view = text
        }.show()
    }

    private fun showOutput(title: String, output: String) {
        FluentDialog.showText(
            activity = requireActivity(),
            title = title,
            text = output,
            primaryText = getString(android.R.string.ok)
        )
    }

    private fun str(id: Int): String = ResourceManagerEx.getStringOrEmpty(requireContext(), id)
}
