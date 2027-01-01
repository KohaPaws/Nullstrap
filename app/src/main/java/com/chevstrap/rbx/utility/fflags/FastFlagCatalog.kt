package com.chevstrap.rbx.utility.fflags

import com.chevstrap.rbx.R

data class FastFlagDefinition(
    val name: String,
    val category: String,
    val categoryRes: Int,
    val descriptionRes: Int,
    val values: List<String>
)

object FastFlagCatalog {
    val entries: List<FastFlagDefinition> = listOf(
        FastFlagDefinition("FFlagDebugDisplayFPS", "Performance", R.string.fastflag_category_performance, R.string.fastflag_builtin_fps_counter, listOf("true", "false")),
        FastFlagDefinition("FFlagEnableAndroidVsync", "Performance", R.string.fastflag_category_performance, R.string.fastflag_builtin_vsync, listOf("true", "false")),
        FastFlagDefinition("FFlagDisablePostFx", "Graphics", R.string.fastflag_category_graphics, R.string.fastflag_builtin_postfx, listOf("true", "false")),
        FastFlagDefinition("DFIntTextureQualityOverride", "Graphics", R.string.fastflag_category_graphics, R.string.fastflag_builtin_texture_level, listOf("0", "1", "2", "3")),
        FastFlagDefinition("DFFlagTextureQualityOverrideEnabled", "Graphics", R.string.fastflag_category_graphics, R.string.fastflag_builtin_texture_enable, listOf("true", "false")),
        FastFlagDefinition("FIntFRMMinGrassDistance", "Graphics", R.string.fastflag_category_graphics, R.string.fastflag_builtin_grass_min, listOf("0", "50", "100", "200")),
        FastFlagDefinition("FIntFRMMaxGrassDistance", "Graphics", R.string.fastflag_category_graphics, R.string.fastflag_builtin_grass_max, listOf("0", "100", "200", "400")),
        FastFlagDefinition("DFFlagDebugPauseVoxelizer", "Graphics", R.string.fastflag_category_graphics, R.string.fastflag_builtin_voxelizer, listOf("true", "false")),
        FastFlagDefinition("DFIntDebugFRMQualityLevelOverride", "Graphics", R.string.fastflag_category_graphics, R.string.fastflag_builtin_renderer_quality, listOf("0", "1", "3", "5", "10"))
    )
}
