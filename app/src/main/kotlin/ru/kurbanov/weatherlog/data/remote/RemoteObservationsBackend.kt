package ru.kurbanov.weatherlog.data.remote

import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import org.slf4j.LoggerFactory
import retrofit2.HttpException
import ru.kurbanov.weatherlog.data.ObservationsBackend
import ru.kurbanov.weatherlog.domain.WeatherObservation

/**
 * Настоящий бэкенд курса. Знает про ревизии: помнит последнюю известную, передаёт её во все
 * изменяющие запросы, обновляет из каждого ответа, а при `400 unsynchronizedData` получает
 * свежую ревизию и повторяет запрос.
 *
 * Вызывать функции нужно строго по очереди (это делает SyncQueue): каждая следующая
 * операция опирается на ревизию, полученную от предыдущей.
 */
class RemoteObservationsBackend(
    private val api: ObservationsApi,
    private val deviceId: String,
    private val nowSeconds: () -> Long,
) : ObservationsBackend {

    private val log = LoggerFactory.getLogger(RemoteObservationsBackend::class.java)

    @Volatile
    private var revision: Long? = null

    /** После смены токена/OAuth-профиля чужая ревизия не должна переиспользоваться. */
    override fun resetRevision() {
        revision = null
    }

    /** Проверка авторизации перед тем, как объявить вход успешным. */
    override suspend fun checkAuth() {
        val response = request { api.getAll() }
        revision = response.revision
    }

    override suspend fun sync(local: List<WeatherObservation>): List<WeatherObservation> {
        var attempt = 0
        while (true) {
            try {
                // GET нужен, чтобы не удалить чужие объекты: PATCH удаляет на сервере всё,
                // чего нет в запросе. Объекты, которых нет у нас, но есть на сервере,
                // отправляем обратно как есть («kept»).
                val server = request { api.getAll() }
                revision = server.revision

                val localIds = local.mapTo(HashSet()) { it.uid }
                val serverOnly = server.objects.filter { it.id !in localIds }
                val body = PatchRequest(local.map { it.toStorageObject(deviceId, nowSeconds) } + serverOnly)

                val response = request { api.patch(server.revision, body) }
                revision = response.revision
                log.info("sync: sent {} local + {} server-only, got {} results, revision={}",
                    local.size, serverOnly.size, response.results.size, response.revision)

                // «Верим серверу»: итог — всё, что сервер оставил (added / updated / kept с объектом).
                return response.results.mapNotNull { result ->
                    if (result.action == "removed") null else result.item?.toObservation()
                }
            } catch (e: RemoteException) {
                if (!e.unsynchronized || ++attempt >= MAX_ATTEMPTS) throw e
                log.warn("sync: unsynchronizedData, retrying with fresh data (attempt {})", attempt)
            }
        }
    }

    override suspend fun upsert(item: WeatherObservation) {
        val body = item.toStorageObject(deviceId, nowSeconds)
        withRevision { rev ->
            val response = try {
                request { api.update(item.uid, rev, body) }
            } catch (e: RemoteException) {
                // На сервере объекта ещё нет — создаём. Ревизия при 404 не менялась.
                if (e.code == 404) request { api.create(rev, body) } else throw e
            }
            revision = response.revision
        }
    }

    override suspend fun delete(uid: String) {
        try {
            withRevision { rev -> revision = request { api.delete(uid, rev) }.revision }
        } catch (e: RemoteException) {
            if (e.code != 404) throw e // 404: уже удалено — для нас это успех
        }
    }

    /** Выполняет изменяющий запрос с актуальной ревизией; при unsynchronizedData обновляет её и повторяет. */
    private suspend fun <T> withRevision(call: suspend (revision: Long) -> T): T {
        var attempt = 0
        while (true) {
            val rev = revision ?: loadRevision()
            try {
                return call(rev)
            } catch (e: RemoteException) {
                if (!e.unsynchronized || ++attempt >= MAX_ATTEMPTS) throw e
                log.warn("unsynchronizedData: refreshing revision (attempt {})", attempt)
                revision = null
            }
        }
    }

    private suspend fun loadRevision(): Long {
        val response = request { api.getAll() }
        revision = response.revision
        return response.revision
    }

    /** Переводит ошибки Retrofit/Gson в [RemoteException]; ошибки связи ([java.io.IOException]) пропускает как есть. */
    private suspend fun <T> request(call: suspend () -> T): T =
        try {
            call()
        } catch (e: HttpException) {
            throw e.toRemoteException()
        } catch (e: JsonParseException) {
            throw RemoteException("Сервер вернул неожиданный ответ.", retriable = false, cause = e)
        }

    private fun HttpException.toRemoteException(): RemoteException {
        val code = code()
        val errors = readErrors()
        val message = when (code) {
            401 -> "Сервер отклонил токен (401). Войдите через Яндекс или проверьте backend.token в local.properties."
            else -> "Ошибка сервера $code" + if (errors.isEmpty()) "." else ": ${errors.joinToString()}"
        }
        return RemoteException(
            message = message,
            retriable = code >= 500 || code == 408 || code == 429 || code == 401,
            unsynchronized = code == 400 && "unsynchronizedData" in errors,
            code = code,
            cause = this,
        )
    }

    private fun HttpException.readErrors(): List<String> = try {
        val text = response()?.errorBody()?.string().orEmpty()
        JsonParser.parseString(text).asJsonObject.getAsJsonArray("errors").map { it.asString }
    } catch (e: Exception) {
        emptyList()
    }

    private companion object {
        const val MAX_ATTEMPTS = 3
    }
}
