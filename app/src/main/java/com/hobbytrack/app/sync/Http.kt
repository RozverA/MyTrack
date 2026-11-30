package com.hobbytrack.app.sync

import java.net.HttpURLConnection
import java.net.URL

/** Минимальный HTTP без новых зависимостей (QWEN.md: никаких библиотек без согласования). */
object Http {

    sealed class Result {
        data class Ok(val body: String) : Result()
        data class Err(val code: Int, val body: String = "") : Result()
    }

    fun postJson(url: String, json: String, bearer: String?): Result = runCatching {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 30_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            if (bearer != null) setRequestProperty("Authorization", "Bearer $bearer")
        }
        conn.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        if (code !in 200..299) com.hobbytrack.app.util.L.w("http", "POST $url -> $code")
        val body = runCatching { (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText() }.getOrNull().orEmpty()
        if (code in 200..299) Result.Ok(body) else Result.Err(code, body)
    }.getOrElse {
        com.hobbytrack.app.util.L.w("http", "сетевая ошибка $url: ${it.javaClass.simpleName}: ${it.message}")
        Result.Err(-1, it.message ?: "io")
    }

    fun get(url: String, bearer: String?): Result = runCatching {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 30_000
            if (bearer != null) setRequestProperty("Authorization", "Bearer $bearer")
        }
        val code = conn.responseCode
        if (code !in 200..299) com.hobbytrack.app.util.L.w("http", "GET $url -> $code")
        val body = runCatching { (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText() }.getOrNull().orEmpty()
        if (code in 200..299) Result.Ok(body) else Result.Err(code, body)
    }.getOrElse {
        com.hobbytrack.app.util.L.w("http", "сетевая ошибка $url: ${it.javaClass.simpleName}: ${it.message}")
        Result.Err(-1, it.message ?: "io")
    }

    fun postForm(url: String, form: String): Result = runCatching {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 30_000
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=utf-8")
        }
        conn.outputStream.use { it.write(form.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        if (code !in 200..299) com.hobbytrack.app.util.L.w("http", "POST(form) $url -> $code")
        val body = runCatching { (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText() }.getOrNull().orEmpty()
        if (code in 200..299) Result.Ok(body) else Result.Err(code, body)
    }.getOrElse {
        com.hobbytrack.app.util.L.w("http", "сетевая ошибка $url: ${it.javaClass.simpleName}: ${it.message}")
        Result.Err(-1, it.message ?: "io")
    }
}
