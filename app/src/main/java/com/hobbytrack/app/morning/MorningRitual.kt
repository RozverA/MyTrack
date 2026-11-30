package com.hobbytrack.app.morning

import java.time.Duration
import java.time.LocalTime

/**
 * Утренний ритуал (FR-4). Веса и пороги зафиксированы в SPEC — не менять (QWEN.md).
 */
object MorningRitual {

    /** Базовые шаги, вес в процентах. Порядок отображения фиксированный (FR-4). */
    data class Step(val key: String, val labelRes: String, val weight: Double, val isBonus: Boolean = false)

    val BASE_STEPS = listOf(
        Step("wake", "morning_step_wake", 20.0),          // градуируется по коридору (FR-4.2)
        Step("weigh", "morning_step_weigh", 5.0),
        Step("exercise", "morning_step_exercise", 20.0),  // нет 0 / зарядка 10 / силовая 20
        Step("breakfast", "morning_step_breakfast", 10.0),
        Step("food", "morning_step_food", 10.0),
        Step("vitamins", "morning_step_vitamins", 5.0),
        Step("teeth", "morning_step_teeth", 5.0),
        Step("face", "morning_step_face", 5.0),
        Step("nose", "morning_step_nose", 5.0),
        Step("plans", "morning_step_plans", 15.0),
    )

    /** Бонусы сверх 100% (итог максимум 107%). */
    val BONUS_STEPS = listOf(
        Step("useful", "morning_step_useful", 5.0, isBonus = true),
        Step("reading", "morning_step_reading", 2.0, isBonus = true),
    )

    const val BASE_SUM_TARGET = 100.0
    const val MAX_PERCENT = 107.0

    /** Пороги токенов (FR-4.3) — из приложения А, не менять. */
    const val TOKEN_THRESHOLD_01 = 76.0   // 76–99% -> +0.1
    const val TOKEN_THRESHOLD_02 = 100.0  // >=100% -> +0.2
    const val TOKEN_LOW = 0.1
    const val TOKEN_HIGH = 0.2

    /** Сумма базовых весов; настройки показывают предупреждение, если != 100 (FR-4.1). */
    fun baseWeightsSum(weights: Map<String, Double> = BASE_STEPS.associate { it.key to it.weight }): Double =
        weights.values.sum()

    /**
     * Градация подъёма (FR-4.2): отклонение от целевого времени, линейное падение до нуля
     * на границе коридора «позже». Раньше цели или точно в цель -> максимум.
     */
    fun wakeScore(actual: LocalTime, target: LocalTime, corridorLateMinutes: Long, weight: Double = 20.0): Double {
        val diff = Duration.between(target, actual).toMinutes()
        if (diff <= 0) return weight
        if (diff >= corridorLateMinutes) return 0.0
        return weight * (1.0 - diff.toDouble() / corridorLateMinutes.toDouble())
    }

    /** Физнагрузка: нет 0 / зарядка 10 / силовая 20 (FR-4.1). */
    fun exerciseScore(level: Int, weight: Double = 20.0): Double = when (level) {
        0 -> 0.0
        1 -> weight / 2.0
        else -> weight
    }

    /** Процент утра по отмеченным шагам. steps: key -> значение (галочки 1.0, exercise 0..2, wake считается отдельно). */
    fun percent(
        checked: Set<String>,
        exerciseLevel: Int,
        wakeActual: LocalTime?,
        wakeTarget: LocalTime,
        corridorLateMinutes: Long,
        weights: Map<String, Double> = BASE_STEPS.associate { it.key to it.weight } +
            BONUS_STEPS.associate { it.key to it.weight },
    ): Double {
        var total = 0.0
        for (s in BASE_STEPS) {
            val w = weights[s.key] ?: continue
            total += when (s.key) {
                "wake" -> wakeActual?.let { wakeScore(it, wakeTarget, corridorLateMinutes, w) } ?: 0.0
                "exercise" -> if ("exercise" in checked) exerciseScore(exerciseLevel, w) else 0.0
                else -> if (s.key in checked) w else 0.0
            }
        }
        for (s in BONUS_STEPS) {
            if (s.key in checked) total += weights[s.key] ?: s.weight
        }
        return total.coerceAtMost(MAX_PERCENT)
    }

    /** Бонусные токены за утро (FR-4.3). */
    fun tokenBonus(percent: Double): Double = when {
        percent >= TOKEN_THRESHOLD_02 -> TOKEN_HIGH
        percent >= TOKEN_THRESHOLD_01 -> TOKEN_LOW
        else -> 0.0
    }
}
