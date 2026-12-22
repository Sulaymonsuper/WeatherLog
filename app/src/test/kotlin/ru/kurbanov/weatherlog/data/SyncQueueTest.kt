@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package ru.kurbanov.weatherlog.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import ru.kurbanov.weatherlog.data.remote.RemoteException
import org.junit.Test
import java.io.IOException

class SyncQueueTest {

    private class InMemoryOpsStore(var stored: List<PendingOperation> = emptyList()) : PendingOperationsStore {
        override suspend fun load() = stored
        override suspend fun save(operations: List<PendingOperation>) { stored = operations }
    }

    private val delays = listOf(100L, 200L)

    @Test
    fun `operations run strictly in the order they were enqueued`() = runTest {
        val done = mutableListOf<PendingOperation>()
        val queue = SyncQueue(InMemoryOpsStore(), backgroundScope, delays)
        queue.start { done += it }

        queue.enqueue(PendingOperation.Upsert("a"))
        queue.enqueue(PendingOperation.Delete("b"))
        queue.enqueue(PendingOperation.Upsert("c"))
        runCurrent()

        assertEquals(
            listOf(PendingOperation.Upsert("a"), PendingOperation.Delete("b"), PendingOperation.Upsert("c")),
            done,
        )
    }

    @Test
    fun `failed operation is retried with backoff and later ones wait for it`() = runTest {
        val calls = mutableListOf<String>()
        var failuresLeft = 2
        val queue = SyncQueue(InMemoryOpsStore(), backgroundScope, delays)
        queue.start { op ->
            calls += op.toString()
            if (op == PendingOperation.Upsert("a") && failuresLeft-- > 0) throw IOException("offline")
        }

        queue.enqueue(PendingOperation.Upsert("a"))
        queue.enqueue(PendingOperation.Upsert("b"))
        advanceTimeBy(300)
        runCurrent()

        // a падает дважды (ждём 100 и 200 мс), потом проходит, и только после этого идёт b
        assertEquals(
            listOf("Upsert(uid=a)", "Upsert(uid=a)", "Upsert(uid=a)", "Upsert(uid=b)"),
            calls,
        )
        assertEquals(300L, currentTime)
    }

    @Test
    fun `first failure is reported once`() = runTest {
        var failuresLeft = 3
        val queue = SyncQueue(InMemoryOpsStore(), backgroundScope, delays)
        queue.start { if (failuresLeft-- > 0) throw IOException("offline") }

        val first = async { queue.problems.first() }
        queue.enqueue(PendingOperation.Upsert("a"))
        runCurrent()

        assertEquals("Нет связи с сервером. Повторю автоматически.", first.await())
    }

    @Test
    fun `non retriable error drops the operation, reports it and the queue goes on`() = runTest {
        val done = mutableListOf<PendingOperation>()
        val queue = SyncQueue(InMemoryOpsStore(), backgroundScope, delays)
        queue.start { op ->
            if (op == PendingOperation.Upsert("bad")) {
                throw RemoteException("Ошибка сервера 422.", retriable = false, code = 422)
            }
            done += op
        }

        val problem = async { queue.problems.first() }
        queue.enqueue(PendingOperation.Upsert("bad"))
        queue.enqueue(PendingOperation.Upsert("good"))
        runCurrent()

        assertEquals("Ошибка сервера 422.", problem.await())
        assertEquals(listOf<PendingOperation>(PendingOperation.Upsert("good")), done)
        assertEquals(emptyList<PendingOperation>(), queue.snapshot())
    }

    @Test
    fun `pending delete is cancelled by a later upsert of the same item`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val done = mutableListOf<PendingOperation>()
        val queue = SyncQueue(InMemoryOpsStore(), backgroundScope, delays)
        queue.start { op ->
            done += op
            if (op == PendingOperation.Upsert("busy")) gate.await() // держит очередь занятой
        }

        queue.enqueue(PendingOperation.Upsert("busy"))
        runCurrent()
        queue.enqueue(PendingOperation.Delete("a"))
        queue.enqueue(PendingOperation.Upsert("a")) // «Отменить» удаление
        gate.complete(Unit)
        runCurrent()

        assertEquals(listOf<PendingOperation>(PendingOperation.Upsert("busy"), PendingOperation.Upsert("a")), done)
    }

    @Test
    fun `operation that is already running is not cancelled`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val done = mutableListOf<PendingOperation>()
        val queue = SyncQueue(InMemoryOpsStore(), backgroundScope, delays)
        queue.start { op ->
            done += op
            if (op == PendingOperation.Delete("a")) gate.await()
        }

        queue.enqueue(PendingOperation.Delete("a"))
        runCurrent() // удаление уже выполняется
        queue.enqueue(PendingOperation.Upsert("a"))
        gate.complete(Unit)
        runCurrent()

        assertEquals(listOf<PendingOperation>(PendingOperation.Delete("a"), PendingOperation.Upsert("a")), done)
    }

    @Test
    fun `queue is restored from the store after a restart`() = runTest {
        val store = InMemoryOpsStore(listOf(PendingOperation.Delete("old")))
        val done = mutableListOf<PendingOperation>()
        val queue = SyncQueue(store, backgroundScope, delays)
        queue.start { done += it }

        queue.enqueue(PendingOperation.Upsert("new"))
        runCurrent()

        assertEquals(listOf<PendingOperation>(PendingOperation.Delete("old"), PendingOperation.Upsert("new")), done)
        assertEquals(emptyList<PendingOperation>(), store.stored)
    }

    @Test
    fun `two syncs in a row are coalesced`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val done = mutableListOf<PendingOperation>()
        val queue = SyncQueue(InMemoryOpsStore(), backgroundScope, delays)
        queue.start { op ->
            done += op
            if (op == PendingOperation.Upsert("busy")) gate.await()
        }

        queue.enqueue(PendingOperation.Upsert("busy"))
        runCurrent()
        queue.enqueue(PendingOperation.Sync)
        queue.enqueue(PendingOperation.Sync)
        gate.complete(Unit)
        runCurrent()

        assertEquals(listOf<PendingOperation>(PendingOperation.Upsert("busy"), PendingOperation.Sync), done)
    }

    @Test
    fun `clear cancels the running operation and drops all pending ones`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val store = InMemoryOpsStore()
        val done = mutableListOf<PendingOperation>()
        val queue = SyncQueue(store, backgroundScope, delays)
        queue.start { op ->
            done += op
            if (op == PendingOperation.Upsert("busy")) {
                started.complete(Unit)
                gate.await()
            }
        }

        queue.enqueue(PendingOperation.Upsert("busy"))
        runCurrent()
        assertTrue(started.isCompleted)
        queue.enqueue(PendingOperation.Upsert("next"))
        queue.clear()
        gate.complete(Unit)
        runCurrent()

        assertTrue(queue.snapshot().isEmpty())
        assertEquals(listOf<PendingOperation>(PendingOperation.Upsert("busy")), done)
        assertTrue(store.stored.isEmpty())
    }

    @Test
    fun `awaitIdle waits until the queued operation is actually finished`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val done = mutableListOf<PendingOperation>()
        val queue = SyncQueue(InMemoryOpsStore(), backgroundScope, delays)
        queue.start { op ->
            done += op
            if (op == PendingOperation.Upsert("a")) gate.await()
        }

        queue.enqueue(PendingOperation.Upsert("a"))
        runCurrent() // операция уже выполняется и ждёт gate
        val idle = async { queue.awaitIdle() }
        runCurrent()
        assertFalse(idle.isCompleted)

        gate.complete(Unit)
        runCurrent()
        assertTrue(idle.isCompleted)
        assertEquals(listOf<PendingOperation>(PendingOperation.Upsert("a")), done)
    }
}
