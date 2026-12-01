package com.hobbytrack.app.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.hobbytrack.app.HobbyTrackApp
import com.hobbytrack.app.data.Repository
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.concurrent.TimeUnit

/**
 * Кнопки напоминаний о хобби (FR-5.5): пишут прямо в БД из ресивера,
 * НЕ запускают Activity — это быстрее и без вспышки экрана (обход notification trampoline).
 */
class HobbyActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        // Безопасный каст: не должен ронять процесс при гонке инициализации
        val app = context.applicationContext as? HobbyTrackApp ?: return
        val moduleId = intent.getStringExtra(Notify.EXTRA_MODULE) ?: return
        val taskId = intent.getLongExtra(Notify.EXTRA_TASK, -1L)
        val action = intent.getStringExtra(Notify.EXTRA_ACTION) ?: return
        val minutes = intent.getIntExtra(Notify.EXTRA_MINUTES, 0)
        val pending = goAsync()

        app.scope.launch {
            try {
                val repo = Repository(app.db)
                when (action) {
                    // «Сделано»: запись занятия с дефолтным payload
                    "done" -> repo.addEntry(
                        moduleId,
                        buildJsonObject { put("minutes", 30); put("note", "") }.toString(),
                    )
                    // Быстрое действие из манифеста («+15 мин»)
                    "quick" -> repo.addEntry(
                        moduleId,
                        buildJsonObject { put("minutes", minutes); put("note", "") }.toString(),
                    )
                    // «Задача выполнена» — финальный исход (FR-2.5)
                    "task_done" -> if (taskId >= 0) {
                        app.db.taskDao().byId(taskId)?.let { repo.done(it, System.currentTimeMillis()) }
                    }
                    // «Пропустить» — в БД не пишем
                    "skip" -> Unit
                }
                // Следующее напоминание — через сутки (точное расписание ставит ReminderScheduler)
                WorkManager.getInstance(context).enqueue(
                    OneTimeWorkRequestBuilder<HobbyReminderWorker>()
                        .setInitialDelay(24, TimeUnit.HOURS)
                        .build(),
                )
            } finally {
                pending.finish()
            }
        }
    }
}
