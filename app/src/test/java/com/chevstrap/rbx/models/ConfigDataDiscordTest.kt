package com.chevstrap.rbx.models

import com.chevstrap.rbx.models.persistable.ConfigData
import kotlinx.serialization.json.Json
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigDataDiscordTest {

    @Test fun nullstrapActivityIsEnabledByDefaultAndRemembersOff() {
        assertTrue(ConfigData().discordShowNullstrapActivity)
        assertTrue(Json.decodeFromString<ConfigData>("{}").discordShowNullstrapActivity)
        assertFalse(Json.decodeFromString<ConfigData>("""{"discordShowNullstrapActivity":false}""").discordShowNullstrapActivity)
    }

    @Test fun nullstrapGithubButtonIsEnabledByDefaultAndRemembersOff() {
        assertTrue(ConfigData().discordShowNullstrapGithubButton)
        assertTrue(Json.decodeFromString<ConfigData>("{}").discordShowNullstrapGithubButton)
        assertFalse(Json.decodeFromString<ConfigData>("""{"discordShowNullstrapGithubButton":false}""").discordShowNullstrapGithubButton)
    }
    @Test fun customPresenceDefaultsToEnabled() {
        assertTrue(ConfigData().discordAllowCustomPresence)
        assertTrue(Json.decodeFromString<ConfigData>("{}").discordAllowCustomPresence)
    }

    @Test fun savedOptOutIsPreserved() {
        assertFalse(Json.decodeFromString<ConfigData>(
            """{"discordAllowCustomPresence":false}"""
        ).discordAllowCustomPresence)
    }
}
