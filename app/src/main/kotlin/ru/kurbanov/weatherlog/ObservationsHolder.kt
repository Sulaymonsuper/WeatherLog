package ru.kurbanov.weatherlog

import androidx.compose.runtime.mutableStateListOf
import ru.kurbanov.weatherlog.domain.FileStorage
import ru.kurbanov.weatherlog.domain.WeatherObservation

/**
 * Временный держатель списка наблюдений: наблюдаемый список для экранов + запись в файл
 * после каждого изменения. Это промежуточное решение для ДЗ 04 — в модуле про архитектуру
 * его место займут ViewModel и репозиторий.
 */
class ObservationsHolder(private val storage: FileStorage) {

    private val _items = mutableStateListOf<WeatherObservation>()

    /** Только для чтения; чтение из composable подписывает его на изменения. */
    val items: List<WeatherObservation> get() = _items

    init {
        storage.load()
        sync()
    }

    fun find(uid: String): WeatherObservation? = _items.firstOrNull { it.uid == uid }

    /** Создаёт новое наблюдение или заменяет существующее с тем же uid. */
    fun upsert(item: WeatherObservation) {
        storage.add(item)
        persist()
    }

    fun delete(uid: String) {
        storage.remove(uid)
        persist()
    }

    /** Возвращает удалённое наблюдение на прежнее место списка. */
    fun restore(item: WeatherObservation, index: Int) {
        storage.insert(item, index)
        persist()
    }

    private fun persist() {
        storage.save()
        sync()
    }

    private fun sync() {
        _items.clear()
        _items.addAll(storage.items)
    }
}
