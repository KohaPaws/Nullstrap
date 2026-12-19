package com.chevstrap.rbx.ui.viewModels.settings

import androidx.lifecycle.ViewModel
import com.chevstrap.rbx.App
import com.chevstrap.rbx.extensions.ResourceManagerEx
import com.chevstrap.rbx.R

class SettingsScreenViewModel : ViewModel() {

    companion object {
        const val PAGE_INTEGRATIONS = "Integrations"
        const val PAGE_FFLAGS = "FFlags"
        const val PAGE_LAUNCHER = "Launcher"
        const val PAGE_SETTINGS = "Settings"
        const val PAGE_ABOUT = "About"
        const val PAGE_LOGGED = "Logged"
        const val PAGE_LOGIN_WEB = "LoginWeb"
        const val PAGE_OAUTH_CALLBACK = "OAuthCallback"
        const val PAGE_LOGS = "Logs"
        const val PAGE_LOG_VIEWER = "LogViewer"
        const val PAGE_GAMES_HISTORY = "GamesHistory"
        const val PAGE_PLAYTIME = "Playtime"
    }

    var currentPage: String? = null
        private set

    var currentLogText: String? = null
        private set

    fun moveToPage(
        page: String,
        text: String? = null
    ): Boolean {

        setPage(page, text)
        return true
    }

    fun setPage(
        page: String?,
        text: String?,
    ): Boolean {

        if (page == currentPage) {
            return false
        }

        if (!isValidPage(page)) {
            return false
        }

        currentPage = page
        currentLogText = text

        return true
    }

    fun isValidPage(page: String?): Boolean {
        return when (page) {
            PAGE_INTEGRATIONS,
            PAGE_FFLAGS,
            PAGE_LAUNCHER,
            PAGE_SETTINGS,
            PAGE_ABOUT,
            PAGE_LOGGED,
            PAGE_LOGIN_WEB,
            PAGE_OAUTH_CALLBACK,
            PAGE_LOGS,
            PAGE_LOG_VIEWER,
            PAGE_GAMES_HISTORY,
            PAGE_PLAYTIME -> true

            else -> false
        }
    }

    fun getPageTitle(page: String): String {
        return when (page) {

            PAGE_INTEGRATIONS -> {
                ResourceManagerEx.getStringOrEmpty(
                    App.appContext,
                    R.string.menu_integrations_title
                )
            }

            PAGE_FFLAGS -> {
                ResourceManagerEx.getStringOrEmpty(
                    App.appContext,
                    R.string.menu_fflags_title
                )
            }

            PAGE_LAUNCHER -> {
                ResourceManagerEx.getStringOrEmpty(
                    App.appContext,
                    R.string.menu_behaviour_title
                )
            }

            PAGE_SETTINGS -> {
                "NullStrap"
            }

            PAGE_ABOUT -> {
                ResourceManagerEx.getStringOrEmpty(
                    App.appContext,
                    R.string.about_title
                )
            }

            PAGE_LOGGED -> {
                ResourceManagerEx.getStringOrEmpty(
                    App.appContext,
                    R.string.menu_discord_account_title
                )
            }

            PAGE_LOGIN_WEB -> {
                ResourceManagerEx.getStringOrEmpty(
                    App.appContext,
                    R.string.menu_discord_login_title
                )
            }

            PAGE_OAUTH_CALLBACK -> "Discord sign-in"

            PAGE_LOGS, PAGE_LOG_VIEWER -> {
                ResourceManagerEx.getStringOrEmpty(
                    App.appContext,
                    R.string.menu_logs_viewer_title
                )
            }

            PAGE_GAMES_HISTORY -> {
                ResourceManagerEx.getStringOrEmpty(
                    App.appContext,
                    R.string.menu_integrations_game_history_title
                )
            }

            PAGE_PLAYTIME -> "Playtime stats"

            else -> {
                throw IllegalArgumentException(
                    "Unknown page: $page"
                )
            }
        }
    }

    override fun onCleared() {
        super.onCleared()

        currentPage = null
        currentLogText = null
    }
}
