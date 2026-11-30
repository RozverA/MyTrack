package com.hobbytrack.app.sync

import android.content.Context
import android.net.Uri
import com.hobbytrack.app.HobbyTrackApp
import com.hobbytrack.app.notify.ErrorLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Синк с Google Sheets (FR-9.1): локальная БД — источник истины, лист — только зеркало.
 * - Service account: JSON ключа лежит в filesDir/service_account.json (вне git, NFR-секреты).
 * - Refresh access_token через OAuth2 token endpoint (без лишних зависимостей).
 * - Запись батчем values:append, идемпотентность по entry_id (дубли исключены).
 * - Ошибка -> экспоненциальный backoff (StateSync.backoffMs), статус «синк сломан» (FR-9.3).
 */
object SheetsSync {

    private const val TOKEN_URL = "https://oauth2.googleapis.com/token"
    private const val SCOPE = "https://www.googleapis.com/auth/spreadsheets"
    private val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

    /** Выгрузка из UI («Выгрузить сейчас») и из SyncWorker. */
    suspend fun uploadNow(app: HobbyTrackApp) {
        val ctx: Context = app
        val cfg = Config.load(ctx) ?: run {
            ErrorLog.append(ctx, "sheets", IllegalStateException("нет service_account.json / sheet_id — синк не настроен"))
            return
        }
        val pending = app.db.entryDao().pendingSync()
        if (pending.isEmpty()) { com.hobbytrack.app.util.L.d("sheets", "нечего выгружать, пропуск"); return }
        com.hobbytrack.app.util.L.i("sheets", "выгружаем ${pending.size} записей")
        val token = TokenStore.accessToken(ctx, cfg) ?: run {
            markBroken(app, "не удалось получить access_token")
            return
        }
        val rows = pending.map { e ->
            val m = app.db.moduleDao().byId(e.moduleId)
            listOf(
                e.entryId,                       // ключ идемпотентности (FR-9.1)
                m?.title ?: e.moduleId,
                dateFmt.format(Date(e.ts)),
                e.payload,
            )
        }
        val body = kotlinx.serialization.json.Json.encodeToString(
            BatchRequest.serializer(), BatchRequest(rows)
        )
        val url = "https://sheets.googleapis.com/v4/spreadsheets/${cfg.sheetId}/values/${cfg.tab}:append?valueInputOption=RAW&insertDataOption=INSERT_ROWS"
        val result = Http.postJson(url, body, token)
        if (result is Http.Result.Ok) {
            com.hobbytrack.app.util.L.i("sheets", "выгрузка успешна: ${pending.size} записей")
            // Помечаем отправленные entry_id в settings (synced:<entry_id>) — без дублей при повторе
            for (e in pending) app.repo.putSetting("synced:${e.entryId}", "1")
            app.repo.putSetting("sheets_last_sync", dateFmt.format(Date()))
            app.db.settingsDao().put(com.hobbytrack.app.data.SettingRow("sync_broken", ""))
            StateSync.resetBackoff()
        } else if (result is Http.Result.Err) {
            // в файл и logcat — с полным стеком; короткая причина — в плашку «синк сломан»
            com.hobbytrack.app.util.L.e("sheets", RuntimeException("http ${result.code}: ${result.body.take(300)}"))
            markBroken(app, "http ${result.code}")
        }
    }

    private suspend fun markBroken(app: HobbyTrackApp, reason: String) {
        // FR-9.3: явная плашка «синк сломан, переавторизуйся» + backoff до следующей попытки
        app.repo.putSetting("sync_broken", "Синк сломан ($reason) — переавторизуйся")
        app.repo.putSetting("sync_next_try_ms", (System.currentTimeMillis() + StateSync.nextBackoffMs()).toString())
    }

    /** Конфиг: путь к ключу и id листа задаются один раз (в демо — из assets/config). */
    data class Config(val keyJsonPath: String, val sheetId: String, val tab: String) {
        companion object {
            fun load(ctx: Context): Config? = runCatching {
                val sa = java.io.File(ctx.filesDir, "service_account.json")
                if (!sa.exists()) return null
                val sheetId = ctx.assets.open("config/sheet_id.txt").bufferedReader().readText().trim()
                val tab = "log"
                Config(sa.absolutePath, sheetId, tab)
            }.onFailure { com.hobbytrack.app.util.L.w("sheets", "не удалось прочитать конфиг синка (sheet_id)", it) }
                .getOrNull()
        }
    }

    @kotlinx.serialization.Serializable
    private data class BatchRequest(val values: List<List<String>>)
}

/** Backoff для фоновых попыток синка: 15м → 1ч → 4ч → 12ч (митигация квот, SPEC раздел 16). */
object StateSync {
    private var failures = 0
    private val steps = longArrayOf(15 * 60_000L, 60 * 60_000L, 4 * 3600_000L, 12 * 3600_000L)
    fun nextBackoffMs(): Long = steps[minOf(failures++, steps.size - 1).toInt()]
    fun resetBackoff() { failures = 0 }
}
