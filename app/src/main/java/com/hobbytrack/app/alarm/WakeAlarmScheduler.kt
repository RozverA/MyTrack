package com.hobbytrack.app.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.launch

/**
 * Постановка будильника подъёма (FR-3.6, FR-3.8).
 * setAlarmClock() — система не сдвигает время и выходит из энергосбережения ради него.
 * USE_EXACT_ALARM выдаётся автоматически, отдельная проверка SCHEDULE_EXACT_ALARM не нужна.
 */
object WakeAlarmScheduler {

    const val EXTRA_TARGET = "target_minutes"   // целевое время подъёма, минуты от полуночи
    const val EXTRA_ATTEMPT = "attempt"         // счётчик попыток «не встал»/«перенести»

    /** Будильник только будни по умолчанию; выходные — отдельный тумблер (FR-3.8). */
    fun nextTrigger(target: LocalTime, weekendsEnabled: Boolean, from: LocalDateTime = LocalDateTime.now()): LocalDateTime {
        var day = from.toLocalDate()
        if (target.isAfter(from.toLocalTime())) {
            // сегодня ещё актуально, если день разрешён или это будни
            if (isDayAllowed(day, weekendsEnabled)) return LocalDateTime.of(day, target)
        }
        day = day.plusDays(1)
        while (!isDayAllowed(day, weekendsEnabled)) day = day.plusDays(1)
        return LocalDateTime.of(day, target)
    }

    private fun isDayAllowed(date: LocalDate, weekendsEnabled: Boolean): Boolean {
        val weekend = date.dayOfWeek.value >= 6 // суббота=6, воскресенье=7
        return !weekend || weekendsEnabled
    }

    fun schedule(context: Context, triggerAt: LocalDateTime, targetMinutes: Int, attempt: Int = 0) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = alarmPendingIntent(context, targetMinutes, attempt)
        val instantMs = triggerAt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        // FR-3.6: именно setAlarmClock, не setExactAndAllowWhileIdle
        am.setAlarmClock(
            AlarmManager.AlarmClockInfo(instantMs, pi),
            pi
        )
    }

    /**
     * PendingIntent на BroadcastReceiver: система сама поднимет AlarmActivity
     * (полное окно на локскрине) через USE_FULL_SCREEN_INTENT — без notification trampoline.
     */
    private fun alarmPendingIntent(
        context: Context, targetMinutes: Int, attempt: Int
    ): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra(EXTRA_TARGET, targetMinutes)
            putExtra(EXTRA_ATTEMPT, attempt)
        }
        return PendingIntent.getBroadcast(
            context,
            // уникальный requestCode на цель + попытку, чтобы не перезатирать
            targetMinutes * 100 + attempt,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** Отмена всех будильников (выключение тумблера, режим отпуска — FR-3.8/FR-8.2). */
    fun cancelAll(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        for (attempt in 0..10) {
            val intent = Intent(context, AlarmReceiver::class.java)
            val pi = PendingIntent.getBroadcast(
                context, attempt, intent, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) am.cancel(pi)
        }
    }

    /**
     * Переставить будильник с учётом текущих настроек (выходные, отпуск — FR-8.2).
     * Вызывается из UI: БД читаем фоном (scope приложения) — runBlocking на main-потоке
     * при включённом StrictMode роняет процесс (NetworkOnMainThread/磁盘). Логи — в CrashLog.
     */
    fun rescheduleAll(context: Context) {
        val app = context.applicationContext as? com.hobbytrack.app.HobbyTrackApp
            ?: com.hobbytrack.app.HobbyTrackApp.instance
        val db = com.hobbytrack.app.data.AppDb.get(context)
        val launch = { block: suspend kotlinx.coroutines.CoroutineScope.() -> Unit ->
            if (app != null) app.scope.launch(block = block)
            else kotlinx.coroutines.GlobalScope.launch(block = block) // без scope не падаем
        }
        launch {
            try {
                val targetMin = db.settingsDao().get("alarm_target_minutes")?.toIntOrNull() ?: (6 * 60 + 40)
                val weekends = db.settingsDao().get("alarm_weekend") == "true"
                if (com.hobbytrack.app.data.Repository(db).onVacation()) {
                    cancelAll(context) // FR-8.2: в отпуске будильник заглушён
                    return@launch
                }
                val next = nextTrigger(LocalTime.ofSecondOfDay(targetMin.toLong() * 60), weekends)
                schedule(context, next, targetMin, 0)
            } catch (e: Throwable) {
                com.hobbytrack.app.CrashLog.fatal("rescheduleAll", e)
            }
        }
    }
}
