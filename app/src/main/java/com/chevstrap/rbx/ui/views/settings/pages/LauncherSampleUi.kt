package com.chevstrap.rbx.ui.views.settings.pages

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.toColorInt
import com.chevstrap.rbx.App
import com.chevstrap.rbx.R
import com.chevstrap.rbx.ui.components.FluentTheme
import com.chevstrap.rbx.ui.viewModels.MethodPair
import com.chevstrap.rbx.ui.views.customDialogs.FluentDialog
import com.chevstrap.rbx.utility.PerformanceLaunchProfiles
import com.chevstrap.rbx.utility.profiles.ProfileStore
import org.json.JSONArray

object LauncherSampleUi {

    val SURFACE get() = FluentTheme.SURFACE
    val SURFACE_2 get() = FluentTheme.SURFACE_2
    val SURFACE_3 get() = FluentTheme.SURFACE_3
    val BORDER get() = FluentTheme.BORDER
    val BORDER_STRONG get() = FluentTheme.BORDER_STRONG
    val TEXT get() = FluentTheme.TEXT
    val MUTED get() = FluentTheme.MUTED
    val SUBTLE get() = FluentTheme.SUBTLE
    val ACCENT get() = FluentTheme.ACCENT
    val INFO get() = FluentTheme.INFO
    val SUCCESS get() = FluentTheme.SUCCESS
    val WARNING get() = FluentTheme.WARNING
    val DANGER get() = FluentTheme.DANGER

    const val GROUP_TAG = "fluent_group"
    const val PANEL_TAG = "fluent_panel"
    const val DIVIDER_TAG = "fluent_row_divider"
    const val SUBTITLE_TAG = "fluent_row_subtitle"
    const val TITLE_TAG = "fluent_row_title"
    const val ICON_TAG = "fluent_row_icon"
    private const val SECTION_PREFS = "fluent_sections"
    private const val WIDE_CONTROL_TAG = "fluent_wide_control"
    fun markWideControl(view: View) { view.tag = WIDE_CONTROL_TAG }
    private const val SWITCH_TAG = "fluent_switch"
    private const val LARGE_FONT_SCALE = 1.3f
    val SEMIBOLD: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    fun px(context: Context, value: Float): Int = (value * context.resources.displayMetrics.density).toInt()

    fun isRtl(context: Context): Boolean =
        context.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL

    private fun shouldStack(
        widthDp: Float,
        fontScale: Float,
        currentlyStacked: Boolean = false
    ): Boolean {
        if (widthDp <= 0f) return false
        // Hysteresis avoids flip-flopping when the row width lands exactly on
        // a breakpoint during repeated layout passes.
        val breakpoint = if (currentlyStacked) 344f else 320f
        return widthDp < breakpoint || (fontScale >= LARGE_FONT_SCALE && widthDp < 520f)
    }

    fun styleCompactPage(view: View) {
        val context = view.context
        val compact = FluentTheme.compactGuiEnabled
        view.findViewById<LinearLayout>(R.id.linear2)?.let { content ->
            val inset = px(context, if (compact) 12f else 16f)
            content.setPadding(inset, px(context, if (compact) 10f else 10f), inset, px(context, if (compact) 20f else 24f))
        }
        view.findViewById<LinearLayout>(R.id.linear_desc)?.let { description ->
            val inset = px(context, if (compact) 12f else 0f)
            description.setPadding(inset, px(context, if (compact) 10f else 0f), inset, px(context, if (compact) 10f else 2f))
            description.background = if (compact) rounded(context, FluentTheme.SURFACE_2, 12f, FluentTheme.BORDER) else null
            (description.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                if (compact) {
                    lp.topMargin = px(context, 2f)
                    description.layoutParams = lp
                }
            }
        }
        view.findViewById<TextView>(R.id.textview_desc)?.let { text ->
            text.textSize = if (compact) 12f else 13f
            text.setTextColor(MUTED.toColorInt())
            if (compact) text.setLineSpacing(px(context, 1f).toFloat(), 1f)
        }
    }

    fun rounded(context: Context, color: String, radiusDp: Float, stroke: String? = null, strokeDp: Float = 1f): GradientDrawable {
        val resolved = resolveSurfaceColor(color).toColorInt()
        val isSurface = color.equals(FluentTheme.SURFACE, true) ||
                color.equals(FluentTheme.SURFACE_2, true) ||
                color.equals(FluentTheme.SURFACE_3, true) ||
                color.equals(FluentTheme.LAYER, true)
        val compact = FluentTheme.compactGuiEnabled
        return (if (FluentTheme.liquidGlassEnabled && isSurface) {
            GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(ColorUtils.compositeColors(ColorUtils.setAlphaComponent(Color.WHITE, 0x30), resolved), resolved)
            )
        } else {
            GradientDrawable()
        }).apply {
            shape = GradientDrawable.RECTANGLE
            if (!FluentTheme.liquidGlassEnabled || !isSurface) setColor(resolved)
            cornerRadius = px(context, if (compact) minOf(radiusDp, 10f) else radiusDp).toFloat()
            val strokeColor = when {
                stroke != null -> stroke
                compact && isSurface -> FluentTheme.BORDER
                else -> null
            }
            if (strokeColor != null) setStroke(px(context, strokeDp).coerceAtLeast(1), (if (compact) resolveSurfaceColor(strokeColor) else strokeColor).toColorInt())
        }
    }

    private fun resolveSurfaceColor(color: String): String {
        if (FluentTheme.liquidGlassEnabled) return color
        if (App.config.data.backgroundImageUri.isEmpty()) return color

        val surface =
            color.equals(FluentTheme.SURFACE, true) ||
                    color.equals(FluentTheme.SURFACE_2, true) ||
                    color.equals(FluentTheme.SURFACE_3, true) ||
                    color.equals(FluentTheme.SUBTLE_FILL, true) ||
                    color.equals(FluentTheme.LAYER, true)

        return if (surface) {
            "#99" + color.removePrefix("#").takeLast(6)
        } else {
            color
        }
    }

    fun pressable(context: Context, content: Drawable?, radiusDp: Float = FluentTheme.CONTROL_RADIUS): RippleDrawable {
        val pressColor = ColorUtils.setAlphaComponent(TEXT.toColorInt(), 0x14)
        return RippleDrawable(ColorStateList.valueOf(pressColor), content, rounded(context, "#FFFFFF", radiusDp))
    }

    fun cardBackground(context: Context, clickable: Boolean): Drawable {
        val base = rounded(context, SURFACE, FluentTheme.CARD_RADIUS, BORDER)
        return if (clickable) pressable(context, base) else base
    }

    fun label(context: Context, content: String, sizeSp: Float, color: String, bold: Boolean = false): TextView {
        return TextView(context).apply {
            text = content
            textSize = sizeSp
            setTextColor(color.toColorInt())
            typeface = if (bold) SEMIBOLD else Typeface.DEFAULT
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            includeFontPadding = false
        }
    }

    fun sectionTitle(context: Context, title: String, trailing: String? = null): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val compact = FluentTheme.compactGuiEnabled
            setPadding(px(context, if (compact) 2f else 2f), px(context, FluentTheme.density(14f, 20f)), px(context, 2f), px(context, FluentTheme.density(6f, 6f)))
            if (compact) {
                addView(View(context).apply {
                    background = rounded(context, FluentTheme.ACCENT, 2f)
                }, LinearLayout.LayoutParams(px(context, 3f), px(context, 14f)).apply { marginEnd = px(context, 8f) })
            }
            addView(label(context, title, FluentTheme.density(12f, 14f), if (compact) MUTED else TEXT, true).apply {
                maxLines = 2
                if (compact) letterSpacing = 0.02f
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            if (!trailing.isNullOrEmpty()) addView(label(context, trailing, 12f, SUBTLE).apply {
                setPadding(px(context, 8f), 0, 0, 0)
            })
        }
    }

    fun collapsibleSection(context: Context, parent: LinearLayout, title: String, trailing: String? = null, action: View? = null, body: LinearLayout = group(context), defaultCollapsed: Boolean = false, stateKey: String? = null): LinearLayout {
        val prefs = context.getSharedPreferences(SECTION_PREFS, Context.MODE_PRIVATE)
        val key = stateKey ?: title.lowercase()
        var collapsed = prefs.getBoolean(key, defaultCollapsed)
        val pad = px(context, FluentTheme.density(6f, 8f))

        val chevron = ImageView(context).apply {
            setImageResource(R.drawable.lucide_chevron_down)
            imageTintList = ColorStateList.valueOf(MUTED.toColorInt())
            setPadding(pad, pad, pad, pad)
            rotation = if (collapsed) -90f else 0f
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val compact = FluentTheme.compactGuiEnabled
            setPadding(px(context, if (compact) 10f else 3f), px(context, if (compact) 6f else 12f), px(context, if (compact) 4f else 0f), px(context, if (compact) 6f else 2f))
            background = pressable(context, if (compact) rounded(context, FluentTheme.SURFACE_2, FluentTheme.CONTROL_RADIUS, BORDER) else null)
            if (compact) minimumHeight = px(context, 48f)
            isClickable = true
            isFocusable = true
            if (compact) {
                addView(View(context).apply {
                    background = rounded(context, FluentTheme.ACCENT, 2f)
                }, LinearLayout.LayoutParams(px(context, 3f), px(context, 16f)).apply { marginEnd = px(context, 8f) })
            }
            addView(label(context, title, FluentTheme.density(13f, 14f), TEXT, true).apply {
                maxLines = 2
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            if (!trailing.isNullOrEmpty()) addView(label(context, trailing, FluentTheme.density(11f, 12f), SUBTLE).apply {
                setPadding(px(context, 8f), 0, 0, 0)
            })
            if (action != null) addView(action, (action.layoutParams as? LinearLayout.LayoutParams ?: LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)).apply { marginStart = px(context, 8f) })
            val chevronSize = px(context, FluentTheme.density(28f, 32f))
            addView(chevron, LinearLayout.LayoutParams(chevronSize, chevronSize))
        }

        body.visibility = if (collapsed) View.GONE else View.VISIBLE
        header.setOnClickListener {
            collapsed = !collapsed
            prefs.edit().putBoolean(key, collapsed).apply()
            body.visibility = if (collapsed) View.GONE else View.VISIBLE
            chevron.animate().rotation(if (collapsed) -90f else 0f).setDuration(150L).start()
        }

        parent.addView(header, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            if (FluentTheme.compactGuiEnabled) topMargin = px(context, 8f)
        })
        parent.addView(body)
        return body
    }

    fun group(context: Context): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            tag = GROUP_TAG
            if (FluentTheme.compactGuiEnabled) {
                background = rounded(context, SURFACE, FluentTheme.CARD_RADIUS, BORDER_STRONG)
                clipToOutline = true
            }
        }
    }

    fun card(context: Context): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(context, SURFACE, FluentTheme.CARD_RADIUS, BORDER)
            clipToOutline = true
        }
    }

    fun expanderPanel(context: Context): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            tag = PANEL_TAG
            background = rounded(context, FluentTheme.SURFACE_2, FluentTheme.CARD_RADIUS, BORDER_STRONG)
            val inset = px(context, FluentTheme.density(3f, 4f))
            setPadding(inset, px(context, 2f), inset, px(context, 2f))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = px(context, FluentTheme.density(2f, 3f)) }
        }
    }

    fun addCardRow(card: LinearLayout, row: View) {
        val ctx = card.context
        if (card.tag == GROUP_TAG) {
            if (FluentTheme.compactGuiEnabled) {
                if (card.childCount > 0) {
                    card.addView(View(ctx).apply {
                        tag = DIVIDER_TAG
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(ctx, 1f)).apply {
                            marginStart = px(ctx, 12f)
                            marginEnd = px(ctx, 12f)
                        }
                        setBackgroundColor(BORDER.toColorInt())
                    })
                }
                row.background = if (row.isClickable) pressable(ctx, null) else null
                card.addView(row)
                return
            }
            row.background = cardBackground(ctx, row.isClickable)
            val gap = px(ctx, FluentTheme.density(2f, 4f))
            card.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, gap, 0, gap) })
            return
        }

        if (card.childCount > 0) {
            card.addView(View(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(ctx, 1f))
                setBackgroundColor(BORDER_STRONG.toColorInt())
                alpha = 0.5f
            })
        }
        if (row.isClickable) row.background = pressable(ctx, null)
        card.addView(row)
    }

    fun row(
        context: Context,
        title: String,
        subtitle: String?,
        icon: Int?,
        control: View?,
        onClick: (() -> Unit)? = null,
        horizontalPaddingDp: Float = 16f,
        iconColor: String? = null
    ): LinearLayout {
        if (FluentTheme.compactGuiEnabled) {
            val config = context.resources.configuration
            val initialContentDp = config.screenWidthDp - 44f
            val wideControl = control != null && control.tag == WIDE_CONTROL_TAG
            var stacked = wideControl && shouldStack(initialContentDp, config.fontScale)

            if (control != null && control.tag == SWITCH_TAG && control.contentDescription.isNullOrEmpty()) {
                control.contentDescription = title
            }

            val compactRow = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                minimumHeight = px(context, 48f)
                setPadding(px(context, 12f), px(context, 7f), px(context, 12f), px(context, 7f))
                isClickable = onClick != null
                isFocusable = onClick != null
                if (onClick != null) setOnClickListener { onClick() }
            }
            val header = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = px(context, 32f)
            }
            if (icon != null) {
                header.addView(ImageView(context).apply {
                    tag = ICON_TAG
                    setImageResource(icon)
                    imageTintList = ColorStateList.valueOf((iconColor ?: TEXT).toColorInt())
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(px(context, 6f), px(context, 6f), px(context, 6f), px(context, 6f))
                    background = rounded(context, SURFACE_2, FluentTheme.CONTROL_RADIUS, BORDER)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }, LinearLayout.LayoutParams(px(context, 30f), px(context, 30f)).apply { marginEnd = px(context, 10f) })
            }
            header.addView(label(context, title, 13f, TEXT, true).apply {
                tag = TITLE_TAG
                maxLines = 2
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            val footer = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
                visibility = View.GONE
            }

            val inlineControl = if (wideControl) null else control
            val endControl = inlineControl ?: if (onClick != null) chevron(context) else null
            if (endControl != null) {
                header.addView(endControl, (endControl.layoutParams as? LinearLayout.LayoutParams
                    ?: LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)).apply {
                    marginStart = px(context, 8f)
                })
            }
            compactRow.addView(header)

            if (!subtitle.isNullOrEmpty()) {
                compactRow.addView(label(context, subtitle, 11f, MUTED).apply {
                    maxLines = Int.MAX_VALUE
                    tag = SUBTITLE_TAG
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginStart = if (icon != null) px(context, 40f) else 0
                    topMargin = px(context, 2f)
                })
            }

            if (wideControl) {
                compactRow.addView(footer, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = px(context, 4f) })
            }

            fun placeControl(stack: Boolean) {
                val view = control ?: return
                if (!wideControl || stack == stacked) return
                stacked = stack
                (view.parent as? ViewGroup)?.removeView(view)
                val params = view.layoutParams as? LinearLayout.LayoutParams
                    ?: LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                params.marginStart = if (stack) 0 else px(context, 8f)
                if (stack) {
                    footer.addView(view, params)
                    footer.visibility = View.VISIBLE
                } else {
                    header.addView(view, params)
                    footer.visibility = View.GONE
                }
            }

            if (wideControl && control != null) {
                // Keep adapting when the row width changes later (rotation,
                // split screen, foldable). Re-place only on a real breakpoint
                // change, which prevents layout-listener loops.
                val target = control
                val initialParent = if (stacked) footer else header
                initialParent.addView(target, target.layoutParams as? LinearLayout.LayoutParams
                    ?: LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ))
                footer.visibility = if (stacked) View.VISIBLE else View.GONE

                compactRow.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                    if (compactRow.width <= 0) return@addOnLayoutChangeListener
                    val density = context.resources.displayMetrics.density
                    val contentDp = compactRow.width / density - 24f
                    val targetStack = shouldStack(
                        contentDp,
                        compactRow.resources.configuration.fontScale,
                        stacked
                    )
                    if (targetStack != stacked) compactRow.post { placeControl(targetStack) }
                }
            }
            return compactRow
        }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = px(context, FluentTheme.density(52f, 64f))
            val horizontalPadding = px(context, FluentTheme.density(12f, horizontalPaddingDp))
            val verticalPadding = px(context, FluentTheme.density(7f, 12f))
            setPadding(horizontalPadding, verticalPadding, horizontalPadding, verticalPadding)
            isClickable = onClick != null
            isFocusable = onClick != null
            if (onClick != null) setOnClickListener { onClick() }
        }

        if (icon != null) {
            row.addView(ImageView(context).apply {
                tag = ICON_TAG
                setImageResource(icon)
                imageTintList = ColorStateList.valueOf((iconColor ?: TEXT).toColorInt())
                scaleType = ImageView.ScaleType.FIT_CENTER
                if (FluentTheme.compactGuiEnabled) {
                    val inset = px(context, 7f)
                    setPadding(inset, inset, inset, inset)
                    background = rounded(context, SURFACE_2, FluentTheme.CONTROL_RADIUS, BORDER)
                }
            }, LinearLayout.LayoutParams(px(context, FluentTheme.density(32f, 20f)), px(context, FluentTheme.density(32f, 20f))).apply { marginEnd = px(context, FluentTheme.density(10f, 16f)) })
        }

        val copy = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }
        copy.addView(label(context, title, FluentTheme.density(13f, 14f), TEXT, true).apply { tag = TITLE_TAG })
        if (!subtitle.isNullOrEmpty()) {
            copy.addView(label(context, subtitle, FluentTheme.density(11f, 12f), MUTED).apply {
                maxLines = if (FluentTheme.compactGuiEnabled) Int.MAX_VALUE else 2
                tag = SUBTITLE_TAG
                setPadding(0, px(context, 2f), 0, 0)
            })
        }
        row.addView(copy, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        if (!subtitle.isNullOrEmpty()) {
            row.setOnLongClickListener { view ->
                val text = row.findViewWithTag<TextView>(SUBTITLE_TAG)?.text
                if (text.isNullOrEmpty()) return@setOnLongClickListener false
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                showDescription(view, text)
                true
            }
        }

        val endControl = control ?: if (onClick != null) chevron(context) else null
        if (endControl != null) {
            row.addView(endControl, (endControl.layoutParams as? LinearLayout.LayoutParams ?: LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)).apply { marginStart = px(context, FluentTheme.density(8f, 12f)) })
        }

        return row
    }

    fun smallButton(context: Context, text: String, onClick: () -> Unit): TextView {
        return label(context, text, FluentTheme.density(12f, 13f), TEXT).apply {
            gravity = Gravity.CENTER
            val inset = px(context, FluentTheme.density(9f, 12f))
            setPadding(inset, 0, inset, 0)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, px(context, 48f))
            background = pressable(context, rounded(context, SURFACE_2, FluentTheme.CONTROL_RADIUS, BORDER_STRONG))
            setOnClickListener { onClick() }
        }
    }

    fun statusBadge(context: Context, text: String, color: String): TextView {
        return label(context, text, FluentTheme.density(11f, 12f), color, true).apply {
            gravity = Gravity.CENTER_VERTICAL
            compoundDrawablePadding = px(context, 6f)
            setPadding(px(context, FluentTheme.density(6f, 8f)), 0, px(context, FluentTheme.density(8f, 10f)), 0)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, px(context, FluentTheme.density(22f, 24f)))
            setStatusBadge(context, this, text, color)
        }
    }

    fun setStatusBadge(context: Context, badge: TextView, text: String, color: String) {
        val isSuccess = color.equals(FluentTheme.SUCCESS, true)
        val isInfo = color.equals(FluentTheme.ACCENT, true) || color.equals(FluentTheme.INFO, true)
        val textColor = when {
            isSuccess -> FluentTheme.SUCCESS
            isInfo -> FluentTheme.INFO
            else -> color
        }
        val fill = when {
            isSuccess -> FluentTheme.SUCCESS_FILL
            isInfo -> FluentTheme.INFO_FILL
            else -> FluentTheme.SUBTLE_FILL
        }
        val stroke = when {
            isSuccess -> FluentTheme.SUCCESS_STROKE
            isInfo -> FluentTheme.INFO_STROKE
            else -> BORDER_STRONG
        }
        badge.background = rounded(context, fill, FluentTheme.CONTROL_RADIUS, stroke)
        val dot = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(textColor.toColorInt())
            setBounds(0, 0, px(context, 8f), px(context, 8f))
        }
        badge.text = text
        badge.setTextColor(textColor.toColorInt())
        badge.setCompoundDrawablesRelative(dot, null, null, null)
    }

    fun iconButton(context: Context, icon: Int, color: String = TEXT, onClick: () -> Unit): ImageView {
        val pad = px(context, 14f)
        return ImageView(context).apply {
            val size = px(context, 48f)
            layoutParams = LinearLayout.LayoutParams(size, size).apply { marginStart = px(context, 3f) }
            setImageResource(icon)
            imageTintList = ColorStateList.valueOf(color.toColorInt())
            setPadding(pad, pad, pad, pad)
            background = pressable(context, null)
            setOnClickListener { onClick() }
        }
    }

    fun chevron(context: Context): View {
        val pad = px(context, FluentTheme.density(6f, 8f))
        return ImageView(context).apply {
            val size = px(context, FluentTheme.density(28f, 32f))
            layoutParams = LinearLayout.LayoutParams(size, size)
            setImageResource(R.drawable.lucide_chevron_right)
            imageTintList = ColorStateList.valueOf(MUTED.toColorInt())
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(pad, pad, pad, pad)
            if (isRtl(context)) scaleX = -1f
        }
    }

    fun accentButton(context: Context, text: String, icon: Int? = null, onClick: () -> Unit): TextView {
        val foreground = if (FluentTheme.liquidGlassEnabled) FluentTheme.TEXT else FluentTheme.ON_ACCENT
        return label(context, text, FluentTheme.density(13f, 14f), foreground, true).apply {
            gravity = Gravity.CENTER
            minimumHeight = px(context, 48f)
            val inset = px(context, FluentTheme.density(16f, 20f))
            setPadding(inset, 0, inset, 0)
            val colors = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_pressed), intArrayOf()),
                intArrayOf(FluentTheme.ACCENT_PRESSED.toColorInt(), ACCENT.toColorInt())
            )
            val button = if (FluentTheme.liquidGlassEnabled) {
                rounded(context, SURFACE_2, FluentTheme.BUTTON_RADIUS, BORDER_STRONG)
            } else {
                rounded(context, ACCENT, FluentTheme.BUTTON_RADIUS).apply { setColor(colors) }
            }
            background = RippleDrawable(
                ColorStateList.valueOf(ColorUtils.setAlphaComponent(Color.WHITE, 0x30)),
                button,
                rounded(context, "#FFFFFF", FluentTheme.BUTTON_RADIUS)
            )
            if (icon != null) {
                compoundDrawablePadding = px(context, 8f)
                val drawable = ContextCompat.getDrawable(context, icon)?.mutate()
                drawable?.setBounds(0, 0, px(context, 16f), px(context, 16f))
                drawable?.setTint(foreground.toColorInt())
                setCompoundDrawablesRelative(drawable, null, null, null)
            }
            setOnClickListener { onClick() }
        }
    }

    fun searchField(context: Context, hint: String, initial: String = "", onChange: ((String) -> Unit)? = null): LinearLayout {
        val field = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(context, SURFACE_2, FluentTheme.CONTROL_RADIUS, BORDER_STRONG)
            setPadding(px(context, FluentTheme.density(10f, 12f)), 0, px(context, 6f), 0)
            val gap = px(context, FluentTheme.density(1f, 3f))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(context, 48f)).apply { setMargins(0, gap, 0, gap) }
        }

        val input = EditText(context).apply {
            this.hint = hint
            setText(initial)
            textSize = FluentTheme.density(13f, 14f)
            setTextColor(TEXT.toColorInt())
            setHintTextColor(SUBTLE.toColorInt())
            background = null
            isSingleLine = true
            setPadding(px(context, 10f), 0, 0, 0)
            if (onChange != null) {
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                    override fun afterTextChanged(s: Editable?) { onChange(s?.toString().orEmpty()) }
                })
            }
            setOnFocusChangeListener { _, focused ->
                field.background = rounded(context, if (focused) SURFACE else SURFACE_2, FluentTheme.CONTROL_RADIUS, if (focused) ACCENT else BORDER_STRONG)
            }
        }

        field.addView(ImageView(context).apply {
            setImageResource(R.drawable.lucide_search)
            imageTintList = ColorStateList.valueOf(MUTED.toColorInt())
        }, LinearLayout.LayoutParams(px(context, 16f), px(context, 16f)))
        field.addView(input, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        field.addView(iconButton(context, R.drawable.lucide_x, MUTED) { input.text?.clear() })
        return field
    }

    /** Filter existing section rows without changing their original expanded or dependent state. */
    fun addSectionSearch(parent: LinearLayout, hint: String, onQuery: ((String) -> Unit)? = null) {
        val groups = (0 until parent.childCount).mapNotNull { parent.getChildAt(it) as? LinearLayout }
            .filter { it.tag == GROUP_TAG }
        val visibility = java.util.IdentityHashMap<View, Int>()
        fun textOf(view: View): String = when (view) {
            is TextView -> view.text.toString()
            is ViewGroup -> (0 until view.childCount).joinToString(" ") { textOf(view.getChildAt(it)) }
            else -> ""
        }
        val search = searchField(parent.context, hint) { value ->
            val query = value.trim()
            onQuery?.invoke(query)
            if (query.isEmpty()) {
                visibility.forEach { (view, state) -> view.visibility = state }
                visibility.clear()
            } else groups.forEach { group ->
                if (!visibility.containsKey(group)) visibility[group] = group.visibility
                group.visibility = View.VISIBLE
                var seen = false
                var divider: View? = null
                for (i in 0 until group.childCount) {
                    val child = group.getChildAt(i)
                    if (!visibility.containsKey(child)) visibility[child] = child.visibility
                    when (child.tag) {
                        DIVIDER_TAG -> { divider = child; child.visibility = View.GONE }
                        PANEL_TAG -> child.visibility = View.GONE
                        else -> {
                            val match = visibility[child] == View.VISIBLE && textOf(child).contains(query, true)
                            child.visibility = if (match) View.VISIBLE else View.GONE
                            divider?.visibility = if (match && seen) View.VISIBLE else View.GONE
                            divider = null
                            if (match) seen = true
                        }
                    }
                }
            }
        }
        val index = if (parent.childCount > 0 && parent.getChildAt(0).id == R.id.linear_desc) 1 else 0
        parent.addView(search, index)
    }

    fun showDescription(anchor: View, text: CharSequence) {
        val ctx = anchor.context
        val content = label(ctx, text.toString(), 13f, TEXT).apply {
            maxLines = Int.MAX_VALUE
            ellipsize = null
            maxWidth = (ctx.resources.displayMetrics.widthPixels - px(ctx, 40f)).coerceAtMost(px(ctx, FluentTheme.density(320f, 360f)))
            setLineSpacing(px(ctx, FluentTheme.density(1f, 2f)).toFloat(), 1f)
            val inset = px(ctx, FluentTheme.density(10f, 12f))
            setPadding(inset, px(ctx, FluentTheme.density(6f, 8f)), inset, px(ctx, FluentTheme.density(8f, 10f)))
            background = rounded(ctx, SURFACE_2, FluentTheme.OVERLAY_RADIUS, BORDER_STRONG)
        }
        val popup = PopupWindow(content, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, false).apply {
            isOutsideTouchable = true
            elevation = px(ctx, 8f).toFloat()
            animationStyle = android.R.style.Animation_Toast
        }
        content.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val offset = if (isRtl(ctx)) -px(ctx, 16f) else px(ctx, 16f)
        popup.showAsDropDown(anchor, offset, -anchor.height - content.measuredHeight - px(ctx, 4f))
        content.setOnClickListener { popup.dismiss() }
        anchor.postDelayed({ if (popup.isShowing) popup.dismiss() }, 3500L)
    }

    fun hero(context: Context, title: String, badges: List<View>, onClick: () -> Unit): LinearLayout {
        if (FluentTheme.compactGuiEnabled) {
            return LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                val inset = px(context, 14f)
                setPadding(inset, inset, inset, inset)
                background = rounded(context, SURFACE, FluentTheme.HERO_RADIUS, BORDER)
                addView(label(context, title, 18f, TEXT, true))
                val badgeRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    badges.forEach { badge ->
                        addView(badge, (badge.layoutParams as? LinearLayout.LayoutParams
                            ?: LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, px(context, 24f))).apply {
                            marginEnd = px(context, 6f)
                        })
                    }
                }
                addView(HorizontalScrollView(context).apply {
                    isHorizontalScrollBarEnabled = false
                    addView(badgeRow)
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = px(context, 8f)
                })
                addView(launchProfileButton(context), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(context, 44f)).apply {
                    topMargin = px(context, 8f)
                })
                addView(launchButtons(context, title, onClick),
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        topMargin = px(context, 12f)
                    })
            }
        }
        val hero = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val inset = px(context, FluentTheme.density(12f, 16f))
            setPadding(inset, inset, inset, inset)
            background = if (App.config.data.backgroundImageUri.isEmpty()) {
                GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(FluentTheme.ACCENT_FILL.toColorInt(), SURFACE.toColorInt())
                ).apply {
                    cornerRadius = px(context, FluentTheme.HERO_RADIUS).toFloat()
                    setStroke(px(context, 1f).coerceAtLeast(1), BORDER.toColorInt())
                }
            } else {
                rounded(context, SURFACE, FluentTheme.HERO_RADIUS, BORDER)
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = px(context, FluentTheme.density(2f, 3f)) }
        }

        val top = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        top.addView(ImageView(context).apply {
            setImageResource(R.drawable.lucide_rocket)
            imageTintList = ColorStateList.valueOf(ACCENT.toColorInt())
        }, LinearLayout.LayoutParams(px(context, FluentTheme.density(24f, 28f)), px(context, FluentTheme.density(24f, 28f))).apply { marginEnd = px(context, FluentTheme.density(9f, 12f)) })

        val copy = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        copy.addView(label(context, title, FluentTheme.density(17f, 20f), TEXT, true))

        val metaRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, px(context, FluentTheme.density(4f, 6f)), 0, 0)
        }
        badges.forEach { badge ->
            metaRow.addView(badge, (badge.layoutParams as? LinearLayout.LayoutParams ?: LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, px(context, 24f))).apply { marginEnd = px(context, 6f) })
        }
        copy.addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(metaRow)
        })
        top.addView(copy, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        hero.addView(top)

        hero.addView(launchProfileButton(context), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(context, 44f)).apply {
            topMargin = px(context, 8f)
        })
        hero.addView(launchButtons(context, title, onClick), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = px(context, FluentTheme.density(10f, 14f)) })
        return hero
    }

    private fun launchProfileButton(context: Context): TextView {
        val selected = PerformanceLaunchProfiles.mode(App.config.data.performanceMode)
        val button = smallButton(context, "Launch profile · ${selected.name}") { }
        button.setOnClickListener { showLaunchProfiles(context, button) }
        return button.apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
    }

    private fun launchButtons(context: Context, title: String, onClick: () -> Unit): View {
        val mainButton = accentButton(context, title, R.drawable.lucide_play, onClick).apply { maxLines = 2 }
        if (!App.config.data.compactPlusEnabled) {
            return mainButton.apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            }
        }
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(mainButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(smallButton(context, "Private server") { PrivateServerUi.showJoinPrompt(context) }.apply {
                maxLines = 2
                minimumHeight = px(context, 48f)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = px(context, 8f) })
        }
    }

    private fun showLaunchProfiles(context: Context, profileButton: TextView) {
        val activity = FluentDialog.activity(context) ?: return
        val activeId = PerformanceLaunchProfiles.mode(App.config.data.performanceMode).id
        val items = PerformanceLaunchProfiles.modes.map { mode ->
            FluentDialog.Item(
                title = mode.name,
                subtitle = mode.description,
                icon = R.drawable.lucide_gauge,
                selected = mode.id == activeId,
                onClick = {
                    PerformanceLaunchProfiles.apply(mode.id, App.config.data)
                    ProfileStore.syncActiveLaunchSettings()
                    profileButton.text = "Launch profile · ${mode.name}"
                }
            )
        }
        FluentDialog.showList(
            activity,
            "Launch performance",
            items,
            "Done",
            icon = R.drawable.lucide_gauge,
            subtitle = "FastFlags apply when Roblox next launches. Root or Shizuku access is required."
        )
    }

    class SwitchHolder(val view: View, private val render: (Boolean, Boolean) -> Unit, private val onChange: (Boolean) -> Unit) {
        var isChecked: Boolean = false
            private set

        var isEnabled: Boolean = true
            private set

        private val listeners = mutableListOf<(Boolean) -> Unit>()

        fun setChecked(value: Boolean, notify: Boolean = true) {
            if (isChecked == value && notify) return
            isChecked = value
            render(isChecked, isEnabled)
            if (notify) {
                onChange(value)
                listeners.toList().forEach { it(value) }
            }
        }

        fun setEnabled(value: Boolean) {
            isEnabled = value
            view.isEnabled = value
            render(isChecked, isEnabled)
        }

        fun addListener(listener: (Boolean) -> Unit) {
            listeners += listener
        }
    }

    fun switch(context: Context, initial: Boolean, onChange: (Boolean) -> Unit): SwitchHolder {
        val track = FrameLayout(context).apply {
            layoutParams = FrameLayout.LayoutParams(px(context, 40f), px(context, 20f), Gravity.CENTER)
            isClickable = false
        }
        val thumb = View(context).apply {
            layoutParams = FrameLayout.LayoutParams(px(context, 12f), px(context, 12f), Gravity.CENTER_VERTICAL).apply { leftMargin = px(context, 4f) }
        }
        track.addView(thumb)

        // The visual switch stays 40x20dp; the clickable surface is the full
        // 48x48dp accessibility minimum.
        val touchTarget = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(px(context, 48f), px(context, 48f))
            tag = SWITCH_TAG
            isClickable = true
            isFocusable = true
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            addView(track)
        }

        fun render(checked: Boolean, enabled: Boolean) {
            track.background = if (checked) {
                rounded(context, ACCENT, 999f)
            } else {
                rounded(context, FluentTheme.SWITCH_TRACK_OFF, 999f, if (FluentTheme.isDark) FluentTheme.BORDER_STRONG else MUTED)
            }
            thumb.background = rounded(context, if (checked) FluentTheme.ON_ACCENT else FluentTheme.SWITCH_THUMB_OFF, 999f)
            thumb.animate().translationX(if (checked) px(context, 20f).toFloat() else 0f).setDuration(120L).start()
            track.alpha = if (enabled) 1f else 0.4f
        }

        val holder = SwitchHolder(touchTarget, ::render, onChange)
        holder.setChecked(initial, notify = false)
        touchTarget.accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = "android.widget.Switch"
                info.isCheckable = true
                info.isChecked = holder.isChecked
                info.isClickable = holder.isEnabled && host.isEnabled
            }
        }
        touchTarget.setOnClickListener { if (holder.isEnabled) holder.setChecked(!holder.isChecked) }
        return holder
    }

    open class PillHolder(val view: View) {
        open fun setEnabled(value: Boolean) {
            view.isEnabled = value
            view.alpha = if (value) 1f else 0.4f
        }
    }

    fun pill(context: Context, options: JSONArray, method: MethodPair<*, String>, title: String): PillHolder {
        val labels = ArrayList<String>()
        val values = ArrayList<String>()
        for (i in 0 until options.length()) {
            val item = options.optJSONObject(i) ?: continue
            labels.add(item.optString("label", ""))
            values.add(item.optString("value", ""))
        }

        val currentValue = try { method.get() } catch (_: Exception) { "" }
        var selected = values.indexOf(currentValue).coerceAtLeast(0)

        val pill = label(context, labels.getOrElse(selected) { "" }, FluentTheme.density(12f, 13f), TEXT).apply {
            tag = WIDE_CONTROL_TAG
            maxWidth = px(context, FluentTheme.density(130f, 150f))
            minWidth = px(context, FluentTheme.density(82f, 96f))
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            compoundDrawablePadding = px(context, FluentTheme.density(6f, 8f))
            val down = ContextCompat.getDrawable(context, R.drawable.lucide_chevron_down)?.mutate()
            down?.setBounds(0, 0, px(context, 14f), px(context, 14f))
            down?.setTint(MUTED.toColorInt())
            setCompoundDrawablesRelative(null, null, down, null)
            setPadding(px(context, FluentTheme.density(8f, 11f)), 0, px(context, FluentTheme.density(8f, 10f)), 0)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, px(context, 48f))
            background = pressable(context, rounded(context, SURFACE_2, FluentTheme.CONTROL_RADIUS, BORDER_STRONG))
        }

        val holder = PillHolder(pill)
        pill.setOnClickListener {
            if (!holder.view.isEnabled) return@setOnClickListener
            val activity = FluentDialog.activity(context) ?: return@setOnClickListener

            FluentDialog.showList(
                activity = activity,
                title = title,
                items = labels.mapIndexed { index, label ->
                    FluentDialog.Item(
                        title = label,
                        selected = index == selected,
                        onClick = {
                            selected = index
                            pill.text = label
                            pill.tooltipText = label
                            values.getOrNull(index)?.let { value ->
                                try { method.set(value) } catch (_: Exception) {}
                            }
                        }
                    )
                },
                closeText = context.getString(R.string.common_close)
            )
        }
        return holder
    }
}

class LauncherToggleRegistry {

    private val switches = mutableMapOf<String, LauncherSampleUi.SwitchHolder>()
    private val parentOf = mutableMapOf<String, String>()
    private val childSwitches = mutableMapOf<String, MutableList<LauncherSampleUi.SwitchHolder>>()
    private val childPills = mutableMapOf<String, MutableList<LauncherSampleUi.PillHolder>>()
    private val listeners = mutableMapOf<String, MutableList<(Boolean) -> Unit>>()

    fun addSwitch(id: String, holder: LauncherSampleUi.SwitchHolder, parentId: String? = null, parentEnabled: Boolean? = null) {
        switches[id] = holder
        if (parentId != null) {
            parentOf[id] = parentId
            childSwitches.getOrPut(parentId) { mutableListOf() }.add(holder)
            holder.setEnabled(parentEnabled ?: switches[parentId]?.isChecked ?: false)
        } else {
            holder.setEnabled(true)
        }
    }

    fun addPill(holder: LauncherSampleUi.PillHolder, parentId: String? = null) {
        if (parentId != null) {
            childPills.getOrPut(parentId) { mutableListOf() }.add(holder)
            holder.setEnabled(switches[parentId]?.isChecked ?: false)
        }
    }

    fun addListener(id: String, listener: (Boolean) -> Unit) {
        listeners.getOrPut(id) { mutableListOf() }.add(listener)
    }

    fun get(id: String): LauncherSampleUi.SwitchHolder? = switches[id]

    fun notify(id: String, value: Boolean) {
        listeners[id]?.toList()?.forEach { it(value) }
        propagate(id)
    }

    fun propagate(id: String?) {
        if (id == null) return
        val enabled = switches[id]?.isChecked ?: return
        childSwitches[id]?.forEach { it.setEnabled(enabled) }
        childPills[id]?.forEach { it.setEnabled(enabled) }
        parentOf.filter { it.value == id }.keys.forEach { propagate(it) }
    }
}
