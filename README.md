# Weather Log — «Дневник наблюдений за погодой»

Учебный проект по курсу Android-разработки. Растёт по одному ДЗ.

## ДЗ 01 — Kotlin (модель данных)

Модуль `:domain` — только Kotlin, без UI.

| ToDo List       | Weather Log                                   |
|-----------------|-----------------------------------------------|
| `TodoItem`      | `WeatherObservation` (наблюдение)             |
| `Importance`    | `Intensity` (MILD / NORMAL / EXTREME)         |
| `deadline`      | `nextCheckAt: Instant?` (когда повторить замер)|
| `isDone`        | `isVerified` (наблюдение подтверждено)        |
| `FileStorage`   | `FileStorage`                                 |

Файлы (`domain/src/main/kotlin/ru/kurbanov/weatherlog/domain`):
- `WeatherObservation.kt` — иммутабельный data class;
- `Intensity.kt` — enum;
- `WeatherObservationJson.kt` — расширения `val json` и `WeatherObservation.parse(json)`;
- `FileStorage.kt` — хранилище + save/load.

Тесты: `./gradlew :domain:testDebugUnitTest`
