package com.chevstrap.rbx

import android.content.res.Configuration
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import chevstrap.preference.PrefsManager
import com.chevstrap.rbx.appDirectories.RobloxAccessMode
import com.chevstrap.rbx.appDirectories.RobloxClientData
import com.chevstrap.rbx.extensions.ResourceManagerEx
import com.chevstrap.rbx.extensions.applySystemBarInsets
import com.chevstrap.rbx.ui.Frontend
import com.chevstrap.rbx.ui.components.ResponsiveLayout
import com.chevstrap.rbx.ui.views.main.MainMenuScreen
import com.chevstrap.rbx.ui.viewModels.main.MainMenuScreenViewModel

class MainActivity : AppCompatActivity() {

    private val viewModel =
        MainMenuScreenViewModel()

    private lateinit var ui: MainMenuScreen

    override fun onCreate(
        savedInstanceState: Bundle?
    ) {
        super.onCreate(savedInstanceState)

        try {
            setContentView(R.layout.main)
            applySystemBarInsets()
            App.savedMainActivity = this

            ui = MainMenuScreen(
                this,
                viewModel
            )

            initialize()
            initializeLogic()

        } catch (e: Exception) {
            Toast.makeText(
                this,
                e.message,
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onResume() {
        super.onResume()

        if (App.config.data.showGameActivity) {
            CustomWatcher.resumeRpc()
        }
    }

    override fun onDestroy() {
        removeSmallModeListener()

        super.onDestroy()
    }

    private fun initialize() {
        ui.initialize()
    }

    override fun onConfigurationChanged(
        newConfig: Configuration
    ) {
        super.onConfigurationChanged(newConfig)

        App.isSmallMode =
            ResponsiveLayout.isSmallMode(newConfig)
    }

    private val smallModeListener: (Boolean) -> Unit =
        { isSmallMode ->
            ui.updateLayoutOrientation(
                isSmallMode
            )
        }

    private fun setupSmallModeListener() {
        App.addSmallModeListener(
            smallModeListener
        )
    }

    private fun removeSmallModeListener() {
        App.removeSmallModeListener(
            smallModeListener
        )
    }

    private fun initializeLogic() {
        App.isSmallMode =
            ui.isSmallMode()

        ui.updateLayoutOrientation(
            App.isSmallMode
        )

        PrefsManager.initialize(applicationContext)
        setupSmallModeListener()
        checkFirst()

        if (CustomWatcher.isWatchingEnabled()) {
            WatcherService.start(applicationContext)
            CustomWatcher.resumeRpc()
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
            App.logger.writeLine("MainActivity::checkFirst", "Roblox directory accessible directly (${RobloxAccessMode.DIRECT})")
            return
        }

        Thread {
            val mode = try {
                robloxData.getAccessMode()
            } catch (e: Exception) {
                App.logger.writeException("MainActivity::checkFirst", e)
                RobloxAccessMode.NONE
            }

            App.logger.writeLine("MainActivity::checkFirst", "Roblox access mode: $mode")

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

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        com.chevstrap.rbx.integrations.NullstrapFocusedPresence.setFocus(this, hasFocus, "Launcher")
    }

    override fun onPause() {
        com.chevstrap.rbx.integrations.NullstrapFocusedPresence.setFocus(this, false, "")
        super.onPause()
    }

    private fun disableRootAccess() {
        App.config.data.useRootAccess = false
        App.config.save()
        App.logger.writeLine("MainActivity::disableRootAccess", "Root access disabled from blocked access dialog")
    }
}
