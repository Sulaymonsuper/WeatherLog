# Архитектура (ДЗ 05 + ДЗ 06)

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
                  (FileStorage, Dispatchers.IO)  (заглушка: лог + delay, иногда IOException)
```

## Слои и их компоненты

| Компонент | Вход | Выход | Зависимости |
|---|---|---|---|
| `ObservationListScreen` | `ListState`, `Flow<UiEvent>` | `ListAction` через `onAction`; навигация лямбдами | нет |
| `reduce` | `ListState`, `ListAction` | новый `ListState` | нет (чистая функция) |
| `ObservationsStore` | `ListAction` | `StateFlow<ListState>`, `Flow<UiEvent>` | `ObservationsRepository`, `WeatherService`, `CoroutineScope` |
| `ObservationsViewModel` | `ListAction` | `StateFlow`, `Flow` событий | `ObservationsRepository`, `WeatherService` |
| `ObservationsRepository` | команды (`save`, `delete`, `restore`, `refreshFromBackend`) | `Flow<List>` (наблюдение), `getObservation` | `ObservationsCache`, `ObservationsBackend` |
| `ObservationsCache` / `FileObservationsCache` | наблюдения, uid | наблюдения | `FileStorage`, `CoroutineDispatcher` |
| `ObservationsBackend` / `StubObservationsBackend` | наблюдения, uid | список с «сервера» (пока пустой) | задержка, политика сбоя |
| `WeatherService` / `YandexWeatherService` | запрос текущей погоды, координаты (необязательно) | `CurrentWeather` (температура, явление, интенсивность, место) | `HttpURLConnection`, `GZIPInputStream`, `CoroutineDispatcher` |
| `LocationProvider` / `AndroidLocationProvider` | — | `WeatherCoordinates?` (геолокация устройства) | `LocationManager`, `CoroutineDispatcher` |
| `AppGraph` | `context` | репозиторий, `WeatherService`, `LocationProvider` и `ViewModelProvider.Factory` | создаёт всё остальное |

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
   (локальное изменение уже сделано), а пользователь один раз видит снекбар. Ошибка и запрос
   «Отменить» идут через `Channel` → `Flow<UiEvent>`, а не через состояние, поэтому после
   поворота/возврата на экран снекбар не повторяется. `Failed` от устаревшего `Refresh`
   (номер запроса меньше `latestRequestId`) не гасит индикатор нового запроса и не показывается.
   `CancellationException` нигде не глотается (`ObservationsStore.launchEffect`).
6. **Атомарность** — `ObservationsStore.dispatch` обновляет состояние через CAS-цикл
   (`compareAndSet`), поэтому `reduce` и запуск эффектов относятся к одному переходу,
   даже если `dispatch` вызван из UI и из корутин эффектов.

## Дополнительно: кнопка «Погода»
`FetchWeather` → если геолокация уже разрешена, `LocationProvider` отдаёт координаты
и `WeatherService.fetchCurrentWeather(coordinates)` запрашивает страницу Яндекс.Погоды
с `?lat=…&lon=…`; иначе запрос идёт по IP (`yandex.ru/pogoda/ru`). `YandexWeatherParser`
достаёт из JSON-LD город, температуру и описание явления, подбирает интенсивность.
Если IP дал город по умолчанию («Москва»), `WeatherFetched` сохраняет погоду в
`ListState.pendingWeather`, а UI получает событие `RequestLocationPermission`, запрашивает
разрешение и присылает `LocationPermissionResult`. При выдаче разрешения запрос
повторяется по координатам, при отказе сохраняется погода по IP. Ошибка приходит
событием `UiEvent.ShowMessage`; `isLoadingWeather` не даёт запустить второй запрос.

## Самопроверка
В `@Composable` и `ViewModel` нет `Dispatchers.IO`, `runBlocking`, `GlobalScope` и прямых
обращений к `FileStorage`: `Dispatchers.IO` задаёт только `AppGraph`. Разрешение на
геолокацию запрашивает только UI (`rememberLauncherForActivityResult`), а получение
координат и сеть — `LocationProvider`/`WeatherService` на IO-диспетчере.

## Тесты
`ListReducerTest` (редьюсер), `ObservationsStoreTest` (поток данных, гонка refresh и
ошибок, удаление/отмена, ошибка и undo как события), `DefaultObservationsRepositoryTest`,
`FileObservationsCacheTest`, `YandexWeatherParserTest` (разбор JSON-LD и интенсивность по явлению).
