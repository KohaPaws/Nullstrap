package com.chevstrap.rbx.utility

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import com.chevstrap.rbx.BuildConfig
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.UUID

object NullstrapApkUpdater {
    enum class Source { STABLE, DEBUG }
    internal data class Asset(val url: String, val size: Long)

    private const val API = "https://api.github.com/repos/KohaPaws/Nullstrap/releases"
    private const val MAX_APK_BYTES = 256L * 1024 * 1024
    private val allowedHosts = setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com", "github-releases.githubusercontent.com", "github-production-release-asset-2e65be.s3.amazonaws.com")
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.MINUTES)
        .addNetworkInterceptor { chain ->
            val url = chain.request().url
            if (!url.isHttps || url.host !in allowedHosts) throw IOException("Update download redirected to an untrusted host")
            chain.proceed(chain.request())
        }
        .build()

    internal fun selectAsset(source: Source, release: JSONObject): Asset? {
        if (!release.has("draft") || release.optBoolean("draft", true) || !release.has("prerelease")) return null
        val preRelease = release.optBoolean("prerelease", true)
        if (source == Source.STABLE && preRelease) return null
        if (source == Source.DEBUG && (!preRelease || release.optString("tag_name") != "debug-latest")) return null
        val assets = release.optJSONArray("assets") ?: return null
        for (index in 0 until assets.length()) {
            val asset = assets.optJSONObject(index) ?: continue
            val name = asset.optString("name")
            if (!name.endsWith(".apk", ignoreCase = true)) continue
            if (source == Source.DEBUG && name != "Nullstrap-Debug.apk") continue
            val url = asset.optString("browser_download_url").toHttpUrlOrNull() ?: continue
            if (!url.isHttps || url.host != "github.com" || url.username.isNotEmpty() || url.password.isNotEmpty() ||
                !url.encodedPath.startsWith("/KohaPaws/Nullstrap/releases/download/")) continue
            val size = asset.optLong("size", 0L)
            if (size < 0 || size > MAX_APK_BYTES) continue
            return Asset(url.toString(), size)
        }
        return null
    }

    @Synchronized
    fun download(context: Context, source: Source, progress: (Int?) -> Unit): File {
        val endpoint = if (source == Source.STABLE) "$API/latest" else "$API/tags/debug-latest"
        val release = try {
            HTTPFetcher.getJson(endpoint, mapOf("User-Agent" to "Nullstrap/${BuildConfig.VERSION_NAME}")) as? JSONObject
        } catch (e: Exception) {
            throw IOException(if (source == Source.DEBUG) "Could not load the debug pre-release. It may not be published yet." else "Could not load the latest stable release.", e)
        } ?: throw IOException("GitHub returned an invalid release response.")
        val asset = selectAsset(source, release)
            ?: throw IOException(if (source == Source.DEBUG) "The debug pre-release has no usable APK yet." else "The stable release has no usable APK.")
        val directory = File(context.cacheDir, "updates")
        if (!directory.exists() && !directory.mkdirs()) throw IOException("Could not create the update directory.")
        val id = UUID.randomUUID().toString()
        val partial = File(directory, "partial-$id.apk")
        val complete = File(directory, "update-$id.apk")
        try {
            val request = Request.Builder().url(asset.url).header("User-Agent", "Nullstrap/${BuildConfig.VERSION_NAME}").build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("Download failed (HTTP ${response.code}).")
                val body = response.body ?: throw IOException("The update download was empty.")
                val length = body.contentLength()
                if (length > MAX_APK_BYTES) throw IOException("The update APK is too large.")
                var total = 0L
                body.byteStream().use { input ->
                    partial.outputStream().buffered().use { output ->
                        val buffer = ByteArray(32 * 1024)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > MAX_APK_BYTES) throw IOException("The update APK is too large.")
                            output.write(buffer, 0, count)
                            progress(if (length > 0) ((total * 100 / length).coerceIn(0, 100)).toInt() else null)
                        }
                    }
                }
                if (total == 0L || (length > 0 && total != length) || (asset.size > 0 && total != asset.size)) throw IOException("The update download was incomplete.")
            }
            verifyCompatible(context, partial)
            if (!partial.renameTo(complete)) throw IOException("Could not save the downloaded APK.")
            return complete
        } finally {
            if (partial.exists()) partial.delete()
        }
    }

    @Suppress("DEPRECATION")
    internal fun verifyCompatible(context: Context, apk: File) {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val manager = context.packageManager
        val archive = manager.getPackageArchiveInfo(apk.absolutePath, flags) ?: throw IOException("The downloaded file is not a valid APK.")
        if (archive.packageName != context.packageName) throw IOException("The APK belongs to a different app.")
        val installed = manager.getPackageInfo(context.packageName, flags)
        fun signers(info: PackageInfo): Set<String> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet() ?: emptySet()
        } else {
            info.signatures?.map { it.toCharsString() }?.toSet() ?: emptySet()
        }
        val installedSigners = signers(installed)
        if (installedSigners.isEmpty() || installedSigners != signers(archive)) throw IOException("The APK is signed with a different key and cannot update this installation.")
        val installedCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) installed.longVersionCode else installed.versionCode.toLong()
        val archiveCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) archive.longVersionCode else archive.versionCode.toLong()
        if (archiveCode < installedCode) throw IOException("The APK is older than the installed version and cannot be installed as an update.")
    }
}
