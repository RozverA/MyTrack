package com.hobbytrack.app.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Явное мгновенное обновление виджетов после записи данных (FR-6.3):
 * updatePeriodMillis даёт только фон, после действия пользователя зовём GlanceAppWidget.update().
 */
object WidgetRefresh {

    fun all(context: Context) {
        refresh(context, YearCircleWidget(), YearCircleWidgetReceiver::class.java)
        refresh(context, PrepareWidget(), PrepareWidgetReceiver::class.java)
    }

    /** Обновить конкретный виджет по всем установленным экземплярам. */
    fun refresh(context: Context, widget: GlanceAppWidget, receiver: Class<out GlanceAppWidgetReceiver>) {
        CoroutineScope(Dispatchers.IO).launch {
            val ids = GlanceAppWidgetManagerCompat.allIds(context, receiver)
            ids.forEach { id ->
                runCatching { widget.update(context, id) }
                    .onFailure { com.hobbytrack.app.util.L.w("widget", "обновление виджета id=$id не удалось", it) }
            }
        }
    }
}
