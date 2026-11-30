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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import com.hobbytrack.app.data.ModuleRow
import com.hobbytrack.app.planner.PlannerDecision
import kotlinx.coroutines.launch

/**
 * Экран «Сегодня» (FR-5): что предлагает планировщик, карточка дня, свайп-замена —
 * здесь кнопками «Заменить» (причина «есть вдохновение на X» сохраняется, FR-5.2).
 */
@Composable
fun TodayScreen(app: HobbyTrackApp) {
    val modules by app.db.moduleDao().observeAll().collectAsState(initial = emptyList())
    var decision by remember { mutableStateOf<PlannerDecision?>(null) }
    var refresh by remember { mutableStateOf(0) }

    androidx.compose.runtime.LaunchedEffect(refresh) {
        decision = app.db.let {
            val repo = com.hobbytrack.app.data.Repository(it)
            com.hobbytrack.app.planner.HobbyPlanner.plan(repo, modules.filter { m -> m.enabled })
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(stringResource(R.string.nav_today), style = MaterialTheme.typography.headlineMedium)
        }
        item {
            val d = decision
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    when {
                        d == null -> Text("Планируем…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        d.restDay -> Text(stringResource(R.string.hobby_rest_day), style = MaterialTheme.typography.titleMedium)
                        else -> {
                            Text("Сегодня: ${d.title}", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(4.dp))
                            Text(d.reason, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                // Ручная замена повышает вес мода при 3 подряд (FR-5.2)
                                OutlinedButton(onClick = {
                                    val a = application as HobbyTrackApp
                                    a.scope.launch {
                                        com.hobbytrack.app.planner.HobbyPlanner.recordManualOverride(a.db, d.moduleId)
                                        refresh++
                                    }
                                }) { Text("Заменить") }
                                if (!d.restDay) {
                                    TextButton(onClick = {
                                        val a = application as HobbyTrackApp
                                        a.scope.launch {
                                            a.repo.addEntry(d.moduleId, """{"minutes":15,"note":"сегодня"}""")
                                            com.hobbytrack.app.widget.WidgetRefresh.all(a)
                                            refresh++
                                        }
                                    }) { Text(stringResource(R.string.entry_add)) }
                                }
                            }
                        }
                    }
                }
            }
        }
        // Очереди включённых модов с плашкой «очередь пуста» (FR-1.2)
        items(modules.filter { it.enabled }, key = { it.id }) { m ->
            ModuleQueueCard(app, m)
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun ModuleQueueCard(app: HobbyTrackApp, m: ModuleRow) {
    val queue by app.db.taskDao().observeQueue(m.id).collectAsState(initial = emptyList())
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(m.title, style = MaterialTheme.typography.titleMedium)
                if (m.type != "practice" && queue.none { it.status != "done" }) {
                    Text(stringResource(R.string.module_queue_empty), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                }
            }
            for (t in queue.take(4)) {
                val overdue = app.repo.overdueDays(t, System.currentTimeMillis())
                Text(
                    "• ${t.title}" + if (overdue > 0) " (${stringResource(R.string.task_status_overdue, overdue)})" else "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (overdue > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}
