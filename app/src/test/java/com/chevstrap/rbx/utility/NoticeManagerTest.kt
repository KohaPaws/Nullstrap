package com.chevstrap.rbx.utility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NoticeManagerTest {

    @Test
    fun parsesHeaderAndBody() {
        val notice = NoticeManager.parse(
            "Warning: false\nAnnouncement: false\nChangelog: true\nRelease: v2.0.6\n\nHello\nworld\n",
            "2.0.5"
        )!!

        assertEquals(listOf("Changelog"), notice.kinds)
        assertEquals("v2.0.6", notice.release)
        assertEquals("Hello\nworld", notice.body)
    }

    @Test
    fun noEnabledFlagMeansNoNotice() {
        val raw = "Warning: false\nAnnouncement: false\nChangelog: false\nRelease: v2.0.6\n\nBody\n"
        assertNull(NoticeManager.parse(raw, "2.0.5"))
    }

    @Test
    fun combinesEnabledFlagsInStableOrder() {
        val notice = NoticeManager.parse(
            "Changelog: true\nWarning: true\nAnnouncement: true\nRelease: v2.0.6\n\nBody\n",
            "2.0.5"
        )!!

        assertEquals(
            listOf("Warning", "Announcement", "Changelog"),
            notice.kinds
        )
    }

    @Test
    fun missingReleaseFallsBackToAppVersion() {
        val notice = NoticeManager.parse(
            "Warning: true\nAnnouncement: false\nChangelog: false\n\nBody\n",
            "2.0.5"
        )!!

        assertEquals("2.0.5", notice.release)
    }

    @Test
    fun fingerprintIgnoresLineEndingsButChangesWithText() {
        val original = "Warning: true\n\nBody\n"
        val windows = original.replace("\n", "\r\n")

        assertEquals(
            NoticeManager.fingerprint(original),
            NoticeManager.fingerprint(windows)
        )
        assertNotEquals(
            NoticeManager.fingerprint(original),
            NoticeManager.fingerprint(original + "More\n")
        )
    }
}
