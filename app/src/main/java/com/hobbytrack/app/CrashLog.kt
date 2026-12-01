package com.hobbytrack.app

import android.content.Context
import android.util.Log
import com.hobbytrack.app.notify.ErrorLog
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Диагностика критического бага (этап «падение сразу после установки»).
 * Пишем в `filesDir/crash.log` ВСЁ, что способало/может способить процесс на холодном старте:
 *  - полный stacktrace любого uncaught исключения (перехватываем ДО системы);
 *  - отметки прохождения ключевых точек инициализации (Application/Activity) с временем;
 *  - снимок logcat (`logcat -d -b crash -b main`) при крахе — там же стеки от WorkManager/Glance,
 *    которые приходят мимо нашего хендлера (свой поток/процесс).
 * Итоговый файл пользователь вытаскивает одной командой adb (см. docs/DIAGNOSTICS.md):
 *   adb exec-out run-as com.hobbytrack.app cat files/crash.log > hobbytrack_errors.log
 */
object CrashLog {

    private const val TAG = "CrashLog"
    private const val MAX_KEEP = 5            // сколько последних запусков хранить
    private const val MAX_LOGCAT_LINES = 400  // размер logcat-дампа
    private val stampFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

    /** Текущий лог запуска (файл на процесс, чтобы не смешивать рестарты). */
    @Volatile
    private var current: File? = null

    /**
     * Инсталляция перехватчика + запись точки старта. Вызывать ПЕРВЫМ в Application.onCreate.
     * Хендлер ставим до любой иной инициализации: если упадёт Room/WorkManager/Glance — увидим.
     */
    fun install(context: Context) {
        runCatching {
            rotateIfNeeded(context)
            val f = File(context.filesDir, "crash.log")
            f.appendText(
                "\n===== RUN ${stampFmt.format(Date())} (pid=${android.os.Process.myPid()}) =====\n"
            )
            current = f
            mark("install: обработчик установлен")
            val prev = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { t, e ->
                // сначала всё пишем сами, потом отдаём системе (чтобы она показала диалог/убила процесс)
                runCatching { fatal(t.name, e) }
                runCatching { prev.uncaughtException(t, e) }
            }
            // Дублируем каждый tag в ErrorLog (errors.log) — тот уже показывается в Настройках.
            mark("install: готово")
        }.onFailure {
            // Даже установка логгера не должна ронять приложение
            Log.w(TAG, "не удалось установить CrashLog", it)
        }
    }

    /** Точка прохождения: «дошли до X за N мс от старта процесса». */
    fun mark(message: String) {
        val startedMs = processStartMs()
        val line = "${stampFmt.format(Date())} [+${(System.nanoTime() / 1_000_000 - startedMs)}мс] $message\n"
        runCatching { current?.appendText(line) }
        runCatching { Log.i(TAG, message.trim()) }
    }

    /** Запись краха: тег, stacktrace, дампы logcat. Работает даже если install() не прошёл. */
    fun fatal(where: String, t: Throwable) {
        val sw = java.io.StringWriter()
        t.printStackTrace(java.io.PrintWriter(sw))
        var trace = sw.toString()
        // causa sequens: у SQLiteDiagnostic-исключений причина — в cause, печатаем каскадом
        var c = t.cause
        var depth = 0
        while (c != null && depth < 5) {
            val cw = java.io.StringWriter()
            c.printStackTrace(java.io.PrintWriter(cw))
            trace += "\nCaused by:\n${cw}"
            c = c.cause
            depth++
        }
        val ctx = HobbyTrackApp.instance
        val f = current ?: ctx?.let { File(it.filesDir, "crash.log") }?.also { current = it }
        if (f != null) {
            runCatching {
                f.appendText("\n===== RUN ${stampFmt.format(Date())} (pid=${android.os.Process.myPid()}) =====\n")
                f.appendText("${stampFmt.format(Date())} FATAL [$where]\n$trace\n")
                // Снимок всех потоков: при NetworkOnMainThread/Deadlock видно, кто кого ждёт
                f.appendText("--- потоки в момент краха ---\n")
                Thread.getAllStackTraces().forEach { (th, st) ->
                    f.appendText("${th.name}: ${st.firstOrNull()?.toString() ?: "(нет кадров)"}\n")
                }
                dumpLogcat(f)
                f.appendText("===== END RUN =====\n")
            }
        }
        Log.e(TAG, "FATAL [$where]", t)
        // Дублируем в errors.log (уже показывается в Настройках), если контекст доступен
        runCatching { if (ctx != null) ErrorLog.append(ctx, "fatal:$where", t) }
    }

    /** Снимок буферов logcat (crash + main). Не требует разрешений READ_LOGS для своего процесса. */
    private fun dumpLogcat(f: File) {
        listOf("-b", "crash").let { args ->
            runCatching {
                val p = ProcessBuilder("logcat", "-d", *args, "-v", "time")
                    .redirectErrorStream(true)
                    .start()
                val text = p.inputStream.bufferedReader().use { it.readText() }
                p.waitFor()
                val lines = text.lines().takeLast(MAX_LOGCAT_LINES)
                f.appendText("--- logcat(crash) ---\n${lines.joinToString("\n")}\n")
            }
        }
        runCatching {
            val p = ProcessBuilder("logcat", "-d", "-v", "time", "*:E")
                .redirectErrorStream(true)
                .start()
            val text = p.inputStream.bufferedReader().use { it.readText() }
            p.waitFor()
            val lines = text.lines().takeLast(MAX_LOGCAT_LINES)
            f.appendText("--- logcat(errors) ---\n${lines.joinToString("\n")}\n")
        }
    }

    /** Время старта процесса по /proc/self — точка отсчёта для отметок. */
    private fun processStartMs(): Long = runCatching {
        val stat = File("/proc/self/stat").readText()
        // поле 22 — starttime в тиках ядра с момента загрузки
        val fields = stat.substringAfterLast(')').trim().split(" ")
        val starttimeTicks = fields[19].toLong()
        val hz = 100L // USER_HZ на Android
        val uptimeMs = File("/proc/uptime").readLines().first().split(" ")[0]
            .toDouble().times(1000).toLong()
        System.currentTimeMillis() - uptimeMs + starttimeTicks * 1000 / hz
    }.getOrDefault(System.currentTimeMillis())

    /** Ротация: держим несколько последних запусков в crash.log.N. */
    private fun rotateIfNeeded(context: Context) {
        runCatching {
            val f = File(context.filesDir, "crash.log")
            if (!f.exists() || f.length() < 256_000) return@runCatching
            for (i in MAX_KEEP downTo 2) {
                val src = File(context.filesDir, "crash.log.${i - 1}")
                if (src.exists()) src.renameTo(File(context.filesDir, "crash.log.$i"))
            }
            f.renameTo(File(context.filesDir, "crash.log.1"))
        }
    }
}
