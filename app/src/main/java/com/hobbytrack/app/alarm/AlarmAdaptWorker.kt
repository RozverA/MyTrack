package com.hobbytrack.app.alarm

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.hobbytrack.app.HobbyTrackApp
import com.hobbytrack.app.data.SettingRow
import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/**
 * Адаптация будильника (FR-3.7). Честная эвристика, не «ИИ-оптимизация сна».
 *
 * Правила SPEC:
 *  - 3 дня подряд подъём позже цели больше чем на X минут -> первый звонок раньше на 5–10 мин;
 *  - стабильно раньше цели -> сдвигаем позже;
 *  - жёсткий коридор и ограничение шага, чтобы алгоритм не уехал в абсурд.
 */
object WakeAdaptive {

    const val STEP_MINUTES = 5L          // шаг сдвига (диапазон 5–10 из SPEC, берём меньший)
    const val LATE_THRESHOLD = 10        // X минут «позже цели» (настраивается в settings)
    const val EARLY_TARGETS = 3          // «стабильно раньше» = 3 из последних 4
    const val MIN_FIRST_RING = 6 * 60 + 10   // жёсткий коридор: не звонить раньше 06:10
    const val MAX_FIRST_RING = 6 * 60 + 38   // и не позже 06:38 (цель 06:40 минус 2)

    /** Новый первый звонок по журналу. null — менять нечего. */
    fun nextFirstRing(
        logs: List<Pair<Int, Int>>,           // (target, actual) минуты от полуночи
        currentFirstRing: Int,
        lateThreshold: Int = LATE_THRESHOLD,
    ): Int? {
        if (logs.size < 3) return null
        val recent = logs.take(3)
        val allLate = recent.all { (t, a) -> a - t > lateThreshold }
        val mostlyEarly = recent.count { (t, a) -> a < t } >= 2
        return when {
            allLate -> (currentFirstRing - STEP_MINUTES.toInt()).coerceAtLeast(MIN_FIRST_RING)
            mostlyEarly -> (currentFirstRing + STEP_MINUTES.toInt()).coerceAtMost(MAX_FIRST_RING)
            else -> null
        }
    }

    /** Строка для настроек: «сейчас звоню в 06:32, чтобы ты встал к 06:40». */
    fun describe(firstRingMin: Int, targetMin: Int): String {
        fun fmt(m: Int) = "%02d:%02d".format(m / 60, m % 60)
        return "alarm_status_line|%s|%s".format(fmt(firstRingMin), fmt(targetMin))
    }
}

/**
 * Периодический Worker адаптации: пересчитывает первый звонок и переставляет AlarmClock.
 * Заодно чинит потерянные расписания (Nothing OS режет фон — риск из SPEC).
 */
class AlarmAdaptWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        // Безопасный каст: не должен ронять процесс при гонке инициализации
        val app = applicationContext as? HobbyTrackApp ?: return Result.retry()  // не роняем процесс воркера
        try {
            val db = app.db
            val settings = db.settingsDao()
            val alarmOn = settings.get("alarm_enabled")?.toBooleanStrictOrNull() ?: true
            if (!alarmOn) return Result.success()
            // Отпуск глушит будильник полностью (FR-8.2)
            if (db.vacationDao().activeOn(LocalDate.now().toString()) != null) return Result.success()

            val targetMin = settings.get("wake_target_minutes")?.toIntOrNull() ?: (6 * 60 + 40)
            val firstRing = settings.get("alarm_first_ring_minutes")?.toIntOrNull() ?: targetMin

            // Эвристика по последним трём подъёмам (FR-3.7)
            val logs = db.wakeDao().recentActual(3).mapNotNull { w ->
                w.actual?.let { w.target to it }
            }
            val updated = WakeAdaptive.nextFirstRing(logs, firstRing, threshold(settings))
            if (updated != null && updated != firstRing) {
                settings.put(SettingRow("alarm_first_ring_minutes", updated.toString()))
            }
            val effective = updated ?: firstRing

            // Переставляем звонок на следующий разрешённый день (будни; выходные — тумблер)
            val weekends = settings.get("alarm_weekends")?.toBooleanStrictOrNull() ?: false
            val trigger = WakeAlarmScheduler.nextTrigger(LocalTime.ofSecondOfDay(effective.toLong() * 60), weekends)
            WakeAlarmScheduler.schedule(app, trigger, targetMin)
            return Result.success()
        } catch (e: Exception) {
            com.hobbytrack.app.notify.ErrorLog.append(applicationContext, "alarm-adapt", e)
            return Result.retry()
        }
    }

    private suspend fun threshold(settings: com.hobbytrack.app.data.SettingsDao): Int =
        settings.get("wake_late_threshold")?.toIntOrNull() ?: WakeAdaptive.LATE_THRESHOLD

    companion object {
        const val WORK_NAME = "alarm-adapt"

        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<AlarmAdaptWorker>(12, TimeUnit.HOURS).build(),
            )
        }
    }
}
