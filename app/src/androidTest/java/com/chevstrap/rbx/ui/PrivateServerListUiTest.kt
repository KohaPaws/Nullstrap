package com.chevstrap.rbx.ui

import android.content.Context
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.chevstrap.rbx.ui.views.settings.pages.PrivateServerListUi
import com.chevstrap.rbx.utility.PrivateServerStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PrivateServerListUiTest {
    @Test fun serverRowShowsGameAndSeparatesJoinFromDelete() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val server = PrivateServerStore.Saved("test-id", "Friends server", "https://www.roblox.com/share?code=abcdef123456&type=Server", 123, 456, 1)
            var joinClicked = false
            var deleteClicked = false
            val row = PrivateServerListUi.serverRow(context, server, "Example game", { joinClicked = true }, { deleteClicked = true })
            assertEquals("Friends server", row.findViewWithTag<TextView>("private-server-name-test-id").text.toString())
            assertEquals("Example game", row.findViewWithTag<TextView>("private-server-game-test-id").text.toString())
            row.findViewWithTag<android.view.View>("private-server-delete-test-id").performClick()
            assertTrue(deleteClicked)
            assertFalse(joinClicked)
            row.performClick()
            assertTrue(joinClicked)
        }
    }
}
