package ru.kurbanov.weatherlog.data.weather

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.zip.GZIPInputStream

/**
 * Погода из Яндекс.Погоды.
 *
 * Официальный API Яндекса требует ключ, поэтому сервис берёт публичную страницу
 * `https://yandex.ru/pogoda/ru` (город Яндекс определяет по IP) и разбирает её JSON-LD:
 * город, температуру и описание явления. Страница большая, поэтому запрашивается gzip.
 * Если Яндекс поменяет разметку или включит капчу, вернётся понятная ошибка в снекбаре.
 */
class YandexWeatherService(
    private val ioDispatcher: CoroutineDispatcher,
) : WeatherService {

    override suspend fun fetchCurrentWeather(
        coordinates: WeatherCoordinates?,
    ): CurrentWeather = withContext(ioDispatcher) {
        val url = if (coordinates == null) {
            ENDPOINT
        } else {
            "$ENDPOINT?lat=${coordinates.latitude}&lon=${coordinates.longitude}"
        }
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            useCaches = false
            setRequestProperty("Accept", "text/html,application/xhtml+xml")
            setRequestProperty("Accept-Language", "ru-RU,ru;q=0.9")
            setRequestProperty("Accept-Encoding", "gzip")
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("Яндекс.Погода недоступна (код $code)")
            val encoding = connection.contentEncoding.orEmpty()
            val stream = connection.inputStream.let { raw ->
                if (encoding.contains("gzip", ignoreCase = true)) GZIPInputStream(raw) else raw
            }
            val html = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            parseYandexWeather(html)
        } catch (e: UnknownHostException) {
            throw IOException("Нет подключения к интернету", e)
        } catch (e: ConnectException) {
            throw IOException("Нет подключения к интернету", e)
        } catch (e: SocketTimeoutException) {
            throw IOException("Яндекс.Погода не ответила вовремя", e)
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val ENDPOINT = "https://yandex.ru/pogoda/ru"
        const val CONNECT_TIMEOUT_MS = 10_000
        const val READ_TIMEOUT_MS = 20_000
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    }
}
