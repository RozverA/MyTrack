package com.hobbytrack.app.planner

import com.hobbytrack.app.data.AppDb
import com.hobbytrack.app.data.Repository
import com.hobbytrack.app.data.SettingRow
import com.hobbytrack.app.module.ModuleRegistry
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Планировщик «что делать сегодня» (FR-5.1).
 * Приоритеты: близкий дедлайн задачи -> давно не трогали мод -> идёт хорошая серия.
 * Моды с пустой очередью не предлагаются (FR-1.2/FR-5.1), в выходные напоминаний нет (FR-5.4).
 */
class HobbyPlanner(private val db: AppDb) {

    data class Suggestion(val moduleId: String, val title: String, val taskId: Long?, val restDay: Boolean = false)

    suspend fun today(): Suggestion? {
        val date = LocalDate.now()
        // FR-5.4: в выходные напоминаний о хобби нет вообще
        if (date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY) return null
        // Отпуск глушит напоминания (FR-8.2)
        if (Repository(db).onVacation(date.toString())) return null

        val modules = db.moduleDao().enabledModules() // включённые тумблером (FR-1.3)
        if (modules.isEmpty()) return null

        // 1) Близкий дедлайн среди очередей включённых модов
        val soon = db.taskDao().upcomingDeadlines(1).firstOrNull()
        if (soon != null) {
            return Suggestion(soon.moduleId, soon.title, soon.id)
        }

        // 2) Ручной выбор 3 раза подряд повышает вес мода (FR-5.2)
        val manualStreak = db.settingsDao().get("planner_manual_module")
        val manualCount = db.settingsDao().get("planner_manual_count")?.toIntOrNull() ?: 0
        if (manualStreak != null && manualCount >= 3) {
            val m = modules.firstOrNull { it.id == manualStreak }
            if (m != null && (m.type == "practice" || db.taskDao().queueSize(m.id) > 0)) {
                return Suggestion(m.id, m.title, null)
            }
        }

        // 3) Давно не трогали мод (по последней записи entries)
        val candidates = modules.mapNotNull { m ->
            when {
                m.type == "practice" -> m to (db.taskDao().lastTouchTs(m.id) ?: 0L)
                db.taskDao().queueSize(m.id) > 0 -> m to (db.taskDao().lastTouchTs(m.id) ?: 0L)
                else -> null // пустая очередь — не предлагаем, но виден с плашкой (FR-1.2)
            }
        }
        if (candidates.isEmpty()) return null
        val (best, _) = candidates.minByOrNull { it.second }!!
        val manifest = ModuleRegistry.parse(best.manifestJson)
        return Suggestion(best.id, manifest.title, null)
    }

    /** FR-5.2: сохранить ручную замену «есть вдохновение на X». */
    suspend fun recordManualChoice(moduleId: String) {
        val prev = db.settingsDao().get("planner_manual_module")
        val count = if (prev == moduleId) (db.settingsDao().get("planner_manual_count")?.toIntOrNull() ?: 0) + 1 else 1
        db.settingsDao().put(SettingRow("planner_manual_module", moduleId))
        db.settingsDao().put(SettingRow("planner_manual_count", count.toString()))
    }

    /**
     * FR-5.3: один выходной среди рабочей недели после 4 дней продуктивной серии.
     * Не воскресенье; пользователь может отклонить.
     */
    suspend fun shouldOfferRestDay(productiveDays: Int, declinedToday: Boolean): Boolean {
        val date = LocalDate.now()
        if (date.dayOfWeek == DayOfWeek.SUNDAY) return false
        if (declinedToday) return false
        if (productiveDays < REST_SERIES_DAYS) return false
        return db.settingsDao().get("rest_day_date") != date.toString()
    }

    suspend fun markRestDayGiven() {
        db.settingsDao().put(SettingRow("rest_day_date", LocalDate.now().toString()))
    }

    companion object {
        const val REST_SERIES_DAYS = 4 // серия для выходного (Приложение А)
    }
}

/** Решение планировщика для UI (экран «Сегодня»). */
data class PlannerDecision(
    val moduleId: String,
    val title: String,
    val reason: String,
    val restDay: Boolean,
)

/** Статические помощники для UI и Worker'ов. */
object PlannerOps {

    /** FR-5.1: план на сегодня. */
    suspend fun plan(db: AppDb): PlannerDecision? {
        val s = HobbyPlanner(db).today() ?: return null
        return if (s.restDay) {
            PlannerDecision(s.moduleId, s.title, "серия из ${HobbyPlanner.REST_SERIES_DAYS} дней", restDay = true)
        } else {
            PlannerDecision(s.moduleId, s.title, if (s.taskId != null) "близкий дедлайн" else "давно не трогали", restDay = false)
        }
    }

    /** FR-5.2: ручная замена — причина «есть вдохновение на X», вес растёт после 3 подряд. */
    suspend fun recordManualOverride(db: AppDb, moduleId: String) = HobbyPlanner(db).recordManualChoice(moduleId)
}
