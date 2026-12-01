package com.hobbytrack.app.notify

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.hobbytrack.app.HobbyTrackApp
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Лог ошибок синка и будильников в файл, доступный из настроек (NFR, раздел 12).
 */
object ErrorLog {

    private val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    fun file(context: Context): File = File(context.filesDir, "errors.log")

    fun append(context: Context, tag: String, t: Throwable) {
        runCatching {
            file(context).appendText("${fmt.format(Date())} [$tag] ${t.javaClass.simpleName}: ${t.message}\n")
        }
    }

    fun read(context: Context, maxLines: Int = 200): String = runCatching {
        val lines = file(context).readLines()
        lines.takeLast(maxLines).joinToString("\n")
    }.getOrDefault("")

    fun clear(context: Context) {
        runCatching { file(context).delete() }
    }
}

/**
 * Ежедневная проверка токенов: предупреждение за 3 дня до сгорания (FR-7.6)
 * и начисление отпускных +1 токен/день (FR-8.4).
 */
class DailyTokensWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        // Страховка: WorkManager может вернуть не наш Application — не роняем процесс воркера
        val app = applicationContext as? HobbyTrackApp ?: return Result.retry()
        try {
            val repo = com.hobbytrack.app.data.Repository(app.db)
            val today = java.time.LocalDate.now()

            // FR-8.4: во время отпуска +1 токен в день в общий пул
            if (repo.onVacation(today.toString())) {
                val last = app.db.settingsDao().get("vacation_grant_date")
                if (last != today.toString()) {
                    repo.grantTokens(com.hobbytrack.app.data.TokenCategory.COMMON, 1.0, "vacation")
                    app.db.settingsDao().put(
                        com.hobbytrack.app.data.SettingRow("vacation_grant_date", today.toString())
                    )
                }
            }

            // FR-7.6: предупреждение за 3 дня до сгорания
            val expiring = repo.expiringSoon(today)
            if (expiring.isNotEmpty()) {
                val total = expiring.sumOf { it.leftAmount.toInt() }
                val cats = expiring.map { it.category }.distinct().joinToString(", ")
                val nm = app.getSystemService(android.app.NotificationManager::class.java)
                Notify.ensureChannels(app)
                nm.notify(
                    Notify.HOBBY_ID_BASE + 500,
                    androidx.core.app.NotificationCompat.Builder(app, Notify.CHANNEL_HOBBY)
                        .setSmallIcon(com.hobbytrack.app.R.drawable.ic_tile_morning)
                        .setContentTitle(app.getString(com.hobbytrack.app.R.string.token_expire_warning, total, cats))
                        .setAutoCancel(true)
                        .build(),
                )
            }

            // Месячное начисление: 28-го числа — базовые 4 токена на категорию (FR-7.1/7.2)
            if (today.dayOfMonth == com.hobbytrack.app.tokens.TokenPeriod.PERIOD_DAY) {
                val key = "monthly_granted_${today}"
                if (app.db.settingsDao().get(key) == null) {
                    com.hobbytrack.app.data.TokenCategory.ALL.forEach { cat ->
                        repo.grantTokens(cat, com.hobbytrack.app.tokens.TokenPeriod.BASE_LIMIT_PER_CATEGORY.toDouble(), "monthly")
                    }
                    app.db.settingsDao().put(com.hobbytrack.app.data.SettingRow(key, "1"))
                }
            }
            return Result.success()
        } catch (e: Exception) {
            ErrorLog.append(applicationContext, "daily-tokens", e)
            return Result.retry()
        }
    }

    companion object {
        const val WORK_NAME = "daily-tokens"

        /** Периодический запуск раз в сутки (точность не критична). */
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                androidx.work.ExistingPeriodicWorkPolicy.KEEP,
                androidx.work.PeriodicWorkRequest.Builder(DailyTokensWorker::class.java, 1, java.util.concurrent.TimeUnit.DAYS)
                    .build(),
            )
        }
    }
}

/**
 * Напоминание о хобби «сегодня» (FR-5): планировщик выбирает мод, уведомление с кнопками.
 * В выходные не срабатывает вообще (FR-5.4), в отпуске тоже (FR-8.2).
 */
class HobbyReminderWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        // Безопасный каст: не должен ронять процесс при гонке инициализации
        val app = applicationContext as? HobbyTrackApp ?: return Result.retry()  // не роняем процесс воркера
        try {
            // Переиспользуем логику планировщика из TaskLifecycleWorker без дублирования БД-проходов
            WorkManager.getInstance(applicationContext)
                .enqueue(androidx.work.OneTimeWorkRequestBuilder<TaskLifecycleWorker>().build())
            return Result.success()
        } catch (e: Exception) {
            ErrorLog.append(applicationContext, "hobby-reminder", e)
            return Result.retry()
        }
    }
}
