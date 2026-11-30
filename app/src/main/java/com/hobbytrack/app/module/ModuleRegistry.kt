package com.hobbytrack.app.module

import android.content.Context
import com.hobbytrack.app.data.AppDb
import com.hobbytrack.app.data.ModuleRow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json

/**
 * Реестр модов (FR-1). Манифесты лежат в каталоге assets modules (json-файлы).
 * Новый мод добавляется простым файлом манифеста — код ядра не меняется (FR-1.4).
 */
object ModuleRegistry {

    private val json = Json { ignoreUnknownKeys = true }

    /** Синхронизация assets -> таблица modules. Существующие enabled-флаги пользователя сохраняются. */
    suspend fun syncFromAssets(context: Context, db: AppDb) {
        val dao = db.moduleDao()
        val existing = mutableMapOf<String, Boolean>()
        // Читаем текущие состояния: обход Flow первой эмиссии недопустим в suspend без collect,
        // поэтому берём срез из синхронного запроса allOnce.
        existing.putAll(dao.observeAll().first().associate { it.id to it.enabled })
        context.assets.list("modules")?.forEach { name ->
            if (!name.endsWith(".json")) return@forEach
            val text = context.assets.open("modules/$name").bufferedReader().use { it.readText() }
            val manifest = json.decodeFromString(ModuleManifest.serializer(), text)
            dao.insert(
                ModuleRow(
                    id = manifest.id,
                    title = manifest.title,
                    type = manifest.type,
                    enabled = existing[manifest.id] ?: manifest.enabled,
                    manifestJson = text,
                )
            )
        }
    }

    fun parse(manifestJson: String): ModuleManifest =
        json.decodeFromString(ModuleManifest.serializer(), manifestJson)
}
