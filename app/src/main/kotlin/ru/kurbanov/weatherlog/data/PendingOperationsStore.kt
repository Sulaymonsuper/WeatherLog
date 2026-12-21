package ru.kurbanov.weatherlog.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.slf4j.LoggerFactory
import java.io.File
import java.io.IOException

/** Постоянное хранилище очереди: неотправленные операции переживают перезапуск приложения. */
interface PendingOperationsStore {
    suspend fun load(): List<PendingOperation>
    suspend fun save(operations: List<PendingOperation>)
}

class FilePendingOperationsStore(
    private val file: File,
    private val ioDispatcher: CoroutineDispatcher,
) : PendingOperationsStore {

    private val log = LoggerFactory.getLogger(FilePendingOperationsStore::class.java)

    override suspend fun load(): List<PendingOperation> = withContext(ioDispatcher) {
        if (!file.exists()) return@withContext emptyList()
        try {
            val array = JSONArray(file.readText())
            (0 until array.length()).mapNotNull { index -> array.optJSONObject(index)?.toOperation() }
        } catch (e: JSONException) {
            log.error("load: broken queue file, starting with empty queue", e)
            emptyList()
        } catch (e: IOException) {
            log.error("load: cannot read queue file", e)
            emptyList()
        }
    }

    override suspend fun save(operations: List<PendingOperation>) = withContext(ioDispatcher) {
        try {
            val array = JSONArray()
            operations.forEach { array.put(it.toJson()) }
            file.writeText(array.toString())
        } catch (e: IOException) {
            // Очередь продолжит работать в памяти; пострадает только устойчивость к перезапуску.
            log.error("save: cannot persist queue", e)
        }
    }

    private fun PendingOperation.toJson(): JSONObject = when (this) {
        is PendingOperation.Upsert -> JSONObject().put("op", "upsert").put("uid", uid)
        is PendingOperation.Delete -> JSONObject().put("op", "delete").put("uid", uid)
        PendingOperation.Sync -> JSONObject().put("op", "sync")
    }

    private fun JSONObject.toOperation(): PendingOperation? {
        val uid = optString("uid", "")
        return when (optString("op", "")) {
            "upsert" -> if (uid.isNotEmpty()) PendingOperation.Upsert(uid) else null
            "delete" -> if (uid.isNotEmpty()) PendingOperation.Delete(uid) else null
            "sync" -> PendingOperation.Sync
            else -> null
        }
    }
}
