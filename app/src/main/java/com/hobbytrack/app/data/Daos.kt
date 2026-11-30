package com.hobbytrack.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** DAO реестра модов (FR-1). */
@Dao
interface ModuleDao {
    @Query("SELECT * FROM modules ORDER BY title")
    fun observeAll(): Flow<List<ModuleRow>>

    @Query("SELECT * FROM modules WHERE enabled = 1")
    suspend fun enabledModules(): List<ModuleRow>

    @Insert
    suspend fun insert(row: ModuleRow)

    @Update
    suspend fun update(row: ModuleRow)
}

/** DAO записей занятий (универсальная entries, FR-1.4). */
@Dao
interface EntryDao {
    @Insert
    suspend fun insert(row: EntryRow): Long

    @Query("SELECT * FROM entries WHERE module_id = :moduleId ORDER BY ts DESC LIMIT :limit")
    fun observeRecent(moduleId: String, limit: Int = 50): Flow<List<EntryRow>>

    @Query("SELECT COUNT(*) FROM entries WHERE module_id = :moduleId AND ts > :since")
    suspend fun countSince(moduleId: String, since: Long): Int
}

/** DAO задач и подходов (FR-2). */
@Dao
interface TaskDao {
    @Insert
    suspend fun insert(task: TaskRow): Long

    @Update
    suspend fun update(task: TaskRow)

    @Query("SELECT * FROM tasks WHERE module_id = :moduleId AND status != 'done' ORDER BY deadline IS NULL, deadline, priority DESC")
    fun observeQueue(moduleId: String): Flow<List<TaskRow>>

    @Query("SELECT * FROM tasks WHERE status = 'in_progress' AND deadline + 28800000 <= :now")
    suspend fun dueForQuestion(now: Long): List<TaskRow> // 8 ч от дедлайна (FR-2.1)

    @Query("SELECT * FROM tasks WHERE status = 'in_progress' AND deadline + 86400000 <= :now")
    suspend fun dueForReturn(now: Long): List<TaskRow>   // 24 ч — возврат в очередь (FR-2.2)

    @Insert
    suspend fun insertAttempt(attempt: TaskAttemptRow)

    @Query("SELECT * FROM task_attempts WHERE task_id = :taskId ORDER BY ts")
    suspend fun attempts(taskId: Long): List<TaskAttemptRow>
}

/** DAO журнала подъёмов и кнопок будильника (FR-3). */
@Dao
interface WakeDao {
    @Insert
    suspend fun insertLog(row: WakeLogRow): Long

    @Update
    suspend fun updateLog(row: WakeLogRow)

    @Query("SELECT * FROM wake_log ORDER BY date DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<WakeLogRow>

    @Query("SELECT * FROM wake_log WHERE date = :date LIMIT 1")
    suspend fun byDate(date: String): WakeLogRow?

    @Insert
    suspend fun insertAction(row: AlarmActionRow)
}

/** DAO утреннего ритуала (FR-4). */
@Dao
interface MorningDao {
    @Insert
    suspend fun upsert(row: MorningDayRow)

    @Query("SELECT * FROM morning_days WHERE date = :date")
    suspend fun byDate(date: String): MorningDayRow?

    @Query("SELECT * FROM morning_days WHERE counted = 1 ORDER BY date DESC LIMIT :limit")
    suspend fun countedRecent(limit: Int): List<MorningDayRow>
}

/** DAO токенов (FR-7). */
@Dao
interface TokenDao {
    @Insert
    suspend fun insertBatch(batch: TokenBatchRow): Long

    @Update
    suspend fun updateBatch(batch: TokenBatchRow)

    @Query("SELECT * FROM token_batches WHERE category = :category AND left_amount > 0 AND expires_at > :now ORDER BY granted_at")
    suspend fun liveBatches(category: String, now: Long): List<TokenBatchRow>

    @Query("SELECT * FROM token_batches WHERE expires_at <= :now AND left_amount > 0")
    suspend fun expiredBatches(now: Long): List<TokenBatchRow>

    @Insert
    suspend fun insertSpend(spend: TokenSpendRow)

    @Query("SELECT COALESCE(SUM(left_amount), 0) FROM token_batches WHERE category = :category AND expires_at > :now AND left_amount > 0")
    fun observeAvailable(category: String, now: Long): Flow<Double>
}

/** DAO событий подготовки (FR-6.2). */
@Dao
interface EventDao {
    @Insert
    suspend fun insert(row: EventRow): Long

    @Query("SELECT * FROM events_local ORDER BY event_date")
    fun observeAll(): Flow<List<EventRow>>
}

/** DAO отпуска (FR-8). */
@Dao
interface VacationDao {
    @Insert
    suspend fun insert(row: VacationRow): Long

    @Query("SELECT * FROM vacation WHERE :today BETWEEN start AND end LIMIT 1")
    suspend fun activeOn(today: String): VacationRow?
}

/** DAO настроек key/value. */
@Dao
interface SettingsDao {
    @Insert
    suspend fun put(row: SettingRow)

    @Query("SELECT value FROM settings WHERE key = :key")
    suspend fun get(key: String): String?
}
