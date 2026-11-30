package com.hobbytrack.app.tokens

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
 * Токены развлечений (FR-7). Месяц — с 28 по 28 число (FR-7.2).
 * Числовые параметры зафиксированы в SPEC, не менять.
 */
object TokenPeriod {

    const val PERIOD_DAY = 28                 // месяц 28 → 28
    const val BASE_LIMIT_PER_CATEGORY = 4     // базовый лимит, настраивается (FR-7.1)
    const val EXPIRY_WARN_DAYS = 3            // предупреждение за 3 дня (FR-7.6)

    /**
     * Текущий период (SPEC FR-7):
     * если день >= 28 → период начался 28-го этого месяца, иначе 28-го предыдущего.
     */
    fun periodStart(date: LocalDate): LocalDate =
        if (date.dayOfMonth >= PERIOD_DAY) date.withDayOfMonth(PERIOD_DAY)
        else date.minusMonths(1).withDayOfMonth(PERIOD_DAY)

    /**
     * Дата сгорания партии (FR-7.3): партия живёт текущий период и следующий,
     * сгорает в начале третьего. Пример: начислено в периоде 28.11 → сгорает 28.01.
     */
    fun expiry(grantedAt: LocalDate): LocalDate = periodStart(grantedAt).plusMonths(2)

    /** Сколько целых токенов доступно: дробная часть копится до целого (FR-4.3/FR-7.4). */
    fun spendable(balance: Double): Int = Math.floor(balance).toInt()

    /** Остаток дробной части для индикатора «накоплено 0.7 из 1.0». */
    fun fraction(balance: Double): Double = balance - spendable(balance)

    /** Наступило ли предупреждение о сгорании (за EXPIRY_WARN дней). */
    fun shouldWarn(expiresAt: LocalDate, today: LocalDate): Boolean =
        ChronoUnit.DAYS.between(today, expiresAt) in 0 until EXPIRY_WARN_DAYS.toLong() ||
            ChronoUnit.DAYS.between(today, expiresAt) == EXPIRY_WARN_DAYS.toLong()

    /** Момент начала периода как LocalDateTime (полночь). */
    fun periodStartAt(date: LocalDate): LocalDateTime = periodStart(date).atStartOfDay()
}
