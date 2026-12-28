package com.chevstrap.rbx.integrations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PresenceSelectionTest {
    @Test fun gamePresenceTakesPriorityAndRestoresIdle() {
        val selection = PresenceSelection()
        assertNull(selection.current())
        selection.idle = "idle"
        assertEquals("idle", selection.current())
        selection.game = "game one"
        assertEquals("game one", selection.current())
        selection.game = "game two"
        assertEquals("game two", selection.current())
        selection.game = null
        assertEquals("idle", selection.current())
        selection.idle = null
        assertNull(selection.current())
    }
}
