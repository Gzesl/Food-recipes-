package com.example.data.updater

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
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import com.example.data.preferences.SettingsStore
import java.util.concurrent.TimeUnit

/** Periodic background check for a newer GitHub release, posting a notification when found. */
class UpdateCheckWorker(
    private val appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val settingsStore = SettingsStore(appContext)
        val settings = settingsStore.getSnapshot()
        if (!settings.periodicUpdateEnabled) return Result.success()

        return when (val result = GitHubUpdater.checkLatestRelease()) {
            is UpdateCheckResult.UpdateAvailable -> {
                val release = result.release
                if (release.tagName != settings.notifiedTag) {
                    if (postUpdateNotification(appContext, release)) {
                        settingsStore.recordNotifiedTag(release.tagName)
                    }
                }
                settingsStore.recordUpdateCheck(release.tagName)
                Result.success()
            }
            is UpdateCheckResult.UpToDate -> {
                settingsStore.recordUpdateCheck("")
                Result.success()
            }
            is UpdateCheckResult.Error ->
                if (runAttemptCount < 3) Result.retry() else Result.success()
        }
    }

    companion object {
        private const val WORK_NAME = "wasfati_periodic_update_check"
        private const val CHANNEL_ID = "wasfati_updates"
        private const val NOTIFICATION_ID = 4201
        const val EXTRA_OPEN_UPDATE = "com.example.extra.OPEN_UPDATE"

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "تحديثات التطبيق",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "تنبيه عند توفر إصدار جديد من التطبيق"
                }
                context.getSystemService(NotificationManager::class.java)
                    ?.createNotificationChannel(channel)
            }
        }

        fun hasNotificationPermission(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED

        /** Returns true if the notification was posted. */
        fun postUpdateNotification(context: Context, release: ReleaseInfo): Boolean {
            if (!hasNotificationPermission(context)) return false
            ensureChannel(context)

            val openIntent = Intent(context, MainActivity::class.java).apply {
                putExtra(EXTRA_OPEN_UPDATE, true)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                1002,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_update)
                .setContentTitle("يتوفر تحديث جديد للتطبيق")
                .setContentText("الإصدار ${release.tagName} جاهز. اضغط لفتح التطبيق وتثبيته.")
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            return try {
                NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
                true
            } catch (_: SecurityException) {
                false
            }
        }

        fun cancelNotification(context: Context) {
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        }

        fun schedulePeriodicChecks(context: Context, enabled: Boolean) {
            val wm = WorkManager.getInstance(context)
            if (!enabled) {
                wm.cancelUniqueWork(WORK_NAME)
                return
            }
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(12, TimeUnit.HOURS)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                .build()

            // UPDATE keeps the existing schedule but applies the new interval to installs
            // that were previously scheduled every 24 hours.
            wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }
    }
}
