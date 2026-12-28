package com.chevstrap.rbx.utility

import android.content.Context
import android.content.pm.PackageInfo
import android.os.Build
import android.util.AtomicFile
import android.util.Log
import chevstrap.extensions.FileTool
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.util.UUID

/** Persists update intent outside the cache until Android confirms the package changed. */
object UpdateCacheCleanup {
    private const val FILE_NAME = "pending_update_cleanup.json"
    private data class Pending(val token: String, val previousUpdateTime: Long, val previousVersionCode: Long, val targetVersionCode: Long)

    @Suppress("DEPRECATION")
    private fun version(info: PackageInfo): Long = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()

    private fun file(context: Context) = File(context.noBackupFilesDir, FILE_NAME)

    @Synchronized
    fun prepare(context: Context, apk: File): String {
        val pm = context.packageManager
        val installed = pm.getPackageInfo(context.packageName, 0)
        val archive = pm.getPackageArchiveInfo(apk.absolutePath, 0) ?: throw IOException("Could not inspect the update APK.")
        if (archive.packageName != context.packageName) throw IOException("The APK belongs to a different app.")
        val token = UUID.randomUUID().toString()
        val marker = JSONObject().put("token", token).put("previousUpdateTime", installed.lastUpdateTime)
            .put("previousVersionCode", version(installed)).put("targetVersionCode", version(archive))
        FileTool.safeWrite(file(context), marker.toString())
        return token
    }

    @Synchronized
    fun cancel(context: Context, token: String?) {
        if (token == null) return
        val marker = read(context) ?: return
        if (marker.token != token) return
        val installed = context.packageManager.getPackageInfo(context.packageName, 0)
        if (UpdateCleanupRules.shouldClear(marker.previousUpdateTime, marker.previousVersionCode, marker.targetVersionCode,
            installed.lastUpdateTime, version(installed))) schedule(context)
        else AtomicFile(file(context)).delete()
    }

    fun schedule(context: Context, finished: (() -> Unit)? = null) {
        val appContext = context.applicationContext
        val marker = file(appContext)
        if (!marker.exists() && !File(marker.path + ".bak").exists()) {
            finished?.invoke()
            return
        }
        Thread {
            try { clearIfUpdated(appContext) }
            catch (e: Exception) { Log.w("UpdateCacheCleanup", "Could not clear cache after update", e) }
            finally { finished?.invoke() }
        }.start()
    }

    @Synchronized
    internal fun clearIfUpdated(context: Context) {
        val marker = read(context) ?: return
        val installed = context.packageManager.getPackageInfo(context.packageName, 0)
        if (!UpdateCleanupRules.shouldClear(marker.previousUpdateTime, marker.previousVersionCode, marker.targetVersionCode,
            installed.lastUpdateTime, version(installed))) return
        val internalCleared = clearDirectoryContents(context.cacheDir)
        val externalCleared = context.externalCacheDir?.let { clearDirectoryContents(it) } ?: true
        if (internalCleared && externalCleared) AtomicFile(file(context)).delete()
        else Log.w("UpdateCacheCleanup", "Some cached files could not be removed; cleanup will be retried")
    }

    private fun read(context: Context): Pending? {
        val markerFile = file(context)
        if (!markerFile.exists() && !File(markerFile.path + ".bak").exists()) return null
        return try {
            val json = JSONObject(FileTool.safeRead(markerFile))
            Pending(json.getString("token"), json.getLong("previousUpdateTime"), json.getLong("previousVersionCode"), json.getLong("targetVersionCode"))
        } catch (e: Exception) {
            Log.w("UpdateCacheCleanup", "Could not read the update cleanup marker", e)
            null
        }
    }

    internal fun clearDirectoryContents(directory: File): Boolean {
        if (!directory.exists()) return true
        if (!directory.isDirectory || Files.isSymbolicLink(directory.toPath())) return false
        val children = directory.listFiles() ?: return false
        var success = true
        children.forEach { if (!deleteEntry(it)) success = false }
        return success
    }

    private fun deleteEntry(entry: File): Boolean {
        return try {
            if (Files.isSymbolicLink(entry.toPath())) {
                entry.delete() || !Files.exists(entry.toPath(), LinkOption.NOFOLLOW_LINKS)
            } else if (entry.isDirectory) {
                val children = entry.listFiles() ?: return false
                var success = true
                children.forEach { if (!deleteEntry(it)) success = false }
                (entry.delete() || !entry.exists()) && success
            } else {
                entry.delete() || !entry.exists()
            }
        } catch (_: Exception) { false }
    }
}
