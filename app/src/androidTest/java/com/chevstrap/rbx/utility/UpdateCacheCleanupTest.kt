package com.chevstrap.rbx.utility

import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.file.Files
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class UpdateCacheCleanupTest {
    @Suppress("DEPRECATION")
    @Test fun clearsOnlyAfterMatchingUpdateAndDoesNotFollowSymlinks() {
        val target = ApplicationProvider.getApplicationContext<Context>()
        val sandbox = File(target.filesDir, "update-cleanup-test-${UUID.randomUUID()}")
        val internalCache = File(sandbox, "internal").apply { mkdirs() }
        val externalCache = File(sandbox, "external").apply { mkdirs() }
        val markerDir = File(sandbox, "markers").apply { mkdirs() }
        val protectedDir = File(sandbox, "protected").apply { mkdirs() }
        val context = object : ContextWrapper(target) {
            override fun getCacheDir(): File = internalCache
            override fun getExternalCacheDir(): File = externalCache
            override fun getNoBackupFilesDir(): File = markerDir
        }
        try {
            val installed = target.packageManager.getPackageInfo(target.packageName, 0)
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) installed.longVersionCode else installed.versionCode.toLong()
            val internalFile = File(internalCache, "nested/apk.tmp").apply { parentFile?.mkdirs(); writeText("cache") }
            val externalFile = File(externalCache, "cache.tmp").apply { writeText("cache") }
            val protectedFile = File(protectedDir, "keep.txt").apply { writeText("keep") }
            Files.createSymbolicLink(File(internalCache, "link").toPath(), protectedDir.toPath())
            val marker = File(markerDir, "pending_update_cleanup.json")
            val canceled = UpdateCacheCleanup.prepare(context, File(target.applicationInfo.sourceDir))
            UpdateCacheCleanup.cancel(context, canceled)
            assertFalse(marker.exists())
            assertTrue(internalFile.exists())

            UpdateCacheCleanup.prepare(context, File(target.applicationInfo.sourceDir))
            UpdateCacheCleanup.clearIfUpdated(context)
            assertTrue(internalFile.exists())
            assertTrue(externalFile.exists())
            assertTrue(marker.exists())

            val pending = JSONObject(marker.readText()).put("previousUpdateTime", installed.lastUpdateTime - 1).put("previousVersionCode", code)
            marker.writeText(pending.toString())
            UpdateCacheCleanup.clearIfUpdated(context)
            assertFalse(internalFile.exists())
            assertFalse(externalFile.exists())
            assertTrue(protectedFile.exists())
            assertFalse(marker.exists())
        } finally {
            sandbox.deleteRecursively()
        }
    }
}
