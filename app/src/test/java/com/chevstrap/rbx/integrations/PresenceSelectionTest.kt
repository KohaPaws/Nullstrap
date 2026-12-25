package com.chevstrap.rbx.integrations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PresenceSelectionTest {
    @Test fun focusedPresenceTakesPriorityAndRestoresLatestGame() {
        val selection = PresenceSelection()
        assertNull(selection.current())
        selection.game = "game one"
        assertEquals("game one", selection.current())
        selection.focused = "Launcher"
        assertEquals("Launcher", selection.current())
        selection.game = "game two"
        selection.focused = "Integrations"
        assertEquals("Integrations", selection.current())
        selection.focused = null
        assertEquals("game two", selection.current())
        selection.game = null
        assertNull(selection.current())
    }
}
