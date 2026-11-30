package com.hobbytrack.app.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.hobbytrack.app.HobbyTrackApp

/** Worker выгрузки в Sheets (FR-9.1). Повтор — через backoff WorkManager. */
class SheetsSyncWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as HobbyTrackApp
        return runCatching {
            SheetsSync.uploadNow(app)
            Result.success()
        }.getOrElse {
            com.hobbytrack.app.util.L.w("sheets-sync", "выгрузка не удалась, WorkManager повторит по backoff (attempt ${runAttemptCount + 1})", it)
            Result.retry()
        }
    }
}
