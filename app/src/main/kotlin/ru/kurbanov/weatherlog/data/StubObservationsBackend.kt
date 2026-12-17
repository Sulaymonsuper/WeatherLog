package ru.kurbanov.weatherlog.data

import kotlinx.coroutines.delay
import org.slf4j.LoggerFactory
import ru.kurbanov.weatherlog.domain.WeatherObservation
import java.io.IOException

/**
 * Заглушка бэкенда: в сеть не ходит, пишет в лог, что было вызвано и с какими аргументами,
 * и имитирует задержку через delay. Настоящая сеть появится в модуле про работу с сетью.
 *
 * [push] иногда «падает» с [IOException] — по решению [shouldFail] (его задаёт контейнер,
 * в тестах можно подставить своё).
 */
class StubObservationsBackend(
    private val delayMs: Long,
    private val shouldFail: () -> Boolean,
) : ObservationsBackend {

    private val log = LoggerFactory.getLogger(StubObservationsBackend::class.java)

    override suspend fun fetchAll(): List<WeatherObservation> {
        log.info("fetchAll: called")
        delay(delayMs)
        // Заглушка данных не хранит; репозиторий сливает ответ в кэш по uid и ничего не теряет.
        return emptyList()
    }

    override suspend fun push(items: List<WeatherObservation>) {
        log.info("push: called with {} items {}", items.size, items.map { it.uid })
        delay(delayMs)
        if (shouldFail()) {
            log.warn("push: simulated network failure")
            throw IOException("Нет связи с сервером. Изменения сохранены на устройстве.")
        }
        log.info("push: done")
    }

    override suspend fun delete(uid: String) {
        log.info("delete: called with uid={}", uid)
        delay(delayMs)
        log.info("delete: done")
    }
}
