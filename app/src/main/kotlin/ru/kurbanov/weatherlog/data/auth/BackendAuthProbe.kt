package ru.kurbanov.weatherlog.data.auth

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** Результат прямой проверки токена на бэкенде (в обход OkHttp/Retrofit). */
data class BackendAuthProbeResult(
    val oauthCode: Int?,
    val bearerCode: Int?,
)

/**
 * Диагностика: отправляет GET /objects тем же Yandex-токеном с разными схемами заголовка
 * напрямую через HttpURLConnection. Нужна только для текста ошибки входа, чтобы отличить
 * проблему в приложении от отказа бэкенда принимать сам токен.
 */
class BackendAuthProbe(
    private val baseUrl: String,
    private val dispatcher: CoroutineDispatcher,
) {
    suspend fun probe(token: String): BackendAuthProbeResult = withContext(dispatcher) {
        val value = token.trim()
        BackendAuthProbeResult(
            oauthCode = status("OAuth $value"),
            bearerCode = status("Bearer $value"),
        )
    }

    private fun status(authorization: String): Int? {
        val url = URL("${baseUrl.trimEnd('/')}/objects")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 10_000
            requestMethod = "GET"
            setRequestProperty("Authorization", authorization)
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
