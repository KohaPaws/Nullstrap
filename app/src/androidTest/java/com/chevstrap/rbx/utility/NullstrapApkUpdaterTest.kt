package com.chevstrap.rbx.utility

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException

@RunWith(AndroidJUnit4::class)
class NullstrapApkUpdaterTest {
    private fun release(tag: String, pre: Boolean, name: String, url: String): JSONObject = JSONObject()
        .put("tag_name", tag).put("draft", false).put("prerelease", pre)
        .put("assets", JSONArray().put(JSONObject().put("name", name).put("browser_download_url", url).put("size", 123)))

    @Test fun stableChecksNeverSelectPrereleases() {
        val url = "https://github.com/KohaPaws/Nullstrap/releases/download/v2.0.8/app.apk"
        val stable = release("v2.0.8", false, "app.apk", url)
        val preview = release("v2.0.9", true, "app.apk", url)
        assertEquals("v2.0.8", NullstrapUpdateChecker.stableTag(stable))
        assertNull(NullstrapUpdateChecker.stableTag(preview))
        assertNotNull(NullstrapApkUpdater.selectAsset(NullstrapApkUpdater.Source.STABLE, stable))
        assertNull(NullstrapApkUpdater.selectAsset(NullstrapApkUpdater.Source.STABLE, preview))
        assertNull(NullstrapUpdateChecker.stableTag(JSONObject().put("tag_name", "v2.0.9")))
    }

    @Test fun debugSelectionRequiresNamedPreReleaseAndTrustedAssetUrl() {
        val url = "https://github.com/KohaPaws/Nullstrap/releases/download/debug-latest/Nullstrap-Debug.apk"
        val debug = release("debug-latest", true, "Nullstrap-Debug.apk", url)
        assertNotNull(NullstrapApkUpdater.selectAsset(NullstrapApkUpdater.Source.DEBUG, debug))
        assertNull(NullstrapApkUpdater.selectAsset(NullstrapApkUpdater.Source.DEBUG, release("other", true, "Nullstrap-Debug.apk", url)))
        assertNull(NullstrapApkUpdater.selectAsset(NullstrapApkUpdater.Source.DEBUG, release("debug-latest", false, "Nullstrap-Debug.apk", url)))
        assertNull(NullstrapApkUpdater.selectAsset(NullstrapApkUpdater.Source.DEBUG, release("debug-latest", true, "Nullstrap-Debug.apk", "https://example.com/app.apk")))
    }

    @Test fun verifiesInstalledApkAndRejectsAnotherPackage() {
        val target = ApplicationProvider.getApplicationContext<Context>()
        NullstrapApkUpdater.verifyCompatible(target, File(target.applicationInfo.sourceDir))
        val testApk = File(InstrumentationRegistry.getInstrumentation().context.applicationInfo.sourceDir)
        try {
            NullstrapApkUpdater.verifyCompatible(target, testApk)
            fail("The instrumentation package must not be accepted as an app update")
        } catch (_: IOException) { }
    }
}
