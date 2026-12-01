package com.hobbytrack.app.notify

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.hobbytrack.app.HobbyTrackApp
import com.hobbytrack.app.data.Repository
import com.hobbytrack.app.data.TaskStatus
import com.hobbytrack.app.planner.HobbyPlanner

/**
 * Контроль жизненного цикла задач (FR-2): запускается WorkManager'ом каждый час
 * и AlarmManager'ом в точные моменты D+8ч / D+24ч.
 *
 * Timeline из SPEC:
 *  D          -> статус «В РАБОТЕ» (окно 8 ч, задача не просрочена, FR-2.1)
 *  D+8ч       -> вопрос «Выполнено ли было?» (не чаще раза в сутки, FR-2.3)
 *  D+24ч      -> возврат в очередь, дедлайн не меняется (FR-2.2/FR-2.3)
 */
class TaskLifecycleWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        // Безопасный каст: не должен ронять процесс при гонке инициализации
        val app = applicationContext as? HobbyTrackApp ?: return Result.retry()  // не роняем процесс воркера
        val db = app.db
        val repo = Repository(db)
        val now = System.currentTimeMillis()

        try {
            // 1) queued с прошедшим дедлайном -> in_progress («В РАБОТЕ»)
            db.moduleDao().enabledModules().forEach { m ->
                db.taskDao().queueOnce(m.id).forEach { t ->
                    if (t.status == TaskStatus.QUEUED && t.deadline != null && now > t.deadline) {
                        repo.markInProgress(t)
                    }
                }
            }

            // 2) Просроченные beyond 24ч -> возврат в очередь (дедлайн НЕ меняется, FR-2.3)
            db.taskDao().dueForReturn(now).forEach { t ->
                db.taskDao().update(t.copy(status = TaskStatus.QUEUED))
            }

            // 3) In-progress past 8ч -> вопрос, не чаще раза в сутки (FR-2.2/FR-2.3)
            db.taskDao().dueForQuestion(now).forEach { t ->
                if (!repo.canAsk(t, now)) return@forEach
                val overdue = repo.overdueDays(t, now)
                Notify.notify(
                    app,
                    Notify.TASK_ID_BASE + t.id.toInt(),
                    Notify.taskQuestion(app, t, overdue),
                )
                db.taskDao().update(t.copy(lastAskTs = now))
            }

            // 4) Планировщик: напоминание о хобби сегодня (FR-5.1) — только будни (FR-5.4)
            if (app.db.settingsDao().get("hobby_reminder_sent") != Notify.todayKey()) {
                val suggestion = HobbyPlanner(db).today()
                if (suggestion != null) {
                    // FR-5.3: после 4 дней серии предлагаем день отдыха
                    val productive = productiveStreak(db)
                    val declined = db.settingsDao().get("rest_declined_date") == Notify.todayKey()
                    if (HobbyPlanner(db).shouldOfferRestDay(productive, declined)) {
                        Notify.notify(app, Notify.HOBBY_ID_BASE, Notify.restDay(app))
                        HobbyPlanner(db).markRestDayGiven()
                    } else {
                        val module = db.moduleDao().byId(suggestion.moduleId)
                        val manifest = module?.let { com.hobbytrack.app.module.ModuleRegistry.parse(it.manifestJson) }
                        val quick = manifest?.quick_actions.orEmpty()
                            .mapNotNull { qa ->
                                val mins = qa.payload["minutes"]?.toString()?.filter { c -> c.isDigit() }?.toIntOrNull()
                                mins?.let { qa.label to it }
                            }
                        Notify.notify(
                            app,
                            Notify.HOBBY_ID_BASE + 100,
                            Notify.hobbyReminder(
                                app,
                                moduleId = suggestion.moduleId,
                                title = suggestion.title,
                                body = module?.title ?: "",
                                quickLabels = quick,
                                hasTask = suggestion.taskId != null,
                                taskId = suggestion.taskId,
                            ),
                        )
                    }
                    db.settingsDao().put(com.hobbytrack.app.data.SettingRow("hobby_reminder_sent", Notify.todayKey()))
                }
            }
            return Result.success()
        } catch (e: Exception) {
            ErrorLog.append(applicationContext, "task-lifecycle", e)
            return Result.retry()
        }
    }

    /** Продуктивная серия: подряд идущие дни с записями entries (для FR-5.3). */
    private suspend fun productiveStreak(db: com.hobbytrack.app.data.AppDb): Int {
        var streak = 0
        var day = java.time.LocalDate.now()
        for (i in 0 until 14) {
            val start = day.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            val end = start + 86400_000L
            val any = db.entryDao().countSinceAny(start, end)
            if (any > 0) streak++ else if (i > 0) break // сегодня может быть ещё пусто
            day = day.minusDays(1)
        }
        return streak
    }
}
