package com.hobbytrack.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import java.util.UUID

/**
 * Репозиторий поверх DAO: вся бизнес-логика SPEC в одном месте, UI и ресиверы зовут его.
 * Кнопки уведомлений пишут сюда прямо из BroadcastReceiver (FR-5, без Activity).
 */
class Repository(private val db: AppDb) {

    /** Запись занятия мода (practice/queue). entry_id — UUID для идемпотентности Sheets (FR-9.1). */
    suspend fun addEntry(moduleId: String, payloadJson: String): Long =
        db.entryDao().insert(
            EntryRow(entryId = UUID.randomUUID().toString(), moduleId = moduleId, ts = System.currentTimeMillis(), payload = payloadJson)
        )

    // ---------- Моды (FR-1) ----------

    suspend fun setModuleEnabled(id: String, enabled: Boolean) = db.moduleDao().setEnabled(id, enabled)

    suspend fun module(id: String): ModuleRow? = db.moduleDao().byId(id)

    /** Очередь не пуста? Пустая очередь -> мод не предлагается (FR-1.2). */
    suspend fun queueSize(moduleId: String): Int = db.taskDao().queueSize(moduleId)

    // ---------- Жизненный цикл задач (FR-2) ----------

    suspend fun addTask(moduleId: String, section: String?, title: String, priority: Int, deadline: Long?): Long =
        db.taskDao().insert(TaskRow(moduleId = moduleId, section = section, title = title, priority = priority, deadline = deadline))

    /** Дедлайн прошёл -> статус «В РАБОТЕ» на 8 часов (FR-2.1). */
    suspend fun markInProgress(task: TaskRow) = db.taskDao().update(task.copy(status = TaskStatus.IN_PROGRESS))

    /** Вопрос «Выполнено ли было?» не чаще раза в сутки (FR-2.3). */
    suspend fun canAsk(task: TaskRow, now: Long): Boolean = now - task.lastAskTs >= 24L * 3600_000L

    /** «Выполнено частично» -> подход + остаётся в очереди, дедлайн не меняется (FR-2.4). */
    suspend fun partial(task: TaskRow, durationMin: Int, note: String, now: Long) {
        db.taskDao().insertAttempt(TaskAttemptRow(taskId = task.id, ts = now, duration = durationMin, note = note))
        db.taskDao().update(task.copy(status = TaskStatus.QUEUED, lastAskTs = now))
    }

    /** «Выполнено окончательно» -> уходит из очереди, подходы остаются в истории (FR-2.5). */
    suspend fun done(task: TaskRow, now: Long, durationMin: Int = 0, note: String = "") {
        if (durationMin > 0 || note.isNotBlank()) {
            db.taskDao().insertAttempt(TaskAttemptRow(taskId = task.id, ts = now, duration = durationMin, note = note))
        }
        db.taskDao().update(task.copy(status = TaskStatus.DONE, lastAskTs = now))
    }

    /** Просрочено N дней — накопленный долг (FR-2.3), считаем от дедлайна. */
    fun overdueDays(task: TaskRow, now: Long): Int {
        val d = task.deadline ?: return 0
        if (now <= d) return 0
        return ((now - d) / 86400_000L).toInt()
    }

    suspend fun attempts(taskId: Long) = db.taskDao().attempts(taskId)

    // ---------- Токены (FR-7) ----------

    /** Начисление партии: expires = начало третьего периода (FR-7.3). */
    suspend fun grantTokens(category: String, amount: Double, source: String, nowMs: Long = System.currentTimeMillis()) {
        val today = java.time.LocalDate.now()
        db.tokenDao().insertBatch(
            TokenBatchRow(
                category = category,
                amount = amount,
                grantedAt = nowMs,
                expiresAt = com.hobbytrack.app.tokens.TokenPeriod.expiry(today)
                    .atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(),
                source = source,
                leftAmount = amount,
            )
        )
    }

    /** Списание FIFO из старейшей партии (FR-7.3). */
    suspend fun spendTokens(category: String, count: Int, nowMs: Long = System.currentTimeMillis()): Boolean {
        var need = count.toDouble()
        val batches = db.tokenDao().liveBatches(category, nowMs)
        if (batches.sumOf { it.leftAmount } < need) return false
        for (b in batches) {
            if (need <= 0.0) break
            val take = minOf(need, b.leftAmount)
            db.tokenDao().updateBatch(b.copy(leftAmount = b.leftAmount - take))
            db.tokenDao().insertSpend(TokenSpendRow(batchId = b.id, category = category, amount = take, ts = nowMs))
            need -= take
        }
        return true
    }

    /** Баланс категории (общий пул — category = common, FR-7.4). */
    suspend fun balance(category: String, nowMs: Long = System.currentTimeMillis()): Double =
        db.tokenDao().liveBatches(category, nowMs).sumOf { it.leftAmount }

    /** Сколько сгорит в текущем окне предупреждения (FR-7.6). */
    suspend fun expiringSoon(now: java.time.LocalDate = java.time.LocalDate.now()): List<TokenBatchRow> =
        db.tokenDao().expiredBatches(now.plusDays(com.hobbytrack.app.tokens.TokenPeriod.EXPIRY_WARN_DAYS.toLong())
            .atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli())
            .filter { com.hobbytrack.app.tokens.TokenPeriod.shouldWarn(
                java.time.Instant.ofEpochMilli(it.expiresAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate(), now) }

    // ---------- Отпуск (FR-8) ----------

    suspend fun setVacation(start: String, end: String) = db.vacationDao().insert(VacationRow(start = start, end = end))

    suspend fun onVacation(today: String = java.time.LocalDate.now().toString()): Boolean =
        db.vacationDao().activeOn(today) != null

    // ---------- Утро (FR-4) ----------

    suspend fun saveMorning(row: MorningDayRow) = db.morningDao().upsert(row)

    suspend fun morning(date: String) = db.morningDao().byDate(date)

    // ---------- Настройки ----------

    suspend fun putSetting(key: String, value: String) =
        db.settingsDao().put(SettingRow(key, value))

    suspend fun setting(key: String): String? = db.settingsDao().get(key)
}
