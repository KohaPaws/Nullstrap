package com.chevstrap.rbx.models

import com.chevstrap.rbx.models.persistable.ConfigData
import kotlinx.serialization.json.Json
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigDataDiscordTest {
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
