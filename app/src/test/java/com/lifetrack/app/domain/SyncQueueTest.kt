package com.lifetrack.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class SyncQueueTest {
    @Test fun offlineOperationsRemainQueuedInInsertionOrder() {
        val queue = SyncQueue()
        val first = queue.enqueue("location", "{\"seq\":1}", now = 100L)
        val second = queue.enqueue("sos", "{\"seq\":2}", now = 200L)
        assertEquals(listOf(first, second), queue.pending())
        assertEquals(2, queue.size())
    }

    @Test fun acknowledgingOneOperationDoesNotDropOtherPendingItems() {
        val queue = SyncQueue()
        val first = queue.enqueue("location", "one", now = 100L)
        val second = queue.enqueue("trip_summary", "two", now = 200L)
        queue.markSynced(first.id)
        queue.markSynced(first.id) // acknowledgement is safe to repeat
        assertEquals(listOf(second), queue.pending())
        assertEquals(1, queue.size())
    }
}
