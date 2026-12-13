package com.example.data.cooking

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.R
import com.example.data.updater.UpdateCheckWorker

/**
 * Rings when a step timer ends. An alarm is set so the timer still rings when the app is in the
 * background; while the app is open the timer screen fires the same notification itself, on time.
 */
object CookingTimerAlarms {

    private const val CHANNEL_ID = "wasfati_cooking_timers"
    const val EXTRA_TIMER_ID = "com.example.extra.TIMER_ID"
    const val EXTRA_LABEL = "com.example.extra.TIMER_LABEL"
    const val EXTRA_RECIPE = "com.example.extra.TIMER_RECIPE"

    fun schedule(context: Context, timerId: String, label: String, recipeTitle: String, endAtMillis: Long) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = alarmIntent(context, timerId, label, recipeTitle)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endAtMillis, pi)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endAtMillis, pi)
            } else {
                am.setExact(AlarmManager.RTC_WAKEUP, endAtMillis, pi)
            }
        } catch (_: SecurityException) {
            am.set(AlarmManager.RTC_WAKEUP, endAtMillis, pi)
        }
    }

    fun cancel(context: Context, timerId: String) {
        context.getSystemService(AlarmManager::class.java)?.cancel(alarmIntent(context, timerId, "", ""))
    }

    fun dismissNotification(context: Context, timerId: String) {
        NotificationManagerCompat.from(context).cancel(notificationId(timerId))
    }

    /** Posts the "time's up" notification with the alarm sound. */
    fun ring(context: Context, timerId: String, label: String, recipeTitle: String) {
        if (!UpdateCheckWorker.hasNotificationPermission(context)) return
        ensureChannel(context)
        val open = PendingIntent.getActivity(
            context,
            notificationId(timerId),
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_timer)
            .setContentTitle("انتهى المؤقت: $label")
            .setContentText(if (recipeTitle.isBlank()) "حان وقت الخطوة التالية" else "$recipeTitle — حان وقت الخطوة التالية")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
            .setVibrate(longArrayOf(0, 600, 300, 600, 300, 600))
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(notificationId(timerId), notification)
        } catch (_: SecurityException) {
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(CHANNEL_ID, "مؤقتات الطبخ", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "تنبيه بصوت عند انتهاء مؤقت خطوة في وضع الطبخ"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 600, 300, 600, 300, 600)
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
        }
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    private fun notificationId(timerId: String) = 5000 + (timerId.hashCode() and 0x0FFFFFFF)

    private fun alarmIntent(context: Context, timerId: String, label: String, recipeTitle: String): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            notificationId(timerId),
            Intent(context, CookingTimerReceiver::class.java).apply {
                putExtra(EXTRA_TIMER_ID, timerId)
                putExtra(EXTRA_LABEL, label)
                putExtra(EXTRA_RECIPE, recipeTitle)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
}

class CookingTimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(CookingTimerAlarms.EXTRA_TIMER_ID) ?: return
        CookingTimerAlarms.ring(
            context,
            id,
            intent.getStringExtra(CookingTimerAlarms.EXTRA_LABEL).orEmpty(),
            intent.getStringExtra(CookingTimerAlarms.EXTRA_RECIPE).orEmpty()
        )
    }
}
