package com.hobbytrack.app.util

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Централизованное логирование (NFR, раздел 12 SPEC):
 * - logcat: тег HobbyTrack/<tag>, удобно фильтровать через adb logcat -s HobbyTrack;
 * - файл errors.log в filesDir — доступен из настроек, кольцевой (макс. строк), с ротацией;
 * - глобальный UncaughtExceptionHandler: падения приложения тоже попадают в файл.
 * Никакой телеметрии — всё только локально.
 */
object L {

    private const val ROOT = "HobbyTrack"
    private const val FILE = "errors.log"
    private const val MAX_LINES = 500        // кольцевой буфер файла
    private const val MAX_LINE_LEN = 2000    // одна строка не должна раздувать файл
    private const val STACK_LIMIT = 8        // сколько кадров стека писать

    private val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

    @Volatile
    private var dir: File? = null

    /** Инициализация из Application (до неё записи в файл молча пропускаются, logcat работает). */
    fun init(context: Context) {
        dir = context.filesDir
    }

    fun d(tag: String, msg: String) {
        Log.d(ROOT, "$tag: $msg")
    }

    fun i(tag: String, msg: String) {
        Log.i(ROOT, "$tag: $msg")
        append(tag, msg, null)
    }

    fun w(tag: String, msg: String, t: Throwable? = null) {
        Log.w(ROOT, "$tag: $msg", t)
        append(tag, msg, t)
    }

    fun e(tag: String, msg: String, t: Throwable? = null) {
        Log.e(ROOT, "$tag: $msg", t)
        append(tag, msg, t)
    }

    /** Логирует исключение и возвращает его — удобно в catch: `throw L.e("sheets", e)`. */
    fun e(tag: String, t: Throwable): Throwable {
        e(tag, t.message ?: t.javaClass.simpleName, t)
        return t
    }

    /** Установка обработчика необработанных исключений: падение пишется в файл, затем штатная передача. */
    fun installCrashHandler() {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, t ->
            runCatching { e("crash", "необработанное исключение в ${thread.name}", t) }
            prev?.uncaughtException(thread, t)
        }
    }

    private fun append(tag: String, msg: String, t: Throwable?) {
        val d = dir ?: return
        runCatching {
            val sb = StringBuilder("${fmt.format(Date())} [$tag] $msg")
            if (t != null) {
                sb.append("\n  ").append(t.javaClass.name)
                    .append(": ").append(t.message.orEmpty())
                var frameCount = 0
                for (f in t.stackTrace) {
                    if (frameCount++ >= STACK_LIMIT) { sb.append("\n  ..."); break }
                    sb.append("\n    at ").append(f.toString())
                }
                val c = t.cause
                if (c != null && c !== t) {
                    sb.append("\n  Причина: ").append(c.javaClass.name)
                        .append(": ").append(c.message.orEmpty())
                }
            }
            val line = sb.toString().take(MAX_LINE_LEN)
            val f = File(d, FILE)
            f.appendText(line + "\n")
            rotateIfNeeded(f)
        }
    }

    /** Кольцевой буфер: при переполнении оставляем последние MAX_LINES строк. */
    private fun rotateIfNeeded(f: File) {
        runCatching {
            if (f.length() > 256L * 1024) {
                val lines = f.readLines()
                if (lines.size > MAX_LINES) f.writeText(lines.takeLast(MAX_LINES).joinToString("\n") + "\n")
            }
        }
    }
}
