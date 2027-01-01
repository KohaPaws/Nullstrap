package com.chevstrap.rbx.utility.profiles

import com.chevstrap.rbx.models.persistable.Profile
import com.chevstrap.rbx.utility.fflags.FastFlagValidator
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Pure profile (de)serialization so the format can be tested without Android.
 */
object ProfileSerializer {

    @Serializable
    private data class ProfilePack(val schemaVersion: Int = 1, val profiles: List<FlagPackEntry>)

    @Serializable
    private data class FlagPackEntry(
        val id: String,
        val name: String,
        val flags: Map<String, String>,
        val builtInTweaks: Map<String, Boolean>? = null,
        val performanceMode: String = "custom",
        val fpsUnlockCap: String = "244",
        val folder: String = "",
        val favorite: Boolean = false,
        val notes: String = ""
    ) {
        fun toProfile() = Profile(
            id = id,
            name = name,
            flags = flags,
            builtInTweaks = builtInTweaks,
            performanceMode = performanceMode,
            fpsUnlockCap = fpsUnlockCap,
            folder = folder,
            favorite = favorite,
            notes = notes
        )
    }

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(profiles: List<Profile>): String = json.encodeToString(profiles)

    fun encodePack(profiles: List<Profile>): String = json.encodeToString(ProfilePack(profiles = profiles.map {
        FlagPackEntry(it.id, it.name, it.flags, it.builtInTweaks, it.performanceMode, it.fpsUnlockCap, it.folder, it.favorite, it.notes)
    }))

    fun decodePack(text: String): List<Profile> {
        if (text.isBlank()) throw IllegalArgumentException("Profile pack is empty.")
        val profiles = try {
            if (text.trimStart().startsWith("[")) json.decodeFromString<List<Profile>>(text).map(::toFlagOnlyProfile)
            else json.decodeFromString<ProfilePack>(text).also {
                require(it.schemaVersion == 1) { "Unsupported profile pack version: ${it.schemaVersion}." }
            }.profiles.map { it.toProfile() }
        } catch (e: SerializationException) {
            throw IllegalArgumentException("Profile pack JSON is invalid: ${e.message.orEmpty()}", e)
        } catch (e: IllegalArgumentException) {
            throw e
        }
        require(profiles.isNotEmpty()) { "Profile pack contains no profiles." }
        require(profiles.size <= 100) { "Profile pack contains too many profiles." }
        require(profiles.all { it.name.isNotBlank() }) { "Every profile needs a name." }
        require(profiles.map { it.id }.toSet().size == profiles.size) { "Profile pack contains duplicate profile IDs." }
        require(profiles.sumOf { it.flags.size } <= 20_000) { "Profile pack contains too many flags." }
        require(profiles.all { profile -> profile.flags.all { (name, value) -> FastFlagValidator.isWellFormedName(name) && value.length <= 4096 } }) {
            "Profile pack contains an invalid FastFlag name or oversized value."
        }
        return profiles
    }

    private fun toFlagOnlyProfile(profile: Profile): Profile = profile.copy(
        region = "auto",
        virtualSpacePackage = "",
        modFileNames = emptyList(),
        enabledMods = null
    )

    fun decode(text: String): List<Profile> {
        if (text.isBlank()) return emptyList()
        return try {
            json.decodeFromString<List<Profile>>(text)
        } catch (_: SerializationException) {
            emptyList()
        } catch (_: IllegalArgumentException) {
            emptyList()
        }
    }

    fun encodeOne(profile: Profile): String = json.encodeToString(profile)

    fun decodeOne(text: String): Profile? {
        if (text.isBlank()) return null
        return try {
            json.decodeFromString<Profile>(text)
        } catch (_: Exception) {
            null
        }
    }
}
