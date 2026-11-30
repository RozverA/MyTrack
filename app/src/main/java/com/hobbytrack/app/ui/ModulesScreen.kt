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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.hobbytrack.app.HobbyTrackApp
import com.hobbytrack.app.R
import com.hobbytrack.app.module.ModuleManifest
import com.hobbytrack.app.module.ModuleRegistry
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/**
 * Экран «Моды» (FR-1): список, тумблер вкл/выкл (FR-1.3), быстрый ввод по quick_actions
 * из манифеста (FR-5.5 те же кнопки), для Lor — два раздела со своими очередями (FR-1.5).
 */
@Composable
fun ModulesScreen(app: HobbyTrackApp) {
    val modules by app.db.moduleDao().observeAll().collectAsState(initial = emptyList())
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { Text(stringResource(R.string.modules_title), style = MaterialTheme.typography.headlineMedium) }
        items(modules, key = { it.id }) { row ->
            val manifest = remember(row.manifestJson) { ModuleRegistry.parse(row.manifestJson) }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(manifest.title, style = MaterialTheme.typography.titleMedium)
                        Switch(
                            checked = row.enabled,
                            onCheckedChange = { on ->
                                // Выключение убирает мод из UI/виджета/планировщика, данные остаются (FR-1.3)
                                app.scope.launch { app.db.moduleDao().setEnabled(row.id, on); refreshWidgets(app) }
                            },
                        )
                    }
                    if (!row.enabled) {
                        Text(stringResource(R.string.module_enabled_off), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        // Быстрые действия из манифеста: {"minutes":15} -> payload как есть
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (qa in manifest.quick_actions) {
                                OutlinedButton(onClick = {
                                    app.scope.launch {
                                        app.repo.addEntry(row.id, qa.payload.toString())
                                        refreshWidgets(app)
                                    }
                                }) { Text(qa.label) }
                            }
                        }
                        // Ручная запись минут
                        OutlinedButton(onClick = {
                            app.scope.launch {
                                app.repo.addEntry(row.id, buildJsonObject { put("minutes", JsonPrimitive(30)); put("note", JsonPrimitive("вручную")) }.toString())
                                refreshWidgets(app)
                            }
                        }) { Text(stringResource(R.string.entry_add)) }
                        // Разделы Lor: своя очередь на каждый (FR-1.5)
                        if (manifest.type == "sections+queue") {
                            for (sec in manifest.sections) {
                                Text("Раздел: $sec", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                SectionQueue(app, row.id, sec)
                            }
                        } else if (manifest.type == "queue") {
                            SectionQueue(app, row.id, null)
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun SectionQueue(app: HobbyTrackApp, moduleId: String, section: String?) {
    val queue by app.db.taskDao().observeQueue(moduleId).collectAsState(initial = emptyList())
    val shown = queue.filter { section == null || it.section == section }
    if (shown.isEmpty() && section == null) {
        Text(stringResource(R.string.module_queue_empty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
    for (t in shown.take(5)) {
        val overdue = app.repo.overdueDays(t, System.currentTimeMillis())
        val label = t.title + if (t.status == "in_progress") " — ${stringResource(R.string.task_status_in_progress)}" else ""
        Text(
            label + if (overdue > 0) " (${stringResource(R.string.task_status_overdue, overdue)})" else "",
            style = MaterialTheme.typography.bodyMedium,
            color = if (overdue > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
    }
    var title by remember(section) { mutableStateOf("") }
    OutlinedButton(onClick = {
        if (title.isNotBlank()) {
            app.scope.launch {
                app.repo.addTask(moduleId, section, title.trim(), priority = 0, deadline = null)
                title = ""
                refreshWidgets(app)
            }
        }
    }) { Text(stringResource(R.string.task_add)) }
    OutlinedTextField(
        value = title,
        onValueChange = { title = it },
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        placeholder = { Text("Название задачи", color = MaterialTheme.colorScheme.onSurfaceVariant) },
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
    )
}

private fun refreshWidgets(app: HobbyTrackApp) {
    com.hobbytrack.app.widget.WidgetRefresh.all(app)
}
