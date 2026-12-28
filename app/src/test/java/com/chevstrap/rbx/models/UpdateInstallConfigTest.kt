package com.chevstrap.rbx.models

import com.chevstrap.rbx.models.persistable.ConfigData
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class UpdateInstallConfigTest {
    @Test fun androidInstallerIsDefaultAndRootChoicePersists() {
        assertEquals("system", ConfigData().updateInstallMode)
        assertEquals("system", Json.decodeFromString<ConfigData>("{}").updateInstallMode)
        assertEquals("root", Json.decodeFromString<ConfigData>("""{"updateInstallMode":"root"}""").updateInstallMode)
    }
}
