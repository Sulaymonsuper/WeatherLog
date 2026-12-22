package ru.kurbanov.weatherlog.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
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

    private data class RunningOperation(val operation: PendingOperation, val job: Job)

    private val mutex = Mutex()
    private val operations = ArrayDeque<PendingOperation>()
    private var executing = false
    private var currentJob: Job? = null
    private val restored = CompletableDeferred<Unit>()
    private val wakeUp = Channel<Unit>(Channel.CONFLATED)
    private val problemChannel = Channel<String>(Channel.BUFFERED)

    /** true — очередь пуста и ни одна операция не выполняется. */
    private val idleState = MutableStateFlow(true)

    /** Сообщения для пользователя: первая неудача операции и неисправимые ошибки. */
    val problems: Flow<String> = problemChannel.receiveAsFlow()

    init {
        require(retryDelaysMs.isNotEmpty()) { "retryDelaysMs must not be empty" }
    }

    /** Запускает обработку очереди; [executor] выполняет одну операцию и бросает исключение при неудаче. */
    fun start(executor: suspend (PendingOperation) -> Unit) {
        scope.launch {
            val queueScope = this
            mutex.withLock {
                operations.addAll(store.load())
                idleState.value = operations.isEmpty()
            }
            restored.complete(Unit)
            while (true) {
                val running = mutex.withLock {
                    val operation = operations.firstOrNull()
                    if (operation == null) {
                        null
                    } else {
                        executing = true
                        val job = queueScope.launch(start = CoroutineStart.LAZY) {
                            runUntilDone(operation, executor)
                        }
                        currentJob = job
                        RunningOperation(operation, job)
                    }
                }
                if (running == null) {
                    wakeUp.receive()
                    continue
                }
                running.job.start()
                running.job.join()
                mutex.withLock {
                    if (currentJob === running.job) currentJob = null
                    // clear() мог уже очистить очередь и заменить её новыми операциями.
                    if (operations.firstOrNull() == running.operation) {
                        operations.removeFirstOrNull()
                    }
                    executing = false
                    if (operations.isEmpty()) idleState.value = true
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
            idleState.value = false
            persistLocked()
        }
        wakeUp.trySend(Unit)
    }

    /**
     * Дожидается, пока все поставленные операции будут выполнены (включая повторы).
     * Нужно перед сменой учётных данных: неотправленные заметки не должны потеряться.
     */
    suspend fun awaitIdle() {
        restored.await()
        idleState.first { it }
    }

    /**
     * Убирает все операции и отменяет выполняющуюся. Ждёт завершения отменённой операции:
     * при смене учётных данных это гарантирует, что её запрос не уйдёт уже с новым токеном.
     */
    suspend fun clear() {
        restored.await()
        val jobToCancel = mutex.withLock {
            operations.clear()
            executing = false
            val job = currentJob
            currentJob = null
            persistLocked()
            job
        }
        jobToCancel?.cancelAndJoin()
        // Сообщения об ошибках старого профиля не должны всплыть уже после смены токена.
        while (problemChannel.tryReceive().isSuccess) Unit
        mutex.withLock {
            if (operations.isEmpty() && currentJob == null) idleState.value = true
        }
    }

    /** Добавляет операции из резерва профиля (после очистки очереди при смене токена). */
    suspend fun restore(restoredOperations: List<PendingOperation>) {
        if (restoredOperations.isEmpty()) return
        restored.await()
        mutex.withLock {
            operations.addAll(restoredOperations)
            idleState.value = false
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
