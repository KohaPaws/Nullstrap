package com.chevstrap.rbx

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.graphics.toColorInt
import androidx.lifecycle.lifecycleScope
import com.chevstrap.rbx.ui.components.FluentTheme
import com.chevstrap.rbx.ui.views.settings.pages.LauncherSampleUi
import com.chevstrap.rbx.utility.NullstrapApkUpdater
import com.chevstrap.rbx.utility.RootShell
import com.chevstrap.rbx.utility.UpdateCacheCleanup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Internal entry point for user-initiated update downloads and installation. */
class UpdateInstallerActivity : AppCompatActivity() {
    companion object {
        private const val EXTRA_SOURCE = "update_source"
        fun intent(context: Context, source: NullstrapApkUpdater.Source): Intent =
            Intent(context, UpdateInstallerActivity::class.java).putExtra(EXTRA_SOURCE, source.name)
    }

    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var action: TextView
    private var downloaded: File? = null
    private var cleanupToken: String? = null
    private var running: Job? = null
    private val main = Handler(Looper.getMainLooper())
    private val unknownSources = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (packageManager.canRequestPackageInstalls()) openAndroidInstaller()
        else showAction("Allow Nullstrap to install apps in Android settings, then try again.", "Try Android installer") { installWithAndroid() }
    }
    private val installer = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) UpdateCacheCleanup.schedule(applicationContext)
        else UpdateCacheCleanup.cancel(applicationContext, cleanupToken)
        cleanupToken = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cleanupToken = savedInstanceState?.getString("update_cleanup_token")
        val source = if (intent.getStringExtra(EXTRA_SOURCE) == NullstrapApkUpdater.Source.DEBUG.name) NullstrapApkUpdater.Source.DEBUG else NullstrapApkUpdater.Source.STABLE
        val inset = LauncherSampleUi.px(this, 24f)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(inset, inset, inset, inset)
            setBackgroundColor(FluentTheme.BG.toColorInt())
        }
        root.addView(LauncherSampleUi.label(this, if (source == NullstrapApkUpdater.Source.DEBUG) "Latest debug build" else "Update Nullstrap", 24f, FluentTheme.TEXT, true))
        status = LauncherSampleUi.label(this, "Preparing update…", 14f, FluentTheme.MUTED).apply { maxLines = 6 }
        root.addView(status, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = inset })
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { isIndeterminate = true; max = 100 }
        root.addView(progress, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LauncherSampleUi.px(this, 8f)).apply { topMargin = inset })
        action = LauncherSampleUi.smallButton(this, "Retry") { startDownload(source) }.apply { visibility = View.GONE }
        root.addView(action, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LauncherSampleUi.px(this, 48f)).apply { topMargin = inset })
        root.addView(LauncherSampleUi.smallButton(this, "Close") { finish() }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LauncherSampleUi.px(this, 48f)).apply { topMargin = LauncherSampleUi.px(this@UpdateInstallerActivity, 8f) })
        setContentView(root)
        val restoredName = savedInstanceState?.getString("downloaded_name")
        val restored = restoredName?.takeIf { it.matches(Regex("update-[a-f0-9-]+\\.apk")) }?.let { File(cacheDir, "updates/$it") }
        if (restored?.isFile == true) {
            downloaded = restored
            progress.visibility = View.GONE
            showAction("The update is ready to install.", "Open Android installer") { installWithAndroid() }
        } else startDownload(source)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("downloaded_name", downloaded?.takeIf { it.isFile }?.name)
        outState.putString("update_cleanup_token", cleanupToken)
        super.onSaveInstanceState(outState)
    }

    private fun startDownload(source: NullstrapApkUpdater.Source) {
        if (running?.isActive == true) return
        downloaded = null
        action.visibility = View.GONE
        progress.visibility = View.VISIBLE
        progress.isIndeterminate = true
        status.text = "Downloading update…"
        running = lifecycleScope.launch {
            try {
                var lastProgress = -1
                val apk = withContext(Dispatchers.IO) {
                    NullstrapApkUpdater.download(applicationContext, source) { percent ->
                        if (percent != null && percent != lastProgress) {
                            lastProgress = percent
                            main.post {
                                if (!isFinishing && !isDestroyed) {
                                    progress.isIndeterminate = false
                                    progress.progress = percent
                                    status.text = "Downloading update… $percent%"
                                }
                            }
                        }
                    }
                }
                downloaded = apk
                progress.visibility = View.GONE
                if (App.config.data.updateInstallMode == "root") installWithRoot(apk) else installWithAndroid()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                progress.visibility = View.GONE
                showAction(e.message ?: "Could not download the update.", "Retry") { startDownload(source) }
            }
        }
    }

    private suspend fun installWithRoot(apk: File) {
        status.text = "Installing with root…"
        val failure = withContext(Dispatchers.IO) {
            runCatching {
                val identity = RootShell.execAsNativeRoot("id", 15_000L)
                if (identity.exitCode != 0 || !identity.stdout.contains("uid=0")) throw IOException("Root access is unavailable.")
                val token = UpdateCacheCleanup.prepare(applicationContext, apk)
                try {
                    val result = RootShell.execAsNativeRoot("pm install -r ${RootShell.esc(apk.absolutePath)}", 120_000L)
                    if (result.exitCode != 0 || !result.stdout.contains("Success", ignoreCase = true)) {
                        throw IOException("Android rejected the root installation.")
                    }
                    UpdateCacheCleanup.schedule(applicationContext)
                } catch (e: Exception) {
                    UpdateCacheCleanup.cancel(applicationContext, token)
                    throw e
                }
            }.exceptionOrNull()
        }
        if (failure == null) {
            status.text = "Update installed. Reopen Nullstrap if it closes."
        } else {
            showAction("${failure.message ?: "Root installation failed."} You can use the Android installer instead.", "Use Android installer") { installWithAndroid() }
        }
    }

    private fun installWithAndroid() {
        if (downloaded?.isFile != true) {
            showAction("The downloaded APK is no longer available.", "Close") { finish() }
            return
        }
        if (!packageManager.canRequestPackageInstalls()) {
            try {
                status.text = "Allow Nullstrap to install apps, then return to continue."
                unknownSources.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            } catch (_: Exception) {
                showAction("Could not open Android's installation permission settings.", "Try again") { installWithAndroid() }
            }
            return
        }
        openAndroidInstaller()
    }

    private fun openAndroidInstaller() {
        val apk = downloaded ?: return
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.updatefiles", apk)
            val token = UpdateCacheCleanup.prepare(applicationContext, apk)
            cleanupToken = token
            val intent = Intent(Intent.ACTION_INSTALL_PACKAGE).setData(uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .putExtra(Intent.EXTRA_RETURN_RESULT, true)
            status.text = "Confirm the update in Android's installer."
            try {
                installer.launch(intent)
            } catch (_: ActivityNotFoundException) {
                installer.launch(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).putExtra(Intent.EXTRA_RETURN_RESULT, true))
            }
            showAction("Confirm the update in Android's installer.", "Open installer again") { openAndroidInstaller() }
        } catch (_: Exception) {
            UpdateCacheCleanup.cancel(applicationContext, cleanupToken)
            cleanupToken = null
            showAction("Could not open Android's installer.", "Try again") { openAndroidInstaller() }
        }
    }

    private fun showAction(message: String, label: String, callback: () -> Unit) {
        status.text = message
        action.text = label
        action.visibility = View.VISIBLE
        action.setOnClickListener { callback() }
    }
}
