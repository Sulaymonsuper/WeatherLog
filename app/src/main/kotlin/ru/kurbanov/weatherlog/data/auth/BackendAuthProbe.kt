package ru.kurbanov.weatherlog.data.auth

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** Результат прямой проверки Яндекс-токена на бэкенде (в обход OkHttp/Retrofit). */
data class BackendAuthProbeResult(
    val oauthCode: Int?,
)

/**
 * Диагностика: отправляет GET /objects Яндекс-токеном с правильной схемой
 * `Authorization: OAuth` напрямую через HttpURLConnection. Нужна только для
 * текста ошибки входа. Bearer с Яндекс-токеном не используется: он предназначен
 * только для Bearer-токена курса.
 */
class BackendAuthProbe(
    private val baseUrl: String,
    private val dispatcher: CoroutineDispatcher,
) {
    suspend fun probe(token: String): BackendAuthProbeResult = withContext(dispatcher) {
        BackendAuthProbeResult(oauthCode = status("OAuth ${token.trim()}"))
    }

    private fun status(authorization: String): Int? {
        val url = URL("${baseUrl.trimEnd('/')}/objects")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 10_000
            requestMethod = "GET"
            setRequestProperty("Authorization", authorization)
            setRequestProperty("Accept", "application/json")
        }
        return try {
            connection.responseCode
        } catch (e: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }
}
