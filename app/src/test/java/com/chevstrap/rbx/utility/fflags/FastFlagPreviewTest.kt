package com.chevstrap.rbx.utility.fflags

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FastFlagPreviewTest {
    @Test fun reportsNewChangedUnchangedAndUnlistedFlags() {
        val preview = FastFlagPreview.compare(
            current = mapOf("FFlagSame" to "true", "DFIntChanged" to "30"),
            proposed = mapOf("FFlagSame" to "true", "DFIntChanged" to "60", "FFlagNew" to "false"),
            allowlist = setOf("FFlagSame", "DFIntChanged"),
            validateAllowlist = true
        )
        assertEquals(setOf("FFlagNew"), preview.added.keys)
        assertEquals("30" to "60", preview.changed["DFIntChanged"])
        assertEquals(setOf("FFlagSame"), preview.unchanged)
        assertEquals(setOf("FFlagNew"), preview.unlisted)
        assertTrue(preview.hasChanges)
    }

    @Test fun unlistedFlagsAreNotReportedWhenValidationIsDisabled() {
        val preview = FastFlagPreview.compare(emptyMap(), mapOf("DFFlagTest" to "true"), emptySet(), false)
        assertFalse(preview.unlisted.isNotEmpty())
    }
}
