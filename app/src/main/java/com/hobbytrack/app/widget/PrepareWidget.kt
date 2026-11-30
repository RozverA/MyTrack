package com.hobbytrack.app.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.text.FontFamily
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import android.graphics.Color
import com.hobbytrack.app.MainActivity
import com.hobbytrack.app.data.AppDb
import com.hobbytrack.app.data.EventRow
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import androidx.compose.ui.unit.dp

/**
 * Виджет «Подготовка» (FR-6.2), минимум 3×2: список со скроллом (LazyColumn),
 * при увеличении размера показывает больше строк. Системный моноширинный шрифт (FR-6.4).
 *
 * Строки: локальные события (проверки запасов, дни рождения, личные даты) +
 * события из Google Calendar (кэш синка FR-9.2) + задачи с дедлайном (FR-2.7:
 * дата прошла -> 8 часов мягкий статус «В РАБОТЕ», потом краснеет).
 */
class PrepareWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val db = AppDb.get(context)
        val today = LocalDate.now()
        val rows: List<Row> = runCatching { load(db, today) }
            .onFailure { com.hobbytrack.app.util.L.w("widget", "загрузка данных виджета не удалась", it) }
            .getOrDefault(emptyList())

        provideContent {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(Color.parseColor("#000000"))
                    .padding(8.dp)
                    .clickable(actionStartActivity<MainActivity>()),
            ) {
                Text(
                    text = "Подготовка",
                    style = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        color = ColorProvider(Color.parseColor("#FF3B30")),
                    ),
                )
                if (rows.isEmpty()) {
                    Text("— пусто —", style = monoStyle("#6E6E6E"))
                } else {
                    LazyColumn(modifier = GlanceModifier.defaultWeight()) {
                        rows.forEach { r ->
                            item { Text(r.label(), style = monoStyle(r.colorHex())) }
                        }
                    }
                }
            }
        }
    }

    data class Row(val date: LocalDate, val title: String, val overdueStage: Int = 0) // 0 нет,1 в работе,2 просрочено

    private fun monoStyle(hex: String) = TextStyle(
        fontFamily = FontFamily.Monospace,
        color = ColorProvider(Color.parseColor(hex)),
    )

    private fun Row.colorHex(): String = when (overdueStage) {
        2 -> "#FF3B30"   // краснеет после окна 8ч (FR-2.7)
        1 -> "#EDEDED"   // мягкий статус «В РАБОТЕ»
        else -> "#9E9E9E"
    }

    private fun Row.label(): String {
        val days = ChronoUnit.DAYS.between(LocalDate.now(), date)
        val d = date.format(DateTimeFormatter.ofPattern("dd.MM"))
        return when {
            overdueStage == 2 && days < 0 -> "$d  $title  (просрочено ${-days} дн.)"
            overdueStage == 1 -> "$d  $title  (В РАБОТЕ)"
            days in 0..30 -> "$d  $title  (+$days)"
            else -> "$d  $title"
        }
    }

    private suspend fun load(db: AppDb, today: LocalDate): List<Row> {
        val out = mutableListOf<Row>()
        // Локальные события, горизонт 60 дней
        db.eventDao().upcoming(today.toString(), 40).forEach { e: EventRow ->
            val d = LocalDate.parse(e.eventDate)
            out += Row(d, e.title, overdueStage = if (d.isBefore(today)) 2 else 0)
        }
        // Задачи включённых модов с дедлайном (FR-2.7)
        db.taskDao().upcomingDeadlines(20).forEach { t ->
            val dl = t.deadline ?: return@forEach
            val d = java.time.Instant.ofEpochMilli(dl).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
            val stage = when {
                t.status == "in_progress" && System.currentTimeMillis() < dl + 8L * 3600_000L -> 1
                d.isBefore(today) -> 2
                else -> 0
            }
            out += Row(d, t.title, stage)
        }
        return out.sortedBy { it.date }.take(40)
    }
}
