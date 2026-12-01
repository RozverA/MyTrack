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
import kotlinx.coroutines.launch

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
        // Безопасный каст: не роняем процесс плитки при гонке инициализации
        val app = application as? com.hobbytrack.app.HobbyTrackApp ?: return
        val db = app.db
        val today = LocalDate.now().toString()
        tile.state = Tile.STATE_ACTIVE
        tile.label = getString(R.string.tile_morning_label)
        // В выходные и отпуске плитка просто доступна вручную (FR-4.4), не подсвечивается как долг.
        // Room читаем в scope приложения — НЕ runBlocking из main-потока (StrictMode/ANR).
        app.scope.launch {
            val done = runCatching {
                db.morningDao().byDate(today)?.stepsJson?.let { json ->
                    // считаем отмеченные шаги по числу true в JSON шагов ритуала
                    Regex(""":\s*true""").findAll(json).count()
                } ?: 0
            }.getOrDefault(0)
            val weekend = LocalDate.now().dayOfWeek == DayOfWeek.SATURDAY ||
                LocalDate.now().dayOfWeek == DayOfWeek.SUNDAY
            tile.label = if (weekend) "Утро $done/12" else "Утро $done/10"
            runCatching { tile.updateTile() }
            com.hobbytrack.app.widget.WidgetRefresh.all(this@MorningTileService)
            // Синк запускаем и из плитки: фоновый синк — не гарантия (FR-9.3)
            runCatching { com.hobbytrack.app.sync.SyncScheduler.scheduleNow(applicationContext) }
        }
    }
}
