package com.chevstrap.rbx.models.persistable

import kotlinx.serialization.Serializable

/**
 * A reusable bundle of FastFlags, user mod file names and launch preferences that can be
 * applied to the current client configuration in one tap.
 */
@Serializable
data class Profile(
    var id: String = "default",
    var name: String = "Default",
    var flags: Map<String, String> = emptyMap(),
    var modFileNames: List<String> = emptyList(),
    var virtualSpacePackage: String = "",
    var region: String = "auto",
    var builtInTweaks: Map<String, Boolean>? = null,
    var enabledMods: List<String>? = null,
    var performanceMode: String = "custom",
    var fpsUnlockCap: String = "244",
    var folder: String = "",
    var favorite: Boolean = false,
    var notes: String = ""
)
