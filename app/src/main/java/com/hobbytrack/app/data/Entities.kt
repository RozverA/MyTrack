package com.hobbytrack.app.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Модель данных по SPEC раздел 13.
 * Универсальная entries с JSON-payload — новый мод не требует миграции схемы (FR-1.4).
 */

/** Реестр модов: id из манифеста, enabled, config (JSON манифеста). */
@Entity(tableName = "modules")
data class ModuleRow(
    @PrimaryKey val id: String,
    val title: String,
    val type: String,            // practice | queue | sections+queue (FR-1.1)
    val enabled: Boolean,        // FR-1.3: выключение убирает из UI, данные остаются
    @ColumnInfo(name = "config") val manifestJson: String,
    @ColumnInfo(name = "updated_at") val updatedAt: Long = System.currentTimeMillis(),
)

/** Запись занятия/действия мода. payload — произвольный JSON из манифеста. */
@Entity(tableName = "entries")
data class EntryRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "entry_id") val entryId: String,   // идемпотентность для Sheets (FR-9.1)
    @ColumnInfo(name = "module_id") val moduleId: String,
    val ts: Long,
    val payload: String,
)

/** Статусы задачи очереди (FR-2). */
object TaskStatus {
    const val QUEUED = "queued"          // в очереди
    const val IN_PROGRESS = "in_progress" // дедлайн прошёл, окно 8 ч «В РАБОТЕ»
    const val DONE = "done"               // выполнена окончательно
}

/** Задача очереди мода. Дедлайн при возврате в очередь НЕ меняется (FR-2.3). */
@Entity(tableName = "tasks")
data class TaskRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "module_id") val moduleId: String,
    val section: String? = null,         // только для Lor (FR-1.5)
    val title: String,
    val priority: Int = 0,
    val status: String = TaskStatus.QUEUED,
    val deadline: Long? = null,          // epoch millis; не меняется при возврате
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "last_ask_ts") val lastAskTs: Long = 0L, // вопрос не чаще раза в сутки (FR-2.3)
)

/** Каждое «выполнено частично» — отдельный подход (FR-2.4). */
@Entity(tableName = "task_attempts")
data class TaskAttemptRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "task_id") val taskId: Long,
    val ts: Long,
    val duration: Int,                   // минуты
    val note: String,
)

/** Расписания напоминаний моду (из манифеста schedule). */
@Entity(tableName = "schedules")
data class ScheduleRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "module_id") val moduleId: String,
    val type: String,                    // weekdays / daily / none
    val timeMinutes: Int,                // от полуночи
    val enabled: Boolean = true,
)

/** Журнал подъёмов (FR-3.7). */
@Entity(tableName = "wake_log")
data class WakeLogRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,                    // yyyy-MM-dd
    val target: Int,                     // целевое время, минуты от полуночи
    val actual: Int?,                    // фактическое, null если ещё не встал
    val attempts: Int = 0,               // число «не встал»/«перенести»
    @ColumnInfo(name = "day_of_week") val dayOfWeek: Int,
)

/** Журнал нажатий кнопок будильника (FR-3.3). */
@Entity(tableName = "alarm_actions")
data class AlarmActionRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ts: Long,
    val action: String,                  // not_up / snooze / stood
    val attempt: Int,
)

/** День утреннего ритуала (FR-4). steps — JSON: ключ шага -> значение. */
@Entity(tableName = "morning_days")
data class MorningDayRow(
    @PrimaryKey val date: String,        // yyyy-MM-dd
    val percent: Double = 0.0,
    @ColumnInfo(name = "steps") val stepsJson: String = "{}",
    @ColumnInfo(name = "bonus_tokens") val bonusTokens: Double = 0.0,
    @ColumnInfo(name = "counted") val counted: Boolean = true, // выходные не идут в статистику (FR-4.4)
)

/** Вес (FR-4.5: упоминается только при положительном движении). */
@Entity(tableName = "weight")
data class WeightRow(
    @PrimaryKey val date: String,
    val value: Double,
)

/** Категория токенов или общий пул (FR-7). */
object TokenCategory {
    const val CAFE = "cafe"
    const val BAR = "bar"
    const val DELIVERY = "delivery"
    const val HOOKAH = "hookah"
    const val SWEETS = "sweets"
    const val MARKET = "market"
    const val COMMON = "common"   // общий пул бонусов: утро, отпуск (FR-7.4)
    val ALL = listOf(CAFE, BAR, DELIVERY, HOOKAH, SWEETS, MARKET)
}

/** Партия токенов: живёт текущий период и следующий, сгорает в начале третьего (FR-7.3). */
@Entity(tableName = "token_batches")
data class TokenBatchRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val category: String,
    val amount: Double,
    @ColumnInfo(name = "granted_at") val grantedAt: Long,
    @ColumnInfo(name = "expires_at") val expiresAt: Long,
    val source: String,                  // monthly / morning / vacation
    @ColumnInfo(name = "left_amount") val leftAmount: Double,
)

/** Списание токенов, FIFO из старейшей партии (FR-7.3). */
@Entity(tableName = "token_spend")
data class TokenSpendRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "batch_id") val batchId: Long,
    val category: String,
    val amount: Double,
    val ts: Long,
)

/** Локальные события: повторяющиеся проверки, личные даты (FR-6.2). */
@Entity(tableName = "events_local")
data class EventRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val group: String,                   // vacation / season / birthday / holiday / anniversary / check
    @ColumnInfo(name = "event_date") val eventDate: String, // yyyy-MM-dd
    @ColumnInfo(name = "repeat_months") val repeatMonths: Int = 0, // 0 — разовое, иначе ежемесячная проверка
)

/** Отпуск: диапазон дат (FR-8.1). */
@Entity(tableName = "vacation")
data class VacationRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val start: String,
    val end: String,
)

/** Состояние синхронизации по листу/календарю (FR-9). */
@Entity(tableName = "sync_state")
data class SyncStateRow(
    @PrimaryKey val target: String,      // sheets:weight / calendar и т.п.
    @ColumnInfo(name = "last_sync") val lastSync: Long = 0L,
    @ColumnInfo(name = "sync_token") val syncToken: String? = null,
    @ColumnInfo(name = "pending_count") val pendingCount: Int = 0,
)

/** Настройки key/value (дублирует DataStore для табличных значений). */
@Entity(tableName = "settings")
data class SettingRow(
    @PrimaryKey val key: String,
    val value: String,
)
