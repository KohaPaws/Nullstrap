package com.chevstrap.rbx.ui.views.settings.pages

import android.content.Context
import androidx.lifecycle.lifecycleScope
import com.chevstrap.rbx.App
import com.chevstrap.rbx.integrations.GameProfileRuntime
import com.chevstrap.rbx.ui.components.FluentTheme
import com.chevstrap.rbx.ui.views.customDialogs.FluentDialog
import com.chevstrap.rbx.utility.FlagTweaks
import com.chevstrap.rbx.utility.GameProfileAssignments
import com.chevstrap.rbx.utility.profiles.ProfileStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object GameProfileLauncher {
    fun launch(context: Context, placeId: Long, universeId: Long, title: String, join: () -> Boolean) {
        val profile = GameProfileAssignments.assignedProfile(universeId, placeId)
        if (profile == null) {
            if (!join()) showFailure(context, context.getString(com.chevstrap.rbx.R.string.game_profile_launch_failed, title))
            return
        }
        val activity = FluentDialog.activity(context) ?: return
        val body = LauncherSampleUi.label(activity,
            activity.getString(com.chevstrap.rbx.R.string.game_profile_confirm_body, profile.name),
            14f, FluentTheme.TEXT).apply {
            setPadding(LauncherSampleUi.px(context, 24f), 0, LauncherSampleUi.px(context, 24f), LauncherSampleUi.px(context, 18f))
        }
        FluentDialog.showContent(activity, activity.getString(com.chevstrap.rbx.R.string.game_profile_confirm_title, profile.name), body,
            activity.getString(com.chevstrap.rbx.R.string.game_profile_apply_join),
            secondaryText = activity.getString(com.chevstrap.rbx.R.string.game_profile_use_global), onPrimary = {
            activity.lifecycleScope.launch {
                val outcome = withContext(Dispatchers.IO) {
                    val tweaks = ProfileStore.tweaksFor(profile)
                    val applied = runCatching { FlagTweaks.apply(tweaks, profile.flags, "244") }
                        .getOrElse { FlagTweaks.ShellResult(false, it.message.orEmpty()) }
                    applied to if (applied.success) FlagTweaks.verifyApplied(tweaks, profile.flags, "244") else null
                }
                val applied = outcome.first
                val verified = outcome.second
                if (applied.success && verified?.success == true) {
                    activity.getSharedPreferences("fflag_apply_status", Context.MODE_PRIVATE).edit().remove("fingerprint").apply()
                    GameProfileRuntime.arm(activity, placeId, universeId)
                    if (!runCatching(join).getOrDefault(false)) {
                        withContext(Dispatchers.IO) { FlagTweaks.undoLastApply() }
                        GameProfileRuntime.clear(activity)
                        showFailure(activity, activity.getString(com.chevstrap.rbx.R.string.game_profile_launch_restored, title))
                    }
                } else if (applied.success) {
                    withContext(Dispatchers.IO) { FlagTweaks.undoLastApply() }
                    showFailure(activity, activity.getString(com.chevstrap.rbx.R.string.game_profile_verify_failed, profile.name, verified?.output.orEmpty()))
                } else showFailure(activity, activity.getString(com.chevstrap.rbx.R.string.game_profile_apply_failed, profile.name, applied.output))
            }
            true
        }, onSecondary = {
            if (!join()) showFailure(activity, activity.getString(com.chevstrap.rbx.R.string.game_profile_launch_failed, title))
        })
    }

    private fun showFailure(context: Context, message: String) {
        val activity = FluentDialog.activity(context) ?: return
        FluentDialog.showText(activity, "Game launch", message, "OK")
    }
}
