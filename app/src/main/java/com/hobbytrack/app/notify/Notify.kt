package com.hobbytrack.app.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.hobbytrack.app.R
import com.hobbytrack.app.data.TaskRow
import java.time.LocalDate

/**
 * Каналы и конструкторы уведомлений (FR-5.5, FR-2).
 * Кнопки ведут на HobbyActionReceiver / TaskLifecycleReceiver — пишут прямо в БД,
 * НЕ запускают Activity (notification trampoline запрещён с Android 12).
 */
object Notify {

    const val CHANNEL_HOBBY = "hobby_remind"
    const val CHANNEL_TASKS = "tasks"
    const val HOBBY_ID_BASE = 2000
    const val TASK_ID_BASE = 3000

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_HOBBY) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_HOBBY, context.getString(R.string.alarm_hobby_channel_name), NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        if (nm.getNotificationChannel(CHANNEL_TASKS) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_TASKS, context.getString(R.string.alarm_tasks_channel_name), NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
    }

    /** Extra для ресиверов. */
    const val EXTRA_MODULE = "module_id"
    const val EXTRA_TASK = "task_id"
    const val EXTRA_ACTION = "action"
    const val EXTRA_MINUTES = "minutes"

    /**
     * Напоминание о хобби с кнопками из манифеста (FR-5.5):
     * «Сделано», быстрые действия (+15 мин), «Пропустить»; для очередей — «Задача выполнена».
     */
    fun hobbyReminder(
        context: Context,
        moduleId: String,
        title: String,
        body: String,
        quickLabels: List<Pair<String, Int>>, // label -> minutes
        hasTask: Boolean,
        taskId: Long?,
    ): Notification {
        fun actionPi(requestCode: Int, action: String, minutes: Int = 0): PendingIntent {
            val i = Intent(context, HobbyActionReceiver::class.java).apply {
                putExtra(EXTRA_MODULE, moduleId)
                putExtra(EXTRA_TASK, taskId ?: -1L)
                putExtra(EXTRA_ACTION, action)
                putExtra(EXTRA_MINUTES, minutes)
            }
            return PendingIntent.getBroadcast(
                context, requestCode, i,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
        val builder = NotificationCompat.Builder(context, CHANNEL_HOBBY)
            .setSmallIcon(R.drawable.ic_tile_morning)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .addAction(0, context.getString(R.string.hobby_notify_done), actionPi(HOBBY_ID_BASE + 1, "done"))
        for ((label, minutes) in quickLabels) {
            builder.addAction(0, label, actionPi(HOBBY_ID_BASE + 10 + minutes, "quick", minutes))
        }
        if (hasTask && taskId != null) {
            builder.addAction(0, context.getString(R.string.hobby_notify_task_done), actionPi(HOBBY_ID_BASE + 2, "task_done"))
        }
        builder.addAction(0, context.getString(R.string.hobby_notify_skip), actionPi(HOBBY_ID_BASE + 3, "skip"))
        return builder.build()
    }

    /** Вопрос FR-2.2: «Выполнено ли было?» — три кнопки, ответ пишет ресивер. */
    fun taskQuestion(context: Context, task: TaskRow, overdueDays: Int): Notification {
        fun pi(action: String, requestCode: Int): PendingIntent {
            val i = Intent(context, TaskLifecycleReceiver::class.java).apply {
                putExtra(EXTRA_TASK, task.id)
                putExtra(EXTRA_ACTION, action)
            }
            return PendingIntent.getBroadcast(
                context, requestCode, i,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
        val subtitle = if (overdueDays > 0) {
            context.getString(R.string.task_status_overdue, overdueDays)
        } else context.getString(R.string.task_status_in_progress)
        return NotificationCompat.Builder(context, CHANNEL_TASKS)
            .setSmallIcon(R.drawable.ic_tile_morning)
            .setContentTitle(context.getString(R.string.task_question))
            .setContentText("${task.title} — $subtitle")
            .setAutoCancel(true)
            .addAction(0, context.getString(R.string.task_answer_partial), pi("partial", TASK_ID_BASE + task.id.toInt()))
            .addAction(0, context.getString(R.string.task_answer_done), pi("final", TASK_ID_BASE + 500 + task.id.toInt()))
            .addAction(0, context.getString(R.string.task_answer_not), pi("not", TASK_ID_BASE + 1000 + task.id.toInt()))
            .build()
    }

    /** FR-5.3: предложение дня отдыха. */
    fun restDay(context: Context): Notification {
        val decline = PendingIntent.getBroadcast(
            context, TASK_ID_BASE + 9999,
            Intent(context, TaskLifecycleReceiver::class.java).putExtra(EXTRA_ACTION, "rest_decline"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(context, CHANNEL_HOBBY)
            .setSmallIcon(R.drawable.ic_tile_morning)
            .setContentTitle(context.getString(R.string.hobby_rest_day))
            .setAutoCancel(true)
            .addAction(0, context.getString(R.string.hobby_rest_decline), decline)
            .build()
    }

    fun notify(context: Context, id: Int, n: Notification) {
        ensureChannels(context)
        context.getSystemService(NotificationManager::class.java).notify(id, n)
    }

    fun todayKey(): String = LocalDate.now().toString()
}
