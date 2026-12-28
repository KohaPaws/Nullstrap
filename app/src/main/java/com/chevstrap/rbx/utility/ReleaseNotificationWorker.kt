package com.chevstrap.rbx.utility

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.chevstrap.rbx.App
import com.chevstrap.rbx.BuildConfig
import com.chevstrap.rbx.R
import com.chevstrap.rbx.UpdateInstallerActivity
import java.util.concurrent.TimeUnit

class ReleaseNotificationWorker(context: Context, parameters: WorkerParameters) : Worker(context, parameters) {
    override fun doWork(): Result {
        if (!App.config.data.checkNullstrapUpdates) return Result.success()
        val release = try {
            NullstrapUpdateChecker.latestRelease() ?: return Result.retry()
        } catch (error: Exception) {
            App.logger.writeException("ReleaseNotificationWorker::check", error)
            return Result.retry()
        }
        showIfNeeded(applicationContext, release)
        return Result.success()
    }

    companion object {
        private const val CHANNEL_ID = "nullstrap_release_updates"
        private const val NOTIFICATION_ID = 1030
        private const val PREFS = "release_notifications"
        private const val LAST_NOTIFIED = "last_notified_version"
        private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<ReleaseNotificationWorker>(6, TimeUnit.HOURS)
                .setConstraints(network)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "release_update_checks", ExistingPeriodicWorkPolicy.KEEP, request
            )
        }

        fun checkSoon(context: Context) {
            val request = OneTimeWorkRequestBuilder<ReleaseNotificationWorker>()
                .setConstraints(network)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "release_update_check_now", ExistingWorkPolicy.KEEP, request
            )
        }

        @Synchronized
        private fun showIfNeeded(context: Context, release: String) {
            if (!App.config.data.checkNullstrapUpdates) return
            val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (!NullstrapUpdateChecker.shouldNotify(release, BuildConfig.VERSION_NAME, preferences.getString(LAST_NOTIFIED, null))) return
            val manager = NotificationManagerCompat.from(context)
            if (!manager.areNotificationsEnabled()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return
            val systemManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            systemManager.createNotificationChannel(NotificationChannel(
                CHANNEL_ID, context.getString(R.string.release_notification_channel), NotificationManager.IMPORTANCE_DEFAULT
            ))
            if (systemManager.getNotificationChannel(CHANNEL_ID)?.importance == NotificationManager.IMPORTANCE_NONE) return
            val intent = UpdateInstallerActivity.intent(context, NullstrapApkUpdater.Source.STABLE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val pendingIntent = PendingIntent.getActivity(
                context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_chevstrap)
                .setContentTitle(context.getString(R.string.release_notification_title, release))
                .setContentText(context.getString(R.string.release_notification_text))
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            try {
                manager.notify(NOTIFICATION_ID, notification)
                preferences.edit().putString(LAST_NOTIFIED, release).apply()
            } catch (error: SecurityException) {
                App.logger.writeException("ReleaseNotificationWorker::notify", error)
            }
        }
    }
}
