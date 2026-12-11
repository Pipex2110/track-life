package com.lifetrack.app.account

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

data class FamilySos(
    val id: Long,
    val userId: Long,
    val displayName: String,
    val latitude: Double?,
    val longitude: Double?,
    val message: String,
    val status: String,
    val createdAt: String?
)

data class FamilyLocation(
    val userId: Long,
    val displayName: String,
    val latitude: Double,
    val longitude: Double,
    val activity: String,
    val speedKmh: Double?,
    val batteryPct: Int?,
    val recordedAt: String?
)

/**
 * Reconciles REST snapshots with live events received while the snapshot was loading.
 * Keep this logic pure so timestamp ordering and event precedence stay covered by unit tests.
 */
internal object CircleSnapshotMerger {
    fun mergeLocations(current: List<FamilyLocation>, incoming: List<FamilyLocation>): List<FamilyLocation> {
        val merged = current.associateBy { it.userId }.toMutableMap()
        for (candidate in incoming) {
            val existing = merged[candidate.userId]
            if (existing == null || compareTimestamps(candidate.recordedAt, existing.recordedAt) >= 0) {
                merged[candidate.userId] = candidate
            }
        }
        return merged.values.sortedBy { it.displayName.lowercase() }
    }

    fun mergeSos(current: List<FamilySos>, incoming: List<FamilySos>): List<FamilySos> {
        val merged = current.associateBy { it.id }.toMutableMap()
        incoming.forEach { candidate -> merged.putIfAbsent(candidate.id, candidate) }
        return merged.values.sortedBy { it.createdAt.orEmpty() }
    }

    private fun compareTimestamps(first: String?, second: String?): Int {
        val firstValue = first.orEmpty()
        val secondValue = second.orEmpty()
        return runCatching {
            java.time.OffsetDateTime.parse(firstValue).toInstant()
                .compareTo(java.time.OffsetDateTime.parse(secondValue).toInstant())
        }.getOrElse {
            firstValue.compareTo(secondValue)
        }
    }
}

/**
 * Receives location broadcasts for a circle. This client is read-only:
 * it never enables sharing or publishes the device's own location.
 */
class CircleRealtimeClient(
    private val account: AccountRepository,
    private val circleId: Long
) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var reconnectJob: Job? = null
    private var heartbeatJob: Job? = null
    @Volatile private var socket: WebSocket? = null
    private val _members = MutableStateFlow<List<FamilyLocation>>(emptyList())
    val members: StateFlow<List<FamilyLocation>> = _members.asStateFlow()
    private val _connection = MutableStateFlow("Desconectado")
    private val _sos = MutableStateFlow<List<FamilySos>>(emptyList())
    val sos: StateFlow<List<FamilySos>> = _sos.asStateFlow()
    val connection: StateFlow<String> = _connection.asStateFlow()
    private val _circleGone = MutableStateFlow(false)
    /** `true` cuando el círculo fue eliminado o el usuario ya no tiene acceso; el cliente deja de reconectar. */
    val circleGone: StateFlow<Boolean> = _circleGone.asStateFlow()
    @Volatile private var stopped = true
    @Volatile private var sessionSnapshot: Pair<String, String>? = null

    private fun ownsCurrentSession(): Boolean =
        sessionSnapshot?.let(account::isSessionCurrent) == true

    fun start() {
        if (!stopped) return
        val captured = account.captureSessionSnapshot() ?: run {
            _connection.value = "Desconectado"
            return
        }
        sessionSnapshot = captured
        stopped = false
        reconnectJob = scope.launch {
            var delayMs = 1_000L
            while (!stopped && ownsCurrentSession()) {
                try {
                    _connection.value = "Conectando"
                    val ticket = account.createSocketTicket(circleId).getString("ticket")
                    if (stopped || !ownsCurrentSession()) break
                    // Drop stale markers before subscribing. Any live events that
                    // arrive during the snapshot request are then merged back in.
                    _members.value = emptyList()
                    _sos.value = emptyList()
                    openSocket(account.circleWebSocketUrl(circleId, ticket))
                    if (stopped || !ownsCurrentSession()) break
                    val initial = account.memberLocations(circleId)
                    if (stopped || !ownsCurrentSession()) break
                    val sos = account.listSos(circleId)
                    if (stopped || !ownsCurrentSession()) break
                    _members.value = mergeLocations(_members.value, parseLocations(initial))
                    _sos.value = mergeSos(_sos.value, parseSos(sos))
                    delayMs = 1_000L
                    awaitDisconnect()
                } catch (e: Exception) {
                    // A snapshot failure after socket open must not leak a detached socket.
                    socket?.cancel()
                    socket = null
                    heartbeatJob?.cancel()
                    if (e is ApiException && (e.statusCode == 403 || e.statusCode == 404)) {
                        // Círculo eliminado (o miembro retirado) mientras estábamos desconectados: no tiene sentido reintentar.
                        markCircleGone()
                    } else {
                        _connection.value = "Sin conexión"
                    }
                }
                if (!stopped) {
                    delay(delayMs)
                    delayMs = (delayMs * 2).coerceAtMost(30_000L)
                }
            }
        }
    }

    fun stop() {
        stopped = true
        reconnectJob?.cancel()
        reconnectJob = null
        heartbeatJob?.cancel()
        heartbeatJob = null
        socket?.close(1000, "Cliente detenido")
        socket?.cancel()
        socket = null
        sessionSnapshot = null
        _members.value = emptyList()
        _sos.value = emptyList()
        scope.cancel()
        _connection.value = "Desconectado"
    }

    private suspend fun openSocket(url: String) {
        suspendCancellableCoroutine { continuation ->
            val request = Request.Builder().url(url).build()
            socket = http.newWebSocket(request, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    if (stopped || !ownsCurrentSession() || socket !== webSocket) {
                        webSocket.cancel()
                        return
                    }
                    _connection.value = "En línea"
                    heartbeatJob?.cancel()
                    heartbeatJob = scope.launch {
                        while (!stopped && _connection.value == "En línea") {
                            delay(25_000L)
                            webSocket.send("{\"type\":\"ping\"}")
                        }
                    }
                    if (continuation.isActive) continuation.resume(Unit)
                }
                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (stopped || !ownsCurrentSession() || socket !== webSocket) return
                    runCatching {
                        val message = JSONObject(text)
                        when (message.optString("type")) {
                            "location" -> {
                                val item = parseLocation(message)
                                _members.value = (_members.value.filterNot { it.userId == item.userId } + item)
                            }
                            "sharing_revoked" -> {
                                val userId = message.optLong("user_id", -1L)
                                if (userId > 0) _members.value = _members.value.filterNot { it.userId == userId }
                            }
                            "sharing_enabled" -> {
                                // The next location publication or reconnect/snapshot will add the member.
                            }
                            "sos" -> {
                                val item = parseSos(message)
                                _sos.value = (_sos.value.filterNot { it.id == item.id } + item)
                            }
                            "sos_update" -> {
                                val id = message.optLong("id", -1L)
                                val status = message.optString("status", "")
                                if (id > 0) _sos.value = _sos.value.mapNotNull { if (it.id == id) it.copy(status = status) else it }
                            }
                            "circle_deleted" -> {
                                markCircleGone()
                                webSocket.close(1000, "Círculo eliminado")
                            }
                            "member_removed", "member_left" -> {
                                val userId = message.optLong("user_id", -1L)
                                if (userId > 0) _members.value = _members.value.filterNot { it.userId == userId }
                            }
                        }
                    }
                }
                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    if (stopped || !ownsCurrentSession() || socket !== webSocket) return
                    heartbeatJob?.cancel()
                    _connection.value = "Desconectado"
                }
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    if (stopped || !ownsCurrentSession() || socket !== webSocket) return
                    heartbeatJob?.cancel()
                    _connection.value = "Sin conexión"
                    if (continuation.isActive) continuation.resume(Unit)
                }
            })
            continuation.invokeOnCancellation { socket?.cancel() }
        }
    }

    private fun mergeLocations(current: List<FamilyLocation>, incoming: List<FamilyLocation>): List<FamilyLocation> =
        CircleSnapshotMerger.mergeLocations(current, incoming)

    private fun mergeSos(current: List<FamilySos>, incoming: List<FamilySos>): List<FamilySos> =
        CircleSnapshotMerger.mergeSos(current, incoming)

    private fun markCircleGone() {
        stopped = true
        _members.value = emptyList()
        _sos.value = emptyList()
        _circleGone.value = true
    }

    private suspend fun awaitDisconnect() {
        // Keep the reconnect loop alive while the socket is connected.
        while (!stopped && _connection.value == "En línea") delay(1_000L)
    }

    private fun parseSos(array: org.json.JSONArray): List<FamilySos> =
        (0 until array.length()).mapNotNull { index -> array.optJSONObject(index)?.let(::parseSos) }

    private fun parseSos(json: JSONObject) = FamilySos(
        id = json.optLong("id"),
        userId = json.optLong("user_id"),
        displayName = json.optString("display_name", "Integrante"),
        latitude = if (json.isNull("latitude")) null else json.optDouble("latitude"),
        longitude = if (json.isNull("longitude")) null else json.optDouble("longitude"),
        message = json.optString("message", "Necesito ayuda"),
        status = json.optString("status", "active"),
        createdAt = json.optString("created_at").takeIf { it.isNotBlank() && it != "null" }
    )

    private fun parseLocations(array: org.json.JSONArray): List<FamilyLocation> =
        (0 until array.length()).mapNotNull { index ->
            array.optJSONObject(index)?.let(::parseLocation)
        }

    private fun parseLocation(json: JSONObject) = FamilyLocation(
        userId = json.optLong("user_id"),
        displayName = json.optString("display_name", "Integrante"),
        latitude = json.optDouble("latitude"),
        longitude = json.optDouble("longitude"),
        activity = json.optString("activity", "A pie"),
        speedKmh = if (json.isNull("speed_kmh")) null else json.optDouble("speed_kmh"),
        batteryPct = if (json.isNull("battery_pct")) null else json.optInt("battery_pct"),
        recordedAt = json.optString("recorded_at").takeIf { it.isNotBlank() && it != "null" }
    )
}
