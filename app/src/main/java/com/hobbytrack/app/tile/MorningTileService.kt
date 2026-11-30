package com.hobbytrack.app.tile

import android.app.PendingIntent
import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.hobbytrack.app.MainActivity
import com.hobbytrack.app.R
import java.time.DayOfWeek
import androidx.work.WorkManager
import java.time.LocalDate
import kotlin.concurrent.thread

/**
 * Плитка в шторке «Утро N/10» (FR-4.4).
 * Важно: на Android 14+ запуск активити из плитки — только startActivityAndCollapse(PendingIntent),
 * старая версия с Intent бросает исключение (см. QWEN.md).
 */
class MorningTileService : TileService() {

    override fun onClick() {
        // PendingResult сам завершает session внутри startActivityAndCollapse
        @Suppress("DEPRECATION")
        val pi = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_LAUNCHER)
                putExtra("open", "morning") // открываем сразу экран «Утро»
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        startActivityAndCollapse(pi)
    }

    override fun onStartListening() {
        val tile = qsTile ?: return
        val db = (application as com.hobbytrack.app.HobbyTrackApp).db
        val today = LocalDate.now().toString()
        tile.state = Tile.STATE_ACTIVE
        tile.label = getString(R.string.tile_morning_label)
        // В выходные и отпуске плитка просто доступна вручную (FR-4.4), не подсвечивается как долг
        thread {
            val done = runCatching {
                kotlinx.coroutines.runBlocking {
                db.morningDao().byDate(today)?.stepsJson?.let { json ->
                    // считаем отмеченные шаги по числу true в JSON шагов ритуала
                    Regex(""":\s*true""").findAll(json).count()
                } ?: 0
                }
            }.onFailure { com.hobbytrack.app.util.L.w("tile", "не удалось посчитать шаги ритуала", it) }
                .getOrDefault(0)
            val weekend = LocalDate.now().dayOfWeek == DayOfWeek.SATURDAY ||
                LocalDate.now().dayOfWeek == DayOfWeek.SUNDAY
            tile.label = if (weekend) "Утро $done/12" else "Утро $done/10"
            com.hobbytrack.app.widget.WidgetRefresh.all(this)
            // Синк запускаем и из плитки: фоновый синк — не гарантия (FR-9.3)
            runCatching { com.hobbytrack.app.sync.SyncScheduler.scheduleNow(applicationContext) }
                .onFailure { com.hobbytrack.app.util.L.w("tile", "не удалось поставить синк в очередь", it) }
        }
    }
}
