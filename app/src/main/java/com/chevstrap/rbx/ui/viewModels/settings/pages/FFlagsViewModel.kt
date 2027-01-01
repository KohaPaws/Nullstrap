package com.chevstrap.rbx.ui.viewModels.settings.pages

import com.chevstrap.rbx.App

class FFlagsViewModel {

    val tweakFlags: Map<String, String>
        get() = App.config.data.flagTweakFlags

    var flagTweakFps: Boolean
        get() = App.config.data.flagTweakFps
        set(value) { App.config.data.flagTweakFps = value; App.config.data.performanceMode = "custom" }

    var flagTweakFpsCounter: Boolean
        get() = App.config.data.flagTweakFpsCounter
        set(value) { App.config.data.flagTweakFpsCounter = value; App.config.data.performanceMode = "custom" }

    var flagTweakSky: Boolean
        get() = App.config.data.flagTweakSky
        set(value) { App.config.data.flagTweakSky = value; App.config.data.performanceMode = "custom" }

    var flagTweakGrass: Boolean
        get() = App.config.data.flagTweakGrass
        set(value) { App.config.data.flagTweakGrass = value; App.config.data.performanceMode = "custom" }

    var flagTweakShadows: Boolean
        get() = App.config.data.flagTweakShadows
        set(value) { App.config.data.flagTweakShadows = value; App.config.data.performanceMode = "custom" }

    var flagTweakTextures: Boolean
        get() = App.config.data.flagTweakTextures
        set(value) { App.config.data.flagTweakTextures = value; App.config.data.performanceMode = "custom" }

    var validateFastFlagAllowlist: Boolean
        get() = App.config.data.validateFastFlagAllowlist
        set(value) {
            App.config.data.validateFastFlagAllowlist = value
            App.saveConfigIfChanged()
        }

    fun disallowedFlags(allowlist: Set<String>): List<String> =
        com.chevstrap.rbx.utility.fflags.FastFlagValidator.disallowedFlags(
            tweakFlags,
            allowlist,
            validateFastFlagAllowlist
        )

    fun cleanDisallowedFlags(allowlist: Set<String>): Int {
        val cleaned = com.chevstrap.rbx.utility.fflags.FastFlagValidator.clean(tweakFlags, allowlist)
        val removed = tweakFlags.size - cleaned.size
        if (removed > 0) {
            App.config.data.flagTweakFlags = cleaned
            App.saveConfigIfChanged()
        }
        return removed
    }

    fun setTweakFlag(name: String, value: String, previousName: String? = null) {
        val key = name.trim()
        if (!com.chevstrap.rbx.utility.fflags.FastFlagValidator.isWellFormedName(key)) return

        val updated = LinkedHashMap(tweakFlags)
        if (previousName != null && previousName != key) updated.remove(previousName)
        updated[key] = value.trim()
        App.config.data.flagTweakFlags = updated.toMap()
        App.saveConfigIfChanged()
    }

    fun mergeTweakFlags(flags: Map<String, String>) {
        App.config.data.flagTweakFlags = LinkedHashMap(tweakFlags).apply { putAll(flags) }
        App.saveConfigIfChanged()
    }

    fun removeTweakFlag(name: String) {
        App.config.data.flagTweakFlags = tweakFlags - name
        App.saveConfigIfChanged()
    }

    fun clearTweakFlags() {
        if (tweakFlags.isEmpty()) return
        App.config.data.flagTweakFlags = emptyMap()
        App.saveConfigIfChanged()
    }
}
