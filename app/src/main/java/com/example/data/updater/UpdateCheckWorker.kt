package com.example.data.updater

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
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

class UpdateCheckWorker(
    private val appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val settingsStore = SettingsStore(appContext)
        val settings = settingsStore.getSnapshot()
        if (!settings.periodicUpdateEnabled) return Result.success()

        return when (val result = GitHubUpdater.checkLatestRelease(settings.githubOwner, settings.githubRepo)) {
            is UpdateCheckResult.UpdateAvailable -> {
                val release = result.release
                val downloadTarget = release.apkDownloadUrl ?: release.htmlUrl
                settingsStore.recordUpdateCheck(release.tagName, downloadTarget)
                if (release.tagName != settings.latestKnownTag) {
                    postUpdateNotification(release)
                }
                Result.success()
            }
            is UpdateCheckResult.UpToDate -> {
                settingsStore.recordUpdateCheck("", "")
                Result.success()
            }
            is UpdateCheckResult.Error -> Result.retry()
        }
    }

    private fun postUpdateNotification(release: ReleaseInfo) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        ensureChannel(appContext)
        val targetUrl = release.apkDownloadUrl ?: release.htmlUrl
        val openIntent = if (targetUrl.isNotBlank()) {
            Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl))
        } else {
            Intent(appContext, MainActivity::class.java)
        }.apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        val pendingIntent = PendingIntent.getActivity(
            appContext,
            1002,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("تحديث جديد لوصفتي الحلال (${release.tagName})")
            .setContentText("اضغط لتحميل الإصدار الجديد مباشرة من GitHub Releases.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        NotificationManagerCompat.from(appContext).notify(NOTIFICATION_ID, notification)
    }

    companion object {
        private const val WORK_NAME = "wasfati_periodic_update_check"
        private const val CHANNEL_ID = "wasfati_updates"
        private const val NOTIFICATION_ID = 4201

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "تحديثات التطبيق",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "إشعارات توفر إصدارات جديدة من وصفتي الحلال"
                }
                val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                mgr.createNotificationChannel(channel)
            }
        }

        fun schedulePeriodicChecks(context: Context, enabled: Boolean) {
            runCatching {
                val wm = WorkManager.getInstance(context)
                if (!enabled) {
                    wm.cancelUniqueWork(WORK_NAME)
                    return
                }
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()

                val req = PeriodicWorkRequestBuilder<UpdateCheckWorker>(24, TimeUnit.HOURS)
                    .setConstraints(constraints)
                    .build()

                wm.enqueueUniquePeriodicWork(
                    WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    req
                )
            }
        }
    }
}
