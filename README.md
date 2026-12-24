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
| текст дела                | описание наблюдения (растёт по вводу до 8 строк) |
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
- Поле описания ограничено: 4–8 видимых строк (`minLines` / `maxLines`), дальше текст
  прокручивается внутри поля, а не растягивает экран; длина — до 2000 символов со счётчиком.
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
- Удаление: свайп влево (`SwipeToDismissBox`) открывает кнопку «Удалить»; после удаления
  снекбар «Отменить» возвращает наблюдение на прежнее место (`FileStorage.insert`).
- Редактор не знает про `NavController` — получает лямбды; `launchSingleTop` на переходах.
- Усложнение 1: высота строки по содержимому (нет `Modifier.height`).
- Усложнение 2: кастомная анимация `ColorPicker` (выезд снизу + fade, `enterTransition` /
  `popExitTransition`).
- `ObservationsHolder` — временный держатель списка (в ДЗ 05 заменён на store, в ДЗ 06 — на ViewModel).
- Правки по ДЗ 03: подпись даты вынесена под кнопки (не ломается по буквам), подтверждённое
  наблюдение заметно серит карточку.

## ДЗ 05 — Architecture

Главный экран переведён на однонаправленный поток: `ListState`, `ListAction`, `reduce`,
`ObservationsStore`, `ObservationsService`, контейнер `AppGraph`. Подробно, с таблицей
компонентов (вход / выход / зависимости) — в [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md).
`ObservationsHolder` из ДЗ 04 удалён. Усложнение (гонка ответов) сделано: номера запросов
в `reduce` + тест.

## ДЗ 06 — Concurrency

Слой данных на корутинах и Flow: кэш (`data/FileObservationsCache`), сетевые заглушки
(`data/StubObservationsBackend`), репозиторий (`data/DefaultObservationsRepository`),
`ObservationsViewModel` + `collectAsStateWithLifecycle`. Ошибки сети — одноразовым событием
(снекбар), данные кэша остаются на экране. Подробности и схема — в
[`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md). Сервис из ДЗ 05 заменён кэшем, заглушкой
бэкенда и репозиторием (в ДЗ 07 заглушка заменена настоящим бэкендом).

Правки после ревью:
- экран редактирования реактивно читает наблюдение из `StateFlow`; после восстановления
  процесса сохраняется uid из маршрута, поэтому правка не превращается в дубликат;
- поле описания ограничено по высоте и длине (см. ДЗ 03);
- `ObservationsStore.dispatch` атомарен (CAS), ошибка устаревшего `Refresh` не гасит
  индикатор нового запроса и не показывается; `Failed` команды не трогает загрузку;
- «Отменить» после удаления — одноразовое событие `UiEvent.ShowUndo`: снекбар не
  всплывает заново при возврате на список; повторная вставка uid не создаёт дубликат
  (защита `key` у `LazyColumn`).

## ДЗ 07 — URL Loading (сложный вариант)

Реальные запросы к `https://hive.mrdekk.ru/todo/` (Retrofit + OkHttp, Gson), ревизии,
синхронизация через `PATCH /objects` по принципу «верим серверу», очередь изменяющих операций
с повторами (усложнение 2). Подробности — в [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md).

**Токен.** Скопируйте `local.properties.example` в `local.properties` (файл в `.gitignore`)
или допишите в существующий `local.properties` строку:

```
backend.token=<ваш токен>
```

и пересоберите проект. Без токена сервер отвечает 401, приложение покажет подсказку.
В логе Retrofit/OkHttp (уровень BASIC) заголовки и токен не пишутся.

**OAuth через Яндекс ID (усложнение 1).** В шапке списка иконка аккаунта:
«Войти через Яндекс» открывает WebView, «Выйти из Яндекса» очищает токен.
Используется implicit-flow OAuth в WebView: Client ID приложения курса
`0d0970774e284fa8ba9ff70b6b06479a` (бэкенд проверяет токены, выписанные именно на него;
свой Client ID не подойдёт), Redirect URI `https://oauth.yandex.ru/verification_code`.
WebView открывает `https://oauth.yandex.ru/authorize?response_type=token...`; после согласия
Яндекс возвращает `access_token` во фрагменте redirect_uri, а `YandexOAuthActivity`
перехватывает его. Ручного обмена кода подтверждения и PKCE нет; Yandex Auth SDK не используется.
Полученный токен хранится в приватных SharedPreferences приложения (`data/auth/YandexTokenStore`).
Перед сохранением токен проверяется через `login.yandex.ru/info` (`YandexUserInfoService`),
а затем бэкенд проверяется запросом `GET /objects` с новым токеном (`checkAuth`). Только после
этого показывается сообщение «Вход через Яндекс выполнен (<логин>)»; при отказе бэкенда
возвращается прежний профиль, а пользователь видит ошибку с прямой диагностикой.
Пока токен есть, `AuthInterceptor` отправляет бэкенду `Authorization: OAuth <токен>` (без Bearer);
после выхода снова используется `Authorization: Bearer <backend.token>`.
После входа/выхода приложение запускает синхронизацию. При смене учётных данных сначала
дожидаемся, пока очередь отправит накопленные операции старым токеном (до 15 секунд), и
только затем очищаем локальный кэш, очередь, ревизию сервера и ещё не показанные ошибки
предыдущего профиля. Если за 15 секунд отправить не удалось, выход/вход всё равно выполняется,
а кэш и очередь старого профиля сохраняются в резерв (`profile_backups`, ключ — `yandex:<id>`
или `bearer`). При следующем входе в тот же профиль резерв восстанавливается и ставится в
очередь снова — заметки не теряются, а операции старого профиля не уходят под чужим токеном.
Резерв удаляется после восстановления.

## Дополнительно — кнопка «Погода» (сверх курса)

В шапке списка есть кнопка «Погода»: она берёт текущую погоду из Яндекс.Погоды.
Официальный API Яндекса требует ключ, поэтому разбирается публичная страница
`https://yandex.ru/pogoda/ru`. Из её JSON-LD извлекаются город, температура и описание
явления (дождь, снег, град, гроза, туман и т.д.), по описанию подбирается интенсивность
(`MILD` / `NORMAL` / `EXTREME`). Затем добавляется наблюдение вида
«Погода: +7°C, небольшой дождь, Москва» (через общий `repository.save`, поэтому оно
попадает и в очередь синхронизации).

Определение места:
- если разрешение на геолокацию уже выдано — запрос идёт сразу по координатам
  устройства (`?lat=…&lon=…`);
- иначе сначала по IP (Яндекс сам определяет город); если Яндекс вернул Москву
  (похоже на город по умолчанию), приложение запрашивает разрешение на геолокацию и
  повторяет запрос по координатам;
- если разрешение не дали или координаты не получились — сохраняется погода по IP.

Во время запроса в шапке крутится индикатор; при отсутствии интернета или ошибке
показывается снекбар, а список остаётся на месте. В манифесте:
`INTERNET`, `ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION`.

Код: `data/weather` (`WeatherService`, `YandexWeatherService`, `YandexWeatherParser`,
`CurrentWeather`, `LocationProvider`, `AndroidLocationProvider`), действия
`FetchWeather` / `WeatherFetched` / `LocationPermissionResult` / `WeatherFailed` в общем
store, состояние `ListState.isLoadingWeather` и `pendingWeather`. Тест парсера —
`YandexWeatherParserTest`.

## ДЗ 08 — Persistence

Кэш переехал из файла в Room (`data/local`): `ObservationEntity`, `ObservationDao`
(suspend + Flow), `AppDatabase` v2, `RoomObservationsCache`. Список наблюдается прямо из Room,
поэтому репозиторий больше не держит копию списка в памяти; `FileStorage` остался в `domain`
как результат ДЗ 01 и приложением не используется.

Усложнение 1: миграция 1 → 2 с кодом (`Migrations.MIGRATION_1_2`): в версии 1 `intensity` —
TEXT (`MILD`/`NORMAL`/`EXTREME`), в версии 2 — INTEGER (0/1/2). Таблица пересоздаётся,
данные переносятся через `CASE`; неизвестное значение становится `NORMAL`.
`fallbackToDestructiveMigration` не используется.

Схемы экспортируются в `app/schemas`: `1.json` (получен сборкой архива `step1-schema-v1`) и
`2.json` (генерируется Room при сборке) — оба нужно коммитить.

Тесты: `./gradlew :app:testDebugUnitTest`; инструментальные (миграция и Room-кэш):
`./gradlew :app:connectedDebugAndroidTest` (нужны устройство или эмулятор).
