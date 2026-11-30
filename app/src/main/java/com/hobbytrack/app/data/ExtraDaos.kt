package com.hobbytrack.app.data

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** Полный доступ к таблице modules = базовые запросы + тумблер (FR-1.3). */
@Dao
interface ModuleDaoAccess : ModuleDao {
    @Query("UPDATE modules SET enabled = :enabled, updated_at = :ts WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean, ts: Long = System.currentTimeMillis())

    @Query("SELECT * FROM modules WHERE id = :id LIMIT 1")
    suspend fun byId(id: String): ModuleRow?
}

/** Полный доступ к задачам = базовые запросы FR-2 + запросы планировщика FR-5. */
@Dao
interface TaskDaoAccess : TaskDao {
    /** Очередь включённых модов с дедлайнами — для планировщика напоминаний (FR-5.1). */
    @Query(
        "SELECT t.* FROM tasks t JOIN modules m ON m.id = t.module_id " +
            "WHERE m.enabled = 1 AND t.status != 'done' AND t.deadline IS NOT NULL " +
            "ORDER BY t.deadline LIMIT :limit"
    )
    suspend fun upcomingDeadlines(limit: Int): List<TaskRow>

    @Query("SELECT COUNT(*) FROM tasks WHERE module_id = :moduleId AND status != 'done'")
    suspend fun queueSize(moduleId: String): Int

    @Query("SELECT MAX(ts) FROM entries WHERE module_id = :moduleId")
    suspend fun lastTouchTs(moduleId: String): Long?

    @Query("SELECT COUNT(*) FROM task_attempts WHERE task_id = :taskId")
    suspend fun attemptCount(taskId: Long): Int

    @Query("SELECT * FROM tasks WHERE id = :id LIMIT 1")
    suspend fun byId(id: Long): TaskRow?

    /** Однократное чтение очереди (для Worker'а, без Flow). */
    @Query("SELECT * FROM tasks WHERE module_id = :moduleId AND status != 'done'")
    suspend fun queueOnce(moduleId: String): List<TaskRow>
}

/** Полный доступ к записям = базовые + окно для синка (FR-9.1). */
@Dao
interface EntryDaoAccess : EntryDao {

    @Query("SELECT COUNT(*) FROM entries WHERE ts >= :from AND ts < :to")
    suspend fun countSinceAny(from: Long, to: Long): Int

    @Query("SELECT * FROM entries WHERE entry_id NOT IN (SELECT value FROM settings WHERE key LIKE 'synced:%') ORDER BY ts LIMIT 500")
    suspend fun pendingSync(): List<EntryRow>
    @Query("SELECT * FROM entries ORDER BY ts LIMIT 500")
    suspend fun unsyncedWindow(): List<EntryRow>
}

/** Полный доступ к журналу подъёмов + выборка для адаптации (FR-3.7). */
@Dao
interface WakeDaoAccess : WakeDao {
    /** Последние N записей с фактическим временем подъёма. */
    @Query("SELECT * FROM wake_log WHERE actual IS NOT NULL ORDER BY date DESC LIMIT :limit")
    suspend fun recentActual(limit: Int): List<WakeLogRow>
}

/** Полный доступ к отпуску (FR-8). */
@Dao
interface VacationDaoAccess : VacationDao {
    @Query("SELECT * FROM vacation ORDER BY start DESC LIMIT 1")
    suspend fun latest(): VacationRow?

    @Query("SELECT COUNT(*) FROM vacation WHERE start <= :after AND end >= :before")
    suspend fun overlapping(after: String, before: String): Int
}

/** Полный доступ к событиям + ближайшие для виджета «Подготовка» (FR-6.2). */
@Dao
interface EventDaoAccess : EventDao {
    @Query("SELECT * FROM events_local WHERE event_date >= :from ORDER BY event_date LIMIT :limit")
    suspend fun upcoming(from: String, limit: Int): List<EventRow>
}
