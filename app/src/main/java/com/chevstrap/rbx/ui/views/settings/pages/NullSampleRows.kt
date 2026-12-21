package com.chevstrap.rbx.ui.views.settings.pages

import android.content.Context
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.toColorInt
import com.chevstrap.rbx.R
import com.chevstrap.rbx.ui.components.FluentTheme
import com.chevstrap.rbx.ui.viewModels.MethodAction
import com.chevstrap.rbx.ui.viewModels.MethodPair
import com.chevstrap.rbx.ui.views.customDialogs.FluentDialog

class NullSampleRows(private val context: () -> Context?) {

    val toggles = LauncherToggleRegistry()

    private var currentCard: LinearLayout? = null

    fun reset() {
        currentCard = null
    }

    fun section(parent: LinearLayout, title: String, trailing: String? = null, defaultCollapsed: Boolean = false, stateKey: String? = null) {
        val ctx = context() ?: return
        currentCard = LauncherSampleUi.collapsibleSection(ctx, parent, title, trailing, defaultCollapsed = defaultCollapsed, stateKey = stateKey)
    }

    fun row(
        parent: LinearLayout? = null,
        title: String,
        subtitle: String? = null,
        icon: Int? = R.drawable.lucide_settings,
        control: View? = null,
        onClick: (() -> Unit)? = null,
        iconColor: String? = null
    ): LinearLayout? {
        val ctx = context() ?: return null
        val target = parent ?: currentCard ?: return null
        val row = LauncherSampleUi.row(ctx, title, subtitle, icon, control, onClick, iconColor = iconColor)
        LauncherSampleUi.addCardRow(target, row)
        return row
    }

    fun action(title: String, subtitle: String?, icon: Int, method: MethodAction, chevron: Boolean = false, iconColor: String? = null) {
        val ctx = context() ?: return
        row(title = title, subtitle = subtitle, icon = icon, control = if (chevron) LauncherSampleUi.chevron(ctx) else null, onClick = { method.invoke() }, iconColor = iconColor)
    }

    fun toggle(
        id: String,
        title: String,
        subtitle: String?,
        method: MethodPair<*, Boolean>,
        icon: Int = R.drawable.lucide_settings,
        parentId: String? = null,
        parentEnabled: Boolean? = null,
        onToggle: ((Boolean) -> Unit)? = null,
        parent: LinearLayout? = null
    ): LauncherSampleUi.SwitchHolder? {
        val ctx = context() ?: return null
        val holder = LauncherSampleUi.switch(ctx, try { method.get() } catch (_: Exception) { false }) { checked ->
            try { method.set(checked) } catch (_: Exception) {}
            toggles.notify(id, checked)
            onToggle?.invoke(checked)
        }
        toggles.addSwitch(id, holder, parentId, parentEnabled)
        row(parent = parent, title = title, subtitle = subtitle, icon = icon, control = holder.view)
        return holder
    }

    fun dropdown(
        title: String,
        subtitle: String?,
        options: org.json.JSONArray,
        method: MethodPair<*, String>,
        icon: Int = R.drawable.lucide_settings,
        parentId: String? = null,
        parent: LinearLayout? = null
    ) {
        val ctx = context() ?: return
        val holder = LauncherSampleUi.pill(ctx, options, method, title)
        toggles.addPill(holder, parentId)
        row(parent = parent, title = title, subtitle = subtitle, icon = icon, control = holder.view)
    }

    fun textValue(
        title: String,
        subtitle: String?,
        method: MethodPair<*, String>,
        icon: Int = R.drawable.lucide_settings,
        parentId: String? = null,
        parent: LinearLayout? = null,
        inputType: Int = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
    ) {
        val ctx = context() ?: return
        val initial = try { method.get() } catch (_: Exception) { "" }
        var button: TextView? = null
        button = LauncherSampleUi.smallButton(ctx, initial) {
            val activity = FluentDialog.activity(ctx) ?: return@smallButton
            FluentDialog.showInput(
                activity = activity,
                title = title,
                subtitle = subtitle,
                icon = icon,
                hint = "",
                initial = button?.text?.toString().orEmpty(),
                inputType = inputType,
                positiveText = activity.getString(android.R.string.ok),
                secondaryText = activity.getString(android.R.string.cancel),
                onSubmit = { value ->
                    button?.text = value
                    try { method.set(value) } catch (_: Exception) {}
                }
            )
        }

        val valueButton = button ?: return
        valueButton.minWidth = LauncherSampleUi.px(ctx, FluentTheme.density(58f, 64f))

        if (parentId != null) toggles.addPill(LauncherSampleUi.PillHolder(valueButton), parentId)

        row(parent = parent, title = title, subtitle = subtitle, icon = icon, control = valueButton)
    }

    fun panel(parent: LinearLayout? = null, settingsBuilder: (LinearLayout) -> Unit): LinearLayout? {
        val ctx = context() ?: return null
        val target = parent ?: currentCard ?: return null
        val panel = LauncherSampleUi.expanderPanel(ctx)
        settingsBuilder(panel)
        target.addView(panel)
        return panel
    }

    fun rowWithSettings(
        title: String,
        subtitle: String?,
        icon: Int,
        toggleId: String,
        toggleMethod: MethodPair<*, Boolean>,
        parentId: String?,
        settingsBuilder: (LinearLayout) -> Unit,
        parent: LinearLayout? = null
    ) {
        val ctx = context() ?: return
        var settingsPanel: LinearLayout? = null
        var expandIcon: ImageView? = null

        fun setExpanded(expanded: Boolean) {
            settingsPanel?.visibility = if (expanded) View.VISIBLE else View.GONE
            expandIcon?.animate()?.rotation(if (expanded) 180f else 0f)?.setDuration(150L)?.start()
        }

        val holder = LauncherSampleUi.switch(ctx, try { toggleMethod.get() } catch (_: Exception) { false }) { checked ->
            try { toggleMethod.set(checked) } catch (_: Exception) {}
            toggles.notify(toggleId, checked)
            if (!checked) setExpanded(false)
        }
        toggles.addSwitch(toggleId, holder, parentId)

        val expand = LauncherSampleUi.iconButton(ctx, R.drawable.lucide_chevron_down, FluentTheme.MUTED) {
            setExpanded(settingsPanel?.visibility != View.VISIBLE)
        }
        expandIcon = expand

        val controls = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        controls.addView(holder.view)
        controls.addView(expand)

        row(parent = parent, title = title, subtitle = subtitle, icon = icon, control = controls)
        settingsPanel = panel(parent, settingsBuilder)
    }

    fun themeCards(parent: LinearLayout? = null, entries: List<Pair<String, String>>, method: MethodPair<*, String>) {
        val ctx = context() ?: return
        val target = parent ?: currentCard ?: return
        val holder = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            val vertical = LauncherSampleUi.px(ctx, FluentTheme.density(2f, 3f))
            setPadding(0, vertical, 0, vertical)
        }

        fun swatch(index: Int) {
            holder.removeAllViews()
            entries.forEachIndexed { i, entry ->
                val selected = i == index
                val card = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(0, LauncherSampleUi.px(ctx, FluentTheme.density(62f, 72f)), 1f).apply {
                        if (i > 0) marginStart = LauncherSampleUi.px(ctx, 8f)
                    }
                    val horizontal = LauncherSampleUi.px(ctx, FluentTheme.density(5f, 6f))
                    val vertical = LauncherSampleUi.px(ctx, FluentTheme.density(6f, 8f))
                    setPadding(horizontal, vertical, horizontal, vertical)
                    background = LauncherSampleUi.pressable(ctx, LauncherSampleUi.rounded(ctx, if (selected) FluentTheme.SURFACE_2 else FluentTheme.SURFACE, FluentTheme.CARD_RADIUS, if (selected) FluentTheme.ACCENT else FluentTheme.BORDER, if (selected) 2f else 1f))
                    setOnClickListener {
                        try { method.set(entry.second) } catch (_: Exception) {}
                        swatch(i)
                    }
                }

                card.addView(ImageView(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(LauncherSampleUi.px(ctx, 18f), LauncherSampleUi.px(ctx, 18f))
                    setImageResource(R.drawable.lucide_check)
                    imageTintList = android.content.res.ColorStateList.valueOf(FluentTheme.ACCENT.toColorInt())
                    visibility = if (selected) View.VISIBLE else View.INVISIBLE
                })
                card.addView(LauncherSampleUi.label(ctx, entry.first, FluentTheme.density(11f, 12f), FluentTheme.TEXT, selected).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, LauncherSampleUi.px(ctx, 6f), 0, 0)
                })
                holder.addView(card)
            }
        }

        val current = try { method.get() } catch (_: Exception) { "" }
        swatch(entries.indexOfFirst { it.second.equals(current, true) }.coerceAtLeast(0))
        target.addView(holder)
    }
}
