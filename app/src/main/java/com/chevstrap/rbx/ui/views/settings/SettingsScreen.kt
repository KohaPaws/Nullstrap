package com.chevstrap.rbx.ui.views.settings

import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory
import androidx.core.graphics.drawable.toDrawable
import androidx.core.graphics.toColorInt
import androidx.core.view.WindowCompat
import com.chevstrap.rbx.App
import com.chevstrap.rbx.R
import com.chevstrap.rbx.SettingsActivity
import com.chevstrap.rbx.ui.components.FluentTheme
import com.chevstrap.rbx.ui.components.GlassStyle
import com.chevstrap.rbx.ui.components.GlassStyleVariant
import com.chevstrap.rbx.ui.viewModels.settings.SettingsScreenViewModel
import com.chevstrap.rbx.utility.DiscordAccount

class SettingsScreen(
    private val activity: SettingsActivity,
    private val viewModel: SettingsScreenViewModel
) {

    private val accountListener: () -> Unit = { refreshAvatar() }
    private val dividers = mutableListOf<View>()
    private val navItems = linkedMapOf<String, NavItem>()

    private var linear20: LinearLayout? = null
    private var textview5: TextView? = null
    private var textview1: TextView? = null
    private var buttonSave: LinearLayout? = null
    private var buttonSaveAndLaunch: LinearLayout? = null
    private var buttonClose: LinearLayout? = null
    private var linearBackground: LinearLayout? = null
    private var linear27: LinearLayout? = null
    private var lineardark: LinearLayout? = null
    private var linear024: LinearLayout? = null
    private var bottomNav: LinearLayout? = null
    private var avatarView: ImageView? = null
    private var isLandscapeNav = false
    // Keep the source separate from the frosted copy.  Blurring the background
    // bitmap (rather than the settings view) keeps text and controls sharp on
    // every supported Android version.
    private var customBackgroundPath: String? = null
    private var customBackgroundSignature: Long = Long.MIN_VALUE
    private var customBackground: Bitmap? = null
    private var blurredBackground: Bitmap? = null

    data class NavItem(
        val page: String,
        val container: LinearLayout,
        val iconView: ImageView,
        val labelView: TextView
    )

    fun initialize() {
        lineardark = activity.findViewById(R.id.linear_dark)
        linearBackground = activity.findViewById(R.id.linear_background)
        textview1 = activity.findViewById(R.id.textview1)
        linear024 = activity.findViewById(R.id.linear024)
        linear27 = activity.findViewById(R.id.linear27)
        linear20 = activity.findViewById(R.id.linear20)
        textview5 = activity.findViewById(R.id.textview5)
        buttonSave = activity.findViewById(R.id.button_save)
        buttonSaveAndLaunch = activity.findViewById(R.id.button_saveandlaunch)
        buttonClose = activity.findViewById(R.id.button_close)
        bottomNav = activity.findViewById(R.id.bottom_nav)
        avatarView = activity.findViewById(R.id.imageview_avatar)
        activity.findViewById<View?>(R.id.account_pill)?.setOnClickListener { activity.openDiscordAccount() }
        DiscordAccount.addListener(accountListener)

        createMenu()
        applyNavOrientation(activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)
        applyCompactChrome()
        styleBottomButtons()
        refreshAvatar()

        val imagePath = App.config.data.backgroundImageUri
        if (imagePath.isNotEmpty()) {
            displayCustomBackgroundImage(imagePath)
        }
    }

    private fun createMenu() {
        navItems.clear()
        addNavItem(SettingsScreenViewModel.PAGE_LAUNCHER, R.id.nav_launcher, R.id.nav_launcher_icon, R.id.nav_launcher_label)
        val integrations = activity.findViewById<LinearLayout?>(R.id.nav_autoexec)
        if (integrations != null) {
            integrations.visibility = if (FluentTheme.compactGuiEnabled) View.VISIBLE else View.GONE
            (integrations.parent as? LinearLayout)?.let { parent ->
                parent.removeView(integrations)
                parent.addView(integrations, 1)
            }
            activity.findViewById<ImageView>(R.id.nav_autoexec_icon)?.setImageResource(R.drawable.lucide_layers)
            activity.findViewById<TextView>(R.id.nav_autoexec_label)?.setText(R.string.menu_integrations_title)
            if (FluentTheme.compactGuiEnabled) addNavItem(SettingsScreenViewModel.PAGE_INTEGRATIONS, R.id.nav_autoexec, R.id.nav_autoexec_icon, R.id.nav_autoexec_label)
        }
        addNavItem(SettingsScreenViewModel.PAGE_FFLAGS, R.id.nav_fflags, R.id.nav_fflags_icon, R.id.nav_fflags_label)
        addNavItem(SettingsScreenViewModel.PAGE_SETTINGS, R.id.nav_settings, R.id.nav_settings_icon, R.id.nav_settings_label)
    }

    private fun addNavItem(page: String, containerId: Int, iconId: Int, labelId: Int) {
        val container = activity.findViewById<LinearLayout?>(containerId) ?: return
        val iconView = activity.findViewById<ImageView?>(iconId) ?: return
        val labelView = activity.findViewById<TextView?>(labelId) ?: return

        navItems[page] = NavItem(page, container, iconView, labelView)
        container.setOnClickListener {
            activity.movePage(page)
        }
    }

    fun applyNavOrientation(isLandscape: Boolean) {
        val body = activity.findViewById<LinearLayout?>(R.id.nav_body) ?: return
        val content = activity.findViewById<LinearLayout?>(R.id.linear1) ?: return
        val divider = linear024 ?: return
        val nav = bottomNav ?: return
        val dp = { value: Float -> GlassStyle.pxFromDp(body, value) }
        val compact = FluentTheme.compactGuiEnabled

        isLandscapeNav = isLandscape
        body.removeAllViews()

        if (isLandscape) {
            body.orientation = LinearLayout.HORIZONTAL
            nav.orientation = LinearLayout.VERTICAL
            nav.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            nav.setPadding(dp(if (compact) 4f else 4f), dp(if (compact) 6f else 3f), dp(if (compact) 4f else 4f), dp(if (compact) 6f else 8f))

            body.addView(nav, LinearLayout.LayoutParams(dp(if (compact) 72f else 80f), LinearLayout.LayoutParams.MATCH_PARENT))
            body.addView(divider, LinearLayout.LayoutParams(0, 0))
            body.addView(content, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                if (compact) setMargins(dp(4f), dp(4f), dp(4f), dp(4f))
            })

            navItems.values.forEach { item ->
                item.container.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(0, dp(if (compact) 1f else 2f), 0, dp(if (compact) 1f else 2f))
                }
            }
        } else {
            body.orientation = LinearLayout.VERTICAL
            nav.orientation = LinearLayout.HORIZONTAL
            nav.gravity = Gravity.CENTER_VERTICAL
            nav.setPadding(dp(if (compact) 8f else 6f), dp(if (compact) 6f else 4f), dp(if (compact) 8f else 6f), dp(if (compact) 6f else 6f))

            body.addView(content, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                if (compact) setMargins(dp(4f), dp(4f), dp(4f), 0)
            })
            body.addView(divider, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(if (compact) 0f else 1f)))
            body.addView(nav, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

            navItems.values.forEach { item ->
                item.container.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(dp(if (compact) 2f else 2f), 0, dp(if (compact) 2f else 2f), 0)
                }
            }
        }

        styleContentLayer()
        updateAllButtons()
    }

    private fun styleContentLayer() {
        val content = activity.findViewById<LinearLayout?>(R.id.linear1) ?: return
        val radius = GlassStyle.pxFromDp(content, FluentTheme.OVERLAY_RADIUS).toFloat()
        val stroke = GlassStyle.pxFromDp(content, 1f).coerceAtLeast(1)
        val hasBackground = hasCustomBackground() || FluentTheme.isBlossom
        val compact = FluentTheme.compactGuiEnabled
        content.background = GradientDrawable().apply {
            if (compact) {
                setColor(if (hasBackground) ColorUtils.setAlphaComponent(FluentTheme.LAYER.toColorInt(), 0xD8) else FluentTheme.LAYER.toColorInt())
                setStroke(stroke, FluentTheme.LAYER_STROKE.toColorInt())
                cornerRadius = radius
            } else {
                if (hasBackground) {
                    setColor(Color.TRANSPARENT)
                } else {
                    setColor(FluentTheme.LAYER.toColorInt())
                    setStroke(stroke, FluentTheme.LAYER_STROKE.toColorInt())
                }
                cornerRadii = if (isLandscapeNav) floatArrayOf(radius, radius, 0f, 0f, 0f, 0f, 0f, 0f) else floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
            }
        }
        content.clipToOutline = true
    }

    private fun hasCustomBackground(): Boolean =
        App.config.data.backgroundImageUri.isNotEmpty()

    fun updateAllButtons() {
        val currentPage = navPageFor(viewModel.currentPage)
        navItems.values.forEach { item ->
            updateNavItem(item, item.page == currentPage)
        }
    }

    private fun navPageFor(page: String?): String? {
        return when (page) {
            SettingsScreenViewModel.PAGE_ABOUT,
            SettingsScreenViewModel.PAGE_LOGS,
            SettingsScreenViewModel.PAGE_LOG_VIEWER -> SettingsScreenViewModel.PAGE_SETTINGS
            SettingsScreenViewModel.PAGE_INTEGRATIONS -> if (FluentTheme.compactGuiEnabled) page else SettingsScreenViewModel.PAGE_SETTINGS
            else -> page
        }
    }

    fun refreshCurrentButton() {
        updateAllButtons()
        refreshAvatar()
    }

    fun setCurrentMenuButton(page: String) {
        viewModel.moveToPage(page)
    }

    private fun updateNavItem(item: NavItem, selected: Boolean) {
        val view = item.container
        val dp = { value: Float -> GlassStyle.pxFromDp(view, value) }
        val compact = FluentTheme.compactGuiEnabled
        if (compact) {
            view.isSelected = selected
            view.contentDescription = item.labelView.text.toString() + if (selected) ", selected" else ""
            item.iconView.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            item.labelView.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        } else {
            view.isSelected = false
            view.contentDescription = null
            item.iconView.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
            item.labelView.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        }
        val radiusDp = if (compact) 10f else FluentTheme.CONTROL_RADIUS
        val fill = GradientDrawable().apply {
            cornerRadius = dp(radiusDp).toFloat()
            setColor(
                when {
                    selected && compact && FluentTheme.liquidGlassEnabled -> FluentTheme.SURFACE_2.toColorInt()
                    selected && compact -> ColorUtils.setAlphaComponent(FluentTheme.ACCENT.toColorInt(), 0x1F)
                    selected -> FluentTheme.ACCENT_FILL.toColorInt()
                    else -> Color.TRANSPARENT
                }
            )
            if (selected && compact) {
                setStroke(dp(1f).coerceAtLeast(1), if (FluentTheme.liquidGlassEnabled) FluentTheme.BORDER.toColorInt() else ColorUtils.setAlphaComponent(FluentTheme.ACCENT.toColorInt(), 0x33))
            }
        }
        val indicator = GradientDrawable().apply {
            cornerRadius = dp(2f).toFloat()
            setColor(if (selected && !compact) FluentTheme.ACCENT.toColorInt() else Color.TRANSPARENT)
        }
        val layers = LayerDrawable(arrayOf(fill, indicator))
        if (isLandscapeNav) {
            layers.setLayerGravity(1, Gravity.START or Gravity.CENTER_VERTICAL)
            layers.setLayerSize(1, dp(3f), dp(16f))
        } else {
            layers.setLayerGravity(1, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
            layers.setLayerSize(1, dp(16f), dp(3f))
            layers.setLayerInsetBottom(1, dp(2f))
        }
        val pressColor = ColorUtils.setAlphaComponent(FluentTheme.TEXT.toColorInt(), 0x14)
        view.background = RippleDrawable(ColorStateList.valueOf(pressColor), layers, GradientDrawable().apply {
            cornerRadius = dp(radiusDp).toFloat()
            setColor(Color.WHITE)
        })
        view.setPadding(dp(6f), dp(if (compact) 5f else 6f), dp(6f), dp(if (compact) 5f else 6f))
        view.minimumHeight = dp(if (compact) 52f else if (isLandscapeNav) 60f else 54f)
        item.iconView.setColorFilter((if (selected) FluentTheme.ACCENT else FluentTheme.SUBTLE).toColorInt())
        item.iconView.alpha = 1f
        item.labelView.setTextColor((if (selected) FluentTheme.ACCENT else if (compact) FluentTheme.MUTED else FluentTheme.SUBTLE).toColorInt())
        item.labelView.typeface = Typeface.create(if (selected) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)
        item.iconView.layoutParams = item.iconView.layoutParams.apply {
            val iconSize = dp(if (compact) 20f else 22f)
            width = iconSize
            height = iconSize
        }
        item.labelView.setPadding(
            item.labelView.paddingLeft,
            dp(if (compact) 3f else 5f),
            item.labelView.paddingRight,
            item.labelView.paddingBottom
        )
        item.labelView.textSize = 11f
    }

    private fun applyCompactChrome() {
        val compact = FluentTheme.compactGuiEnabled
        val density = activity.resources.displayMetrics.density
        fun dp(value: Float) = (value * density + 0.5f).toInt()
        val title = FluentTheme.TEXT.toColorInt()

        activity.findViewById<ImageView?>(R.id.imageview_search)?.let { search ->
            search.layoutParams = search.layoutParams.apply {
                width = dp(if (compact) 48f else 36f)
                height = dp(if (compact) 48f else 36f)
            }
            val padding = dp(if (compact) 15f else 9f)
            search.setPadding(padding, padding, padding, padding)
            search.contentDescription = if (compact) activity.getString(R.string.compact_search_hint) else activity.getString(R.string.menu_settings_title)
        }

        activity.findViewById<LinearLayout?>(R.id.top_bar)?.let { bar ->
            bar.minimumHeight = dp(if (compact) 56f else 52f)
            bar.setPadding(
                dp(if (compact) 14f else 8f),
                dp(if (compact) 8f else 6f),
                dp(if (compact) 12f else 10f),
                dp(if (compact) 8f else 6f)
            )
        }
        activity.findViewById<View?>(R.id.top_bar_divider)?.let { divider ->
            divider.visibility = if (compact) View.VISIBLE else View.GONE
            if (compact) divider.setBackgroundColor(FluentTheme.BORDER.toColorInt())
        }
        activity.findViewById<LinearLayout?>(R.id.account_pill)?.let { pill ->
            pill.layoutParams = pill.layoutParams.apply { height = dp(if (compact) 48f else 36f) }
        }
        activity.findViewById<ImageView?>(R.id.imageview_avatar)?.let { avatar ->
            avatar.layoutParams = avatar.layoutParams.apply {
                width = dp(if (compact) 26f else 28f)
                height = dp(if (compact) 26f else 28f)
            }
        }
        activity.findViewById<TextView?>(R.id.textview_account_name)?.let { name ->
            name.textSize = if (compact) 12f else 13f
            name.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        activity.findViewById<TextView?>(R.id.textview5)?.let { titleView ->
            titleView.textSize = if (compact) 16f else 15f
            titleView.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            (titleView.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                lp.marginStart = dp(if (compact) 10f else 12f)
                titleView.layoutParams = lp
            }
        }
        activity.findViewById<ImageView?>(R.id.imageview_brand)?.let { brand ->
            brand.layoutParams = brand.layoutParams.apply {
                val size = dp(if (compact) 28f else 18f)
                width = size
                height = size
            }
            if (compact) {
                brand.setPadding(dp(5f), dp(5f), dp(5f), dp(5f))
                brand.scaleType = ImageView.ScaleType.FIT_CENTER
                brand.background = GradientDrawable().apply {
                    cornerRadius = dp(8f).toFloat()
                    setColor(FluentTheme.ACCENT_FILL.toColorInt())
                    setStroke(dp(1f).coerceAtLeast(1), if (FluentTheme.liquidGlassEnabled) FluentTheme.BORDER.toColorInt() else ColorUtils.setAlphaComponent(FluentTheme.ACCENT.toColorInt(), 0x44))
                }
                brand.setColorFilter(FluentTheme.ACCENT.toColorInt())
            } else {
                brand.setPadding(0, 0, 0, 0)
                brand.background = null
                brand.setColorFilter(title)
            }
        }
        styleSaveBar(compact, ::dp)
    }

    private fun styleSaveBar(compact: Boolean, dp: (Float) -> Int) {
        val bar = activity.findViewById<LinearLayout?>(R.id.linear24) ?: return
        val buttons = listOf(
            activity.findViewById<LinearLayout?>(R.id.button_saveandlaunch),
            activity.findViewById<LinearLayout?>(R.id.button_save),
            activity.findViewById<LinearLayout?>(R.id.button_close)
        ).filterNotNull()
        val legacyMargin = activity.resources.getDimensionPixelSize(R.dimen.settings_button_margin)

        bar.gravity = if (compact) Gravity.CENTER_VERTICAL else Gravity.END
        bar.setPadding(
            dp(if (compact) 12f else 8f),
            dp(if (compact) 7f else 8f),
            dp(if (compact) 12f else 8f),
            dp(if (compact) 7f else 8f)
        )

        buttons.forEach { button ->
            button.layoutParams = (button.layoutParams as? LinearLayout.LayoutParams
                ?: LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)).apply {
                if (compact) {
                    width = 0
                    weight = 1f
                    height = dp(48f)
                    setMargins(dp(3f), 0, dp(3f), 0)
                } else {
                    width = LinearLayout.LayoutParams.WRAP_CONTENT
                    weight = 0f
                    height = LinearLayout.LayoutParams.WRAP_CONTENT
                    setMargins(legacyMargin, 0, legacyMargin, 0)
                }
            }
            button.gravity = Gravity.CENTER
            button.minimumHeight = if (compact) dp(48f) else 0
            button.setPadding(
                dp(if (compact) 6f else 8f),
                dp(if (compact) 0f else 8f),
                dp(if (compact) 6f else 8f),
                dp(if (compact) 0f else 8f)
            )
            for (index in 0 until button.childCount) {
                val label = button.getChildAt(index) as? TextView ?: continue
                label.textSize = 12f
                label.setTextColor(when {
                    FluentTheme.liquidGlassEnabled -> FluentTheme.TEXT.toColorInt()
                    FluentTheme.isBlossom && button == buttonClose -> FluentTheme.TEXT.toColorInt()
                    FluentTheme.isBlossom -> FluentTheme.ON_ACCENT.toColorInt()
                    button == buttonClose -> Color.WHITE
                    else -> Color.BLACK
                })
                label.typeface = if (compact) Typeface.create("sans-serif-medium", Typeface.NORMAL) else Typeface.DEFAULT
                val hMargin = dp(if (compact) 4f else 10f)
                (label.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                    lp.setMargins(hMargin, lp.topMargin, hMargin, lp.bottomMargin)
                    label.layoutParams = lp
                }
            }
        }
    }

    fun setPageTitle(title: String) {
        textview5?.text = title
        textview1?.text = activity.getString(R.string.menu_title)
        activity.findViewById<ImageView?>(R.id.imageview_brand)?.setImageResource(pageIcon(viewModel.currentPage))
    }

    private fun pageIcon(page: String?): Int {
        return when (page) {
            SettingsScreenViewModel.PAGE_LAUNCHER -> R.drawable.lucide_house
            SettingsScreenViewModel.PAGE_FFLAGS -> R.drawable.lucide_flag
            SettingsScreenViewModel.PAGE_ABOUT -> R.drawable.lucide_info
            SettingsScreenViewModel.PAGE_LOGS, SettingsScreenViewModel.PAGE_LOG_VIEWER -> R.drawable.lucide_file_text
            SettingsScreenViewModel.PAGE_INTEGRATIONS -> R.drawable.lucide_layers
            SettingsScreenViewModel.PAGE_GAMES_HISTORY -> R.drawable.lucide_clock
            SettingsScreenViewModel.PAGE_LOGGED, SettingsScreenViewModel.PAGE_LOGIN_WEB -> R.drawable.lucide_user
            else -> R.drawable.lucide_settings
        }
    }

    fun getContentContainer(): LinearLayout? {
        return linear20
    }

    fun animatePage(view: View?) {
        if (view == null) return
        val compact = FluentTheme.compactGuiEnabled
        view.animate().cancel()
        view.translationX = if (compact) GlassStyle.pxFromDp(view, 8f).toFloat() else 0f
        view.translationY = if (compact) 0f else 40f
        view.alpha = if (compact) 0f else 0.96f
        val animation = view.animate()
            .translationX(0f)
            .translationY(0f)
            .alpha(1f)
            .setDuration(180L)
        if (compact) animation.setInterpolator(android.view.animation.DecelerateInterpolator())
        animation.start()
    }

    fun fadeIn(view: View?) {
        if (view == null) return
        view.alpha = 0f
        view.visibility = View.VISIBLE
        view.animate()
            .alpha(1f)
            .setDuration(180L)
            .start()
    }

    fun refreshLinear27(refreshPage: () -> Unit) {
        updateAllButtons()
        refreshPage()
    }

    fun updateSmallMode(@Suppress("UNUSED_PARAMETER") isSmallMode: Boolean) {
        applyNavOrientation(activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)
        updateAllButtons()
    }

    fun updateTheme(changedVal: String, refreshPage: () -> Unit) {
        createMenu()
        val bg = FluentTheme.BG.toColorInt()
        val divider = FluentTheme.LAYER_STROKE.toColorInt()
        val title = FluentTheme.TEXT.toColorInt()
        val chrome = if (hasCustomBackground() || FluentTheme.liquidGlassEnabled || FluentTheme.isBlossom) ColorUtils.setAlphaComponent(bg, 0xD8) else bg

        if (FluentTheme.isBlossom && !hasCustomBackground()) linearBackground?.setBackgroundResource(FluentTheme.blossomBackground)
        else linearBackground?.setBackgroundColor(bg)
        lineardark?.setBackgroundColor(Color.TRANSPARENT)
        activity.findViewById<View?>(R.id.top_bar)?.setBackgroundColor(chrome)
        bottomNav?.setBackgroundColor(chrome)
        activity.findViewById<View?>(R.id.linear24)?.setBackgroundColor(chrome)
        activity.findViewById<View?>(R.id.top_bar_divider)?.let { topDivider ->
            if (FluentTheme.compactGuiEnabled) {
                topDivider.visibility = View.VISIBLE
                topDivider.setBackgroundColor(FluentTheme.BORDER.toColorInt())
            } else {
                topDivider.visibility = View.GONE
            }
        }
        linear024?.setBackgroundColor(
            when {
                hasCustomBackground() -> ColorUtils.setAlphaComponent(divider, 0x88)
                FluentTheme.compactGuiEnabled -> FluentTheme.BORDER.toColorInt()
                else -> divider
            }
        )
        textview5?.setTextColor(title)
        textview1?.setTextColor(FluentTheme.SUBTLE.toColorInt())
        activity.findViewById<ImageView?>(R.id.imageview_search)?.let { search ->
            search.setColorFilter(title)
            search.background = RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(title, 0x14)), null, GradientDrawable().apply {
                cornerRadius = GlassStyle.pxFromDp(search, FluentTheme.CONTROL_RADIUS).toFloat()
                setColor(Color.WHITE)
            })
        }
        activity.findViewById<ImageView?>(R.id.imageview_brand)?.setColorFilter(
            if (FluentTheme.compactGuiEnabled) FluentTheme.ON_ACCENT.toColorInt() else title
        )
        activity.findViewById<TextView?>(R.id.textview_account_name)?.setTextColor(title)
        activity.findViewById<ImageView?>(R.id.imageview_account_chevron)?.setColorFilter(FluentTheme.MUTED.toColorInt())
        activity.findViewById<View?>(R.id.account_pill)?.let { pill ->
            val radius = GlassStyle.pxFromDp(pill, 999f).toFloat()
            val base = GradientDrawable().apply {
                cornerRadius = radius
                setColor(FluentTheme.SURFACE.toColorInt())
                setStroke(GlassStyle.pxFromDp(pill, 1f), FluentTheme.BORDER_STRONG.toColorInt())
            }
            pill.background = RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(title, 0x14)), base, GradientDrawable().apply { cornerRadius = radius; setColor(Color.WHITE) })
        }
        activity.window?.statusBarColor = bg
        activity.window?.navigationBarColor = bg
        activity.window?.decorView?.setBackgroundColor(bg)
        activity.findViewById<View?>(android.R.id.content)?.setBackgroundColor(bg)
        activity.window?.let { window ->
            val light = !FluentTheme.isDark
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = light
                isAppearanceLightNavigationBars = light
            }
        }
        styleContentLayer()

        val imagePath = App.config.data.backgroundImageUri
        if (imagePath.isNotEmpty()) {
            try {
                displayCustomBackgroundImage(imagePath)
            } catch (_: Exception) {
            }
        }

        styleBottomButtons()
        applyCompactChrome()
        applyNavOrientation(activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)
        updateAllButtons()
        refreshAvatar()
        refreshLinear27(refreshPage)
    }

    fun displayCustomBackgroundImage(path: String) {
        val file = java.io.File(path)
        val signature = 31L * (31L * path.hashCode() + file.lastModified()) + file.length()
        if (customBackgroundPath != path || customBackgroundSignature != signature) {
            // Detach the old drawable, but do not recycle its bitmap: a frame
            // already queued by the hardware renderer may still reference it.
            linearBackground?.background = null
            customBackground = BitmapFactory.decodeFile(path)
            customBackgroundPath = path
            customBackgroundSignature = signature
            blurredBackground = null
        }
        val bitmap = if (FluentTheme.liquidGlassEnabled) {
            blurredBackground ?: customBackground?.let(::createFrostedBitmap).also { blurredBackground = it }
        } else customBackground
        if (bitmap == null || bitmap.isRecycled) return
        linearBackground?.background = if (FluentTheme.liquidGlassEnabled) {
            FrostedBitmapDrawable(activity.resources, bitmap, customBackground!!.width, customBackground!!.height)
        } else bitmap.toDrawable(activity.resources).apply { gravity = Gravity.CENTER }
    }

    /**
     * Produces a small, inexpensive backdrop copy.  This is deliberately a
     * bitmap operation: RenderEffect on the root would blur the foreground
     * controls too, and is unavailable on API 26-30.
     */
    private fun createFrostedBitmap(source: Bitmap): Bitmap {
        val maxSide = 480
        val scale = minOf(1f, maxSide.toFloat() / maxOf(source.width, source.height))
        val width = (source.width * scale).toInt().coerceAtLeast(1)
        val height = (source.height * scale).toInt().coerceAtLeast(1)
        val small = if (width == source.width && height == source.height) source.copy(Bitmap.Config.ARGB_8888, false)
        else Bitmap.createScaledBitmap(source, width, height, true)
        val pixels = IntArray(width * height)
        small.getPixels(pixels, 0, width, 0, 0, width, height)
        if (small !== source) small.recycle()

        val radius = 14
        val horizontal = IntArray(pixels.size)
        blurAxis(pixels, horizontal, width, height, radius, horizontalAxis = true)
        blurAxis(horizontal, pixels, width, height, radius, horizontalAxis = false)
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }

    private fun blurAxis(source: IntArray, target: IntArray, width: Int, height: Int, radius: Int, horizontalAxis: Boolean) {
        val span = radius * 2 + 1
        if (horizontalAxis) {
            for (y in 0 until height) {
                var a = 0; var r = 0; var g = 0; var b = 0
                for (offset in -radius..radius) {
                    val pixel = source[y * width + offset.coerceIn(0, width - 1)]
                    a += pixel ushr 24; r += pixel shr 16 and 255; g += pixel shr 8 and 255; b += pixel and 255
                }
                for (x in 0 until width) {
                    target[y * width + x] = (a / span shl 24) or (r / span shl 16) or (g / span shl 8) or (b / span)
                    val remove = source[y * width + (x - radius).coerceIn(0, width - 1)]
                    val add = source[y * width + (x + radius + 1).coerceIn(0, width - 1)]
                    a += (add ushr 24) - (remove ushr 24); r += (add shr 16 and 255) - (remove shr 16 and 255)
                    g += (add shr 8 and 255) - (remove shr 8 and 255); b += (add and 255) - (remove and 255)
                }
            }
        } else {
            for (x in 0 until width) {
                var a = 0; var r = 0; var g = 0; var b = 0
                for (offset in -radius..radius) {
                    val pixel = source[offset.coerceIn(0, height - 1) * width + x]
                    a += pixel ushr 24; r += pixel shr 16 and 255; g += pixel shr 8 and 255; b += pixel and 255
                }
                for (y in 0 until height) {
                    target[y * width + x] = (a / span shl 24) or (r / span shl 16) or (g / span shl 8) or (b / span)
                    val remove = source[(y - radius).coerceIn(0, height - 1) * width + x]
                    val add = source[(y + radius + 1).coerceIn(0, height - 1) * width + x]
                    a += (add ushr 24) - (remove ushr 24); r += (add shr 16 and 255) - (remove shr 16 and 255)
                    g += (add shr 8 and 255) - (remove shr 8 and 255); b += (add and 255) - (remove and 255)
                }
            }
        }
    }

    /** Draws the reduced blur at the source bitmap's original size and center. */
    private class FrostedBitmapDrawable(
        resources: android.content.res.Resources,
        bitmap: Bitmap,
        private val sourceWidth: Int,
        private val sourceHeight: Int
    ) : BitmapDrawable(resources, bitmap) {
        override fun getIntrinsicWidth(): Int = sourceWidth
        override fun getIntrinsicHeight(): Int = sourceHeight

        override fun draw(canvas: Canvas) {
            val bounds = bounds
            val left = bounds.left + (bounds.width() - sourceWidth) / 2
            val top = bounds.top + (bounds.height() - sourceHeight) / 2
            canvas.drawBitmap(bitmap, null, android.graphics.Rect(left, top, left + sourceWidth, top + sourceHeight), paint)
        }
    }

    fun refreshAvatar() {
        val view = avatarView ?: return
        val nameView = activity.findViewById<TextView>(R.id.textview_account_name)
        val pad = GlassStyle.pxFromDp(view, 6f)
        view.setImageResource(R.drawable.lucide_user)
        view.imageTintList = ColorStateList.valueOf(FluentTheme.ACCENT.toColorInt())
        view.scaleType = ImageView.ScaleType.FIT_CENTER
        view.setPadding(pad, pad, pad, pad)
        view.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(FluentTheme.SUBTLE_FILL.toColorInt())
        }
        nameView?.text = "Guest"

        if (!DiscordAccount.isSignedIn) return

        val user = DiscordAccount.current()
        if (user == null) {
            nameView?.text = if (DiscordAccount.profileLoadFailed) "Profile unavailable" else "Loading..."
            DiscordAccount.ensureLoaded()
            return
        }
        nameView?.text = user.username
        if (user.avatarUrl.isBlank()) return

        DiscordAccount.loadAvatar(user.avatarUrl) { bitmap ->
            if (bitmap == null || activity.isFinishing || activity.isDestroyed || DiscordAccount.current()?.avatarUrl != user.avatarUrl) return@loadAvatar
            view.setPadding(0, 0, 0, 0)
            view.imageTintList = null
            view.scaleType = ImageView.ScaleType.CENTER_CROP
            view.setImageDrawable(RoundedBitmapDrawableFactory.create(activity.resources, bitmap).apply { isCircular = true })
        }
    }

    fun styleBottomButtons() {
        buttonSave?.let { styleButtonBTeal(it) }
        buttonClose?.let { styleButtonBlack(it) }
        buttonSaveAndLaunch?.let { styleButtonBTeal(it) }
    }

    fun styleButtonBTeal(button: LinearLayout) {
        GlassStyle.apply(button, GlassStyleVariant.ACCENT)
    }

    fun styleButtonBlack(button: LinearLayout) {
        GlassStyle.apply(button, GlassStyleVariant.NEUTRAL)
    }

    fun styleButtonTransparent(button: LinearLayout) {
        button.background = GradientDrawable().apply {
            cornerRadius = 5f
            setColor(Color.TRANSPARENT)
        }
    }

    fun addDivider() {
        val container = linear27 ?: return
        val compact = FluentTheme.compactGuiEnabled
        val divider = View(activity)
        val density = activity.resources.displayMetrics.density
        fun dp(value: Float) = (value * density + 0.5f).toInt()
        val heightPx = dp(if (compact) 1f else 1f)
        val horizontal = dp(if (compact) 12f else 10f)
        val vertical = dp(if (compact) 0f else 10f)
        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            heightPx
        ).apply {
            setMargins(horizontal, vertical, horizontal, vertical)
        }
        divider.layoutParams = params
        divider.setBackgroundColor((if (compact) FluentTheme.BORDER else FluentTheme.BORDER_STRONG).toColorInt())
        dividers += divider
        container.addView(divider)
    }

    fun clear() {
        DiscordAccount.removeListener(accountListener)
        // Do not recycle: the view system may still be rendering a queued
        // frame. Dropping references lets the bitmaps be collected safely.
        linearBackground?.background = null
        customBackground = null
        blurredBackground = null
        customBackgroundPath = null
        customBackgroundSignature = Long.MIN_VALUE
        navItems.clear()
        dividers.clear()
    }
}
