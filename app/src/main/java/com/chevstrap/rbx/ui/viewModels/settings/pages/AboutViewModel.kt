package com.chevstrap.rbx.ui.viewModels.settings.pages

import com.chevstrap.rbx.App
import com.chevstrap.rbx.ui.viewModels.GlobalViewModel

class AboutViewModel {

    fun javaPage() {
        GlobalViewModel.openWebpage(
            App.appContext,
            CREATOR_PROFILE_URL
        )
    }
    
    fun msPage() {
        GlobalViewModel.openWebpage(
            App.appContext,
            MS_PROFILE_URL
        )
    }

    fun protoPawzPage() {
        GlobalViewModel.openWebpage(
            App.appContext,
            PROTO_PAWZ_PROFILE_URL
        )
    }

    fun roValraPage() {
        GlobalViewModel.openWebpage(
            App.appContext,
            ROVALRA_URL
        )
    }

    fun discordServerPage() {
        GlobalViewModel.openWebpage(
            App.appContext,
            App.DISCORD_SERVER_INVITE_LINK
        )
    }

    fun projectRepositoryPage() {
        GlobalViewModel.openWebpage(
            App.appContext,
            REPOSITORY_URL
        )
    }

    fun bsPage() {
        GlobalViewModel.openWebpage(
            App.appContext,
            "https://github.com/bloxstraplabs/bloxstrap/tree/main/Bloxstrap"
        )
    }

    companion object {
        private const val CREATOR_PROFILE_URL =
            "https://github.com/KohaPaws"

        private const val MS_PROFILE_URL =
            "https://github.com/mstudio45"

        private const val PROTO_PAWZ_PROFILE_URL =
            "https://github.com/proto-pawz"

        private const val ROVALRA_URL =
            "https://www.rovalra.com/"

        private const val REPOSITORY_URL =
            "https://github.com/KohaPaws/Nullstrap"
    }
}
