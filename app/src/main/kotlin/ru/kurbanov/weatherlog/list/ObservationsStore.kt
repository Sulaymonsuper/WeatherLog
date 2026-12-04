package ru.kurbanov.weatherlog.list

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.launch

/**
 * Контур однонаправленного потока для главного экрана:
 *
 *   представление --Action--> [dispatch] --reduce--> State --> представление
 *                                 |
 *                                 +--> сервис --новое Action--> [dispatch]
 *
 * Все изменения состояния идут через [dispatch] и [reduce]. Побочные эффекты (поход в
 * хранилище) запускаются здесь же, а их результат возвращается новым действием.
 */
class ObservationsStore(
    private val service: ObservationsService,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(ListState())
    val state: StateFlow<ListState> = _state.asStateFlow()

    init {
        dispatch(ListAction.Refresh)
    }

    fun dispatch(action: ListAction) {
        val previous = _state.getAndUpdate { reduce(it, action) }
        perform(action, previous, reduce(previous, action))
    }

    // Без ветки else — как и в reduce: новое действие нельзя забыть обработать.
    private fun perform(action: ListAction, previous: ListState, current: ListState) {
        when (action) {
            ListAction.Refresh -> launchEffect { service.load(current.latestRequestId) }
            is ListAction.Save -> launchEffect { service.save(action.item) }
            is ListAction.Delete -> launchEffect { service.delete(action.uid) }
            ListAction.UndoDelete -> previous.pendingUndo?.let { deleted ->
                launchEffect { service.restore(deleted.item, deleted.index) }
            }
            ListAction.UndoExpired,
            ListAction.ErrorShown,
            is ListAction.Loaded,
            ListAction.Persisted,
            is ListAction.Failed,
            -> Unit
        }
    }

    private fun launchEffect(effect: suspend () -> ListAction) {
        scope.launch {
            val result = try {
                effect()
            } catch (e: CancellationException) {
                throw e // отмена корутины — не ошибка, не глотаем
            } catch (e: Exception) {
                ListAction.Failed(e.message ?: "Неизвестная ошибка")
            }
            dispatch(result)
        }
    }
}
