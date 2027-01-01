package com.chevstrap.rbx.ui.views.settings.pages

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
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
import com.chevstrap.rbx.utility.fflags.FastFlagCatalog
import com.chevstrap.rbx.utility.fflags.FastFlagPreview
import com.chevstrap.rbx.utility.profiles.ProfileSerializer
import com.chevstrap.rbx.utility.profiles.ProfileShareCode
import com.chevstrap.rbx.utility.profiles.ProfileStore
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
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
    private var exportAllProfiles = false
    private val exportProfileDocument = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) exportProfilePack(uri, exportAllProfiles)
    }
    private val importProfileDocument = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importProfilePack(uri)
    }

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
        val applyPrefs = ctx.getSharedPreferences("fflag_apply_status", android.content.Context.MODE_PRIVATE)
        val lastApplied = applyPrefs.getString("fingerprint", null)
        val verifiedUpdateTime = applyPrefs.getLong("client_update_time", 0L)
        val state = when {
            lastApplied == null -> "Saved locally; no successful apply recorded"
            lastApplied == flagsFingerprint() && verifiedUpdateTime > 0L -> "Matches the last apply and was read back from the on-device file"
            lastApplied == flagsFingerprint() -> "Matches the last successful apply; runtime state is not verified"
            else -> "Saved changes differ from the last successful apply"
        }
        val target = com.chevstrap.rbx.appDirectories.RobloxClientData().executablePackage
        rows.row(title = str(R.string.fflag_saved_applied_title), subtitle = getString(R.string.fflag_saved_applied_description, state, target), icon = R.drawable.lucide_info)
        val appliedClientUpdate = ctx.getSharedPreferences("fflag_apply_status", android.content.Context.MODE_PRIVATE).getLong("client_update_time", 0L)
        val currentClientUpdate = clientUpdateTime(ctx)
        if (lastApplied != null && appliedClientUpdate > 0L && currentClientUpdate > appliedClientUpdate) {
            rows.action(str(R.string.fflag_stale_title), str(R.string.fflag_stale_description), R.drawable.lucide_info,
                MethodAction { showStaleFlagsWarning() }, true, LauncherSampleUi.WARNING)
        }
        rows.action(str(R.string.menu_fflags_add_fast_flag_title), str(R.string.menu_fflags_add_fast_flag_description), R.drawable.lucide_plus, MethodAction { showEditor(null, null) }, true)
        rows.action("Add multiple FastFlags", "Paste a JSON object to save and apply several flags at once.", R.drawable.lucide_plus, MethodAction { showBulkEditor() }, true)
        rows.action(str(R.string.profile_pack_import_title), str(R.string.profile_pack_import_description), R.drawable.lucide_flag, MethodAction { importProfileDocument.launch(arrayOf("application/json", "text/plain")) }, true)
        rows.action(str(R.string.profile_export_active_title), str(R.string.profile_export_active_description), R.drawable.lucide_upload, MethodAction { exportProfilePack(false) }, true)
        rows.action(str(R.string.profile_export_all_title), str(R.string.profile_export_all_description), R.drawable.lucide_upload, MethodAction { exportProfilePack(true) }, true)
        rows.action(str(R.string.profile_share_code_title), str(R.string.profile_share_code_description), R.drawable.lucide_flag, MethodAction { shareActiveProfileCode() }, true)
        rows.action(str(R.string.profile_share_qr_title), str(R.string.profile_share_qr_description), R.drawable.lucide_flag, MethodAction { showActiveProfileQr() }, true)
        rows.action(str(R.string.profile_import_clipboard_title), str(R.string.profile_import_clipboard_description), R.drawable.lucide_flag, MethodAction { importProfileCodeFromClipboard() }, true)

        rows.section(parent, str(R.string.fflag_library_title), str(R.string.fflag_library_description), defaultCollapsed = true, stateKey = "fastflag_library")
        FastFlagCatalog.entries.groupBy { it.category }.forEach { (_, definitions) ->
            rows.section(parent, getString(definitions.first().categoryRes))
            definitions.forEach { definition ->
                val current = viewModel.tweakFlags[definition.name]?.let { "Current: $it · " }.orEmpty()
                rows.action(definition.name, current + getString(definition.descriptionRes), R.drawable.lucide_flag,
                    MethodAction { showCatalogDefinition(definition) }, true)
            }
        }

        if (viewModel.tweakFlags.isNotEmpty()) {
            rows.section(parent, str(R.string.fflag_saved_custom_title), str(R.string.fflag_saved_custom_description))
            val grouped = viewModel.tweakFlags.toSortedMap().keys.groupBy { App.config.data.fastFlagFolders[it].orEmpty() }
            grouped.toSortedMap().forEach { (folder, names) ->
                rows.section(parent, folder.ifBlank { "Unfiled" })
                names.sorted().forEach { name ->
                    val value = viewModel.tweakFlags[name].orEmpty()
                    val note = App.config.data.fastFlagNotes[name].orEmpty()
                    val favorite = name in App.config.data.favoriteFastFlags
                    val subtitle = buildList {
                        add("Value: $value")
                        if (note.isNotBlank()) add(note)
                    }.joinToString(" · ")
                    rows.action(if (favorite) "★ $name" else name, subtitle, R.drawable.lucide_flag,
                        MethodAction { showCustomFlagActions(name, value) }, true)
                }
            }
        }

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
        rows.action(str(R.string.fflag_undo_title), str(R.string.fflag_undo_description), R.drawable.lucide_flag, MethodAction { requirePrivilege { undoLastApply() } }, true)
        rows.action(str(R.string.fflag_safe_title), str(R.string.fflag_safe_description), R.drawable.lucide_flag, MethodAction { requirePrivilege { confirmSafeLaunch() } }, true)
        rows.action(str(R.string.menu_fflags_tweaks_view_title), str(R.string.menu_fflags_tweaks_view_description), R.drawable.lucide_activity, MethodAction { requirePrivilege { viewTweaks() } }, true)
        rows.action(str(R.string.menu_fflags_tweaks_remove_title), str(R.string.menu_fflags_tweaks_remove_description), R.drawable.lucide_trash_2, MethodAction { requirePrivilege { confirmTweaksRemove() } }, true, LauncherSampleUi.DANGER)
        rows.section(parent, str(R.string.fflag_section_applied))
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
                } else if (!com.chevstrap.rbx.utility.fflags.FastFlagValidator.isWellFormedName(newName)) {
                    nameInput.error = str(R.string.menu_fflags_name_invalid)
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

    private fun flagsFingerprint(): String = FlagTweaks.currentTweaks().toString() + "|" + App.config.data.performanceMode + "|" +
        App.config.data.fpsUnlockCap + "|" + viewModel.tweakFlags.toSortedMap().toString()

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
        val tweaks = FlagTweaks.currentTweaks()
        val customFlags = viewModel.tweakFlags
        val fingerprint = flagsFingerprint()
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            val currentResult = FlagTweaks.readFlags()
            val current = if (currentResult.success) parseFlagMap(currentResult.output) else emptyMap()
            val proposed = FlagTweaks.expectedFlags(tweaks, customFlags)
            val preview = FastFlagPreview.compare(current, proposed, allowlist, App.config.data.validateFastFlagAllowlist)
            withContext(Dispatchers.Main) {
                if (view == null) return@withContext
                if (!currentResult.success) {
                    showOutput(str(R.string.fflag_read_current_failed), currentResult.output)
                    return@withContext
                }
                val details = buildString {
                    append(getString(R.string.fflag_preview_summary, preview.added.size, preview.changed.size, preview.unchanged.size))
                    val changed = (preview.added.keys + preview.changed.keys).sorted().take(35)
                    if (changed.isNotEmpty()) append("\n\n" + getString(R.string.fflag_preview_changes) + "\n" + changed.joinToString("\n"))
                    if (preview.added.size + preview.changed.size > changed.size) append("\n…" + getString(R.string.fflag_preview_more))
                    if (preview.unlisted.isNotEmpty()) append("\n\n" + getString(R.string.fflag_preview_reference_warning))
                    if (preview.invalidNames.isNotEmpty()) append("\n\nMalformed names: " + preview.invalidNames.joinToString())
                }
                val body = LauncherSampleUi.label(requireContext(), details, 13f, FluentTheme.TEXT).apply {
                    setPadding(LauncherSampleUi.px(context, 24f), 0, LauncherSampleUi.px(context, 24f), LauncherSampleUi.px(context, 18f))
                    setTextIsSelectable(true)
                }
                FluentDialog.showContent(
                    requireActivity(), str(R.string.fflag_preview_title), body,
                    if (preview.hasErrors) getString(android.R.string.ok) else str(R.string.fflag_preview_apply),
                    secondaryText = getString(android.R.string.cancel),
                    onPrimary = {
                        if (preview.hasErrors) return@showContent true
                        runShell(str(R.string.menu_fflags_tweaks_apply_title), showSuccessOutput = !FluentTheme.compactGuiEnabled, onSuccess = {
                            context?.getSharedPreferences("fflag_apply_status", android.content.Context.MODE_PRIVATE)?.edit()
                                ?.putString("fingerprint", fingerprint)
                                ?.putLong("client_update_time", context?.let { clientUpdateTime(it) } ?: 0L)
                                ?.apply()
                            onSuccess?.invoke()
                            refresh()
                        }) {
                            val applied = FlagTweaks.apply(tweaks, customFlags)
                            if (!applied.success) applied else FlagTweaks.verifyApplied(tweaks, customFlags)
                        }
                        true
                    }
                )
            }
        }
    }

    private fun undoLastApply() {
        runShell(str(R.string.fflag_undo_title), onSuccess = {
            context?.getSharedPreferences("fflag_apply_status", android.content.Context.MODE_PRIVATE)?.edit()?.remove("fingerprint")?.remove("client_update_time")?.apply()
            refresh()
        }) { FlagTweaks.undoLastApply() }
    }

    private fun clientUpdateTime(context: android.content.Context): Long = try {
        context.packageManager.getPackageInfo(com.chevstrap.rbx.appDirectories.RobloxClientData().executablePackage, 0).lastUpdateTime
    } catch (_: Exception) { 0L }

    private fun showStaleFlagsWarning() {
        val body = LauncherSampleUi.label(requireContext(),
            str(R.string.fflag_stale_dialog_body),
            14f, FluentTheme.TEXT).apply {
            setPadding(LauncherSampleUi.px(context, 24f), 0, LauncherSampleUi.px(context, 24f), LauncherSampleUi.px(context, 18f))
        }
        FluentDialog.showContent(requireActivity(), str(R.string.fflag_stale_dialog_title), body, str(R.string.fflag_stale_reapply), secondaryText = str(R.string.fflag_dismiss), onPrimary = {
            applyTweaks()
            true
        })
    }

    private fun confirmSafeLaunch() {
        val body = LauncherSampleUi.label(requireContext(),
            str(R.string.fflag_safe_confirm_body),
            14f, FluentTheme.TEXT).apply {
            setPadding(LauncherSampleUi.px(context, 24f), 0, LauncherSampleUi.px(context, 24f), LauncherSampleUi.px(context, 18f))
        }
        FluentDialog.showContent(requireActivity(), str(R.string.fflag_safe_confirm_title), body, str(R.string.fflag_safe_confirm_action),
            secondaryText = getString(android.R.string.cancel), onPrimary = {
                runShell("Launch without FastFlags", onSuccess = {
                    context?.getSharedPreferences("fflag_apply_status", android.content.Context.MODE_PRIVATE)?.edit()?.remove("fingerprint")?.apply()
                    val ctx = context ?: return@runShell
                    val packageName = com.chevstrap.rbx.appDirectories.RobloxClientData().executablePackage
                    val intent = ctx.packageManager.getLaunchIntentForPackage(packageName)
                    if (intent == null) showOutput("Could not start Roblox", "The selected Roblox app has no launch intent.")
                    else runCatching { startActivity(intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        .onFailure { showOutput("Could not start Roblox", it.message.orEmpty()) }
                }) { FlagTweaks.remove() }
                true
            })
    }

    private fun parseFlagMap(text: String): Map<String, String> = try {
        val json = org.json.JSONObject(text)
        json.keys().asSequence().associateWith { json.opt(it)?.toString().orEmpty() }
    } catch (_: Exception) { emptyMap() }

    private fun exportProfilePack(all: Boolean) {
        exportAllProfiles = all
        val name = if (all) "nullstrap_profiles.json" else "${ProfileStore.active().name.replace(Regex("[^A-Za-z0-9_-]"), "_")}.nsp.json"
        exportProfileDocument.launch(name)
    }

    private fun exportProfilePack(uri: Uri, all: Boolean) {
        val appContext = context?.applicationContext ?: return
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            val result = runCatching {
                val profiles = if (all) ProfileStore.profiles() else listOf(ProfileStore.active())
                val data = ProfileSerializer.encodePack(profiles).toByteArray(Charsets.UTF_8)
                appContext.contentResolver.openOutputStream(uri, "wt")?.use { it.write(data) }
                    ?: throw IllegalStateException("Could not open the selected document for writing.")
                "Exported ${profiles.size} profile(s)."
            }.getOrElse { "Export failed: ${it.message.orEmpty()}" }
            withContext(Dispatchers.Main) { if (view != null) showOutput("Profile export", result) }
        }
    }

    private fun importProfilePack(uri: Uri) {
        val appContext = context?.applicationContext ?: return
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            val result = runCatching {
                val text = appContext.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: throw IllegalStateException("Could not read the selected document.")
                ProfileSerializer.decodePack(text)
            }
            withContext(Dispatchers.Main) {
                result.onSuccess(::showImportPreview).onFailure { showOutput("Profile import", it.message.orEmpty()) }
            }
        }
    }

    private fun importProfileCodeFromClipboard() {
        val clipboard = requireContext().getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        val text = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(requireContext())?.toString().orEmpty().trim()
        if (text.isBlank()) {
            showOutput("Profile code", "The clipboard is empty.")
            return
        }
        val profiles = runCatching {
            if (text.startsWith("NSP1:")) ProfileShareCode.decode(text) else ProfileSerializer.decodePack(text)
        }
        profiles.onSuccess(::showImportPreview).onFailure { showOutput("Profile code", it.message.orEmpty()) }
    }

    private fun showImportPreview(profiles: List<com.chevstrap.rbx.models.persistable.Profile>) {
        val body = LauncherSampleUi.label(requireContext(), profiles.joinToString("\n") { "• ${it.name} — ${it.flags.size} flags" }, 13f, FluentTheme.TEXT).apply {
            setPadding(LauncherSampleUi.px(context, 24f), 0, LauncherSampleUi.px(context, 24f), LauncherSampleUi.px(context, 18f))
            setTextIsSelectable(true)
        }
        FluentDialog.showContent(requireActivity(), str(R.string.profile_pack_preview_title), body, str(R.string.profile_pack_preview_action), secondaryText = getString(android.R.string.cancel), onPrimary = {
            val imported = ProfileStore.importProfiles(profiles)
            showOutput("Profile import", "Imported ${imported.size} profile(s).")
            refresh()
            true
        })
    }

    private fun shareActiveProfileCode() {
        val code = runCatching { ProfileShareCode.encode(listOf(ProfileStore.active())) }.getOrElse {
            showOutput("Profile code", it.message.orEmpty())
            return
        }
        val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, code)
        runCatching { startActivity(Intent.createChooser(intent, "Share Nullstrap profile")) }
            .onFailure { showOutput("Profile share", it.message.orEmpty()) }
    }

    private fun showActiveProfileQr() {
        val code = runCatching { ProfileShareCode.encode(listOf(ProfileStore.active())) }.getOrElse {
            showOutput("Profile QR", it.message.orEmpty())
            return
        }
        try {
            val matrix = QRCodeWriter().encode(code, BarcodeFormat.QR_CODE, 640, 640,
                mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L, EncodeHintType.MARGIN to 1))
            val bitmap = Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
            for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
                bitmap.setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
            }
            val body = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                val inset = LauncherSampleUi.px(context, 20f)
                setPadding(inset, 0, inset, inset)
                addView(ImageView(context).apply {
                    contentDescription = "Nullstrap profile share QR code"
                    setImageBitmap(bitmap)
                    adjustViewBounds = true
                }, LinearLayout.LayoutParams(LauncherSampleUi.px(context, 280f), LauncherSampleUi.px(context, 280f)))
                addView(LauncherSampleUi.label(context, "Scan, then import the copied NSP1 code in Nullstrap.", 12f, FluentTheme.SUBTLE))
            }
            FluentDialog.showContent(requireActivity(), "Share profile QR", body, "Done", secondaryText = "Share code", onSecondary = { shareCode(code) })
        } catch (e: Exception) {
            showOutput("Profile QR", "Could not create a QR code: ${e.message.orEmpty()}")
        }
    }

    private fun shareCode(code: String) {
        val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, code)
        runCatching { startActivity(Intent.createChooser(intent, "Share Nullstrap profile")) }
    }

    private fun showCatalogDefinition(definition: com.chevstrap.rbx.utility.fflags.FastFlagDefinition) {
        val current = viewModel.tweakFlags[definition.name]
        val activity = requireActivity()
        FluentDialog.showList(activity, definition.name, definition.values.map { value ->
            FluentDialog.Item(value, if (value == current) "Current value" else getString(definition.descriptionRes), selected = value == current) {
                viewModel.setTweakFlag(definition.name, value)
                val folders = App.config.data.fastFlagFolders.toMutableMap()
                folders.putIfAbsent(definition.name, definition.category)
                App.config.data.fastFlagFolders = folders
                App.saveConfigIfChanged()
                applyTweaks()
            }
        }, getString(android.R.string.cancel), subtitle = getString(definition.descriptionRes))
    }

    private fun showCustomFlagActions(name: String, value: String) {
        val favorite = name in App.config.data.favoriteFastFlags
        val activity = requireActivity()
        FluentDialog.showList(activity, name, listOf(
            FluentDialog.Item("Edit value", value) { showEditor(name, value) },
            FluentDialog.Item(if (favorite) "Remove favorite" else "Add favorite") { toggleFlagFavorite(name) },
            FluentDialog.Item("Set folder", App.config.data.fastFlagFolders[name].orEmpty().ifBlank { "Unfiled" }) { editFlagMetadata(name, folder = true) },
            FluentDialog.Item("Edit note", App.config.data.fastFlagNotes[name].orEmpty().ifBlank { "No note" }) { editFlagMetadata(name, folder = false) },
            FluentDialog.Item("Remove flag", "Remove this saved FastFlag", icon = R.drawable.lucide_trash_2) {
                Frontend.showMessageBoxWithRunnable(activity, "Remove $name?", true, {
                    viewModel.removeTweakFlag(name)
                    removeFlagMetadata(name)
                    applyTweaks()
                }, null)
            }
        ), getString(android.R.string.cancel))
    }

    private fun toggleFlagFavorite(name: String) {
        val favorites = App.config.data.favoriteFastFlags.toMutableSet()
        if (!favorites.add(name)) favorites.remove(name)
        App.config.data.favoriteFastFlags = favorites
        App.saveConfigIfChanged()
        refresh()
    }

    private fun editFlagMetadata(name: String, folder: Boolean) {
        val current = if (folder) App.config.data.fastFlagFolders[name].orEmpty() else App.config.data.fastFlagNotes[name].orEmpty()
        FluentDialog.showInput(requireActivity(), if (folder) "Flag folder" else "Flag note", if (folder) "Folder name" else "Short note", "Save", initial = current) { value ->
            if (folder) {
                val updated = App.config.data.fastFlagFolders.toMutableMap()
                if (value.isBlank()) updated.remove(name) else updated[name] = value.trim().take(48)
                App.config.data.fastFlagFolders = updated
            } else {
                val updated = App.config.data.fastFlagNotes.toMutableMap()
                if (value.isBlank()) updated.remove(name) else updated[name] = value.trim().take(240)
                App.config.data.fastFlagNotes = updated
            }
            App.saveConfigIfChanged()
            refresh()
        }
    }

    private fun removeFlagMetadata(name: String) {
        App.config.data.favoriteFastFlags = App.config.data.favoriteFastFlags - name
        App.config.data.fastFlagFolders = App.config.data.fastFlagFolders - name
        App.config.data.fastFlagNotes = App.config.data.fastFlagNotes - name
        App.saveConfigIfChanged()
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
                        App.config.data.favoriteFastFlags = emptySet()
                        App.config.data.fastFlagFolders = emptyMap()
                        App.config.data.fastFlagNotes = emptyMap()
                        App.saveConfigIfChanged()
                        context?.getSharedPreferences("fflag_apply_status", android.content.Context.MODE_PRIVATE)?.edit()?.remove("fingerprint")?.remove("client_update_time")?.apply()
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
