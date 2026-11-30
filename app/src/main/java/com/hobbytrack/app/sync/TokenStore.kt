package com.hobbytrack.app.sync

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.net.URLEncoder
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64

/**
 * Service account -> access_token (FR-9.1). Ключ JSON лежит в filesDir, вне git (NFR-секреты).
 * JWT подписывается RS256 вручную — без библиотек Google (QWEN.md: зависимости только по согласованию).
 */
object TokenStore {

    @Serializable
    private class SaKey(val client_email: String = "", val private_key: String = "")

    @Serializable
    private class TokenResp(val access_token: String = "", val expires_in: Long = 3600)

    private data class Cached(val token: String, val expiresAtMs: Long)
    @Volatile private var cache: Cached? = null

    suspend fun accessToken(ctx: Context, cfg: SheetsSync.Config): String? = runCatching {
        cache?.let { if (it.expiresAtMs - 60_000 > System.currentTimeMillis()) return@runCatching it.token }
        val json = File(cfg.keyJsonPath).readText()
        val key = Json.decodeFromString(SaKey.serializer(), json)
        val now = System.currentTimeMillis() / 1000
        val header = base64Url("""{"alg":"RS256","typ":"JWT"}""".toByteArray())
        val claims = base64Url(
            """{"iss":"${key.client_email}","scope":"$SCOPE_URL","aud":"https://oauth2.googleapis.com/token","exp":${now + 3600},"iat":$now}""".toByteArray()
        )
        val signingInput = "$header.$claims"
        val pk = key.private_key
            .replace("-----BEGIN PRIVATE KEY-----", "")
            .replace("-----END PRIVATE KEY-----", "")
            .replace("\\n", "").replace("\n", "")
        val kf = KeyFactory.getInstance("RSA")
        val k = kf.generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(pk)))
        val sig = Signature.getInstance("SHA256withRSA").apply { initSign(k); update(signingInput.toByteArray()) }
        val assertion = "$signingInput.${base64Url(sig.sign())}"
        val form = "grant_type=${URLEncoder.encode("urn:ietf:params:oauth:grant-type:jwt-bearer", "UTF-8")}&assertion=${URLEncoder.encode(assertion, "UTF-8")}"
        val r = Http.postForm(TOKEN_URL_, form)
        if (r is Http.Result.Ok) {
            val t = Json.decodeFromString(TokenResp.serializer(), r.body)
            cache = Cached(t.access_token, System.currentTimeMillis() + t.expires_in * 1000)
            com.hobbytrack.app.util.L.d("sheets-auth", "access-токен получен")
            t.access_token
        } else {
            com.hobbytrack.app.util.L.w("sheets-auth", "Google вернул ошибку обмена JWT на токен: $r")
            null
        }
    }.onFailure { com.hobbytrack.app.util.L.e("sheets-auth", "сбой авторизации сервисного аккаунта", it) }
        .getOrNull()

    private const val TOKEN_URL_ = "https://oauth2.googleapis.com/token"
    private const val SCOPE_URL = "https://www.googleapis.com/auth/spreadsheets"

    private fun base64Url(b: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(b)
}
