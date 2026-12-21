package com.chevstrap.rbx.ui.components

import com.chevstrap.rbx.App
import com.chevstrap.rbx.R

object FluentTheme {

    val isMidnight: Boolean get() = App.config.data.appThemeInApp == "midnight"

    val isBlossom: Boolean get() = App.config.data.appThemeInApp.startsWith("blossom-")
    val blossomBackground: Int get() = when (App.config.data.appThemeInApp) {
        "blossom-light" -> R.drawable.background_blossom_light
        "blossom-dark" -> R.drawable.background_blossom_dark
        "blossom-gradient" -> R.drawable.background_blossom_gradient
        else -> 0
    }
    val isDark: Boolean get() = App.config.data.appThemeInApp !in setOf("light", "blossom-light", "blossom-gradient")
    val compactGuiEnabled: Boolean get() = App.config.data.compactGuiEnabled
    val liquidGlassEnabled: Boolean get() = App.config.data.liquidGlassEnabled

    fun density(compact: Float, regular: Float): Float = if (compactGuiEnabled) compact else regular

    private fun theme(midnight: String, dark: String, light: String) = when {
        isMidnight -> midnight
        isDark -> dark
        else -> light
    }
    private val glassSurface get() = if (isDark) "#80303030" else "#99FFFFFF"
    private val glassRaised get() = if (isDark) "#99505050" else "#B3FFFFFF"
    private val glassBorder get() = if (isDark) "#55FFFFFF" else "#55FFFFFF"

    private fun blossom(dark: String, light: String) = if (isDark) dark else light
    val BG get() = if (isBlossom) blossom("#21111D", "#FFF5F8") else theme("#050408", "#09090B", "#F3F3F3")
    val LAYER get() = if (liquidGlassEnabled) glassSurface else if (isBlossom) blossom("#35202F", "#FFF7FA") else theme("#100F17", "#18181B", "#F9F9F9")
    val LAYER_STROKE get() = if (liquidGlassEnabled) glassBorder else if (isBlossom) blossom("#684256", "#EAC8D5") else theme("#211E2A", "#27272A", "#E5E5E5")
    val SURFACE get() = if (liquidGlassEnabled) glassSurface else if (isBlossom) blossom("#3A2432", "#FFFBFC") else theme("#111017", "#18181B", "#FFFFFF")
    val SURFACE_2 get() = if (liquidGlassEnabled) glassRaised else if (isBlossom) blossom("#4B2D3F", "#FCEBF1") else theme("#1B1923", "#27272A", "#FBFBFB")
    val SURFACE_3 get() = if (liquidGlassEnabled) glassRaised else if (isBlossom) blossom("#604052", "#F7DCE7") else theme("#292632", "#3F3F46", "#F0F0F0")
    val BORDER get() = if (liquidGlassEnabled) glassBorder else if (isBlossom) blossom("#634252", "#F0D3DF") else theme("#262430", "#27272A", "#E5E5E5")
    val BORDER_STRONG get() = if (liquidGlassEnabled) glassBorder else if (isBlossom) blossom("#86586F", "#DFAFC2") else theme("#383444", "#3F3F46", "#D1D1D1")
    val TEXT get() = if (isBlossom) blossom("#FFF2F7", "#431B2F") else theme("#F7F4FF", "#FAFAFA", "#1A1A1A")
    val MUTED get() = if (isBlossom) blossom("#D7BBC9", "#785365") else theme("#AAA6B8", "#A1A1AA", "#5D5D5D")
    val SUBTLE get() = if (isBlossom) blossom("#C9A7B8", "#80596B") else theme("#767181", "#71717A", "#8A8A8A")
    val ACCENT get() = if (isBlossom) blossom("#F9A8C7", "#A51D56") else theme("#A78BFA", "#3B82F6", "#005FB8")
    val ACCENT_PRESSED get() = if (isBlossom) blossom("#F472A7", "#871441") else theme("#8B5CF6", "#2563EB", "#1A6FC0")
    val ACCENT_FILL get() = if (liquidGlassEnabled) glassSurface else if (isBlossom) blossom("#603248", "#F9DCE8") else theme("#1AA78BFA", "#1A3B82F6", "#1A005FB8")
    val ON_ACCENT get() = if (isBlossom && isDark) "#321020" else "#FFFFFF"
    val INFO get() = if (isBlossom) ACCENT else theme("#A78BFA", "#60A5FA", "#005FB8")
    val INFO_FILL get() = if (isBlossom) ACCENT_FILL else theme("#1AA78BFA", "#1A3B82F6", "#1A005FB8")
    val INFO_STROKE get() = if (isBlossom) BORDER_STRONG else theme("#33A78BFA", "#333B82F6", "#33005FB8")
    val SUCCESS get() = theme("#34D399", "#34D399", "#0F7B0F")
    val SUCCESS_FILL get() = theme("#1A10B981", "#1A10B981", "#1A0F7B0F")
    val SUCCESS_STROKE get() = theme("#3310B981", "#3310B981", "#330F7B0F")
    val SUBTLE_FILL get() = if (liquidGlassEnabled) glassSurface else if (isBlossom) SURFACE_2 else theme("#171620", "#27272A", "#EAEAEA")
    val WARNING get() = theme("#FBBF24", "#FBBF24", "#9D5D00")
    val DANGER get() = theme("#F87171", "#F87171", "#C42B1C")
    val DANGER_FILL get() = theme("#2A1414", "#2A1414", "#FDE7E9")
    val SWITCH_TRACK_OFF get() = if (isBlossom) blossom("#684456", "#E8C5D3") else theme("#27272A", "#27272A", "#00000000")
    val SWITCH_THUMB_OFF get() = if (isBlossom) blossom("#E6C4D4", "#80596B") else theme("#A1A1AA", "#A1A1AA", "#5D5D5D")

    const val CONTROL_RADIUS = 8f
    const val CARD_RADIUS = 12f
    const val BUTTON_RADIUS = 10f
    const val HERO_RADIUS = 16f
    const val OVERLAY_RADIUS = 12f
}
