package ru.kurbanov.weatherlog.domain

import org.json.JSONArray
import org.json.JSONException
import java.io.File
import java.io.IOException

/**
 * Хранилище наблюдений с сохранением в файл.
 *
 * Инкапсуляция: изменяемый список приватный, наружу отдаётся только
 * неизменяемый снимок [items]. Менять коллекцию можно лишь методами хранилища.
 *
 * Решения для граничных случаев:
 * - [add] с уже существующим uid — ЗАМЕНЯЕТ запись на том же месте (так делается
 *   и «изменить», и «отметить подтверждённым» через copy());
 * - [remove] по несуществующему uid — ничего не делает, возвращает false;
 * - [load] при отсутствующем файле (первый запуск) — пустой список, без ошибки;
 * - [load] пропускает записи, которые не разобрались, и загружает остальные.
 *
 * Путь к файлу передаётся снаружи. В Android-приложении это должен быть файл
 * в `context.filesDir` (постоянное хранилище), а не в `cacheDir`.
 */
class FileStorage(private val file: File) {

    private val _items = mutableListOf<WeatherObservation>()

    /** Только для чтения: каждый вызов возвращает новый неизменяемый снимок. */
    val items: List<WeatherObservation>
        get() = _items.toList()

    fun add(item: WeatherObservation) {
        val index = _items.indexOfFirst { it.uid == item.uid }
        if (index >= 0) _items[index] = item else _items.add(item)
    }

    /** @return true, если дело было найдено и удалено. */
    fun remove(uid: String): Boolean = _items.removeAll { it.uid == uid }

    /**
     * Сохраняет все наблюдения в файл. Запись идёт через временный файл,
     * поэтому сбой посреди записи не повредит уже сохранённые данные.
     *
     * @throws IOException если файл записать не удалось.
     */
    fun save() {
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
    }

    /**
     * Загружает наблюдения из файла, заменяя текущее содержимое.
     * Если файла нет или он целиком нечитаем как JSON-массив — список остаётся пустым.
     * Файл при этом не трогается до следующего [save].
     */
    fun load() {
        _items.clear()
        if (!file.exists()) return

        val array = try {
            JSONArray(file.readText())
        } catch (e: JSONException) {
            return
        }

        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i)?.let { WeatherObservation.parse(it) }
            if (item != null) add(item) // add() заодно схлопывает дубликаты uid
        }
    }
}
