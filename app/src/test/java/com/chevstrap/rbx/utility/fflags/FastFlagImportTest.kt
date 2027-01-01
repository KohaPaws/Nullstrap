package com.chevstrap.rbx.utility.fflags

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class FastFlagImportTest {
    @Test fun acceptsMixedFlagValues() {
        val flags = FastFlagImport.parse("""{"FFlagAutomaticDRS":"True","FIntAutomaticDRSHundredthPercent":75,"FIntRenderShadowmapBias":-1,"FFlagExample":false}""")
        assertEquals(mapOf("FFlagAutomaticDRS" to "True", "FIntAutomaticDRSHundredthPercent" to "75", "FIntRenderShadowmapBias" to "-1", "FFlagExample" to "false"), flags)
    }

    @Test fun rejectsInvalidOrNonScalarInput() {
        listOf("", "[]", "{}", "{\"flag\":null}", "{\"flag\":[]}", "{\" \":true}").forEach { input ->
            assertThrows(IllegalArgumentException::class.java) { FastFlagImport.parse(input) }
        }
    }

    @Test fun rejectsDuplicateKeysBeforeJsonMapCollapsesThem() {
        assertThrows(IllegalArgumentException::class.java) {
            FastFlagImport.parse("""{"FFlagOne":true,"FFlagOne":false}""")
        }
    }
}
