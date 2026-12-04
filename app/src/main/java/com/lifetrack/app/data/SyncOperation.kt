package com.lifetrack.app.data

/** Local outbox item. It lets the app record changes offline before a backend is connected. */
data class SyncOperation(
    val id: Long,
    val type: String,
    val payload: String,
    val createdAt: Long,
    val attempts: Int = 0,
    val status: String = "PENDING"
)
