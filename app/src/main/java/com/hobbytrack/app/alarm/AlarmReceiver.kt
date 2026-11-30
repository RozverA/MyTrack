package com.hobbytrack.app.alarm

import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.hobbytrack.app.R
import java.time.LocalDateTime

/**
 * Приём сработавшего будильника (FR-3): запускаем полноэкранное окно.
 * Если экран разблокирован, система покажет heads-up вместо Activity — это нормальное
 * поведение Android 14+ (FR-3.1), в тестах не путать.
 */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val targetMin = intent.getIntExtra(WakeAlarmScheduler.EXTRA_TARGET, 6 * 60 + 40)
        val attempt = intent.getIntExtra(WakeAlarmScheduler.EXTRA_ATTEMPT, 0)

        // Полноэкранное окно на локскрине
        val full = PendingIntent.getActivity(
            context, attempt,
            Intent(context, AlarmActivity::class.java).apply {
                putExtra(WakeAlarmScheduler.EXTRA_TARGET, targetMin)
                putExtra(WakeAlarmScheduler.EXTRA_ATTEMPT, attempt)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        full.send()

        // Дублируем heads-up-уведомлением: надёжнее, если Activity не поднялась
        val nm = context.getSystemService(android.app.NotificationManager::class.java)
        val notification: Notification = NotificationCompat.Builder(context, AlarmService.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_morning)
            .setContentTitle(context.getString(R.string.alarm_title))
            .setContentText(LocalDateTime.now().toLocalTime().toString())
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setFullScreenIntent(full, true)
            .setContentIntent(full)
            .build()
        nm.notify(AlarmService.NOTIF_ID, notification)

        // Фоновая вибрация USAGE_ALARM живёт в сервисе (FR-3.5)
        context.startForegroundService(
            Intent(context, AlarmService::class.java).apply { action = AlarmService.ACTION_START }
        )

    }
}
