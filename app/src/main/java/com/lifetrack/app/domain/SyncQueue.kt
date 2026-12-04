package com.lifetrack.app.domain

import com.lifetrack.app.data.SyncOperation

class SyncQueue {
    private val queue = ArrayDeque<SyncOperation>()
    private var nextId = 1L

    fun enqueue(type: String, payload: String, now: Long = System.currentTimeMillis()): SyncOperation {
        val op = SyncOperation(nextId++, type, payload, now)
        queue.add(op)
        return op
    }

    fun pending(): List<SyncOperation> = queue.toList()
    fun markSynced(id: Long) { queue.removeAll { it.id == id } }
    fun size(): Int = queue.size
}
