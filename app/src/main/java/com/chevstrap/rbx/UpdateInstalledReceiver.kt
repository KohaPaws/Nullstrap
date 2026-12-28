package com.chevstrap.rbx

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.chevstrap.rbx.utility.UpdateCacheCleanup

class UpdateInstalledReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val result = goAsync()
        UpdateCacheCleanup.schedule(context) { result.finish() }
    }
}
