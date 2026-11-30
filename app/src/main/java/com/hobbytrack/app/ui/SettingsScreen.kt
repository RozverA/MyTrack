package com.hobbytrack.app.ui

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.hobbytrack.app.HobbyTrackApp
import com.hobbytrack.app.R
import com.hobbytrack.app.alarm.WakeAlarmScheduler
import com.hobbytrack.app.morning.MorningRitual
import com.hobbytrack.app.notify.ErrorLog
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Настройки: цель будильника и выходные (FR-3.8), проверка FULL_SCREEN_INTENT (FR-3.1),
 * галочка «начислять токены за утро» (FR-4.3, анти-фарм), предупреждение о сумме весов (FR-4.1),
 * отпуск (FR-8.1), статус синка (FR-9.1), лог ошибок (NFR-12).
 */
@Composable
fun SettingsScreen(app: HobbyTrackApp) {
    val context = LocalContext.current
    var targetMin by remember { mutableStateOf(6 * 60 + 40) }
    var weekendAlarm by remember { mutableStateOf(false) }
    var morningTokens by remember { mutableStateOf(true) }
    var fsiAllowed by remember { mutableStateOf(true) }
    var vacationRange by remember { mutableStateOf<String?>(null) }
    var syncInfo by remember { mutableStateOf("") }
    var logText by remember { mutableStateOf("") }
    var showLog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        targetMin = app.db.settingsDao().get("alarm_target_minutes")?.toIntOrNull() ?: targetMin
        weekendAlarm = app.db.settingsDao().get("alarm_weekend") == "true"
        morningTokens = app.db.settingsDao().get("morning_tokens_enabled") != "false"
        fsiAllowed = runCatching {
            context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
        }.onFailure { com.hobbytrack.app.util.L.w("settings", "canUseFullScreenIntent недоступен", it) }
            .getOrDefault(true)
        app.db.vacationDao().latest()?.let { vacationRange = "${it.start} — ${it.end}" }
        syncInfo = app.db.settingsDao().get("sheets_last_sync")?.let { "Последняя выгрузка: $it" } ?: "Синк ещё не выполнялся"
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineMedium) }

        // Будильник (FR-3)
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.settings_alarm_target), style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            targetMin -= 5
                            app.scope.launch { app.db.settingsDao().put(com.hobbytrack.app.data.SettingRow("alarm_target_minutes", targetMin.toString())) }
                        }) { Text("-5") }
                        Text("%02d:%02d".format(targetMin / 60, targetMin % 60), style = MaterialTheme.typography.titleLarge)
                        OutlinedButton(onClick = {
                            targetMin += 5
                            app.scope.launch { app.db.settingsDao().put(com.hobbytrack.app.data.SettingRow("alarm_target_minutes", targetMin.toString())) }
                        }) { Text("+5") }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(R.string.settings_alarm_weekend))
                        Switch(checked = weekendAlarm, onCheckedChange = { on ->
                            weekendAlarm = on
                            app.scope.launch {
                                app.db.settingsDao().put(com.hobbytrack.app.data.SettingRow("alarm_weekend", on.toString()))
                                WakeAlarmScheduler.rescheduleAll(context)
                            }
                        })
                    }
                    // FR-3.1: проверка разрешения полноэкранного окна
                    if (fsiAllowed) {
                        Text(stringResource(R.string.settings_fsi_ok), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    } else {
                        Button(onClick = {
                            runCatching {
                                com.hobbytrack.app.util.L.i("settings", "открываем настройки полноэкранных уведомлений")
                                context.startActivity(
                                    Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
                                        .setData(android.net.Uri.parse("package:${context.packageName}"))
                                )
                            }
                        }) { Text(stringResource(R.string.settings_fsi_denied)) }
                    }
                }
            }
        }

        // Утро: анти-фарм токенов (FR-4.3) + контроль суммы весов (FR-4.1)
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(R.string.settings_tokens_for_morning))
                        Switch(checked = morningTokens, onCheckedChange = { on ->
                            morningTokens = on // статистика остаётся, начисление прекращается
                            app.scope.launch { app.db.settingsDao().put(com.hobbytrack.app.data.SettingRow("morning_tokens_enabled", on.toString())) }
                        })
                    }
                    val sum = MorningRitual.baseWeightsSum()
                    if (sum != MorningRitual.BASE_SUM_TARGET) {
                        Text(stringResource(R.string.morning_weights_broken), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        // Отпуск (FR-8): вручную диапазоном, глушит будильник/ритуал/напоминания, +1 токен/день
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.vacation_title), style = MaterialTheme.typography.titleMedium)
                    vacationRange?.let { Text(stringResource(R.string.vacation_active, it), color = MaterialTheme.colorScheme.primary) }
                    OutlinedButton(onClick = {
                        // Демо-диапазон на неделю вперёд; ручной ввод дат — следующий шаг UI
                        val s = LocalDate.now(); val e = s.plusDays(7)
                        app.scope.launch {
                            app.repo.setVacation(s.toString(), e.toString())
                            vacationRange = "$s — $e"
                            WakeAlarmScheduler.rescheduleAll(context)
                        }
                    }) { Text("Отпуск неделю с сегодня") }
                }
            }
        }

        // Синк (FR-9.1): статус, неотправленные, «выгрузить сейчас»
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.sync_title), style = MaterialTheme.typography.titleMedium)
                    Text(syncInfo, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick = {
                        app.scope.launch {
                            runCatching { com.hobbytrack.app.sync.SheetsSync.uploadNow(app) }
                                .onFailure { ErrorLog.append(context, "sheets", it) }
                        }
                    }) { Text(stringResource(R.string.sync_now)) }
                }
            }
        }

        // Лог ошибок синка и будильников (NFR раздел 12)
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    OutlinedButton(onClick = {
                        showLog = !showLog
                        if (showLog) logText = ErrorLog.read(context)
                    }) { Text(stringResource(R.string.settings_log)) }
                    if (showLog && logText.isNotBlank()) {
                        Text(logText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
