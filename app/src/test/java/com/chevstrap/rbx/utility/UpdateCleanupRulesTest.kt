package com.chevstrap.rbx.utility

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCleanupRulesTest {
    @Test fun waitsUntilTheRequestedVersionIsActuallyInstalled() {
        assertFalse(UpdateCleanupRules.shouldClear(100, 10, 11, 100, 10))
        assertFalse(UpdateCleanupRules.shouldClear(100, 10, 11, 200, 12))
        assertTrue(UpdateCleanupRules.shouldClear(100, 10, 11, 200, 11))
        assertTrue(UpdateCleanupRules.shouldClear(100, 10, 11, 100, 11))
    }

    @Test fun sameVersionDebugInstallNeedsAChangedUpdateTimestamp() {
        assertFalse(UpdateCleanupRules.shouldClear(100, 10, 10, 100, 10))
        assertTrue(UpdateCleanupRules.shouldClear(100, 10, 10, 101, 10))
    }
}
