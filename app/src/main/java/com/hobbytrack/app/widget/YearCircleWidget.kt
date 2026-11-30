package com.hobbytrack.app.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.glance.GlanceId
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Box
import androidx.glance.GlanceModifier
import androidx.glance.layout.fillMaxSize
import androidx.glance.text.Text
import androidx.glance.unit.ColorProvider
import java.time.LocalDate

/**
 * Виджет «Круг года» (FR-6.1), минимум 2×2.
 *
 * Январь сверху, месяцы ПРОТИВ часовой стрелки; текущая дата — маркер на ободе.
 * Горизонт: 12 слотов = текущий месяц + 11 вперёд. Затемнение — скользящее окно
 * максимум 3 месяца назад (дуга памяти поверх основного круга).
 *
 * Память (FR-6.3): bitmap точно по размеру виджета, RGB_565, рисуем ОДИН РАЗ
 * в provideGlance до provideContent (Glance вызывает provideContent несколько раз).
 * Запасной текстовый layout без картинок — на случай ошибки отрисовки.
 */
class YearCircleWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // Рисуем ровно один bitmap ДО provideContent (требование FR-6.3).
        // appWidgetId может быть недоступен/некорректен — берём безопасный размер по умолчанию.
        val awm = android.appwidget.AppWidgetManager.getInstance(context)
        val appWidgetId = GlanceIdCompat.toInt(id)
        val opts = if (appWidgetId > 0) {
            runCatching { awm.getAppWidgetOptions(appWidgetId) }.getOrNull()
        } else null
        val dpW = opts?.getInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0) ?: 0
        val dpH = opts?.getInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0) ?: 0
        val density = context.resources.displayMetrics.density
        // Если лаунчер не отдал размеры (большой виджет на рабочем столе) — разумный дефолт 3x2
        val effW = if (dpW > 0) dpW else 220
        val effH = if (dpH > 0) dpH else 150
        val w = (effW * density).toInt().coerceIn(64, MAX_SIDE_PX)
        val h = (effH * density).toInt().coerceIn(64, MAX_SIDE_PX)
        val bitmap = runCatching { drawYearCircle(w, h) }.getOrNull()

        provideContent {
            if (bitmap != null) {
                Box(modifier = GlanceModifier.fillMaxSize()) {
                    Image(
                        provider = ImageProvider(bitmap),
                        contentDescription = "Круг года",
                        modifier = GlanceModifier.fillMaxSize(),
                    )
                }
            } else {
                // Запасной текстовый layout без картинок (FR-6.3)
                Text(
                    text = fallbackLabel(),
                    style = androidx.glance.text.TextStyle(color = ColorProvider(Color.WHITE)),
                )
            }
        }
    }

    companion object {
        private const val MAX_SIDE_PX = 800 // запас по памяти: 800×800 RGB_565 ≈ 1.2 МБ

        /** Угол начала месяца по SPEC FR-6.1 (0° = 3 часа). Против часовой = отрицательный sweep. */
        val MONTH_START_ANGLE = intArrayOf(270, 240, 210, 180, 150, 120, 90, 60, 30, 0, 330, 300)
        val MONTH_SHORT = arrayOf("янв", "фев", "мар", "апр", "май", "июн", "июл", "авг", "сен", "окт", "ноя", "дек")

        /** Подпись для аварийного текстового layout. */
        fun fallbackLabel(today: LocalDate = LocalDate.now()): String =
            "${MONTH_SHORT[today.monthValue - 1]} ${today.dayOfMonth}"

        /**
         * Отрисовать круг: горизонт = текущий месяц + 11 вперёд; память = 3 месяца назад дугой.
         */
        fun drawYearCircle(width: Int, height: Int, today: LocalDate = LocalDate.now()): Bitmap {
            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565)
            val canvas = Canvas(bmp)

            val cx = width / 2f
            val cy = height / 2f
            val r = (minOf(width, height) / 2f) * 0.80f
            val ring = r * 0.22f

            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
            val curMonth = today.monthValue - 1 // 0..11

            // Основной круг: 12 слотов горизонта (текущий месяц + 11 вперёд), против часовой
            for (slot in 0 until 12) {
                val monthIndex = (curMonth + slot) % 12
                val start = MONTH_START_ANGLE[monthIndex].toFloat()
                paint.color = when (slot) {
                    0 -> Color.parseColor("#FF3B30")   // текущий месяц — красный акцент
                    1, 2, 3 -> Color.parseColor("#EDEDED")
                    else -> Color.parseColor("#6E6E6E") // дальний горизонт тусклее
                }
                paint.strokeWidth = ring
                // против часовой = отрицательный sweep (SPEC FR-6.1)
                canvas.drawArc(cx - r, cy - r, cx + r, cy + r, start, -30f, false, paint)
            }

            // Дуга памяти: скользящее окно максимум 3 месяца назад (затемнение)
            paint.strokeWidth = ring * 0.45f
            for (back in 1..3) {
                val monthIndex = ((curMonth - back) % 12 + 12) % 12
                val alpha = (140 - back * 40).coerceAtLeast(30)
                paint.color = Color.argb(alpha, 158, 158, 158)
                val start = MONTH_START_ANGLE[monthIndex].toFloat()
                canvas.drawArc(cx - r * 0.70f, cy - r * 0.70f, cx + r * 0.70f, cy + r * 0.70f, start, -30f, false, paint)
            }

            // Маркер текущей даты на ободе: день пропорционален внутри сектора месяца
            paint.style = Paint.Style.FILL
            paint.color = Color.WHITE
            val dayFraction = today.dayOfMonth.toFloat() / today.lengthOfMonth()
            val angleDeg = MONTH_START_ANGLE[curMonth] - 30f * dayFraction
            val angleRad = Math.toRadians(angleDeg.toDouble())
            val mx = cx + r * Math.cos(angleRad).toFloat()
            val my = cy + r * Math.sin(angleRad).toFloat()
            canvas.drawCircle(mx, my, ring * 0.20f, paint)

            // Подписи месяцев каждые 3 слота (системный шрифт: dot-matrix в виджете невозможен, FR-6.4)
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#EDEDED")
                textSize = (minOf(width, height) * 0.06f)
                textAlign = Paint.Align.CENTER
            }
            for (slot in 0 until 12 step 3) {
                val monthIndex = (curMonth + slot) % 12
                val midAngle = MONTH_START_ANGLE[monthIndex] - 15f
                val rad = Math.toRadians(midAngle.toDouble())
                val lx = cx + r * 0.55f * Math.cos(rad).toFloat()
                val ly = cy + r * 0.55f * Math.sin(rad).toFloat() + tp.textSize / 3f
                canvas.drawText(MONTH_SHORT[monthIndex], lx, ly, tp)
            }
            return bmp
        }
    }
}
