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

## ДЗ 03 — UI #1 (экран редактирования)

Экран редактирования наблюдения: `ui/edit/EditObservationScreen.kt`.

| ToDo List                 | Weather Log                                   |
|---------------------------|-----------------------------------------------|
| текст дела                | описание наблюдения (поле растёт по вводу)    |
| дедлайн (календарь)       | дата повторного замера (`DatePickerDialog`)   |
| «дело сделано» → «сереет» | «наблюдение подтверждено» → карточка сереет   |
| цвет + ColorPicker        | цвет метки + свой цвет                        |
| важность                  | интенсивность (3 варианта, `FilterChip`)      |

- Экран разбит на отдельные `@Composable`: `ObservationTextField`, `DeadlineRow`,
  `ColorSelector` (+ `ColorSwatch`, `CustomColorSwatch`), `IntensitySelector`, `VerifiedRow`;
  stateless-контейнер `EditObservationContent` и stateful `EditObservationScreen`.
- Адаптивность: форма ограничена по ширине (`widthIn(max = 640.dp)`), контент скроллится,
  квадратики цветов и чипы переносятся через `FlowRow`; ColorPicker в альбомной ориентации
  раскладывается в две колонки.
- Клавиатура: edge-to-edge + `Scaffold` (его `contentWindowInsets` включает ime) +
  `windowSoftInputMode="adjustResize"`; контент уже в `verticalScroll`.
- Состояние формы в `rememberSaveable` — переживает поворот.
- Усложнение 2: цветные квадратики с чёрной рамкой, выбранный — с галочкой.
- Усложнение 3: дополнительный квадратик-«палитра», долгое нажатие открывает экран
  `ColorPicker` (`ui/colorpicker/ColorPicker.kt`) — отдельный отчуждаемый компонент
  (`initialColor` на вход, `onColorSelected` на выход). Выбор пальцем по палитре, ползунок
  яркости, прицел залит текущим цветом, квадрат текущего цвета со скруглением. Выбранный
  цвет хранится в editor и подставляется при повторном открытии.
- У каждого блока и у ColorPicker есть `@Preview` (пустой текст, длинный текст,
  подтверждённое наблюдение, альбомная ориентация).

## ДЗ 04 — UI #2 (состояние и навигация)

Граф навигации — `navigation/WeatherLogNavHost.kt` (Compose Navigation, строковые маршруты в `Routes`):

| Маршрут                          | Экран                                                    |
|----------------------------------|----------------------------------------------------------|
| `list` (стартовый)               | список наблюдений                                        |
| `edit?observationId={...}`       | редактор из ДЗ 03; без аргумента — новое наблюдение      |
| `colorPicker/{color}`            | выбор своего цвета; результат возвращается через `savedStateHandle` |

- Список: `LazyColumn` с `key = uid`, кнопка «+», тап по строке открывает редактор
  (передаётся `uid`, а не объект).
- Удаление: свайп влево (`SwipeToDismissBox`) открывает кнопку Delete; после удаления
  снекбар «Отменить» возвращает наблюдение на прежнее место (`FileStorage.insert`).
- Редактор не знает про `NavController` — получает лямбды; `launchSingleTop` на переходах.
- Усложнение 1: высота строки по содержимому (нет `Modifier.height`).
- Усложнение 2: кастомная анимация `ColorPicker` (выезд снизу + fade, `enterTransition` /
  `popExitTransition`).
- `ObservationsHolder` — временный держатель списка (в ДЗ 05 заменится на ViewModel).
- Правки по ДЗ 03: подпись даты вынесена под кнопки (не ломается по буквам), подтверждённое
  наблюдение заметно серит карточку.

## ДЗ 05 — Architecture

Главный экран переведён на однонаправленный поток: `ListState`, `ListAction`, `reduce`,
`ObservationsStore`, `ObservationsService`, контейнер `AppGraph`. Подробно, с таблицей
компонентов (вход / выход / зависимости) — в [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md).
`ObservationsHolder` из ДЗ 04 удалён. Усложнение (гонка ответов) сделано: номера запросов
в `reduce` + тест.

Тесты: `./gradlew :app:testDebugUnitTest`
