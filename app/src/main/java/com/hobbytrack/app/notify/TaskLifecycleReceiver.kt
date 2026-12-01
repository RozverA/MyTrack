package com.hobbytrack.app.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.hobbytrack.app.HobbyTrackApp
import com.hobbytrack.app.data.Repository
import com.hobbytrack.app.data.SettingRow
import kotlinx.coroutines.launch

/**
 * Ответы на вопрос FR-2.2 («Выполнено ли было?») и отклонение дня отдыха (FR-5.3).
 * Пишет прямо в БД из ресивера — без Activity (trampoline).
 */
class TaskLifecycleReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        // Безопасный каст: не должен ронять процесс при гонке инициализации
        val app = context.applicationContext as? HobbyTrackApp ?: return
        val action = intent.getStringExtra(Notify.EXTRA_ACTION) ?: return
        val taskId = intent.getLongExtra(Notify.EXTRA_TASK, -1L)
        val pending = goAsync()

        app.scope.launch {
            try {
                val repo = Repository(app.db)
                val task = if (taskId >= 0) app.db.taskDao().byId(taskId) else null
                val now = System.currentTimeMillis()
                when (action) {
                    // «Частично» -> подход + остаётся в очереди (FR-2.4)
                    "partial" -> task?.let { repo.partial(it, durationMin = 30, note = "", now = now) }
                    // «Окончательно» -> уходит из очереди (FR-2.5)
                    "final" -> task?.let { repo.done(it, now) }
                    // «Не сделано» = то же, что молчание до 24 часов (FR-2.6):
                    // только фиксируем время вопроса, статус не трогаем
                    "not" -> task?.let { app.db.taskDao().update(it.copy(lastAskTs = now)) }
                    // Отклонение дня отдыха (FR-5.3)
                    "rest_decline" -> app.db.settingsDao().put(
                        SettingRow("rest_declined_date", Notify.todayKey())
                    )
                }
                // Убираем ответившее уведомление
                context.getSystemService(android.app.NotificationManager::class.java)
                    .cancel(Notify.TASK_ID_BASE + taskId.toInt())
            } finally {
                pending.finish()
            }
        }
    }
}
