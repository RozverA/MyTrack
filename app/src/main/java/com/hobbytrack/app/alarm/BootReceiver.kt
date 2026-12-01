package com.hobbytrack.app.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.hobbytrack.app.HobbyTrackApp
import kotlinx.coroutines.launch
import java.time.LocalTime

/**
 * Восстановление расписаний после перезагрузки (FR-3.6, BOOT_COMPLETED / MY_PACKAGE_REPLACED).
 * Ничего не читаем из БД в main-потоке ресивера — только через goAsync-скоупу приложения.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        // Безопасный каст: не должен ронять процесс при гонке инициализации
        val app = context.applicationContext as? HobbyTrackApp ?: return
        app.scope.launch {
            val settings = app.db.settingsDao()
            val alarmOn = settings.get("alarm_enabled")?.toBooleanStrictOrNull() ?: true
            if (!alarmOn) return@launch
            // Отпуск глушит будильник полностью (FR-8.2)
            val today = java.time.LocalDate.now().toString()
            if (app.db.vacationDao().activeOn(today) != null) return@launch
            val targetMin = settings.get("wake_target_minutes")?.toIntOrNull() ?: (6 * 60 + 40)
            val weekends = settings.get("alarm_weekends")?.toBooleanStrictOrNull() ?: false
            val trigger = WakeAlarmScheduler.nextTrigger(
                target = LocalTime.ofSecondOfDay(targetMin.toLong() * 60),
                weekendsEnabled = weekends,
            )
            WakeAlarmScheduler.schedule(app, trigger, targetMin)
        }
    }
}
