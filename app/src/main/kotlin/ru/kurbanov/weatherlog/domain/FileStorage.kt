package ru.kurbanov.weatherlog.domain

import org.json.JSONArray
import org.json.JSONException
import org.slf4j.LoggerFactory
import java.io.File
import java.io.IOException

/**
 * Хранилище наблюдений с сохранением в файл.
 *
 * Инкапсуляция: изменяемый список приватный, наружу отдаётся только
 * неизменяемый снимок [items]. Менять коллекцию можно лишь методами хранилища.
 *
 * Решения для граничных случаев:
 * - [add] с уже существующим uid — ЗАМЕНЯЕТ запись на том же месте;
 * - [remove] по несуществующему uid — ничего не делает, возвращает false;
 * - [load] при отсутствующем файле (первый запуск) — пустой список, без ошибки;
 * - [load] пропускает записи, которые не разобрались, и загружает остальные.
 *
 * В приложении файл должен лежать в `context.filesDir`, а не в `cacheDir`.
 * Все действия пишутся в лог (SLF4J → logback-android → Logcat).
 */
class FileStorage(private val file: File) {

    private val log = LoggerFactory.getLogger(FileStorage::class.java)

    private val _items = mutableListOf<WeatherObservation>()

    /** Только для чтения: каждый вызов возвращает новый неизменяемый снимок. */
    val items: List<WeatherObservation>
        get() = _items.toList()

    fun add(item: WeatherObservation) {
        val index = _items.indexOfFirst { it.uid == item.uid }
        if (index >= 0) _items[index] = item else _items.add(item)
        log.debug("add: uid={}, replaced={}", item.uid, index >= 0)
    }

    /**
     * Вставляет наблюдение на позицию [index] (для отмены удаления). Если наблюдение с таким
     * uid уже есть — заменяет его на месте, как [add]. Выход за границы приводится к допустимому.
     */
    fun insert(item: WeatherObservation, index: Int) {
        val existing = _items.indexOfFirst { it.uid == item.uid }
        if (existing >= 0) {
            _items[existing] = item
        } else {
            _items.add(index.coerceIn(0, _items.size), item)
        }
        log.debug("insert: uid={}, index={}", item.uid, index)
    }

    /** Очищает содержимое в памяти; файл меняется только после [save]. */
    fun clear() {
        _items.clear()
        log.debug("clear")
    }

    /** @return true, если дело было найдено и удалено. */
    fun remove(uid: String): Boolean {
        val removed = _items.removeAll { it.uid == uid }
        if (removed) {
            log.debug("remove: uid={} removed", uid)
        } else {
            log.warn("remove: uid={} not found", uid)
        }
        return removed
    }

    /**
     * Сохраняет все наблюдения в файл через временный файл, поэтому сбой посреди
     * записи не повредит уже сохранённые данные.
     *
     * @return true, если сохранение прошло успешно; при ошибке ввода-вывода
     * она пишется в лог, а данные в памяти остаются нетронутыми.
     */
    fun save(): Boolean {
        log.info("save: start, {} items", _items.size)
        return try {
            val array = JSONArray()
            _items.forEach { array.put(it.json) }

            file.absoluteFile.parentFile?.mkdirs()
            val tmp = File(file.absolutePath + ".tmp")
            tmp.writeText(array.toString())
            if (!tmp.renameTo(file)) {
                // На некоторых ФС rename не перезаписывает существующий файл.
                file.delete()
                if (!tmp.renameTo(file)) throw IOException("Cannot replace ${file.path}")
            }
            log.info("save: done, {} bytes", file.length())
            true
        } catch (e: IOException) {
            log.error("save: failed", e)
            false
        }
    }

    /**
     * Загружает наблюдения из файла, заменяя текущее содержимое.
     * Если файла нет или он целиком нечитаем как JSON-массив — список остаётся пустым.
     * Файл при этом не трогается до следующего [save].
     */
    fun load() {
        _items.clear()
        if (!file.exists()) {
            log.warn("load: file does not exist, returning empty list")
            return
        }

        val array = try {
            JSONArray(file.readText())
        } catch (e: JSONException) {
            log.error("load: file is not a valid JSON array, returning empty list", e)
            return
        } catch (e: IOException) {
            log.error("load: cannot read file, returning empty list", e)
            return
        }

        var skipped = 0
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i)?.let { WeatherObservation.parse(it) }
            if (item != null) add(item) else skipped++ // add() заодно схлопывает дубликаты uid
        }
        if (skipped > 0) log.warn("load: skipped {} broken records", skipped)
        log.debug("load: {} items restored", _items.size)
    }
}
