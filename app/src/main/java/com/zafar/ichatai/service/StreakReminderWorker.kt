package com.zafar.ichatai.service

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.zafar.ichatai.MainActivity
import com.zafar.ichatai.R
import com.zafar.ichatai.data.repository.NotificationRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.Calendar

@HiltWorker
class StreakReminderWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val notificationRepository: NotificationRepository
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = notificationRepository.getCurrentPreferences()
        if (!prefs.allowNotifications || !prefs.dailyStreakReminder) {
            return Result.success()
        }
        if (prefs.quietHoursEnabled && isInQuietHours(prefs.quietHoursStart, prefs.quietHoursEnd)) {
            return Result.success()
        }

        showNotification()
        return Result.success()
    }

    private fun isInQuietHours(start: String, end: String): Boolean {
        val now = Calendar.getInstance()
        val currentTime = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)

        val startParts = start.split(":")
        val startTime = (startParts.getOrNull(0)?.toIntOrNull() ?: 0) * 60 +
            (startParts.getOrNull(1)?.toIntOrNull() ?: 0)

        val endParts = end.split(":")
        val endTime = (endParts.getOrNull(0)?.toIntOrNull() ?: 0) * 60 +
            (endParts.getOrNull(1)?.toIntOrNull() ?: 0)

        return if (startTime <= endTime) {
            currentTime in startTime..endTime
        } else {
            currentTime >= startTime || currentTime <= endTime
        }
    }

    private fun showNotification() {
        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }

        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(applicationContext, "streak_reminders")
            .setSmallIcon(R.drawable.bot_avatar)
            .setContentTitle(applicationContext.getString(R.string.streak_reminder_title))
            .setContentText(applicationContext.getString(R.string.streak_reminder_msg))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)

        try {
            NotificationManagerCompat.from(applicationContext).notify(1001, builder.build())
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS permission not granted on Android 13+
        }
    }
}
