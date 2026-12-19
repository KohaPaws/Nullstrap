package com.chevstrap.rbx.ui.views.settings.pages

import android.content.Context
import android.widget.LinearLayout
import com.chevstrap.rbx.App
import com.chevstrap.rbx.R
import com.chevstrap.rbx.ui.viewModels.MethodAction
import com.chevstrap.rbx.ui.viewModels.settings.pages.AboutViewModel

object AboutOne {

    private val viewModel = AboutViewModel()

    fun addEveryPresets(
        context: Context,
        parentLayout: LinearLayout?,
        fragment: AboutOneFragment
    ) {
        val parent = parentLayout ?: return

        fragment.addSection(parent, "NullStrap")
        fragment.addButton("GitHub repository", "KohaPaws/Nullstrap", MethodAction { viewModel.projectRepositoryPage() }, R.drawable.lucide_link_2)
        fragment.addButton("Discord server", App.DISCORD_SERVER_INVITE_LINK.removePrefix("https://"), MethodAction { viewModel.discordServerPage() }, R.drawable.lucide_link_2)

        fragment.addSection(parent, "Contributors")
        fragment.addContributor("Java", "Creator", "https://avatars.githubusercontent.com/u/220588862?v=4&s=96", MethodAction { viewModel.javaPage() })
        fragment.addContributor("mstudio45", "Contributor", "https://avatars.githubusercontent.com/u/69036065?v=4&s=96", MethodAction { viewModel.msPage() })
        fragment.addContributor("proto-pawz", "Larper, checking contributions, wife", "https://avatars.githubusercontent.com/u/140652522?v=4&s=96", MethodAction { viewModel.protoPawzPage() })
        
        fragment.addSection(parent, "Special thanks")
        fragment.addButton("Chevstrap", "Original project", MethodAction { viewModel.bsPage() }, R.drawable.lucide_gamepad_2)
        fragment.addButton("Bloxstrap contributors", "Inspiration and foundation", MethodAction { viewModel.bsPage() }, R.drawable.lucide_gamepad_2)
        fragment.addButton("RoValra", "APIs and server data", MethodAction { viewModel.roValraPage() }, R.drawable.lucide_link_2)
    }
}
