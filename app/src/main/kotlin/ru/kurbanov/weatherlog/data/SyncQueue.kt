package ru.kurbanov.weatherlog.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.slf4j.LoggerFactory
import ru.kurbanov.weatherlog.data.remote.RemoteException
import java.io.IOException

/**
 * Очередь изменяющих операций к серверу.
 *
 * Правильная последовательность повторов: операции идут СТРОГО по одной и в исходном порядке,
 * потому что каждая следующая опирается на ревизию, полученную от предыдущей. Неудавшаяся
 * операция повторяется через растущие промежутки [retryDelaysMs], пока не выполнится, и
 * остальные ждут за ней. Операция, которую повторять бессмысленно (например, 400 не про
 * ревизию), сообщается и отбрасывается, чтобы не заблокировать очередь навсегда.
 *
 * Очередь сохраняется через [store] и переживает перезапуск приложения.
 */
class SyncQueue(
    private val store: PendingOperationsStore,
    private val scope: CoroutineScope,
    private val retryDelaysMs: List<Long>,
) {
    private val log = LoggerFactory.getLogger(SyncQueue::class.java)

    private val mutex = Mutex()
    private val operations = ArrayDeque<PendingOperation>()
    private var executing = false
    private val restored = CompletableDeferred<Unit>()
    private val wakeUp = Channel<Unit>(Channel.CONFLATED)
    private val problemChannel = Channel<String>(Channel.BUFFERED)

    /** Сообщения для пользователя: первая неудача операции и неисправимые ошибки. */
    val problems: Flow<String> = problemChannel.receiveAsFlow()

    init {
        require(retryDelaysMs.isNotEmpty()) { "retryDelaysMs must not be empty" }
    }

    /** Запускает обработку очереди; [executor] выполняет одну операцию и бросает исключение при неудаче. */
    fun start(executor: suspend (PendingOperation) -> Unit) {
        scope.launch {
            mutex.withLock { operations.addAll(store.load()) }
            restored.complete(Unit)
            while (true) {
                val operation = mutex.withLock {
                    operations.firstOrNull()?.also { executing = true }
                }
                if (operation == null) {
                    wakeUp.receive()
                    continue
                }
                runUntilDone(operation, executor)
                mutex.withLock {
                    operations.removeFirstOrNull()
                    executing = false
                    persistLocked()
                }
            }
        }
    }

    suspend fun enqueue(operation: PendingOperation) {
        restored.await()
        mutex.withLock {
            // Операция, которая выполняется прямо сейчас, остаётся на месте; менять можно только ожидающие.
            val firstWaiting = if (executing) 1 else 0
            when (operation) {
                // «Отменить» удаление: удаление ещё не ушло на сервер — просто убираем его из очереди.
                is PendingOperation.Upsert -> removeWaiting(firstWaiting) { it == PendingOperation.Delete(operation.uid) }
                // Две синхронизации подряд не нужны.
                PendingOperation.Sync -> if (operations.size > firstWaiting && operations.last() == PendingOperation.Sync) return@withLock
                is PendingOperation.Delete -> Unit
            }
            operations.addLast(operation)
            persistLocked()
        }
        wakeUp.trySend(Unit)
    }

    /** Текущее содержимое очереди (для тестов и диагностики). */
    suspend fun snapshot(): List<PendingOperation> = mutex.withLock { operations.toList() }

    private suspend fun runUntilDone(operation: PendingOperation, executor: suspend (PendingOperation) -> Unit) {
        var attempt = 0
        while (true) {
            try {
                executor(operation)
                return
            } catch (e: CancellationException) {
                throw e // отмена — не ошибка, не глотаем
            } catch (e: Exception) {
                val retriable = e is IOException && (e !is RemoteException || e.retriable)
                val text = if (e is RemoteException) e.message.orEmpty() else "Нет связи с сервером."
                if (!retriable) {
                    log.error("operation {} dropped: {}", operation, e.message, e)
                    problemChannel.trySend(text.ifEmpty { "Ошибка синхронизации." })
                    return
                }
                if (attempt == 0) problemChannel.trySend("$text Повторю автоматически.")
                val wait = retryDelaysMs.getOrElse(attempt) { retryDelaysMs.last() }
                log.warn("operation {} failed ({}), retry in {} ms", operation, e.message, wait)
                attempt++
                delay(wait)
            }
        }
    }

    private fun removeWaiting(from: Int, predicate: (PendingOperation) -> Boolean) {
        var index = operations.size - 1
        while (index >= from) {
            if (predicate(operations[index])) operations.removeAt(index)
            index--
        }
    }

    // Вызывать только под mutex.
    private suspend fun persistLocked() = store.save(operations.toList())
}
