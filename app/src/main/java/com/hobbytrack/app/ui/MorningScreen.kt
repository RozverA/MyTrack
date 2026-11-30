package com.hobbytrack.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.hobbytrack.app.HobbyTrackApp
import com.hobbytrack.app.R
import com.hobbytrack.app.data.MorningDayRow
import com.hobbytrack.app.morning.MorningRitual
import com.hobbytrack.app.tokens.TokenPeriod
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.text.intl.Locale
import kotlinx.serialization.json.buildJsonObject
import kotlinx.coroutines.launch
import kotlinx.serialization.json.put
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/**
 * Экран «Утро» (FR-4). Порядок шагов фиксированный, отмечать можно любой.
 * В выходные доступен вручную и НЕ идёт в статистику (counted=false, FR-4.4).
 * В отпуске ритуал отключён полностью (FR-8.2) — показываем заглушку.
 */
@Composable
fun MorningScreen(app: HobbyTrackApp) {
    val today = LocalDate.now().toString()
    val scope = rememberCoroutineScope()
    var steps by remember { mutableStateOf(setOf<String>()) }
    var exerciseLevel by remember { mutableStateOf(0) }
    var wakeActual by remember { mutableStateOf<LocalTime?>(null) }
    var percent by remember { mutableStateOf(0.0) }
    var supportBranch by remember { mutableStateOf(SupportBranch.NORMAL) }
    var onVacation by remember { mutableStateOf(false) }
    var tokensEnabled by remember { mutableStateOf(true) }
    var saved by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        onVacation = app.repo.onVacation(today)
        tokensEnabled = app.db.settingsDao().get("morning_tokens_enabled") != "false"
        // Восстановление сегодняшнего дня
        app.db.morningDao().byDate(today)?.let { row ->
            // парсим ключи шагов из JSON примитивно
            val keys = Regex("\"([a-z]+)\":\\s*(true|1\\.0|1)").findAll(row.stepsJson).map { it.groupValues[1] }.toSet()
            steps = keys
            exerciseLevel = Regex("\"exercise_level\":(\\d)").find(row.stepsJson)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            percent = row.percent
        }
        // Факт подъёма из журнала
        app.db.wakeDao().byDate(today)?.actual?.let { wakeActual = LocalTime.ofSecondOfDay(it.toLong() * 60) }
        // Цель подъёма из настроек (минуты от полуночи), коридор «позже» 30 мин (FR-4.2)
        val targetMin = app.db.settingsDao().get("alarm_target_minutes")?.toIntOrNull() ?: (6 * 60 + 40)
        val p = MorningRitual.percent(
            checked = steps,
            exerciseLevel = exerciseLevel,
            wakeActual = wakeActual,
            wakeTarget = LocalTime.ofSecondOfDay(targetMin.toLong() * 60),
            corridorLateMinutes = 30,
        )
        percent = p
        // Поддержка утром: ветка по контексту (FR-4.5)
        val recent = app.db.morningDao().countedRecent(3).map { r -> r.percent }
        val yesterdayVacation = app.repo.onVacation(LocalDate.now().minusDays(1).toString())
        val branch = SupportBranch.pick(yesterdayVacation, LocalDate.now().dayOfWeek, recent)
        supportBranch = branch
    }

    // Пересчёт процента при каждом изменении шагов
    LaunchedEffect(steps, exerciseLevel, wakeActual) {
        val targetMin = app.db.settingsDao().get("alarm_target_minutes")?.toIntOrNull() ?: (6 * 60 + 40)
        percent = MorningRitual.percent(
            checked = steps,
            exerciseLevel = exerciseLevel,
            wakeActual = wakeActual,
            wakeTarget = LocalTime.ofSecondOfDay(targetMin.toLong() * 60),
            corridorLateMinutes = 30,
        )
    }

    val isWeekend = LocalDate.now().dayOfWeek == DayOfWeek.SATURDAY || LocalDate.now().dayOfWeek == DayOfWeek.SUNDAY

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { Text(stringResource(R.string.morning_title), style = MaterialTheme.typography.headlineMedium) }
        if (onVacation) {
            item { Text("Отпуск — ритуал выключен.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        if (isWeekend) {
            item { Text("Выходной: доступен вручную, в статистику не идёт.", color = MaterialTheme.colorScheme.tertiary) }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.morning_percent).format(percent), style = MaterialTheme.typography.titleLarge)
                    val text = supportText(supportBranch, null)
                    Spacer(Modifier.height(6.dp))
                    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        // Базовые шаги (вес редактируется в настройках; сумма базы контролируется, FR-4.1)
        if (!onVacation) items(MorningRitual.BASE_STEPS.map { it.key }) { key ->
            StepRow(
                label = stepLabel(key),
                weight = MorningRitual.BASE_STEPS.first { it.key == key }.weight,
                checked = if (key == "wake") wakeActual != null else key in steps,
                enabled = key != "wake", // «встал» приходит из будильника
                onToggle = { on ->
                    steps = if (on) steps + key else steps - key
                    recompute(app, scope, today, steps, exerciseLevel, wakeActual, tokensEnabled, isWeekend) { saved = true }
                },
                extra = null,
            )
            if (key == "exercise") {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = exerciseLevel == 0, onClick = { exerciseLevel = 0; recompute(app, scope, today, steps, 0, wakeActual, tokensEnabled, isWeekend) { saved = true } }, label = { Text(stringResource(R.string.morning_exercise_none)) })
                    FilterChip(selected = exerciseLevel == 1, onClick = { exerciseLevel = 1; recompute(app, scope, today, steps, 1, wakeActual, tokensEnabled, isWeekend) { saved = true } }, label = { Text(stringResource(R.string.morning_exercise_light)) })
                    FilterChip(selected = exerciseLevel == 2, onClick = { exerciseLevel = 2; recompute(app, scope, today, steps, 2, wakeActual, tokensEnabled, isWeekend) { saved = true } }, label = { Text(stringResource(R.string.morning_exercise_strength)) })
                }
            }
        }
        if (!onVacation) item { Text("Бонусы сверх 100%:", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
        if (!onVacation) items(MorningRitual.BONUS_STEPS.map { it.key }) { key ->
            StepRow(
                label = stepLabel(key),
                weight = MorningRitual.BONUS_STEPS.first { it.key == key }.weight,
                checked = key in steps,
                enabled = true,
                onToggle = { on ->
                    steps = if (on) steps + key else steps - key
                    recompute(app, scope, today, steps, exerciseLevel, wakeActual, tokensEnabled, isWeekend) { saved = true }
                },
                extra = null,
            )
        }
        item {
            if (saved) Text("Сохранено. Максимум 107%, база ${MorningRitual.baseWeightsSum().toInt()}%", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun StepRow(label: String, weight: Double, checked: Boolean, enabled: Boolean, onToggle: (Boolean) -> Unit, extra: @Composable (() -> Unit)?) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 4.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodyLarge)
                Text("+${weight.toInt()}%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                extra?.invoke()
            }
            Switch(checked = checked, onCheckedChange = onToggle, enabled = enabled)
        }
    }
}

/** Пересчёт процента и начисление бонуса в общий пул (FR-4.3): ≤75% → 0, 76–99% → +0.1, ≥100% → +0.2. */
private fun recompute(
    app: HobbyTrackApp,
    scope: kotlinx.coroutines.CoroutineScope,
    today: String,
    steps: Set<String>,
    exerciseLevel: Int,
    wakeActual: LocalTime?,
    tokensEnabled: Boolean,
    weekend: Boolean,
    onSaved: () -> Unit,
) {
    scope.launch {
        val targetMin = app.db.settingsDao().get("alarm_target_minutes")?.toIntOrNull() ?: (6 * 60 + 40)
        val p = MorningRitual.percent(steps, exerciseLevel, wakeActual, LocalTime.ofSecondOfDay(targetMin.toLong() * 60), 30)
        val prevBonus = app.db.morningDao().byDate(today)?.bonusTokens ?: 0.0
        val bonus = if (tokensEnabled && !weekend) MorningRitual.tokenBonus(p) else 0.0
        val json = buildJsonObject {
            for (k in steps) put(k, true)
            put("exercise_level", exerciseLevel)
        }.toString()
        app.db.morningDao().upsert(MorningDayRow(date = today, percent = p, stepsJson = json, bonusTokens = bonus, counted = !weekend))
        // Начисляем только разницу, чтобы не фармить при повторных переключениях
        if (bonus > prevBonus) {
            app.repo.grantTokens(TokenCategoryPools.COMMON, bonus - prevBonus, source = "morning")
            com.hobbytrack.app.widget.WidgetRefresh.all(app)
        }
        onSaved()
    }
}

private object TokenCategoryPools { const val COMMON = "common" }
