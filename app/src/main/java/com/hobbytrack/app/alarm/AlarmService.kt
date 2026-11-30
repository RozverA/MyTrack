package com.hobbytrack.app.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.hobbytrack.app.HobbyTrackApp
import com.hobbytrack.app.R
import com.hobbytrack.app.data.AlarmActionRow
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground-сервис будильника (FR-3.5): тип systemExempted, разрешён приложениям
 * с USE_EXACT_ALARM, продолжает вибрацию в фоне и без звука.
 *
 * Вибрация (FR-3.4): прямой вызов Vibrator c VibrationAttributes.USAGE_ALARM — НЕ через
 * канал уведомления (в silent-режиме канал глушится). Паттерн — waveform с плавным
 * нарастанием амплитуды; при отсутствии hasAmplitudeControl() — простой ON/OFF.
 */
class AlarmService : LifecycleService() {

    private var vibrateJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                startForeground(NOTIF_ID, buildNotification(), SERVICE_TYPE())
                startAlarmVibration()
            }
            ACTION_STOP -> stopSelfSafely()
        }
        return START_NOT_STICKY
    }

    private fun stopSelfSafely() {
        vibrateJob?.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** FR-3.4: повторяющийся waveform с нарастанием амплитуды. */
    private fun startAlarmVibration() {
        val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
        val vibrator = vm.defaultVibrator
        vibrateJob?.cancel()
        vibrateJob = lifecycleScope.launch {
            // 8 шагов амплитуды от тихой к полной, повтор цикла
            val amplitudes = intArrayOf(60, 90, 120, 150, 180, 210, 240, 255)
            while (isActive) {
                for (amp in amplitudes) {
                    if (!isActive) break
                    val effect = if (vibrator.hasAmplitudeControl()) {
                        VibrationEffect.createOneShot(450, amp)
                    } else {
                        // простые устройства: ON/OFF паттерн
                        VibrationEffect.createOneShot(450, VibrationEffect.DEFAULT_AMPLITUDE)
                    }
                    val attrs = VibrationAttributes.Builder()
                        .setUsage(VibrationAttributes.USAGE_ALARM)
                        .build()
                    vibrator.vibrate(effect, attrs)
                    delay(600)
                }
            }
        }
    }

    /** Полноэкранное окно показывается только на локскрине; при разблокированном экране — heads-up (FR-3.1). */
    private fun buildNotification(): Notification {
        val fullScreen = PendingIntent.getActivity(
            this, 1, Intent(this, AlarmActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_morning)
            .setContentTitle(getString(R.string.alarm_title))
            .setContentText(getString(R.string.alarm_title))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setFullScreenIntent(fullScreen, true)
            .build()
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.alarm_channel_name), NotificationManager.IMPORTANCE_HIGH)
                    .apply {
                        setSound(null, null) // звук не используем: ставка на вибрацию и экран
                        enableLights(false)
                    }
            )
        }
    }

    companion object {
        const val ACTION_START = "com.hobbytrack.app.alarm.START"
        const val ACTION_STOP = "com.hobbytrack.app.alarm.STOP"
        private const val CHANNEL_ID = "wake_alarm"
        private const val NOTIF_ID = 1001

        /** Тип foreground-сервиса: systemExempted (FR-3.5). */
        private fun SERVICE_TYPE(): Int =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED
            else 0
    }
}
