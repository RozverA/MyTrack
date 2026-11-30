package com.hobbytrack.app.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import com.hobbytrack.app.R
import java.time.DayOfWeek
import kotlin.random.Random

/**
 * Тексты поддержки утром (FR-4.5). Хранятся в ресурсах, выбор случайный без повторов подряд.
 * Контекстные ветки: обычное утро / тяжёлая серия / хорошая серия / после отпуска / понедельник.
 */
object SupportBranch {
    const val NORMAL = "normal"
    const val HARD_SERIES = "hard_series"   // 3+ дня с низким процентом
    const val GOOD_SERIES = "good_series"   // идёт хорошая серия
    const val AFTER_VACATION = "after_vacation"
    const val MONDAY = "monday"

    /** Ветка по контексту. lowPercents — проценты последних counted-дней (старый первым не важен). */
    fun pick(
        onVacationFirstDayBack: Boolean,
        dayOfWeek: DayOfWeek,
        recentPercents: List<Double>,
    ): String {
        if (onVacationFirstDayBack) return AFTER_VACATION
        if (dayOfWeek == DayOfWeek.MONDAY) return MONDAY
        val last3 = recentPercents.take(3)
        if (last3.size == 3 && last3.all { it < 60.0 }) return HARD_SERIES
        if (last3.size == 3 && last3.all { it >= 85.0 }) return GOOD_SERIES
        return NORMAL
    }
}

/** Выбор строки поддержки без повтора предыдущей (FR-4.5). */
@Composable
fun supportText(branch: String, previous: String?): String {
    val items = stringArrayResource(
        id = when (branch) {
            SupportBranch.HARD_SERIES -> R.array.support_hard_series
            SupportBranch.GOOD_SERIES -> R.array.support_good_series
            SupportBranch.AFTER_VACATION -> R.array.support_after_vacation
            SupportBranch.MONDAY -> R.array.support_monday
            else -> R.array.support_normal
        }
    )
    val pool = if (items.size > 1 && previous != null) items.filter { it != previous } else items.toList()
    return pool[Random.nextInt(pool.size)]
}

/** Подпись шага ритуала по ключу (ресурсы уже в strings.xml). */
@Composable
fun stepLabel(key: String): String = stringResource(
    id = when (key) {
        "wake" -> R.string.morning_step_wake
        "weigh" -> R.string.morning_step_weigh
        "exercise" -> R.string.morning_step_exercise
        "breakfast" -> R.string.morning_step_breakfast
        "food" -> R.string.morning_step_food
        "vitamins" -> R.string.morning_step_vitamins
        "teeth" -> R.string.morning_step_teeth
        "face" -> R.string.morning_step_face
        "nose" -> R.string.morning_step_nose
        "plans" -> R.string.morning_step_plans
        "useful" -> R.string.morning_step_useful
        "reading" -> R.string.morning_step_reading
        else -> R.string.morning_step_plans
    }
)

/** Название категории токенов (FR-7.1). */
@Composable
fun categoryLabel(category: String): String = stringResource(
    id = when (category) {
        "cafe" -> R.string.token_category_cafe
        "bar" -> R.string.token_category_bar
        "delivery" -> R.string.token_category_delivery
        "hookah" -> R.string.token_category_hookah
        "sweets" -> R.string.token_category_sweets
        "market" -> R.string.token_category_market
        else -> R.string.token_pool_common
    }
)

/** Нейтральная констатация фактов для остального дня (FR-4.5): «Гитара: N дней подряд». */
fun plainStreak(context: Context, moduleTitle: String, days: Int): String =
    "$moduleTitle: $days ${if (days == 1) "день" else if (days in 2..4) "дня" else "дней"} подряд"
