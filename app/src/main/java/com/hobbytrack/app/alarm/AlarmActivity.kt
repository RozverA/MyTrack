package com.hobbytrack.app.alarm

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hobbytrack.app.HobbyTrackApp
import com.hobbytrack.app.R
import com.hobbytrack.app.data.AlarmActionRow
import com.hobbytrack.app.data.WakeLogRow
import com.hobbytrack.app.ui.theme.HobbyTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Полноэкранное окно будильника (FR-3.1, FR-3.2).
 * Показывается только на заблокированном/выключенном экране; при разблокированном
 * система показывает heads-up с кнопками — в тестах не путать.
 *
 * Макет кнопок по SPEC: «НЕ ВСТАЛ» ~40% высоты, «ПЕРЕНЕСТИ +10 МИН» большая,
 * «встал» — мелкий серый текст, активен через 1.5 секунды.
 */
class AlarmActivity : ComponentActivity() {

    private val stoodDelayMs = 1500L // задержка «встал» (Приложение А)
    private val snoozeMinutes = 10   // перенос +10 мин (Приложение А)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Окно будильника поверх локскрина
        setShowWhenLocked(true)
        setTurnScreenOn(true)

        val app = application as HobbyTrackApp
        val targetMin = intent.getIntExtra(WakeAlarmScheduler.EXTRA_TARGET, 6 * 60 + 40)
        val attempt = intent.getIntExtra(WakeAlarmScheduler.EXTRA_ATTEMPT, 0)

        // Запускаем сервис: вибрация USAGE_ALARM идёт в фоне (FR-3.4/3.5)
        startService(Intent(this, AlarmService::class.java).apply { action = AlarmService.ACTION_START })

        setContent {
            HobbyTheme {
                var enabled by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { delay(stoodDelayMs); enabled = true }

                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(Modifier.height(48.dp))
                    Text(
                        LocalTime.ofSecondOfDay(targetMin.toLong() * 60)
                            .format(DateTimeFormatter.ofPattern("HH:mm")),
                        fontSize = 64.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Spacer(Modifier.weight(1f))

                    // «НЕ ВСТАЛ» — большая, ~40% высоты
                    Button(
                        onClick = { onNotUp(app, targetMin, attempt) },
                        modifier = Modifier.fillMaxWidth().height(0.dp).weight(4f),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    ) {
                        Text(stringResource(R.string.alarm_btn_not_up), fontSize = 28.sp)
                    }
                    Spacer(Modifier.height(16.dp))

                    // «ПЕРЕНЕСТИ +10 МИН» — тоже большая
                    Button(
                        onClick = { onSnooze(app, targetMin, attempt) },
                        modifier = Modifier.fillMaxWidth().weight(2.5f),
                    ) {
                        Text(stringResource(R.string.alarm_btn_snooze), fontSize = 20.sp)
                    }
                    Spacer(Modifier.weight(1f))

                    // «встал» — мелкий серый текст, активен через 1.5 с
                    Box {
                        TextButton(
                            onClick = { onStood(app, targetMin, attempt) },
                            enabled = enabled,
                        ) {
                            Text(
                                stringResource(R.string.alarm_btn_stood),
                                fontSize = 13.sp,
                                color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else Color.Gray.copy(alpha = 0.4f),
                            )
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }

    /** «Не встал» → повтор через N минут (настраивается), счётчик попыток растёт (FR-3.3). */
    private fun onNotUp(app: HobbyTrackApp, targetMin: Int, attempt: Int) {
        log(app, "not_up", attempt)
        val repeatMin = runCatching {
            kotlinx.coroutines.runBlocking { app.db.settingsDao().get("alarm_repeat_minutes")?.toIntOrNull() } ?: 5
        }.onFailure { com.hobbytrack.app.util.L.w("alarm", "не удалось прочитать alarm_repeat_minutes", it) }
            .getOrDefault(5)
        WakeAlarmScheduler.schedule(
            app,
            java.time.LocalDateTime.now().plusMinutes(repeatMin.toLong()),
            targetMin,
            attempt + 1,
        )
        finishSelf()
    }

    /** «Перенести» → +10 мин, тоже считается попыткой (FR-3.3). */
    private fun onSnooze(app: HobbyTrackApp, targetMin: Int, attempt: Int) {
        log(app, "snooze", attempt)
        WakeAlarmScheduler.schedule(
            app,
            java.time.LocalDateTime.now().plusMinutes(snoozeMinutes.toLong()),
            targetMin,
            attempt + 1,
        )
        finishSelf()
    }

    /** «Встал» → фиксируем время подъёма, запускаем утренний ритуал (FR-3.3). */
    private fun onStood(app: HobbyTrackApp, targetMin: Int, attempt: Int) {
        log(app, "stood", attempt)
        val now = LocalTime.now()
        val today = LocalDate.now().toString()
        app.scope.launch {
            val dao = app.db.wakeDao()
            val existing = dao.byDate(today)
            dao.insertLog(
                WakeLogRow(
                    date = today,
                    target = targetMin,
                    actual = now.hour * 60 + now.minute,
                    attempts = attempt,
                    dayOfWeek = LocalDate.now().dayOfWeek.value,
                )
            )
        }
        // Открыть экран утреннего ритуала
        startActivity(Intent(this, com.hobbytrack.app.MainActivity::class.java).apply {
            putExtra("open", "morning")
        })
        finishSelf()
    }

    private fun log(app: HobbyTrackApp, action: String, attempt: Int) {
        app.scope.launch {
            app.db.wakeDao().insertAction(AlarmActionRow(ts = System.currentTimeMillis(), action = action, attempt = attempt))
        }
    }

    private fun finishSelf() {
        startService(Intent(this, AlarmService::class.java).apply { action = AlarmService.ACTION_STOP })
        finish()
    }
}
