package com.chevstrap.rbx.utility

import android.content.ContentValues
import android.content.Context
import android.content.ContentUris
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

data class StoredScreenshot(val uri: Uri, val name: String, val dateAddedSeconds: Long)

object ScreenshotStore {
    private const val RELATIVE_PATH = "Pictures/Nullstrap/"

    fun saveBitmap(context: Context, bitmap: Bitmap, cropped: Boolean = false): Uri? {
        val name = "Nullstrap${if (cropped) "-crop" else ""}-${System.currentTimeMillis()}.png"
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) saveMediaStore(context, bitmap, name)
        else saveAppFolder(context, bitmap, name)
    }

    fun list(context: Context): List<StoredScreenshot> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) listMediaStore(context) else listAppFolder(context)

    fun delete(context: Context, uri: Uri): Boolean = try {
        if (uri.scheme == "file") File(uri.path ?: return false).delete()
        else context.contentResolver.delete(uri, null, null) > 0
    } catch (_: Exception) { false }

    fun deleteAll(context: Context): Int = list(context).count { delete(context, it.uri) }

    fun open(context: Context, uri: Uri): InputStream? = try {
        if (uri.scheme == "file") FileInputStream(uri.path ?: return null) else context.contentResolver.openInputStream(uri)
    } catch (_: Exception) { null }

    private fun saveMediaStore(context: Context, bitmap: Bitmap, name: String): Uri? {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, RELATIVE_PATH)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = runCatching { context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) }.getOrNull() ?: return null
        val written = runCatching { context.contentResolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } == true }.getOrDefault(false)
        if (!written) {
            runCatching { context.contentResolver.delete(uri, null, null) }
            return null
        }
        val published = runCatching {
            context.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        }.getOrDefault(0)
        if (published <= 0) {
            runCatching { context.contentResolver.delete(uri, null, null) }
            return null
        }
        return uri
    }

    private fun saveAppFolder(context: Context, bitmap: Bitmap, name: String): Uri? = runCatching {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)?.resolve("Nullstrap") ?: return null
        if (!dir.exists() && !dir.mkdirs()) return null
        val file = File(dir, name)
        file.outputStream().use { if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) return null }
        Uri.fromFile(file)
    }.getOrNull()

    private fun listMediaStore(context: Context): List<StoredScreenshot> {
        val resolver = context.contentResolver
        val uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.DATE_ADDED)
        val result = mutableListOf<StoredScreenshot>()
        runCatching {
            resolver.query(uri, projection, "${MediaStore.Images.Media.RELATIVE_PATH}=?", arrayOf(RELATIVE_PATH), "${MediaStore.Images.Media.DATE_ADDED} DESC")?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                while (cursor.moveToNext()) {
                    val itemUri = ContentUris.withAppendedId(uri, cursor.getLong(idCol))
                    result += StoredScreenshot(itemUri, cursor.getString(nameCol).orEmpty(), cursor.getLong(dateCol))
                }
            }
        }
        return result
    }

    private fun listAppFolder(context: Context): List<StoredScreenshot> {
        val directory = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)?.resolve("Nullstrap") ?: return emptyList()
        return directory.listFiles()?.filter { it.isFile && it.extension.equals("png", true) }
            ?.sortedByDescending { it.lastModified() }
            ?.map { StoredScreenshot(Uri.fromFile(it), it.name, it.lastModified() / 1000L) }
            .orEmpty()
    }
}
