package com.chevstrap.rbx.models

import com.chevstrap.rbx.models.persistable.ConfigData
import kotlinx.serialization.json.Json
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompactPlusConfigTest {
    @Test fun compactPlusDefaultsOnAndPreservesOptOut() {
        assertTrue(ConfigData().compactPlusEnabled)
        assertTrue(Json.decodeFromString<ConfigData>("{}").compactPlusEnabled)
        assertFalse(Json.decodeFromString<ConfigData>("""{"compactPlusEnabled":false}""").compactPlusEnabled)
    }
}
