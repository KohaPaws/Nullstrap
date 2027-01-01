package com.chevstrap.rbx.utility

import com.chevstrap.rbx.models.persistable.ConfigData

/** Best-effort launch presets. Roblox or a device may ignore individual FastFlags. */
object PerformanceLaunchProfiles {
    data class Mode(
        val id: String,
        val name: String,
        val description: String,
        val targetFps: Int? = null,
        val sky: Boolean = false,
        val grass: Boolean = false,
        val shadows: Boolean = false,
        val textures: Boolean = false
    )

    val modes: List<Mode> = listOf(
        Mode("low", "Low", "244 FPS target; lowers grass, shadows, and texture detail for a lighter load.", 244,
            sky = true, grass = true, shadows = true, textures = true),
        Mode("balanced", "Balanced", "244 FPS target; lowers grass while leaving texture detail at Roblox defaults.", 244,
            grass = true),
        Mode("quality", "Quality", "244 FPS target with Roblox's default visuals. Higher FPS may use more power.", 244),
        Mode("custom", "Custom", "Keep your visual FastFlag settings and use a 244 FPS target.")
    )

    fun mode(id: String): Mode = modes.firstOrNull { it.id == id } ?: modes.last()

    fun targetFps(raw: String): Int = raw.toIntOrNull()?.coerceIn(30, 244) ?: 244

    fun apply(id: String, config: ConfigData) {
        val selected = mode(id)
        config.performanceMode = selected.id
        val target = selected.targetFps ?: 244
        config.fpsUnlockCap = target.toString()
        config.flagTweakFps = true
        if (selected.id == "custom") return
        config.flagTweakFpsCounter = false
        config.flagTweakSky = selected.sky
        config.flagTweakGrass = selected.grass
        config.flagTweakShadows = selected.shadows
        config.flagTweakTextures = selected.textures
    }

    fun migrateLegacyDefault(config: ConfigData): Boolean {
        if (config.performanceMode != "fps_unlock") return false
        config.performanceMode = "custom"
        config.fpsUnlockCap = "244"
        config.flagTweakFps = true
        return true
    }
}
