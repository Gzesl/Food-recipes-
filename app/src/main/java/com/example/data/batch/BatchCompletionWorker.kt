package com.example.data.batch

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.MainActivity
import com.example.R
import com.example.WasfatiApp
import com.example.data.local.BatchStatus
import com.example.data.network.GeminiApiException
import com.example.data.network.GeminiEmptyResponseException
import com.example.data.repository.RecipeRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * "تصحيح وتكميل الوجبات" in the background. It runs as a foreground job with a notification,
 * so locking the screen or leaving the app doesn't stop it, and every recipe is saved and marked
 * in Room the moment it finishes. If the system still stops it, WorkManager starts it again and
 * it carries on with the recipes not yet done.
 */
class BatchCompletionWorker(
    private val appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo =
        foregroundInfo(0, 0, "")

    override suspend fun doWork(): Result {
        val repository = (appContext.applicationContext as WasfatiApp).repository
        val scope = runCatching {
            RecipeRepository.CompletionScope.valueOf(inputData.getString(KEY_SCOPE).orEmpty())
        }.getOrDefault(RecipeRepository.CompletionScope.INCOMPLETE)
        val includeVerified = inputData.getBoolean(KEY_INCLUDE_VERIFIED, false)

        ensureChannel(appContext)
        runCatching { setForeground(foregroundInfo(0, 0, "")) }

        // A recipe left "in progress" by a stopped run is picked up again here.
        val targets = repository.selectForCompletion(repository.completionCandidates(), scope, includeVerified)
        if (targets.isEmpty()) {
            return Result.success(summary(0, 0, 0, 0, "لا توجد وصفات تحتاج تكميلاً بهذا الاختيار"))
        }

        var updated = 0
        var unchanged = 0
        var failed = 0
        var stopReason: String? = null
        val retryLater = mutableListOf<RecipeRepository.CompletionCandidate>()

        suspend fun completeOne(c: RecipeRepository.CompletionCandidate): Boolean? {
            repository.setBatchStatus(c.id, BatchStatus.IN_PROGRESS)
            val result = repository.completeRecipe(c.id)
            val changed = repository.applyCompletion(c.id, result)
            repository.setBatchStatus(c.id, if (changed) BatchStatus.DONE else BatchStatus.UNCHANGED)
            return changed
        }

        for ((index, c) in targets.withIndex()) {
            report(index, targets.size, c.title, updated, failed)
            try {
                if (completeOne(c) == true) updated++ else unchanged++
            } catch (e: CancellationException) {
                // Stopped mid-recipe: it stays "in progress" so it shows as interrupted.
                throw e
            } catch (e: GeminiApiException) {
                repository.setBatchStatus(c.id, BatchStatus.FAILED)
                // A bad key or a refused request would fail for every recipe: stop early.
                if (!e.isTransient && !e.isModelUnavailable && e !is GeminiEmptyResponseException) {
                    failed++
                    stopReason = e.localizedMessage
                    break
                }
                retryLater += c
                delay(4000)
            } catch (e: Exception) {
                repository.setBatchStatus(c.id, BatchStatus.FAILED)
                retryLater += c
            }
            report(index + 1, targets.size, c.title, updated, failed + retryLater.size)
            if (index < targets.lastIndex) delay(PAUSE_MS)
        }

        // One more try for recipes that hit a busy moment.
        if (stopReason == null && retryLater.isNotEmpty()) {
            delay(10_000)
            for (c in retryLater) {
                try {
                    if (completeOne(c) == true) updated++ else unchanged++
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    repository.setBatchStatus(c.id, BatchStatus.FAILED)
                    failed++
                }
                delay(PAUSE_MS)
            }
        } else {
            failed += retryLater.size
        }

        val checked = updated + unchanged + failed
        NotificationManagerCompat.from(appContext).cancel(NOTIFICATION_ID)
        return Result.success(summary(checked, updated, unchanged, failed, stopReason))
    }

    private suspend fun report(done: Int, total: Int, title: String, updated: Int, failed: Int) {
        setProgress(
            workDataOf(
                KEY_DONE to done, KEY_TOTAL to total, KEY_TITLE to title,
                KEY_UPDATED to updated, KEY_FAILED to failed
            )
        )
        runCatching { setForeground(foregroundInfo(done, total, title)) }
    }

    private fun summary(checked: Int, updated: Int, unchanged: Int, failed: Int, note: String?) = workDataOf(
        KEY_CHECKED to checked, KEY_UPDATED to updated, KEY_UNCHANGED to unchanged,
        KEY_FAILED to failed, KEY_NOTE to note
    )

    private fun foregroundInfo(done: Int, total: Int, title: String): ForegroundInfo {
        val open = PendingIntent.getActivity(
            appContext, 0,
            Intent(appContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_update)
            .setContentTitle("تصحيح وتكميل الوجبات")
            .setContentText(if (total == 0) "جاري التجهيز…" else "$done من $total • $title")
            .setProgress(total, done, total == 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(open)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val WORK_NAME = "wasfati_batch_completion"
        private const val CHANNEL_ID = "wasfati_batch"
        private const val NOTIFICATION_ID = 4301
        private const val PAUSE_MS = 1500L

        const val KEY_SCOPE = "scope"
        const val KEY_INCLUDE_VERIFIED = "include_verified"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        const val KEY_TITLE = "title"
        const val KEY_UPDATED = "updated"
        const val KEY_UNCHANGED = "unchanged"
        const val KEY_FAILED = "failed"
        const val KEY_CHECKED = "checked"
        const val KEY_NOTE = "note"

        fun start(context: Context, scope: RecipeRepository.CompletionScope, includeVerified: Boolean) {
            val request = OneTimeWorkRequestBuilder<BatchCompletionWorker>()
                .setInputData(workDataOf(KEY_SCOPE to scope.name, KEY_INCLUDE_VERIFIED to includeVerified))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(CHANNEL_ID, "تصحيح وتكميل الوجبات", NotificationManager.IMPORTANCE_LOW)
                    .apply { description = "يظهر أثناء تكميل الوصفات في الخلفية" }
                context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
            }
        }
    }
}
