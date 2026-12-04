# Архитектура главного экрана (ДЗ 05)

Главный экран — список наблюдений. Поток данных однонаправленный:

```
 Представление ──Action──▶ ObservationsStore.dispatch ──reduce──▶ ListState ──▶ Представление
                                   │                                  
                                   └──▶ ObservationsService ──новый Action──▶ dispatch
                                              │
                                          FileStorage
```

## Задание 1. Компоненты

| Компонент | Вход | Выход | Зависимости |
|---|---|---|---|
| `ObservationListScreen` (представление, `ui/list`) | `ListState` | `ListAction` через `onAction`; навигация лямбдами `onItemClick`, `onAddClick` | нет |
| `ListState` (`list`) | — | описание всего, что на экране: список, загрузка, номер запроса, отменяемое удаление, ошибка | нет |
| `ListAction` (`list`) | — | sealed-иерархия: действия пользователя и ответы сервиса | нет |
| `reduce` (`list/ListReducer.kt`) | `ListState`, `ListAction` | новый `ListState` | нет (чистая функция) |
| `ObservationsStore` (`list`) | `ListAction` через `dispatch` | `StateFlow<ListState>`; запускает эффекты | `ObservationsService`, `CoroutineScope` |
| `ObservationsService` / `FileObservationsService` | параметры операции (`requestId`, наблюдение, `uid`) | новое `ListAction` (`Loaded`, `Persisted`, `Failed`) | `FileStorage`, `CoroutineDispatcher` |
| `FileStorage` (`domain`) | наблюдения | наблюдения / файл | `File` |
| `AppGraph` (`di`) | `filesDir` | собранные `observationsService`, `observationsStore` | создаёт всё остальное |
| `WeatherLogNavHost` (`navigation`) | `ObservationsStore` | связывает экраны, состояние и навигацию | `NavController` |

## Что где
- **State и Action** — `ListState.kt`, `ListAction.kt`.
- **Исполнитель действий** — `reduce(state, action)`; в `when` нет ветки `else`.
- **Сервис хранилища** — `ObservationsService` (интерфейс) и `FileObservationsService`;
  зависимости приходят через конструктор, файл читается/пишется на `Dispatchers.IO` под `Mutex`.
- **Контейнер** — `AppGraph`; в коде нет конструкторов вида `= SomethingImpl()`.
- **Тесты** — `ListReducerTest` (без Android, хранилища и корутин), `ObservationsStoreTest`
  (гонка и удаление/отмена с поддельным сервисом), `FileObservationsServiceTest`.

## Задание 7. Гонка ответов
`Refresh` увеличивает `latestRequestId`; сервис возвращает `Loaded(requestId, …)` с номером
своего запроса; `reduce` игнорирует `Loaded`, чей номер меньше `latestRequestId`. Исправление
в одном месте и работает для всего экрана. Тест
`slow first response does not overwrite fresher second response`: запрос №1 отвечает через
100 мс, №2 — через 10 мс; без проверки номера на экране остался бы устаревший список.

## Самопроверка
В `ObservationListScreen` нет прямых присваиваний в состояние и походов за данными: он
только читает `ListState` и вызывает `onAction`. (Локальное состояние формы на экране
редактирования — отдельный экран, не главный.)
