package com.chevstrap.rbx.utility.profiles

import com.chevstrap.rbx.App
import com.chevstrap.rbx.models.persistable.Profile
import java.util.UUID
import com.chevstrap.rbx.utility.FlagTweaks

/**
 * CRUD/apply layer for FastFlag + mod + virtual space profiles.
 */
object ProfileStore {

    const val DEFAULT_ID = "default"
    private const val DEFAULT_REGION = "auto"

    fun profiles(): List<Profile> {
        val stored = App.config.data.profiles
        if (stored.isNotEmpty()) return stored
        val fallback = Profile(
            id = DEFAULT_ID,
            name = "Default",
            flags = App.config.data.flagTweakFlags,
            region = App.config.data.preferredRegion,
            virtualSpacePackage = App.config.data.virtualSpacePackage,
            builtInTweaks = snapshotTweaks(),
            performanceMode = App.config.data.performanceMode,
            fpsUnlockCap = App.config.data.fpsUnlockCap
        )
        App.config.data.profiles = listOf(fallback)
        App.config.data.activeProfileId = DEFAULT_ID
        App.saveConfigIfChanged()
        return listOf(fallback)
    }

    fun active(): Profile {
        val id = App.config.data.activeProfileId
        return profiles().firstOrNull { it.id == id } ?: profiles().first()
    }

    fun organizedProfiles(): List<Profile> = profiles().sortedWith(
        compareByDescending<Profile> { it.favorite }.thenBy { it.folder.lowercase() }.thenBy { it.name.lowercase() }
    )

    fun tweaksFor(profile: Profile): FlagTweaks.Tweaks {
        val saved = profile.builtInTweaks.orEmpty()
        return FlagTweaks.Tweaks(
            fps = true,
            fpsCounter = saved["fpsCounter"] == true,
            sky = saved["sky"] == true,
            grass = saved["grass"] == true,
            shadows = saved["shadows"] == true,
            textures = saved["textures"] == true
        )
    }

    fun upsert(profile: Profile) {
        val updated = profiles().toMutableList()
        val index = updated.indexOfFirst { it.id == profile.id }
        if (index >= 0) updated[index] = profile else updated.add(profile)
        App.config.data.profiles = updated
        App.saveConfigIfChanged()
    }

    fun importProfiles(imported: List<Profile>): List<Profile> {
        val current = profiles().toMutableList()
        val names = current.mapTo(HashSet()) { it.name.lowercase() }
        val copies = imported.map { source ->
            val baseName = source.name.trim().take(80).ifBlank { "Imported profile" }
            var name = baseName
            var suffix = 2
            while (name.lowercase() in names) {
                name = "$baseName ($suffix)"
                suffix++
            }
            names.add(name.lowercase())
            source.copy(id = UUID.randomUUID().toString(), name = name)
        }
        App.config.data.profiles = current + copies
        App.saveConfigIfChanged()
        return copies
    }

    fun delete(id: String) {
        if (id == DEFAULT_ID) return
        val updated = profiles().filterNot { it.id == id }
        App.config.data.profiles = updated
        if (App.config.data.activeProfileId == id) {
            val replacement = updated.firstOrNull()
            if (replacement != null) {
                apply(replacement)
                return
            }
            App.config.data.activeProfileId = DEFAULT_ID
        }
        App.saveConfigIfChanged()
    }

    fun create(name: String): Profile {
        val trimmed = name.trim().ifBlank { "Profile" }
        val profile = Profile(
            id = "p_${UUID.randomUUID().toString().take(8)}",
            name = trimmed,
            flags = App.config.data.flagTweakFlags,
            region = App.config.data.preferredRegion,
            virtualSpacePackage = App.config.data.virtualSpacePackage,
            builtInTweaks = snapshotTweaks(),
            performanceMode = App.config.data.performanceMode,
            fpsUnlockCap = App.config.data.fpsUnlockCap
        )
        upsert(profile)
        return profile
    }

    /** Captures the current FFlag set + region + virtual space package into a profile. */
    fun capture(name: String): Profile {
        val profile = Profile(
            id = "p_${UUID.randomUUID().toString().take(8)}",
            name = name.trim().ifBlank { "Profile" },
            flags = App.config.data.flagTweakFlags,
            region = App.config.data.preferredRegion,
            virtualSpacePackage = App.config.data.virtualSpacePackage,
            builtInTweaks = snapshotTweaks(),
            performanceMode = App.config.data.performanceMode,
            fpsUnlockCap = App.config.data.fpsUnlockCap
        )
        upsert(profile)
        return profile
    }

    fun apply(profile: Profile) {
        App.config.data.flagTweakFlags = profile.flags
        if (profile.region.isNotBlank()) {
            App.config.data.preferredRegion = profile.region
        }
        App.config.data.virtualSpacePackage = profile.virtualSpacePackage
        App.config.data.performanceMode = profile.performanceMode
        profile.builtInTweaks?.let { tweaks ->
            App.config.data.flagTweakFps = tweaks["fps"] == true
            App.config.data.flagTweakFpsCounter = tweaks["fpsCounter"] == true
            App.config.data.flagTweakSky = tweaks["sky"] == true
            App.config.data.flagTweakGrass = tweaks["grass"] == true
            App.config.data.flagTweakShadows = tweaks["shadows"] == true
            App.config.data.flagTweakTextures = tweaks["textures"] == true
        }
        App.config.data.fpsUnlockCap = "244"
        App.config.data.flagTweakFps = true
        App.config.data.activeProfileId = profile.id
        App.saveConfigIfChanged()
    }

    fun applyById(id: String) {
        profiles().firstOrNull { it.id == id }?.let(::apply)
    }

    fun syncActiveLaunchSettings() {
        val profile = active().copy(
            flags = App.config.data.flagTweakFlags,
            region = App.config.data.preferredRegion,
            virtualSpacePackage = App.config.data.virtualSpacePackage,
            builtInTweaks = snapshotTweaks(),
            performanceMode = App.config.data.performanceMode,
            fpsUnlockCap = App.config.data.fpsUnlockCap
        )
        upsert(profile)
    }

    fun ensureDefault() {
        profiles()
        if (App.config.data.preferredRegion.isBlank()) {
            App.config.data.preferredRegion = DEFAULT_REGION
        }
    }

    private fun snapshotTweaks(): Map<String, Boolean> = FlagTweaks.currentTweaks().let {
        mapOf("fps" to it.fps, "fpsCounter" to it.fpsCounter, "sky" to it.sky,
            "grass" to it.grass, "shadows" to it.shadows, "textures" to it.textures)
    }

}
