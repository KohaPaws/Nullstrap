package com.chevstrap.rbx

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.Settings
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts.GetContent
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.chevstrap.rbx.appDirectories.RobloxAccessMode
import com.chevstrap.rbx.appDirectories.RobloxClientData
import com.chevstrap.rbx.extensions.ResourceManagerEx
import com.chevstrap.rbx.integrations.DynamicIslandMonitor
import com.chevstrap.rbx.extensions.applySystemBarInsets
import com.chevstrap.rbx.models.persistable.ConfigData
import com.chevstrap.rbx.ui.Frontend
import com.chevstrap.rbx.ui.components.ResponsiveLayout
import com.chevstrap.rbx.ui.views.settings.pages.AboutOneFragment
import com.chevstrap.rbx.ui.views.settings.pages.AccountFragment
import com.chevstrap.rbx.ui.views.settings.pages.ChevstrapFragment
import com.chevstrap.rbx.ui.views.settings.pages.FFlagsFragment
import com.chevstrap.rbx.ui.views.settings.pages.LauncherHomeFragment
import com.chevstrap.rbx.ui.views.settings.pages.IntegrationsFragment
import com.chevstrap.rbx.ui.views.settings.pages.LogViewerFragment
import com.chevstrap.rbx.ui.views.settings.pages.LogsFragment
import com.chevstrap.rbx.ui.views.settings.pages.DiscordSdkFragment
import com.chevstrap.rbx.ui.views.settings.pages.DiscordOAuthCallbackFragment
import com.chevstrap.rbx.ui.views.settings.pages.GamesHistoryFragment
import com.chevstrap.rbx.ui.views.settings.pages.PlaytimeStatsFragment
import com.chevstrap.rbx.ui.views.settings.pages.SettingsHomeFragment
import com.chevstrap.rbx.ui.views.customDialogs.FluentDialog
import com.chevstrap.rbx.ui.views.settings.SettingsScreen
import com.chevstrap.rbx.ui.viewModels.settings.SettingsScreenViewModel
import com.chevstrap.rbx.utility.AppPermissions
import com.chevstrap.rbx.utility.DiscordAccount
import com.chevstrap.rbx.utility.DiscordOAuth
import com.chevstrap.rbx.utility.Notice
import com.chevstrap.rbx.utility.NoticeManager
import com.chevstrap.rbx.utility.NullstrapUpdateChecker
import com.chevstrap.rbx.utility.ReleaseNotificationWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class SettingsActivity : AppCompatActivity() {
    private val updateNotificationPermission = registerForActivityResult(RequestPermission()) { granted ->
        if (granted) ReleaseNotificationWorker.checkSoon(applicationContext)
    }
    private lateinit var viewModel: SettingsScreenViewModel

    private lateinit var settingsScreen: SettingsScreen

    lateinit var imagePickerLauncher: ActivityResultLauncher<String>

    private var overlayPermissionRequested = false
    private var updateCheckGeneration = 0
    private var updateWarningPending = false
    private var noticeCheckGeneration = 0
    private var noticeCheckPending = false
    private var unfinishedCheckGeneration = 0
    private var handledOAuthCallback: String? = null
    private var pendingPageTransition: Pair<String, String?>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.chevstrap.rbx.integrations.DiscordSocialPresence.initialize(this)

        setContentView(R.layout.settings)
        applySystemBarInsets()

        App.savedSettingsActivity = this
        App.savedMainActivity = this

        viewModel = ViewModelProvider(this)[
            SettingsScreenViewModel::class.java
        ]

        settingsScreen = SettingsScreen(
            this,
            viewModel
        )

        try {
            initialize()
            initializeLogic()
        } catch (e: Exception) {
            Toast.makeText(
                this,
                e.message,
                Toast.LENGTH_LONG
            ).show()
        }

        registerImagePicker()
        setupBackButton()
        updateWarningPending = savedInstanceState == null
        refreshUpdateIndicator()
        noticeCheckPending = savedInstanceState == null
        refreshNotice()
        handleOAuthCallbackIntent(intent)
        if (savedInstanceState == null) prepareUpdateNotifications()
    }

    fun prepareUpdateNotifications() {
        if (!App.config.data.checkNullstrapUpdates) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            AppPermissions.isDeclined(Manifest.permission.POST_NOTIFICATIONS)) {
            val preferences = getSharedPreferences("release_notifications", MODE_PRIVATE)
            if (!preferences.getBoolean("permission_requested", false)) {
                preferences.edit().putBoolean("permission_requested", true).apply()
                updateNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            ReleaseNotificationWorker.checkSoon(applicationContext)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOAuthCallbackIntent(intent)
    }

    private fun handleOAuthCallbackIntent(intent: Intent?) {
        val uri = intent?.data
        if (!DiscordOAuth.isOAuthCallback(uri)) return

        val callback = uri.toString()
        if (callback == handledOAuthCallback) return
        handledOAuthCallback = callback

        window.decorView.post {
            if (isFinishing || isDestroyed) return@post
            if (viewModel.currentPage == SettingsScreenViewModel.PAGE_OAUTH_CALLBACK) {
                viewModel.setPage(SettingsScreenViewModel.PAGE_LAUNCHER, null)
            }
            movePage(SettingsScreenViewModel.PAGE_OAUTH_CALLBACK, callback)
        }
    }

    fun refreshUpdateIndicator() {
        val indicator = findViewById<android.view.View>(R.id.update_available) ?: return
        val generation = ++updateCheckGeneration
        indicator.visibility = android.view.View.GONE
        indicator.setOnClickListener {
            installLatestRelease()
        }
        lifecycleScope.launch {
            val release = withContext(Dispatchers.IO) {
                try { NullstrapUpdateChecker.latestRelease() }
                catch (e: Exception) {
                    App.logger.writeException("SettingsActivity::checkUpdates", e)
                    null
                }
            }
            if (generation == updateCheckGeneration && !isFinishing && !isDestroyed) {
                val newer = release != null && NullstrapUpdateChecker.isNewer(release, BuildConfig.VERSION_NAME)
                indicator.visibility = if (newer && App.config.data.checkNullstrapUpdates) android.view.View.VISIBLE else android.view.View.GONE
                if (updateWarningPending) {
                    updateWarningPending = false
                    if (release != null) {
                        if (NullstrapUpdateChecker.isNewer(BuildConfig.VERSION_NAME, release)) checkUnfinishedBuild(release)
                        else if (newer && App.config.data.checkNullstrapUpdates) showUpdateWarning(release)
                    }
                }
            }
        }
    }

    private fun refreshNotice() {
        if (!noticeCheckPending) return
        noticeCheckPending = false
        val generation = ++noticeCheckGeneration
        lifecycleScope.launch {
            val notice = withContext(Dispatchers.IO) {
                NoticeManager.load(BuildConfig.VERSION_NAME)
            }
            if (generation != noticeCheckGeneration || isFinishing || isDestroyed) return@launch
            if (notice == null) {
                android.util.Log.d("NoticeManager", "No notice to show")
                return@launch
            }
            if (NoticeManager.wasShown(this@SettingsActivity, notice.fingerprint)) {
                android.util.Log.d("NoticeManager", "Notice already acknowledged")
                return@launch
            }
            android.util.Log.d("NoticeManager", "Showing notice")
            showNotice(notice)
        }
    }

    private fun showNotice(notice: Notice) {
        FluentDialog.showContent(
            activity = this,
            title = "${notice.kinds.joinToString(" + ")} - ${notice.release}",
            body = warningBody(notice.body).apply { setTextIsSelectable(true) },
            primaryText = "OK",
            onPrimary = {
                NoticeManager.markShown(this@SettingsActivity, notice.fingerprint)
                true
            }
        ).apply {
            setCancelable(false)
            setCanceledOnTouchOutside(false)
        }
    }

    private fun checkUnfinishedBuild(release: String) {
        val generation = ++unfinishedCheckGeneration
        if (!chevstrap.preference.PrefsManager.hasDiscordSession() ||
            chevstrap.preference.PrefsManager.isSdkMode()
        ) {
            showUnfinishedReleaseWarning(release, allowIgnore = true)
            return
        }
        lifecycleScope.launch {
            val header = withContext(Dispatchers.IO) {
                val token = runCatching { DiscordOAuth.ensureValidDiscordTokenSync() }.getOrDefault("")
                if (token.isBlank()) {
                    ""
                } else if (chevstrap.preference.PrefsManager.isOAuth2Mode()) {
                    "Bearer $token"
                } else {
                    token
                }
            }
            if (isFinishing || isDestroyed || generation != unfinishedCheckGeneration) return@launch
            if (header.isBlank()) {
                showUnfinishedVerificationError()
                return@launch
            }
            val id = withContext(Dispatchers.IO) {
                runCatching {
                    val connection = java.net.URL("https://discord.com/api/v10/users/@me").openConnection() as java.net.HttpURLConnection
                    try {
                        connection.connectTimeout = 10000
                        connection.readTimeout = 10000
                        connection.instanceFollowRedirects = false
                        connection.setRequestProperty("Authorization", header)
                        connection.setRequestProperty("User-Agent", "Nullstrap/${BuildConfig.VERSION_NAME}")
                        if (connection.responseCode != 200) null
                        else org.json.JSONObject(connection.inputStream.bufferedReader().use { it.readText() }).optString("id").takeIf { it.isNotBlank() && it.all(Char::isDigit) }
                    } finally { connection.disconnect() }
                }.getOrNull()
            }
            if (isFinishing || isDestroyed || generation != unfinishedCheckGeneration || header != chevstrap.preference.PrefsManager.getDiscordAuthorizationHeader()) return@launch
            when {
                id == null -> showUnfinishedVerificationError()
                NullstrapUpdateChecker.isPreviewTester(id) -> showUnfinishedTesterWarning(id)
                else -> showUnfinishedReleaseWarning(release, allowIgnore = false)
            }
        }
    }

    private fun warningBody(text: String) = android.widget.TextView(this).apply {
        this.text = text
        textSize = 14f
        setTextColor(android.graphics.Color.parseColor(com.chevstrap.rbx.ui.components.FluentTheme.TEXT))
        setPadding(24.dp(), 0, 24.dp(), 20.dp())
    }

    private fun showUnfinishedReleaseWarning(release: String, allowIgnore: Boolean) {
        FluentDialog.showContent(
            activity = this,
            title = "Unfinished build",
            body = warningBody("This version (${BuildConfig.VERSION_NAME}) is newer than the latest release ($release). Get the latest release${if (allowIgnore) " or ignore this warning" else ""}."),
            primaryText = "Get latest release",
            secondaryText = if (allowIgnore) "Ignore" else null,
            onPrimary = { installLatestRelease() },
            onSecondary = {}
        ).apply { setCancelable(false); setCanceledOnTouchOutside(false) }
    }

    private fun showUnfinishedVerificationError() {
        val preferences = getSharedPreferences("unfinished_build_warning", MODE_PRIVATE)
        if (preferences.getBoolean("hide_verification_error", false)) return
        FluentDialog.showContent(
            activity = this,
            title = "Could not verify Discord",
            body = warningBody("Discord account verification failed. You can ignore this warning or get the latest release."),
            primaryText = "Ignore",
            secondaryText = "Get latest release",
            onPrimary = {
                preferences.edit().putBoolean("hide_verification_error", true).apply()
                true
            },
            onSecondary = { installLatestRelease() }
        ).apply { setCancelable(false); setCanceledOnTouchOutside(false) }
    }

    private fun showUnfinishedTesterWarning(id: String) {
        val preferences = getSharedPreferences("unfinished_build_warning", MODE_PRIVATE)
        if (preferences.getBoolean(id, false)) return
        FluentDialog.showContent(
            activity = this,
            title = "Unfinished build",
            body = warningBody("You are using an unfinished build of Nullstrap. Features may be incomplete or unstable."),
            primaryText = "OK",
            secondaryText = "Never show this again",
            onPrimary = { true },
            onSecondary = { preferences.edit().putBoolean(id, true).apply() }
        )
    }

    private fun installLatestRelease(): Boolean = try {
        startActivity(UpdateInstallerActivity.intent(this, com.chevstrap.rbx.utility.NullstrapApkUpdater.Source.STABLE))
        true
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(this, "Could not open the update installer", Toast.LENGTH_SHORT).show()
        false
    }

    private fun showUpdateWarning(release: String) {
        val preferences = getSharedPreferences("update_warning", MODE_PRIVATE)
        val ignoredRelease = preferences.getString("release", null)
        val ignored = if (ignoredRelease == release) preferences.getInt("ignore_count", 0) else 0
        if (!NullstrapUpdateChecker.shouldShowWarning(release, ignoredRelease, ignored)) return
        val body = android.widget.TextView(this).apply {
            text = "Nullstrap $release is available. You are using ${BuildConfig.VERSION_NAME}. Update to get the latest improvements and fixes."
            textSize = 14f
            setTextColor(android.graphics.Color.parseColor(com.chevstrap.rbx.ui.components.FluentTheme.TEXT))
            setPadding(24.dp(), 0, 24.dp(), 20.dp())
        }
        FluentDialog.showContent(
            activity = this,
            title = "Update available",
            body = body,
            primaryText = "Update",
            secondaryText = "Ignore",
            onPrimary = {
                if (installLatestRelease()) {
                    preferences.edit().remove("release").remove("ignore_count").apply()
                    true
                } else false
            },
            onSecondary = {
                preferences.edit().putString("release", release).putInt("ignore_count", ignored + 1).apply()
            }
        ).apply {
            setCancelable(false)
            setCanceledOnTouchOutside(false)
        }
    }

    fun refreshAppearance() {
        settingsScreen.updateTheme(App.config.data.appThemeInApp) {
            refreshCurrentPage()
        }
    }

    private fun initialize() {
        Installer().handleUpgrades()
        settingsScreen.initialize()
        setupButtons()
    }

    private fun setupButtons() {

        settingsScreen
            .getContentContainer()

        findViewById<android.widget.ImageView>(R.id.imageview_search)?.setOnClickListener {
            if (com.chevstrap.rbx.ui.components.FluentTheme.compactGuiEnabled) {
                showCompactSearch()
                return@setOnClickListener
            }
            val pages = arrayOf(
                SettingsScreenViewModel.PAGE_LAUNCHER,
                SettingsScreenViewModel.PAGE_FFLAGS,
                SettingsScreenViewModel.PAGE_SETTINGS,
                SettingsScreenViewModel.PAGE_ABOUT
            )
            val labels = arrayOf(
                getString(R.string.menu_nav_launcher),
                getString(R.string.menu_fflags_title),
                getString(R.string.menu_settings_title),
                getString(R.string.about_title)
            )
            FluentDialog.showList(
                activity = this,
                title = "Search pages",
                items = labels.mapIndexed { index, label ->
                    FluentDialog.Item(
                        title = label,
                        onClick = { movePage(pages[index]) }
                    )
                },
                closeText = getString(R.string.common_close),
                icon = R.drawable.lucide_search
            )
        }

        findViewById<android.widget.LinearLayout>(
            R.id.button_close
        )?.setOnClickListener {
            showMessageBoxUnsavedChanges()
        }

        findViewById<android.widget.LinearLayout>(
            R.id.button_save
        )?.setOnClickListener {
            if (com.chevstrap.rbx.ui.components.FluentTheme.compactGuiEnabled) {
                try {
                    App.config.save()
                    android.widget.Toast.makeText(this, R.string.compact_settings_saved, android.widget.Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    App.logger.writeException("SettingsActivity::save", e)
                    android.widget.Toast.makeText(this, R.string.compact_settings_save_failed, android.widget.Toast.LENGTH_LONG).show()
                }
            } else App.config.save()
        }

        findViewById<android.widget.LinearLayout>(
            R.id.button_saveandlaunch
        )?.setOnClickListener {
            launchClient()
        }
    }

    private fun showCompactSearch() {
        val destinations = listOf(
            Triple(getString(R.string.menu_nav_launcher), SettingsScreenViewModel.PAGE_LAUNCHER, listOf("menu_behaviour_preferred_")),
            Triple(getString(R.string.menu_integrations_title), SettingsScreenViewModel.PAGE_INTEGRATIONS, listOf("menu_integrations_")),
            Triple(getString(R.string.menu_fflags_title), SettingsScreenViewModel.PAGE_FFLAGS, listOf("menu_fflags_")),
            Triple(getString(R.string.menu_settings_title), SettingsScreenViewModel.PAGE_SETTINGS, listOf("menu_settings_", "settings_", "menu_behaviour_"))
        )
        val items = mutableListOf<Triple<String, String, String>>()
        destinations.forEach { (label, page, prefixes) ->
            items.add(Triple(label, label, page))
            R.string::class.java.fields.forEach { field ->
                if (field.name.endsWith("_title") && !field.name.startsWith("menu_integrations_rovalra_") && field.name != "menu_integrations_game_history_title" && prefixes.any { field.name.startsWith(it) }) {
                    val title = runCatching { getString(field.getInt(null)) }.getOrNull()
                    if (!title.isNullOrBlank() && '%' !in title) items.add(Triple(title, label, page))
                }
            }
        }
        items.add(Triple(getString(R.string.menu_integrations_rovalra_underrated_title), getString(R.string.menu_nav_launcher), SettingsScreenViewModel.PAGE_LAUNCHER))
        items.add(Triple(getString(R.string.menu_integrations_game_history_title), getString(R.string.menu_nav_launcher), SettingsScreenViewModel.PAGE_LAUNCHER))
        listOf(R.string.menu_integrations_rovalra_datacenters_title, R.string.menu_integrations_rovalra_server_counts_title).forEach {
            items.add(Triple(getString(it), getString(R.string.menu_settings_title), SettingsScreenViewModel.PAGE_SETTINGS))
        }
        val body = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(24.dp(), 0, 24.dp(), 12.dp())
        }
        val results = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.VERTICAL }
        var dialog: android.app.Dialog? = null
        fun render(query: String) {
            results.removeAllViews()
            val matches = items.distinctBy { it.first to it.third }
                .filter { query.isBlank() || it.first.contains(query, true) || it.second.contains(query, true) }
                .take(50)
            if (matches.isEmpty()) results.addView(com.chevstrap.rbx.ui.views.settings.pages.LauncherSampleUi.label(this, getString(R.string.compact_search_empty), 14f, com.chevstrap.rbx.ui.components.FluentTheme.MUTED))
            matches.forEach { (title, category, page) ->
                results.addView(com.chevstrap.rbx.ui.views.settings.pages.LauncherSampleUi.row(this, title, category, null, null, onClick = {
                    dialog?.dismiss()
                    movePage(page)
                }))
            }
        }
        body.addView(com.chevstrap.rbx.ui.views.settings.pages.LauncherSampleUi.searchField(this, getString(R.string.compact_search_hint)) { render(it.trim()) })
        body.addView(results)
        render("")
        dialog = FluentDialog.showContent(this, getString(R.string.compact_search_title), body, getString(android.R.string.cancel), subtitle = getString(R.string.compact_search_description))
    }

    private fun Int.dp(): Int = (this * resources.displayMetrics.density + 0.5f).toInt()

    private fun launchClient() {

        try {

            App.config.save()

            val args = arrayOf("-client")

            val launchSettings =
                LaunchSettings(args)

            val launchHandler =
                LaunchHandler(launchSettings)

            launchHandler.setFragmentManager(
                supportFragmentManager
            )

            launchHandler.run()

        } catch (e: Exception) {

            Toast.makeText(
                this,
                e.message ?: "Failed to launch",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun initializeLogic() {
        val config = resources.configuration

        App.isSmallMode =
            ResponsiveLayout.isSmallMode(config)

        settingsScreen.updateSmallMode(
            App.isSmallMode
        )

        setupListeners()
        checkFirst()

        if (CustomWatcher.isWatchingEnabled()) {
            WatcherService.start(applicationContext)
            CustomWatcher.resumeRpc()
        }

        settingsScreen.updateTheme(
            App.config.data.appThemeInApp
        ) {
            window.decorView.post {
                if (!isFinishing && !isDestroyed) {
                    movePage(
                        SettingsScreenViewModel.PAGE_LAUNCHER
                    )
                }
            }
        }
    }

    private fun setupListeners() {
        App.addSmallModeListener(
            smallModeListener
        )

        App.config.listen(ConfigData::appThemeInApp) { value ->
            runOnUiThread {
                settingsScreen.updateTheme(value) {
                    refreshCurrentPage()
                }
            }
        }

        App.config.listen(ConfigData::backgroundImageUri) { _ ->
            runOnUiThread {
                settingsScreen.updateTheme(App.config.data.appThemeInApp) {
                    refreshCurrentPage()
                }
            }
        }

    }

    private val smallModeListener:
            (Boolean) -> Unit = { isSmall ->

        runOnUiThread {
            settingsScreen.updateSmallMode(
                isSmall
            )
        }
    }

    override fun onConfigurationChanged(
        newConfig: Configuration
    ) {

        super.onConfigurationChanged(
            newConfig
        )

        val newSmallMode =
            ResponsiveLayout.isSmallMode(
                newConfig
            )

        App.isSmallMode =
            newSmallMode

        settingsScreen.updateSmallMode(
            newSmallMode
        )
    }

    fun openDiscordAccount() {
        movePage(
            if (chevstrap.preference.PrefsManager.isSdkMode()) SettingsScreenViewModel.PAGE_LOGIN_WEB
            else if (DiscordAccount.isSignedIn) SettingsScreenViewModel.PAGE_LOGGED
            else SettingsScreenViewModel.PAGE_LOGIN_WEB
        )
    }

    fun movePage(whatPage: String) {
        movePage(
            whatPage,
            false,
            null
        )
    }

    fun movePage(
        whatPage: String,
        text: String?
    ) {
        movePage(
            whatPage,
            false,
            text
        )
    }

    fun movePage(
        whatPage: String,
        backPage: Boolean,
        text: String?
    ) {

        try {

            if (
                backPage &&
                viewModel.currentPage == whatPage
            ) {
                viewModel.setPage(
                    null,
                    null
                )
            }

            if (
                !viewModel.moveToPage(
                    whatPage,
                    text
                )
            ) {
                return
            }

            settingsScreen
                .getContentContainer()
                ?.animate()
                ?.alpha(0f)
                ?.setDuration(120L)
                ?.withEndAction {
                    proceedToNextPage(
                        whatPage,
                        text
                    )
                }
                ?.start()
                ?: proceedToNextPage(whatPage, text)

        } catch (e: Exception) {

            Frontend.showExceptionDialog(
                App.savedFragmentActivity,
                ResourceManagerEx.getStringOrEmpty(
                    App.appContext,
                    R.string.dialog_failed_to_navigate_to_a_page
                ),
                e
            )
        }
    }

    private fun proceedToNextPage(
        whatPage: String,
        text: String?
    ) {
        if (isFinishing || isDestroyed || viewModel.currentPage != whatPage) return
        if (supportFragmentManager.isStateSaved) {
            pendingPageTransition = whatPage to text
            return
        }
        pendingPageTransition = null

        val fragment = try {

            createFragment(
                whatPage,
                text
            )

        } catch (e: Exception) {

            Frontend.showExceptionDialog(
                App.savedFragmentActivity,
                ResourceManagerEx.getStringOrEmpty(
                    App.appContext,
                    R.string.dialog_failed_to_navigate_to_a_page
                ),
                e
            )

            return
        }

        com.chevstrap.rbx.integrations.NullstrapFocusedPresence.setPage(this, presencePageTitle(whatPage))
        settingsScreen.setPageTitle(
            viewModel.getPageTitle(whatPage)
        )

        supportFragmentManager
            .beginTransaction()
            .replace(
                R.id.linear20,
                fragment
            )
            .runOnCommit {

                settingsScreen.refreshCurrentButton()

                val content =
                    settingsScreen.getContentContainer()

                if (!com.chevstrap.rbx.ui.components.FluentTheme.compactGuiEnabled) settingsScreen.fadeIn(content)
                settingsScreen.animatePage(content)
            }
            .commit()
    }

    private fun refreshCurrentPage() {

        val page =
            viewModel.currentPage ?: return

        val fragment = try {

            createFragment(
                page,
                viewModel.currentLogText
            )

        } catch (e: Exception) {
            Frontend.showExceptionDialog(
                App.savedFragmentActivity,
                ResourceManagerEx.getStringOrEmpty(
                    App.appContext,
                    R.string.dialog_failed_to_refresh_page
                ),
                e
            )

            return
        }

        supportFragmentManager
            .beginTransaction()
            .replace(
                R.id.linear20,
                fragment
            )
            .runOnCommit {

                settingsScreen.refreshCurrentButton()
                settingsScreen.updateAllButtons()

                val content =
                    settingsScreen.getContentContainer()

                if (!com.chevstrap.rbx.ui.components.FluentTheme.compactGuiEnabled) settingsScreen.fadeIn(content)
                settingsScreen.animatePage(content)
            }
            .commit()
    }

    fun refreshCompactGui() {
        settingsScreen.updateTheme(App.config.data.appThemeInApp) {
            refreshCurrentPage()
        }
    }

    private fun createFragment(
        page: String,
        text: String? = null
    ): androidx.fragment.app.Fragment {

        return when (page) {

            SettingsScreenViewModel.PAGE_INTEGRATIONS ->
                if (com.chevstrap.rbx.ui.components.FluentTheme.compactGuiEnabled) LauncherHomeFragment.integrationsPage() else IntegrationsFragment()


            SettingsScreenViewModel.PAGE_FFLAGS ->
                FFlagsFragment()

            SettingsScreenViewModel.PAGE_LAUNCHER ->
                LauncherHomeFragment()

            SettingsScreenViewModel.PAGE_SETTINGS ->
                SettingsHomeFragment()

            SettingsScreenViewModel.PAGE_ABOUT ->
                AboutOneFragment()

            SettingsScreenViewModel.PAGE_LOGGED ->
                AccountFragment()

            SettingsScreenViewModel.PAGE_LOGIN_WEB ->
                DiscordSdkFragment()

            SettingsScreenViewModel.PAGE_OAUTH_CALLBACK ->
                DiscordOAuthCallbackFragment.newInstance(text.orEmpty())

            SettingsScreenViewModel.PAGE_GAMES_HISTORY ->
                GamesHistoryFragment()

            SettingsScreenViewModel.PAGE_PLAYTIME ->
                PlaytimeStatsFragment()

            SettingsScreenViewModel.PAGE_LOGS -> LogsFragment()

            SettingsScreenViewModel.PAGE_LOG_VIEWER ->
                LogViewerFragment.newInstance(
                    text.orEmpty()
                )

            else ->
                throw IllegalArgumentException(
                    "Unknown page: $page"
                )
        }
    }

    fun handleImagePicker() {
        val intent = Intent(
            Intent.ACTION_OPEN_DOCUMENT
        ).apply {
            addCategory(
                Intent.CATEGORY_OPENABLE
            )

            type = "image/*"

            flags =
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
        }

        imagePickerLauncher.launch(
            intent.type
        )
    }

    fun saveImageAndUpdateState(
        uri: Uri?
    ) {

        if (uri == null) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {

            lifecycleScope.launch {

                saveImageAsync(uri)

                settingsScreen.updateTheme(
                    App.config.data.appThemeInApp
                ) {
                    refreshCurrentPage()
                }
            }

        } else {

            lifecycleScope.launch {

                if (!AppPermissions.request(
                        this@SettingsActivity,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE
                    )
                ) {
                    return@launch
                }

                saveImageAsync(uri)

                settingsScreen.updateTheme(
                    App.config.data.appThemeInApp
                ) {
                    refreshCurrentPage()
                }
            }
        }
    }

    private suspend fun saveImageAsync(
        uri: Uri
    ) {

            val folder =
                File(Paths.localAppData)

        if (!folder.exists()) {
            folder.mkdirs()
        }

        val targetFile =
            File(folder, "background.png")

        try {

            contentResolver
                .openInputStream(uri)
                ?.use { input ->

                    FileOutputStream(
                        targetFile
                    ).use { output ->
                        input.copyTo(output)
                    }
                }

            App.config.data.backgroundImageUri =
                targetFile.absolutePath

            App.config.save()

        } catch (e: Exception) {

            Frontend.showExceptionDialog(
                App.savedFragmentActivity,
                ResourceManagerEx.getStringOrEmpty(
                    App.appContext,
                    R.string.dialog_failed_to_save_background
                ),
                e
            )
        }
    }

    fun removeBackgroundImage(): Boolean {

        return try {

            val file =
                File(
                    Paths.localAppData,
                    "background.png"
                )

            if (file.exists()) {
                file.delete()
                App.config.checkForChanges()
            } else {
                true
            }

        } catch (_: Exception) {
            false
        }
    }

    private fun checkFirst() {
        val robloxData =
            RobloxClientData()

        val directSuccess = try {
            robloxData.isDirectAccessAvailable()
        } catch (_: Exception) {
            false
        }

        if (directSuccess) {
            App.logger.writeLine("SettingsActivity::checkFirst", "Roblox directory accessible directly (${RobloxAccessMode.DIRECT})")
            return
        }

        Thread {
            val mode = try {
                robloxData.getAccessMode()
            } catch (e: Exception) {
                App.logger.writeException("SettingsActivity::checkFirst", e)
                RobloxAccessMode.NONE
            }

            App.logger.writeLine("SettingsActivity::checkFirst", "Roblox access mode: $mode")

            if (mode != RobloxAccessMode.NONE) return@Thread

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                Frontend.showMessageBoxWithRunnable(
                    this,
                    ResourceManagerEx.getStringOrEmpty(
                        App.appContext,
                        R.string.dialog_access_to_roblox_directories_is_blocked
                    ) +
                            " " + App.PROJECT_WIKI,
                    false,
                    { finish() },
                    null,
                    if (App.config.data.useRootAccess) getString(R.string.dialog_disable_root) to Runnable { disableRootAccess() } else getString(R.string.common_continue) to Runnable { }
                )
            }
        }.start()
    }

    private fun disableRootAccess() {
        App.config.data.useRootAccess = false
        App.config.save()
        App.logger.writeLine("SettingsActivity::disableRootAccess", "Root access disabled from blocked access dialog")
        viewModel.currentPage?.let { movePage(it) }
    }

    private fun setupBackButton() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {

                override fun handleOnBackPressed() {

                    when (viewModel.currentPage) {

                        SettingsScreenViewModel.PAGE_LOG_VIEWER -> movePage(SettingsScreenViewModel.PAGE_LOGS)

                        SettingsScreenViewModel.PAGE_LOGS -> movePage(SettingsScreenViewModel.PAGE_SETTINGS)

                        SettingsScreenViewModel.PAGE_LOGIN_WEB,
                        SettingsScreenViewModel.PAGE_OAUTH_CALLBACK,
                        SettingsScreenViewModel.PAGE_GAMES_HISTORY -> movePage(SettingsScreenViewModel.PAGE_LAUNCHER)
                        SettingsScreenViewModel.PAGE_PLAYTIME -> movePage(SettingsScreenViewModel.PAGE_GAMES_HISTORY)

                        SettingsScreenViewModel.PAGE_LOGGED -> movePage(SettingsScreenViewModel.PAGE_LAUNCHER)

                        SettingsScreenViewModel.PAGE_ABOUT ->
                            movePage(
                                SettingsScreenViewModel.PAGE_SETTINGS
                            )

                        else ->
                            showMessageBoxUnsavedChanges()
                    }
                }
            }
        )
    }

    private fun registerImagePicker() {

        imagePickerLauncher =
            registerForActivityResult(
                GetContent()
            ) { uri ->

                saveImageAndUpdateState(uri)
            }

    }

    fun requestOverlayPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        if (Settings.canDrawOverlays(this)) return

        overlayPermissionRequested = true

        Frontend.showMessageBoxWithRunnable(
            App.savedFragmentActivity,
            ResourceManagerEx.getStringOrEmpty(
                App.appContext,
                R.string.dialog_feature_requires_overlay_permission
            ),
            true,
            {
                try {
                    startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:$packageName")
                        )
                    )
                } catch (_: ActivityNotFoundException) {
                    overlayPermissionRequested = false

                    Frontend.showMessageBox(
                        App.savedFragmentActivity,
                        ResourceManagerEx.getStringOrEmpty(
                            App.appContext,
                            R.string.dialog_feature_requires_overlay_permission
                        )
                    )
                }
            },
            {
                overlayPermissionRequested = false
            }
        )
    }

    fun requestNotificationListenerAccess() {
        try {
            startActivity(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            )
        } catch (_: ActivityNotFoundException) {
            Frontend.showMessageBox(
                App.savedFragmentActivity,
                ResourceManagerEx.getStringOrEmpty(
                    App.appContext,
                    R.string.dialog_feature_requires_notification_access
                )
            )
        }
    }

    override fun onPause() {
        com.chevstrap.rbx.integrations.NullstrapFocusedPresence.setFocus(this, false, "")
        App.saveConfigIfChanged()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()

        if (App.config.data.showGameActivity) {
            CustomWatcher.resumeRpc()
        }

        if (App.config.data.dynamicIslandEnabled) {
            DynamicIslandMonitor.refresh(applicationContext)
        }

        if (overlayPermissionRequested) {
            overlayPermissionRequested = false
            try {
                refreshCurrentPage()
            } catch (_: Exception) {
            }
        }
    }

    private fun presencePageTitle(page: String?): String = when (page) {
        null -> "Launcher"
        SettingsScreenViewModel.PAGE_SETTINGS -> "Settings"
        else -> viewModel.getPageTitle(page).ifBlank { page }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        com.chevstrap.rbx.integrations.NullstrapFocusedPresence.setFocus(this, hasFocus, presencePageTitle(viewModel.currentPage))
    }

    override fun onPostResume() {
        super.onPostResume()
        pendingPageTransition?.let { (page, text) -> proceedToNextPage(page, text) }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(
            requestCode,
            permissions,
            grantResults
        )

        AppPermissions.handleResult(
            requestCode,
            grantResults
        )
    }

    fun showMessageBoxUnsavedChanges() {
        App.saveConfigIfChanged()
        finish()
    }

    override fun onDestroy() {

        if (App.savedSettingsActivity === this) {
            App.savedSettingsActivity = null
        }

        App.config.clearListeners()
        App.removeSmallModeListener(
            smallModeListener
        )

        settingsScreen.clear()

        if (!isChangingConfigurations) {
            CustomWatcher.stopRpc()

            if (!CustomWatcher.isWatchingEnabled()) {
                CustomWatcher.getInstance().dispose()
            }
        }

        super.onDestroy()
    }
}
