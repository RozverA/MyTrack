package com.hobbytrack.app.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.hobbytrack.app.HobbyTrackApp

/** Worker выгрузки в Sheets (FR-9.1). Повтор — через backoff WorkManager. */
class SheetsSyncWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        // Безопасный каст: не должен ронять процесс при гонке инициализации
        val app = applicationContext as? HobbyTrackApp ?: return Result.retry()  // не роняем процесс воркера
        return runCatching {
            SheetsSync.uploadNow(app)
            Result.success()
        }.getOrElse {
            com.hobbytrack.app.notify.ErrorLog.append(applicationContext, "sheets-sync", it)
            Result.retry()
        }
    }
}
