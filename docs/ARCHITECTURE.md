# Архитектура (ДЗ 05–08)

```
 Compose-экраны ── collectAsStateWithLifecycle ──┐
        │ ListAction                              │ StateFlow<ListState>
        ▼                                         │
 ObservationsViewModel (viewModelScope) ──▶ ObservationsStore ── reduce ──▶ ListState
                                                  │  ▲ ItemsChanged (Flow)      ▲
                                                  ▼  │                          │ Persisted / Failed
                                         ObservationsRepository ──────────────────┘
                                           │ suspend-команды            │ Flow<List>
                              ┌────────────┴───────────┐
                      ObservationsCache          ObservationsBackend
                       (Room, Flow)               (Retrofit + SyncQueue, повторы)
```

## Слои и их компоненты

| Компонент | Вход | Выход | Зависимости |
|---|---|---|---|
| `ObservationListScreen` | `ListState`, `Flow<UiEvent>` | `ListAction` через `onAction`; навигация лямбдами | нет |
| `reduce` | `ListState`, `ListAction` | новый `ListState` | нет (чистая функция) |
| `ObservationsStore` | `ListAction` | `StateFlow<ListState>`, `Flow<UiEvent>` | `ObservationsRepository`, `WeatherService`, `LocationProvider`, `CoroutineScope` |
| `ObservationsViewModel` | `ListAction` | `StateFlow`, `Flow` событий | `ObservationsRepository`, `WeatherService`, `LocationProvider`, `YandexTokenStore` |
| `ObservationsRepository` | команды (`save`, `delete`, `restore`, `refreshFromBackend`) | `Flow<List>` (наблюдение), `getObservation`, `Flow<String>` проблем синхронизации | `ObservationsCache`, `ObservationsBackend`, `SyncQueue`, `nowSeconds` |
| `ObservationsCache` / `RoomObservationsCache` | наблюдения, uid | `Flow<List>` и списки наблюдений | `ObservationDao`, `AppDatabase` |
| `LocalBackupStore` / `FileLocalBackupStore` | ключ профиля, наблюдения, операции очереди | снимок профиля / восстановление | `File`, `org.json`, `CoroutineDispatcher` |
| `ObservationsBackend` / `RemoteObservationsBackend` (в ДЗ 06 был `StubObservationsBackend`) | наблюдения, uid | синхронизированный список / результат | Retrofit, OkHttp + `AuthInterceptor`, ревизия |
| `WeatherService` / `YandexWeatherService` | запрос погоды, координаты (необязательно) | `CurrentWeather` | `HttpURLConnection`, `GZIPInputStream`, `CoroutineDispatcher` |
| `LocationProvider` / `AndroidLocationProvider` | — | `WeatherCoordinates?` | `LocationManager`, `CoroutineDispatcher` |
| `AppGraph` | `context`, `deviceId`, `AppDatabase` | репозиторий, `WeatherService`, `LocationProvider`, `YandexTokenStore`, `ViewModelProvider.Factory` | создаёт всё остальное |

## ДЗ 06: слой данных
1. **Кэш на FileStorage** — `ObservationsCache`: `loadAll`, `saveAll`, `load(uid)`, `save`, `delete(uid)`.
   Все функции main-safe: работа с файлом уходит на `Dispatchers.IO` внутри (диспетчер приходит
   конструктором), доступ к файлу сериализован `Mutex`.
2. **Сетевые заглушки** — `StubObservationsBackend`: `fetchAll`, `push`, `delete`; пишут в лог,
   что вызвано и с какими аргументами, и имитируют задержку через `delay`. `push` иногда
   падает с `IOException` (политика сбоя приходит из `AppGraph`).
3. **Репозиторий** — `DefaultObservationsRepository`. Список отдаёт как `Flow`
   (`observeObservations`: текущее содержимое и новые версии после каждого изменения).
   Команды — `suspend`: обновляют кэш (и Flow), затем вызывают заглушку.
4. **Связка с интерфейсом** — `ObservationsViewModel` держит `StateFlow`, экран превращает его в
   Compose State через `collectAsStateWithLifecycle()`. Изменение на экране редактирования
   само появляется в списке: единственный источник данных — Flow репозитория.
5. **Ошибки и события** — при `IOException` из сети данные из кэша остаются на экране
   (локальное изменение уже сделано), а пользователь один раз видит снекбар. Ошибка идёт
   через `Channel` → `Flow<UiEvent>`, а не через состояние, поэтому после поворота экрана
   снекбар не повторяется. `CancellationException` нигде не глотается (`ObservationsStore.launchEffect`).

## Самопроверка
В `@Composable` и `ViewModel` нет `Dispatchers.IO`, `runBlocking`, `GlobalScope` и прямых
обращений к `FileStorage`: `Dispatchers.IO` задаёт только `AppGraph`.

## Тесты
`ListReducerTest` (редьюсер), `ObservationsStoreTest` (поток данных, гонка refresh,
удаление/отмена, ошибка как событие), `DefaultObservationsRepositoryTest`,
`FileObservationsCacheTest`.


## ДЗ 07: настоящий бэкенд (сложный вариант)

```
 repository.save / delete / restore / refreshFromBackend
        │ 1) кэш + Flow (экран обновляется сразу)
        ▼ 2) операция в очередь
   SyncQueue  ── строго по одной, по порядку, с повторами ──▶ RemoteObservationsBackend
 (хранится в файле)                                              │ Retrofit + OkHttp(AuthInterceptor)
                                                                 ▼
                                                  https://hive.mrdekk.ru/todo/objects
```

- **Контракт payload** (`data/remote/RemoteMappers.kt`): `text`, `intensity` (только не NORMAL),
  `color` (только не белый), `next_check_at` (секунды), `is_verified`. `uid`, `created_at`,
  `changed_at` лежат в служебных полях объекта, `last_updated_by` — идентификатор устройства.
- **Авторизация**: `AuthorizationProvider` выбирает заголовок: если есть OAuth-токен Яндекс ID —
  `Authorization: OAuth <токен>` (без Bearer), иначе `Authorization: Bearer <backend.token>` из
  `local.properties` через `BuildConfig`; в git не попадает. `AuthInterceptor` добавляет
  выбранный заголовок ко всем запросам.
- **Усложнение 1 — OAuth через Яндекс ID**: implicit-flow в WebView
  (`ui/auth/YandexOAuthActivity`). Client ID приложения курса
  (`0d0970774e284fa8ba9ff70b6b06479a`) передаётся в `BuildConfig.YANDEX_CLIENT_ID`,
  Redirect URI — `https://oauth.yandex.ru/verification_code`. WebView открывает
  `https://oauth.yandex.ru/authorize?response_type=token...`, после согласия Яндекс
  возвращает `access_token` во фрагменте redirect_uri, WebView перехватывает токен
  и передаёт его в `ObservationsViewModel.loginYandex`. Ручного обмена кода и PKCE нет.
  Yandex Auth SDK не используется. Полученный токен хранит `data/auth/YandexTokenStore`
  (приватные SharedPreferences), экран получает состояние из
  `ObservationsViewModel.yandexToken`; после входа/выхода вызывается синхронизация.
- **Ревизии**: `RemoteObservationsBackend` помнит последнюю ревизию, передаёт её в
  `X-Last-Known-Revision` всех изменяющих запросов и обновляет из каждого ответа. На
  `400 unsynchronizedData` берёт свежую ревизию (GET) и повторяет запрос (до 3 раз).
- **Синхронизация (PATCH, «верим серверу»)**: `PATCH /objects` удаляет на сервере всё, чего нет
  в запросе, поэтому сначала `GET /objects`, затем PATCH с локальными объектами И объектами,
  которые есть только на сервере. Локальный список заменяется итогом сервера
  (`added/updated/kept`; tombstone — `kept` с `object: null` — пропускается). Правки,
  сделанные пока шёл запрос, не теряются (`mergeSyncResult`).
- **Усложнение 2: повторы в правильной последовательности** (`SyncQueue`): изменяющие операции
  (`Upsert`, `Delete`, `Sync`) выполняются строго по одной в исходном порядке — каждая следующая
  опирается на ревизию предыдущей. Неудавшаяся операция повторяется через 2 / 5 / 15 / 30 / 60 с
  (дальше 60 с), остальные ждут за ней. Ошибки, которые повторять бессмысленно (прочие 4xx),
  сообщаются и отбрасываются, чтобы очередь не встала навсегда. Очередь сохраняется в файл и
  переживает перезапуск. id генерирует клиент, поэтому повтор создания не даёт дубликата.
  «Отменить» удаление, пока оно не ушло на сервер, просто убирает его из очереди.
- **Ошибки пользователю**: первая неудача операции и неисправимые ошибки приходят в
  `repository.syncMessages` и показываются одним снекбаром (через `Flow<UiEvent>`); данные
  кэша остаются на экране.
- **Смена учётных данных OAuth**: `ObservationsViewModel.loginYandex/logoutYandex` перед сменой
  токена дают очереди до 15 секунд, чтобы отправить накопленные операции старым токеном.
  Если не успели, кэш и очередь сохраняются в `FileLocalBackupStore` под ключом старого профиля
  (`yandex:<id>` или `bearer`), затем вызывается `repository.clearLocalData()`: очищаются кэш,
  очередь (с отменой текущей операции) и ревизия сервера. При следующем входе в тот же профиль
  резерв восстанавливается и снова ставится в очередь. `SyncQueue.clear()` отменяет
  выполняющуюся операцию и дожидается её завершения, а `DefaultObservationsRepository` хранит
  поколение данных и игнорирует запоздавший ответ Sync старого профиля. Поэтому PATCH и
  отложенные операции предыдущего OAuth-профиля не уходят на сервер под новым токеном, а
  заметки не теряются при выходе. Ещё до смены токена `YandexUserInfoService` проверяет токен
  через `login.yandex.ru/info`, а после — `checkBackendAuth` (GET /objects); сообщение об
  успешном входе показывается только после обеих проверок.
- **Сделано**: усложнение 1 (OAuth через Яндекс ID: WebView implicit-flow)
  и усложнение 2 (очередь с повторами).

## Дополнительно: кнопка «Погода»
`FetchWeather` → если геолокация уже разрешена, `LocationProvider` отдаёт координаты
и `WeatherService.fetchCurrentWeather(coordinates)` запрашивает страницу Яндекс.Погоды
с `?lat=…&lon=…`; иначе запрос идёт по IP (`yandex.ru/pogoda/ru`). `YandexWeatherParser`
достаёт из JSON-LD город, температуру и описание явления, подбирает интенсивность.
Если IP дал город по умолчанию («Москва»), `WeatherFetched` сохраняет погоду в
`ListState.pendingWeather`, а UI получает событие `RequestLocationPermission`, запрашивает
разрешение и присылает `LocationPermissionResult`. При выдаче разрешения запрос
повторяется по координатам, при отказе сохраняется погода по IP. Готовое наблюдение
сохраняется через `repository.save`, то есть проходит обычный путь кэш → `SyncQueue` →
сервер. Ошибка приходит событием `UiEvent.ShowMessage`; `isLoadingWeather` не даёт
запустить второй запрос.

## Тесты (добавлено)
`RemoteObservationsBackendTest` (MockWebServer: заголовки, ревизии, повтор после
unsynchronizedData, PUT→POST, 401, PATCH), `RemoteMappersTest`, `SyncQueueTest`,
`SyncMergeTest`, обновлённые `DefaultObservationsRepositoryTest` и `ObservationsStoreTest`,
`YandexWeatherParserTest` (разбор погоды и интенсивность по явлению),
`AuthorizationProviderTest` и `AuthInterceptorTest` (выбор схемы OAuth/Bearer).

## ДЗ 08: Room вместо файлового кэша

```
 ObservationsRepository ──▶ ObservationsCache (добавлен observeAll)
                                      │
                          RoomObservationsCache ──▶ ObservationDao ──▶ AppDatabase (Room, v2)
```

- **Кэш на Room**: `ObservationEntity` (отдельный класс для хранения, не модель экранов),
  `ObservationDao` (suspend-методы и `Flow`: `observeAll`, `getAll`, `get`, `upsert`/`upsertAll`,
  `update`, `delete`, `replaceAll` в транзакции), `AppDatabase`. Первичный ключ — тот же UUID
  (`uid`), что служит id объекта на сервере. Порядок списка хранится в столбце `position`.
- **Источник правды**: список наблюдается прямо из Room (`observeAll`), поэтому репозиторий
  больше не держит копию списка в памяти. Интерфейс репозитория и всё выше него (ViewModel,
  экраны) не менялись, кроме добавленного `clearLocalData()` для смены профиля.
  `FileStorage` остался в `domain` как результат ДЗ 01, но приложением больше не используется.
- **Версии и миграция (усложнение 1)**: схема 1 — `intensity TEXT` (`'MILD'`/`'NORMAL'`/`'EXTREME'`),
  схема 2 — `intensity INTEGER` (0/1/2). Смена типа столбца — не автомиграция:
  `Migrations.MIGRATION_1_2` пересоздаёт таблицу (создать новую → перенести данные с
  `CASE` → удалить старую → переименовать). Экспорт схемы включён (`room.schemaLocation`),
  схемы лежат в `app/schemas` и коммитятся в git. `fallbackToDestructiveMigration` не используется.
  `1.json` получен сборкой архива `step1-schema-v1`; `2.json` генерирует Room при сборке.
- **Тесты**: `EntityMappersTest` (JVM), `MigrationTest` на `MigrationTestHelper` и
  `RoomObservationsCacheTest` (instrumented, `./gradlew :app:connectedDebugAndroidTest`),
  а также `DefaultObservationsRepositoryTest` (включая смену учётных данных) и `SyncQueueTest`
  (отмена очереди при смене профиля).
- **Как проверить миграцию руками**: поставить сборку со схемой 1 (архив `…-step1-schema-v1`),
  создать наблюдения, затем поставить версию 2 поверх, не удаляя приложение.
