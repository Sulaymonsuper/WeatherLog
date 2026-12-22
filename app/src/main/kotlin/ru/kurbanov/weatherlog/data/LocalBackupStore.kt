package ru.kurbanov.weatherlog.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.slf4j.LoggerFactory
import ru.kurbanov.weatherlog.domain.WeatherObservation
import ru.kurbanov.weatherlog.domain.json
import ru.kurbanov.weatherlog.domain.parse
import java.io.File
import java.security.MessageDigest

/** Снимок локальных данных одного профиля: наблюдения и ещё не отправленные операции. */
data class LocalBackup(
    val observations: List<WeatherObservation>,
    val operations: List<PendingOperation>,
)

/**
 * Резерв неотправленных данных профиля. Создаётся, когда перед сменой учётных данных очередь
 * не успела отправить операции: после выхода/входа в тот же профиль данные возвращаются и
 * снова ставятся в очередь. Ключ профиля: `yandex:<id>` или `bearer`.
 */
interface LocalBackupStore {
    suspend fun save(profileKey: String, observations: List<WeatherObservation>, operations: List<PendingOperation>)
    suspend fun restore(profileKey: String): LocalBackup?
}

class FileLocalBackupStore(
    private val directory: File,
    private val ioDispatcher: CoroutineDispatcher,
) : LocalBackupStore {

    private val log = LoggerFactory.getLogger(FileLocalBackupStore::class.java)

    override suspend fun save(
        profileKey: String,
        observations: List<WeatherObservation>,
        operations: List<PendingOperation>,
    ) = withContext(ioDispatcher) {
        try {
            directory.mkdirs()
            val observationsArray = JSONArray()
            observations.forEach { observationsArray.put(it.json) }
            val operationsArray = JSONArray()
            operations.forEach { operationsArray.put(it.toJson()) }
            val json = JSONObject()
                .put("profile", profileKey)
                .put("observations", observationsArray)
                .put("operations", operationsArray)
            fileFor(profileKey).writeText(json.toString())
        } catch (e: Exception) {
            log.error("backup: cannot save profile {}", profileKey, e)
        }
    }

    override suspend fun restore(profileKey: String): LocalBackup? = withContext(ioDispatcher) {
        val file = fileFor(profileKey)
        if (!file.exists()) return@withContext null
        try {
            val json = JSONObject(file.readText())
            if (json.optString("profile") != profileKey) return@withContext null
            val observationsArray = json.optJSONArray("observations") ?: JSONArray()
            val observations = (0 until observationsArray.length()).mapNotNull { index ->
                observationsArray.optJSONObject(index)?.let { WeatherObservation.parse(it) }
            }
            val operationsArray = json.optJSONArray("operations") ?: JSONArray()
            val operations = (0 until operationsArray.length()).mapNotNull { index ->
                operationsArray.optJSONObject(index)?.toOperation()
            }
            file.delete()
            LocalBackup(observations, operations)
        } catch (e: Exception) {
            log.error("backup: cannot restore profile {}", profileKey, e)
            null
        }
    }

    private fun fileFor(profileKey: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(profileKey.toByteArray())
        val name = digest.joinToString("") { "%02x".format(it) }
        return File(directory, "$name.json")
    }
}
