package com.chevstrap.rbx.integrations

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import chevstrap.preference.PrefsManager
import com.chevstrap.rbx.CustomWatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

/** The native library is downloaded only after explicit consent and verified before use. */
object DiscordSdkDownload {
    const val VERSION = "1.11.25943"
    private const val BASE = "https://github.com/KohaPaws/Nullstrap/releases/download/discord-sdk-1.11.25943"
    private val hashes = mapOf(
        "arm64-v8a" to "17e1b888e6f8857a77b02e80386fb5bfa2066a09800421e0516751b806a5284c",
        "armeabi-v7a" to "1551bb20710a16f7c0d71be2a1207725deb341cb2535ed47240aaf03994c8275",
        "x86" to "e85ac46347077da5279f73669f0f8fa7d065e8b51bc85a16cac42f2e13c7d085",
        "x86_64" to "94da308033f13a88f50b6907a5fccc02e9ae7a167d14eabae6bd12e42614dab2"
    )
    private val sizes = mapOf(
        "arm64-v8a" to 8_758_872L,
        "armeabi-v7a" to 5_605_080L,
        "x86" to 9_935_396L,
        "x86_64" to 9_408_816L
    )
    data class DownloadState(
        val running: Boolean = false,
        val bytes: Long = 0,
        val total: Long = -1,
        val verifying: Boolean = false,
        val error: String? = null
    )

    @Volatile
    var state = DownloadState()
        private set
    private val listeners = CopyOnWriteArrayList<(DownloadState) -> Unit>()
    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val busy = AtomicBoolean(false)
    private val http = OkHttpClient()

    fun addListener(listener: (DownloadState) -> Unit) {
        listeners.add(listener)
        listener(state)
    }

    fun removeListener(listener: (DownloadState) -> Unit) {
        listeners.remove(listener)
    }

    private fun publish(value: DownloadState) {
        state = value
        main.post {
            if (state == value) listeners.forEach { it(value) }
        }
    }

    fun expectedSize(abi: String?): Long? = sizes[abi]

    fun abi(): String? {
        val process64 = android.os.Process.is64Bit()
        return Build.SUPPORTED_ABIS.firstOrNull {
            it in hashes && (it == "arm64-v8a" || it == "x86_64") == process64
        }
    }
    private fun directory(context: Context) = File(context.filesDir, "discord-sdk")
    fun library(context: Context): File = File(directory(context), "libdiscord_partner_sdk.so")

    fun discordInstalled(context: Context): Boolean = DiscordClientApps.isSelectedInstalled(context)

    fun isInstalled(context: Context): Boolean =
        PrefsManager.isSdkInstalled() && library(context).isFile

    fun download(context: Context, done: (String?) -> Unit) {
        if (!busy.compareAndSet(false, true)) {
            done("An SDK download is already in progress.")
            return
        }
        val app = context.applicationContext
        publish(DownloadState(running = true, total = expectedSize(abi()) ?: -1))
        executor.execute {
            val error = try {
                val abi = abi() ?: error("This device architecture is not supported.")
                val dir = directory(app)
                check(dir.isDirectory || dir.mkdirs()) { "Could not create SDK directory." }
                val temporary = File(dir, "download.tmp")
                check(!temporary.exists() || temporary.delete()) { "Could not clear an incomplete download." }
                try {
                    val request = Request.Builder()
                        .url("$BASE/discord-sdk-$VERSION-$abi.so")
                        .build()
                    http.newCall(request).execute().use { response ->
                        check(response.isSuccessful) { "SDK download failed (HTTP ${response.code})." }
                        val body = response.body
                        check(body.contentLength() <= 12_000_000L) { "SDK file is too large." }
                        val expected = body.contentLength().takeIf { it > 0 } ?: expectedSize(abi) ?: -1
                        val digest = MessageDigest.getInstance("SHA-256")
                        var total = 0L
                        var lastUpdate = 0L
                        body.byteStream().use { input ->
                            temporary.outputStream().use { output ->
                                check(temporary.setReadOnly()) { "Could not protect the SDK file." }
                                val buffer = ByteArray(32 * 1024)
                                while (true) {
                                    val read = input.read(buffer)
                                    if (read < 0) break
                                    total += read
                                    check(total <= 12_000_000L) { "SDK file is too large." }
                                    digest.update(buffer, 0, read)
                                    output.write(buffer, 0, read)
                                    val now = android.os.SystemClock.elapsedRealtime()
                                    if (now - lastUpdate >= 100) {
                                        publish(DownloadState(running = true, bytes = total, total = expected))
                                        lastUpdate = now
                                    }
                                }
                            }
                        }
                        publish(DownloadState(running = true, bytes = total, total = expected, verifying = true))
                        val actual = digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
                        check(actual == hashes[abi]) { "SDK verification failed; nothing was installed." }
                        check(temporary.renameTo(library(app))) { "Could not install the SDK." }
                        PrefsManager.setSdkInstalled(true)
                    }
                } finally {
                    temporary.delete()
                }
                null
            } catch (e: Exception) {
                e.message ?: "Could not download the Discord SDK."
            }
            busy.set(false)
            publish(DownloadState(error = error))
            main.post { done(error) }
        }
    }

    fun uninstall(context: Context): Boolean {
        if (busy.get()) return false
        CustomWatcher.stopRpc()
        DiscordSocialPresence.stopForUninstall()
        val file = library(context)
        if (file.exists() && !file.delete()) return false
        PrefsManager.setSdkInstalled(false)
        RpcStatus.resetSessionState()
        return true
    }
}
