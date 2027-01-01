package com.chevstrap.rbx.utility

import com.chevstrap.rbx.App
import com.chevstrap.rbx.models.entities.ActivityData
import com.chevstrap.rbx.models.persistable.Profile
import com.chevstrap.rbx.utility.profiles.ProfileStore

/** Maps Roblox experiences to saved FastFlag/performance profiles without changing global preferences. */
object GameProfileAssignments {
    fun key(universeId: Long, placeId: Long): String? = when {
        placeId <= 0L -> null
        universeId > 0L -> "universe:$universeId"
        else -> "place:$placeId"
    }

    fun key(data: ActivityData): String? = key(data.universeId, data.placeId)

    fun assignedProfileId(universeId: Long, placeId: Long): String? =
        key(universeId, placeId)?.let { App.config.data.gameProfileAssignments[it] }

    fun assignedProfile(universeId: Long, placeId: Long): Profile? {
        val id = assignedProfileId(universeId, placeId) ?: return null
        return ProfileStore.profiles().firstOrNull { it.id == id }
    }

    fun assign(universeId: Long, placeId: Long, profileId: String?) {
        val gameKey = key(universeId, placeId) ?: return
        val assignments = App.config.data.gameProfileAssignments.toMutableMap()
        if (profileId == null || profileId == ProfileStore.DEFAULT_ID) assignments.remove(gameKey)
        else if (ProfileStore.profiles().any { it.id == profileId }) assignments[gameKey] = profileId
        App.config.data.gameProfileAssignments = assignments
        App.saveConfigIfChanged()
    }

    fun pruneMissingProfiles() {
        val validIds = ProfileStore.profiles().mapTo(HashSet()) { it.id }
        val cleaned = App.config.data.gameProfileAssignments.filterValues { it in validIds }
        if (cleaned != App.config.data.gameProfileAssignments) {
            App.config.data.gameProfileAssignments = cleaned
            App.saveConfigIfChanged()
        }
    }
}
