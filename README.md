# Weather Log — «Дневник наблюдений за погодой»

Учебный проект по курсу Android-разработки. Растёт по одному ДЗ.
Один модуль `:app`, package / applicationId — `ru.kurbanov.weatherlog`.

## ДЗ 01 — Kotlin (модель данных)

| ToDo List       | Weather Log                                    |
|-----------------|------------------------------------------------|
| `TodoItem`      | `WeatherObservation` (наблюдение)              |
| `Importance`    | `Intensity` (MILD / NORMAL / EXTREME)          |
| `deadline`      | `nextCheckAt: Instant?` (когда повторить замер)|
| `isDone`        | `isVerified` (наблюдение подтверждено)         |
| `FileStorage`   | `FileStorage`                                  |

Код в `app/src/main/kotlin/ru/kurbanov/weatherlog/domain`, тесты — в `app/src/test`.

## ДЗ 02 — Android SDK

- **Проект**: Empty Activity на Jetpack Compose, осмысленный package name.
- **Иконка**: адаптивная (`mipmap-anydpi/ic_launcher.xml`): фон — цвет, передний слой —
  векторное облако с солнцем, внутри безопасной зоны; есть монохромный слой.
- **Splash screen**: тема `Theme.WeatherLog.Starting` (`Theme.SplashScreen` из
  `androidx.core:core-splashscreen`) + `installSplashScreen()` в `MainActivity`.
  Отдельной activity нет.
- **Название** — ресурс `app_name`.
- **Логирование**: `slf4j-api` + `logback-android`, подключены через каталог версий
  (`gradle/libs.versions.toml`) и блок `dependencies`; конфиг — `app/src/main/assets/logback.xml`.
  `FileStorage` пишет в лог `add`, `remove`, `save`, `load`.
- **Модель перенесена**; файл хранилища — в `context.filesDir`.
  `MainActivity.onCreate` вызывает загрузку/сохранение — смотреть в Logcat по фильтру
  `FileStorage` / `MainActivity`.

Тесты: `./gradlew :app:testDebugUnitTest`
