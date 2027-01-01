package com.chevstrap.rbx.utility

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.chevstrap.rbx.R
import com.chevstrap.rbx.integrations.SessionToolsStore

class SessionReminderWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        if (!SessionToolsStore.isSessionActive(applicationContext)) return Result.success()
        val channelId = "session_tools"
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(channelId, "Session tools", NotificationManager.IMPORTANCE_DEFAULT))
        }
        val notification = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(R.drawable.ic_stat_chevstrap)
            .setContentTitle(applicationContext.getString(R.string.session_reminder_notification_title))
            .setContentText(applicationContext.getString(R.string.session_reminder_notification_body))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching { manager.notify(62_410, notification) }
        return Result.success()
    }
}
