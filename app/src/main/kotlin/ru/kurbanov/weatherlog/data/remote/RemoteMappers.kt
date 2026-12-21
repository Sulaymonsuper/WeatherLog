package ru.kurbanov.weatherlog.data.remote

import com.google.gson.JsonParser
import org.json.JSONException
import org.json.JSONObject
import ru.kurbanov.weatherlog.domain.WeatherObservation
import ru.kurbanov.weatherlog.domain.json
import ru.kurbanov.weatherlog.domain.parse

// Контракт payload (имена полей, однажды записанные на сервер, нужно поддерживать всегда):
//   text, intensity (только не NORMAL), color (только не белый), next_check_at (секунды),
//   is_verified.
// uid, created_at, changed_at лежат в служебных полях StorageObject, в payload их нет.

private val ENVELOPE_KEYS = listOf("uid", "created_at", "changed_at")

/** Наблюдение → объект хранилища. Не проставленные метки времени заменяются на «сейчас». */
fun WeatherObservation.toStorageObject(deviceId: String, nowSeconds: () -> Long): StorageObject {
    val body = JSONObject(json.toString()).apply { ENVELOPE_KEYS.forEach { remove(it) } }
    val now = nowSeconds()
    return StorageObject(
        id = uid,
        payload = JsonParser.parseString(body.toString()),
        createdAt = createdAt.takeIf { it != 0L } ?: now,
        changedAt = changedAt.takeIf { it != 0L } ?: now,
        lastUpdatedBy = deviceId,
    )
}

/** Объект хранилища → наблюдение; null, если payload не наш (повреждён или другого формата). */
fun StorageObject.toObservation(): WeatherObservation? {
    val body = try {
        JSONObject(payload.toString())
    } catch (e: JSONException) {
        return null
    }
    body.put("uid", id)
    body.put("created_at", createdAt)
    body.put("changed_at", changedAt)
    return WeatherObservation.parse(body)
}
