package ru.kurbanov.weatherlog.data.weather

/**
 * Источник текущей погоды. Реализация ходит в сеть, поэтому вызывается из корутин;
 * тяжёлая работа уходит на IO-диспетчер внутри реализации.
 */
interface WeatherService {
    /**
     * [coordinates] — точное местоположение с устройства; если null, сервис
     * определяет город сам (у Яндекс.Погоды — по IP).
     */
    suspend fun fetchCurrentWeather(coordinates: WeatherCoordinates? = null): CurrentWeather
}
