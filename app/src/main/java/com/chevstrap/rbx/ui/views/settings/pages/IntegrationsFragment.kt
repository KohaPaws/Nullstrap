package com.chevstrap.rbx.ui.views.settings.pages

import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.toColorInt
import androidx.fragment.app.Fragment
import com.chevstrap.rbx.App
import com.chevstrap.rbx.ConfigManager
import com.chevstrap.rbx.R
import com.chevstrap.rbx.extensions.ResourceManagerEx
import com.chevstrap.rbx.integrations.RpcStatus
import com.chevstrap.rbx.ui.components.ComponentUtils
import com.chevstrap.rbx.ui.components.ComponentAppearance
import com.chevstrap.rbx.ui.components.FluentTheme
import com.chevstrap.rbx.ui.components.holders.DividerResult
import com.chevstrap.rbx.ui.components.holders.DropdownResult
import com.chevstrap.rbx.ui.components.holders.SectionResult
import com.chevstrap.rbx.ui.components.holders.TextboxResult
import com.chevstrap.rbx.ui.components.holders.ToggleResult
import com.chevstrap.rbx.ui.viewModels.MethodAction
import com.chevstrap.rbx.ui.viewModels.MethodPair
import org.json.JSONArray

class IntegrationsFragment : Fragment() {
    var manager: ConfigManager? = null
    private var linear1: LinearLayout? = null
    private val toggleMap: MutableMap<String, ToggleResult> = mutableMapOf()
    private val childMap: MutableMap<String, MutableList<ToggleResult>> = mutableMapOf()
    private val reverseToggleMap = mutableMapOf<ToggleResult, String>()
    private val dropdownMap: MutableMap<String, DropdownResult> = mutableMapOf()
    private val childDropdownMap: MutableMap<String, MutableList<DropdownResult>> = mutableMapOf()
    private var textviewDesc: TextView? = null
    private var discordErrorPanel: LinearLayout? = null
    private var discordErrorMessage: TextView? = null
    private val discordErrorListener: () -> Unit = { renderDiscordError() }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val view: View = inflater.inflate(R.layout.page_fragment, container, false)
        manager = ConfigManager.instance
        try {
            initialize(view)
            initializeLogic()
        } catch (_: Exception) {
        }

        App.savedFragmentActivity = this.requireActivity()
        return view
    }

    override fun onDestroyView() {
        RpcStatus.removeListener(discordErrorListener)
        discordErrorPanel = null
        discordErrorMessage = null
        super.onDestroyView()

        for (toggle in toggleMap.values) {
            toggle.toggleSwitch?.setOnClickListener(null)
        }

        toggleMap.clear()
        childMap.clear()
        reverseToggleMap.clear()

        dropdownMap.clear()
        childDropdownMap.clear()
    }

    override fun onResume() {
        super.onResume()
        val current = context ?: return
        if (com.chevstrap.rbx.App.config.data.quickAccessEnabled && android.provider.Settings.canDrawOverlays(current)) {
            com.chevstrap.rbx.integrations.QuickAccessOverlayService.start(current)
        }
    }

    private fun initialize(view: View) {
        linear1 = view.findViewById(R.id.linear1)
        textviewDesc = view.findViewById(R.id.textview_desc)
    }

    private fun initializeLogic() {
        textviewDesc?.text = ResourceManagerEx.getStringOrEmpty(requireContext(), R.string.menu_integrations_description)
        linear1?.let { aStyleButton1(it) }
    }

    fun addSection(parent: ViewGroup, text: String?) {
        val section: SectionResult =  ComponentUtils.addSection(context, text)
        parent.addView(section.sectionContainer)
    }

    fun addDivider(parent: ViewGroup) {
        val divider: DividerResult =  ComponentUtils.addDivider(context)
        parent.addView(divider.dividerView)
    }

    fun addButton(
        name: String?,
        description: String?,
        parent: LinearLayout,
        method: MethodAction,
    ) {

        val button = ComponentUtils.addButton(
            context,
            name,
            description,
            method
        )

        parent.addView(button.buttonView)
    }

    private fun propagateChildren(toggleId: String?) {
        if (toggleId == null) return

        val parentToggle = toggleMap[toggleId] ?: return
        val enabled = parentToggle.isChecked

        childMap[toggleId]?.forEach { child ->
            if (enabled) {
                child.enable?.run()
            } else {
                child.disable?.run()
            }

            val childId = reverseToggleMap[child]
            propagateChildren(childId)
        }

        childDropdownMap[toggleId]?.forEach { childDropdown ->
            if (enabled) {
                childDropdown.enable?.run()
            } else {
                childDropdown.disable?.run()
            }
        }
    }

    fun addToggle(
        id: String?,
        name: String?,
        description: String?,
        parent: LinearLayout,
        method: MethodPair<*, Boolean>?,
        controlledParentId: String?,
        onChanged: ((Boolean) -> Unit)? = null
    ) {
        method ?: return

        val toggle =  ComponentUtils.addToggle(
            context,
            name,
            description,
            method
        )

        if (id != null) {
            toggleMap[id] = toggle
            reverseToggleMap[toggle] = id
        }

        if (controlledParentId != null) {
            childMap.getOrPut(controlledParentId) {
                mutableListOf()
            }.add(toggle)
        }

        val originalEnable = toggle.enable
        val originalDisable = toggle.disable

        toggle.enable = Runnable {
            originalEnable?.run()
            propagateChildren(id)
        }

        toggle.disable = Runnable {
            originalDisable?.run()
            propagateChildren(id)
        }

        toggle.onToggleClick = ToggleResult.OnToggleClickListener { _, checked ->
            toggle.isChecked = checked
            onChanged?.invoke(checked)
            propagateChildren(id)
        }

        if (id == "discord_show_game_activity") {
            toggle.toggleSwitch?.setOnClickListener { view ->
                if (!toggle.isEnabled) return@setOnClickListener
                fun apply(value: Boolean) {
                    method.set(value)
                    val actual = method.get()
                    toggle.isChecked = actual
                    toggle.toggleSwitch?.let {
                        ComponentAppearance.updateToggleAppearance(it, actual, true)
                    }
                    toggle.onToggleClick?.onClick(view, actual)
                }
                if (!method.get() && !App.config.data.activityTrackerEnabled) {
                    com.chevstrap.rbx.ui.views.customDialogs.FluentDialog.showContent(
                        activity = requireActivity(),
                        title = "Enable activity tracking?",
                        subtitle = "Show Game Activity requires activity tracking. Enable it now?",
                        body = View(requireContext()),
                        primaryText = "Enable",
                        secondaryText = "Cancel",
                        onPrimary = {
                            App.config.data.activityTrackerEnabled = true
                            App.saveConfigIfChanged()
                            toggleMap["enable_activity_tracking"]?.let { tracker ->
                                tracker.isChecked = true
                                tracker.toggleSwitch?.let {
                                    ComponentAppearance.updateToggleAppearance(it, true, tracker.isEnabled)
                                }
                                propagateChildren("enable_activity_tracking")
                            }
                            apply(true)
                            true
                        }
                    )
                } else {
                    apply(!method.get())
                }
            }
        }

        if (controlledParentId != null) {
            val parentToggle = toggleMap[controlledParentId]

            if (parentToggle?.isChecked == true) {
                originalEnable?.run()
            } else {
                originalDisable?.run()
            }
        }

        parent.addView(toggle.toggleView)
    }

    fun addTextbox(
        name: String?,
        description: String?,
        parent: LinearLayout,
        method: MethodPair<*, String>?,
        typeIs: String?
    ) {
        method ?: return
        val textbox: TextboxResult =  ComponentUtils.addTextbox(
            context,
            name,
            description,
            method,
            typeIs
        )

        parent.addView(textbox.textboxView)
    }

    fun addDropdown(
        id: String?,
        name: String?,
        description: String?,
        parent: LinearLayout,
        jsonArray: JSONArray?,
        method: MethodPair<*, String>?,
        controlledParentId: String?
    ) {
        method ?: return

        val dropdown =  ComponentUtils.addDropdown(
            context,
            name,
            description,
            jsonArray,
            method
        )

        if (id != null) {
            dropdownMap[id] = dropdown
        }

        if (controlledParentId != null) {
            childDropdownMap
                .getOrPut(controlledParentId) {
                    mutableListOf()
                }
                .add(dropdown)
        }

        if (controlledParentId != null) {
            val parentToggle = toggleMap[controlledParentId]

            if (parentToggle?.isChecked == true) {
                dropdown.enable?.run()
            } else {
                dropdown.disable?.run()
            }
        }

        parent.addView(dropdown.dropDownView)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val parentLayout: LinearLayout = view.findViewById(R.id.linear2)
        Integrations.addEveryPresets(requireContext(), parentLayout, this)
    }

    fun addDiscordErrorRow(parent: LinearLayout) {
        val ctx = context ?: return
        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                LauncherSampleUi.px(ctx, 16f),
                LauncherSampleUi.px(ctx, 12f),
                LauncherSampleUi.px(ctx, 16f),
                LauncherSampleUi.px(ctx, 12f)
            )
            background = LauncherSampleUi.rounded(
                ctx,
                FluentTheme.SURFACE_2,
                FluentTheme.OVERLAY_RADIUS,
                FluentTheme.BORDER_STRONG
            )
            visibility = View.GONE
        }
        panel.addView(
            LauncherSampleUi.label(
                ctx,
                ResourceManagerEx.getStringOrEmpty(
                    ctx,
                    R.string.menu_integrations_discord_error_title
                ),
                13f,
                FluentTheme.DANGER,
                true
            )
        )
        val message = TextView(ctx).apply {
            textSize = 12f
            setTextColor(FluentTheme.TEXT.toColorInt())
            setPadding(0, LauncherSampleUi.px(ctx, 4f), 0, 0)
        }
        panel.addView(
            message,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        parent.addView(
            panel,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(
                    LauncherSampleUi.px(ctx, 12f),
                    LauncherSampleUi.px(ctx, 6f),
                    LauncherSampleUi.px(ctx, 12f),
                    LauncherSampleUi.px(ctx, 6f)
                )
            }
        )
        discordErrorPanel = panel
        discordErrorMessage = message
        RpcStatus.addListener(discordErrorListener)
        renderDiscordError()
    }

    private fun renderDiscordError() {
        val panel = discordErrorPanel ?: return
        val message = discordErrorMessage ?: return
        val error = RpcStatus.displayError
        if (error.isNullOrBlank()) {
            panel.visibility = View.GONE
            message.text = ""
        } else {
            panel.visibility = View.VISIBLE
            message.text = error
        }
    }

    private fun aStyleButton1(button: LinearLayout?) {
        val drawable = GradientDrawable()
        drawable.cornerRadius = 30f
        drawable.setColor("#151515".toColorInt())
        button?.background = drawable
    }
}
