package com.wlgh.hgtv.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

class HistoryBufferTest {
    private fun item(id: String, ep: Int = 1) = Store.History(id, id, "", ep, 0L)

    @Test fun memoryIsImmediateAndOnlyLatestPendingSnapshotIsWritten() = runBlocking {
        val writer = CoroutineScope(coroutineContext + Job())
        try {
            val writes = mutableListOf<List<Store.History>>()
            val history = HistoryBuffer(listOf(item("a")), writer) { writes.add(it) }
            history.update("a", 1, 5000, flush = false)
            yield()
            assertEquals(5000L, history.items.single().positionMs)
            assertTrue(writes.isEmpty())
            history.update("a", 1, 8000, flush = true)
            history.update("a", 1, 9000, flush = true)
            yield()
            assertEquals(9000L, writes.last().single().positionMs)
            history.add(item("a", 3))
            history.update("a", 1, 10000, flush = true)
            assertEquals(3, history.items.single().ep)
            assertEquals(0L, history.items.single().positionMs)
            history.clear()
            history.update("a", 3, 11000, flush = true)
            yield()
            assertTrue(writes.last().isEmpty())
            assertTrue(history.items.isEmpty())
        } finally {
            writer.cancel()
        }
    }

    @Test fun deduplicatesAndCapsHistoryBeforeWriting() = runBlocking {
        val writer = CoroutineScope(coroutineContext + Job())
        try {
            val writes = mutableListOf<List<Store.History>>()
            val history = HistoryBuffer(emptyList(), writer) { writes.add(it) }
            repeat(50) { history.add(item(it.toString())) }
            history.add(item("20", 4))
            yield()
            assertEquals(40, writes.single().size)
            assertEquals(item("20", 4), history.items.first())
            assertEquals(40, history.items.distinctBy { it.id }.size)
        } finally {
            writer.cancel()
        }
    }
}
