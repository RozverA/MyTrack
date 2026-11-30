package com.hobbytrack.app.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

/**
 * Receiver виджета «Круг года» (FR-6.1).
 * Обновление: updatePeriodMillis не чаще 30 мин (в xml), мгновенно после записи —
 * явный GlanceAppWidget.update() (FR-6.3). Важно: updateAppWidgetState сам UI не обновляет.
 */
class YearCircleWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = YearCircleWidget()

    companion object {
        /** Явное мгновенное обновление после записи данных (FR-6.3). */
        suspend fun refreshNow(context: Context) {
            val w = YearCircleWidget()
            GlanceAppWidgetManagerCompat.allIds(context, YearCircleWidgetReceiver::class.java).forEach { id ->
                runCatching { w.update(context, id) }
            }
        }
    }
}

/** Receiver виджета «Подготовка» (FR-6.2). */
class PrepareWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PrepareWidget()

    companion object {
        /** Явное мгновенное обновление после записи данных (FR-6.3). */
        suspend fun refreshNow(context: Context) {
            val w = PrepareWidget()
            GlanceAppWidgetManagerCompat.allIds(context, PrepareWidgetReceiver::class.java).forEach { id ->
                runCatching { w.update(context, id) }
            }
        }
    }
}

/** Получение GlanceId по классическим appWidgetId (для явного update после записи). */
object GlanceAppWidgetManagerCompat {
    fun allIds(context: Context, receiver: Class<out GlanceAppWidgetReceiver>): List<GlanceId> {
        val awm = android.appwidget.AppWidgetManager.getInstance(context)
        val component = android.content.ComponentName(context, receiver)
        // В glance 1.1 формат строки GlanceId: "glance-id-<appWidgetId>" (проверено по исходникам AndroidX)
        return awm.getAppWidgetIds(component).map { id -> GlanceIdString(id.toString()) }
    }
}

/** GlanceId -> appWidgetId (внутренний формат glance-1.1: "glance-id-N"). */
object GlanceIdCompat {
    fun toInt(id: GlanceId): Int = id.toString().filter { it.isDigit() }.toIntOrNull() ?: 0
}

/** Прозрачная реализация GlanceId с каноническим строковым представлением glance 1.1. */
private class GlanceIdString(val raw: String) : GlanceId {
    override fun toString(): String = "glance-id-$raw"
    override fun equals(other: Any?): Boolean = other is GlanceIdString && other.raw == raw
    override fun hashCode(): Int = raw.hashCode()
}
