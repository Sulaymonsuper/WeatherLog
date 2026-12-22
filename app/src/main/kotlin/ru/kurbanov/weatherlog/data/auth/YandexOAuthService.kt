package ru.kurbanov.weatherlog.data.auth

import com.google.gson.JsonParser
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** Готовая ссылка на страницу Яндекс OAuth и связанный с ней PKCE-верификатор. */
data class YandexAuthRequest(
    val url: String,
    val codeVerifier: String,
)

/**
 * Браузерный OAuth Яндекс ID по сценарию «код подтверждения» с PKCE.
 * Redirect URI приложения курса — https://oauth.yandex.ru/verification_code.
 * Client secret не нужен: при обмене кода передаётся code_verifier.
 */
class YandexOAuthService(
    private val clientId: String,
    private val redirectUri: String,
    private val authorizeEndpoint: String,
    private val tokenEndpoint: String,
    private val dispatcher: CoroutineDispatcher,
) {
    fun createAuthRequest(): YandexAuthRequest {
        val verifier = generateCodeVerifier()
        val challenge = codeChallenge(verifier)
        val url = buildString {
            append(authorizeEndpoint)
            append("?response_type=code")
            append("&client_id=").append(encode(clientId))
            append("&redirect_uri=").append(encode(redirectUri))
            append("&force_confirm=yes")
            append("&code_challenge=").append(encode(challenge))
            append("&code_challenge_method=S256")
        }
        return YandexAuthRequest(url = url, codeVerifier = verifier)
    }

    suspend fun exchangeCode(code: String, codeVerifier: String): String = withContext(dispatcher) {
        val parameters = listOf(
            "grant_type" to "authorization_code",
            "code" to code,
            "client_id" to clientId,
            "code_verifier" to codeVerifier,
        ).joinToString("&") { (key, value) -> "${encode(key)}=${encode(value)}" }

        val connection = (URL(tokenEndpoint).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 10_000
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            setRequestProperty("Accept", "application/json")
        }
        try {
            connection.outputStream.bufferedWriter().use { it.write(parameters) }
            val httpCode = connection.responseCode
            val body = (if (httpCode in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()
                ?.use { it.readText() }
                .orEmpty()
            if (httpCode !in 200..299) {
                throw IOException(describeExchangeError(httpCode, body))
            }
            parseAccessToken(body) ?: throw IOException("Яндекс не вернул access_token.")
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val VERIFIER_BYTES = 32

        internal fun generateCodeVerifier(): String {
            val bytes = ByteArray(VERIFIER_BYTES)
            SecureRandom().nextBytes(bytes)
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }

        internal fun codeChallenge(verifier: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(verifier.toByteArray(StandardCharsets.US_ASCII))
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
        }

        internal fun parseAccessToken(json: String): String? = try {
            JsonParser.parseString(json).asJsonObject
                .get("access_token")
                ?.takeIf { !it.isJsonNull }
                ?.asString
        } catch (e: Exception) {
            null
        }

        private fun describeExchangeError(httpCode: Int, body: String): String {
            val json = try {
                JsonParser.parseString(body).asJsonObject
            } catch (e: Exception) {
                null
            }
            val error = json?.get("error")?.takeIf { !it.isJsonNull }?.asString
            val description = json?.get("error_description")?.takeIf { !it.isJsonNull }?.asString
            return when (error) {
                "invalid_grant" -> "Яндекс отклонил код подтверждения: неверный или просроченный код."
                "bad_verification_code" -> "Яндекс не принял код подтверждения. Проверьте код и попробуйте снова."
                "invalid_client" -> "Яндекс не принял Client ID приложения курса."
                "invalid_request" -> "Некорректный запрос обмена кода подтверждения."
                "unsupported_grant_type" -> "Яндекс не поддерживает обмен кода подтверждения."
                else -> "Яндекс OAuth вернул ошибку $httpCode" +
                    (if (description.isNullOrBlank()) "." else ": $description.")
            }
        }

        private fun encode(value: String): String =
            URLEncoder.encode(value, StandardCharsets.UTF_8.name())
    }
}
