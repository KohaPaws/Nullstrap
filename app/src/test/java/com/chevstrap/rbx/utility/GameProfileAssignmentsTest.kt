package com.chevstrap.rbx.utility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GameProfileAssignmentsTest {
    @Test fun usesUniverseIdentityAndFallsBackToPlace() {
        assertEquals("universe:900", GameProfileAssignments.key(900, 100))
        assertEquals("place:100", GameProfileAssignments.key(0, 100))
        assertNull(GameProfileAssignments.key(0, 0))
    }
}
