package com.hobbytrack.app.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * Постановка синка в Sheets (FR-9). Фоновый синк — не гарантия (квоты JobScheduler,
 * FR-9.3), поэтому запускаем и при каждом открытии приложения, и периодическим ресайклом.
 */
object SyncScheduler {

    private const val UNIQUE = "sheets-sync"

    /** Разовый синк сейчас (открытие приложения, кнопка «выгрузить сейчас»). */
    fun scheduleNow(context: Context) {
        runCatching {
            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<SheetsSyncWorker>()
                    .setConstraints(
                        Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                    )
                    .build(),
            )
            com.hobbytrack.app.util.L.d("sync", "разовый синк поставлен в очередь")
        }.onFailure { com.hobbytrack.app.util.L.w("sync", "scheduleNow: не удалось поставить синк", it) }
    }

    /** Периодический фоновый синк; backoff на ошибку — экспоненциальный (FR-9.1). */
    fun ensurePeriodic(context: Context) {
        runCatching {
            val req = OneTimeWorkRequestBuilder<SheetsSyncWorker>()
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                )
                .setBackoffCriteria(
                    androidx.work.BackoffPolicy.EXPONENTIAL,
                    15, TimeUnit.MINUTES,
                )
                .build()
            // Периодика через enqueueUniquePeriodicWork требует >=15 мин; берём 6 часов
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "$UNIQUE-periodic",
                androidx.work.ExistingPeriodicWorkPolicy.KEEP,
                androidx.work.PeriodicWorkRequestBuilder<SheetsSyncWorker>(6, TimeUnit.HOURS).build(),
            )
            WorkManager.getInstance(context).enqueue(req)
            com.hobbytrack.app.util.L.d("sync", "периодический синк (6 ч) обеспечен")
        }.onFailure { com.hobbytrack.app.util.L.w("sync", "ensurePeriodic: ошибка постановки синка", it) }
    }
}
