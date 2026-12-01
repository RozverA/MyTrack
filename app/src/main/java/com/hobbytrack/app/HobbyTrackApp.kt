package com.hobbytrack.app

import android.app.Application
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequest
import java.time.Duration
import androidx.work.WorkManager
import com.hobbytrack.app.data.AppDb
import com.hobbytrack.app.module.ModuleRegistry
import com.hobbytrack.app.notify.ErrorLog
import com.hobbytrack.app.notify.TaskLifecycleWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Application. Холодный старт < 1.5 с (NFR): тяжёлая инициализация — вне main-потока.
 */
class HobbyTrackApp : Application() {

    companion object {
        @Volatile var instance: HobbyTrackApp? = null
            private set
    }

    val db: AppDb by lazy { AppDb.get(this) }
    val repo: com.hobbytrack.app.data.Repository by lazy { com.hobbytrack.app.data.Repository(db) }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        instance = this
        // Диагностика падения (этап «краш после установки»): ставим ПЕРВЫМ, до любой инициализации.
        CrashLog.install(this)
        CrashLog.mark("app: onCreate начало")
        // Страховка от исключений в фоновых потоках Room/WorkManager — ErrorLog + crash.log
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            CrashLog.fatal("uncaught(${t.name})", e)
            ErrorLog.append(this, "uncaught(${t.name})", e)
            prev?.uncaughtException(t, e)
        }
        scope.launch {
            try {
                CrashLog.mark("app: syncFromAssets старт")
                // Реестр модов из манифестов в assets (FR-1.4)
                ModuleRegistry.syncFromAssets(this@HobbyTrackApp, db)
                CrashLog.mark("app: syncFromAssets ок")
                // Фоновый контроль жизненного цикла задач (FR-2): период не чаще 15 мин у WorkManager,
                // берём минимум — 1 час, точные моменты закрытия даёт AlarmManager.
                WorkManager.getInstance(this@HobbyTrackApp).enqueueUniquePeriodicWork(
                    "task-lifecycle",
                    ExistingPeriodicWorkPolicy.KEEP,
                    PeriodicWorkRequest.Builder(TaskLifecycleWorker::class.java, 1, java.util.concurrent.TimeUnit.HOURS)
                        .build(),
                )
                CrashLog.mark("app: task-lifecycle поставлен")
            } catch (e: Throwable) {
                // Не роняем процесс: без реестра/воркера приложение живёт, падение пишем в логи
                CrashLog.fatal("app:init-bg", e)
                ErrorLog.append(this@HobbyTrackApp, "app-init", e)
            }
        }
        CrashLog.mark("app: onCreate конец")
    }
}
