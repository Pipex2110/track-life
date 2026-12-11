package com.lifetrack.app.account

import org.junit.Assert.assertEquals
import org.junit.Test

class CircleSnapshotMergerTest {
    @Test
    fun locationSnapshotDoesNotOverwriteNewerLiveEvent() {
        val live = location(userId = 7L, name = "Ana", recordedAt = "2026-12-09T12:00:00+02:00", latitude = 10.0)
        val staleSnapshot = location(userId = 7L, name = "Ana", recordedAt = "2026-12-09T09:30:00Z", latitude = 9.0)

        val result = CircleSnapshotMerger.mergeLocations(listOf(live), listOf(staleSnapshot))

        assertEquals(1, result.size)
        assertEquals(10.0, result.single().latitude, 0.0)
        assertEquals("2026-12-09T12:00:00+02:00", result.single().recordedAt)
    }

    @Test
    fun locationSnapshotComparesInstantsAcrossDifferentUtcOffsets() {
        val olderLive = location(userId = 7L, name = "Ana", recordedAt = "2026-12-09T12:00:00+02:00", latitude = 10.0)
        val newerSnapshot = location(userId = 7L, name = "Ana", recordedAt = "2026-12-09T10:30:00Z", latitude = 11.0)

        val result = CircleSnapshotMerger.mergeLocations(listOf(olderLive), listOf(newerSnapshot))

        assertEquals(11.0, result.single().latitude, 0.0)
    }

    @Test
    fun locationMergeKeepsDifferentMembersAndSortsByDisplayName() {
        val current = listOf(location(2L, "Zoe", "2026-12-09T10:00:00Z", 2.0))
        val snapshot = listOf(location(1L, "Ana", "2026-12-09T10:00:00Z", 1.0))

        val result = CircleSnapshotMerger.mergeLocations(current, snapshot)

        assertEquals(listOf(1L, 2L), result.map { it.userId })
    }

    @Test
    fun liveSosStateTakesPrecedenceOverStaleSnapshotDuplicate() {
        val live = sos(id = 42L, status = "resolved", createdAt = "2026-12-09T10:05:00Z")
        val staleSnapshot = sos(id = 42L, status = "active", createdAt = "2026-12-09T10:00:00Z")

        val result = CircleSnapshotMerger.mergeSos(listOf(live), listOf(staleSnapshot))

        assertEquals(1, result.size)
        assertEquals("resolved", result.single().status)
    }

    private fun location(
        userId: Long,
        name: String,
        recordedAt: String,
        latitude: Double
    ) = FamilyLocation(
        userId = userId,
        displayName = name,
        latitude = latitude,
        longitude = -84.0,
        activity = "A pie",
        speedKmh = null,
        batteryPct = null,
        recordedAt = recordedAt
    )

    private fun sos(id: Long, status: String, createdAt: String) = FamilySos(
        id = id,
        userId = 7L,
        displayName = "Ana",
        latitude = 10.0,
        longitude = -84.0,
        message = "Ayuda",
        status = status,
        createdAt = createdAt
    )
}
