package com.lifetrack.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Switch
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import org.maplibre.android.geometry.LatLng
import com.lifetrack.app.data.AccountDatabaseProvider
import com.lifetrack.app.data.ActivityStateStore
import com.lifetrack.app.data.LifeTrackDatabase
import com.lifetrack.app.data.LocationSample
import com.lifetrack.app.data.FrequentPlaceEntity
import com.lifetrack.app.data.AlertRuleEntity
import com.lifetrack.app.data.TripEntity
import com.lifetrack.app.domain.SpeedAnalyzer
import com.lifetrack.app.domain.SpeedSegment
import com.lifetrack.app.domain.DrivingStats
import com.lifetrack.app.domain.FrequentPlaceAnalyzer
import com.lifetrack.app.location.TrackingService
import com.lifetrack.app.sync.SyncScheduler
import com.lifetrack.app.account.AccountRepository
import com.lifetrack.app.account.ApiException
import com.lifetrack.app.account.AccessTokenClaims
import com.lifetrack.app.account.SessionStore
import com.lifetrack.app.account.userMessage
import com.lifetrack.app.account.CircleRealtimeClient
import com.lifetrack.app.ui.account.AccountAccessScreen
import com.lifetrack.app.ui.account.GoogleIdentityLinkButton
import com.lifetrack.app.ui.account.CircleAndSafetyPanel
import com.lifetrack.app.ui.account.PrivacyAndDataPanel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.Duration
import java.text.DateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private var tracking by mutableStateOf(false)
    private var currentActivity by mutableStateOf("A pie")
    private var lastLocation by mutableStateOf<LocationSample?>(null)
    private var trips by mutableStateOf<List<TripEntity>>(emptyList())
    private var totalDistance by mutableStateOf(0.0)
    private var completedTrips by mutableStateOf(0)
    private var recentSamples by mutableStateOf<List<LocationSample>>(emptyList())
    private lateinit var db: LifeTrackDatabase
    private lateinit var stateStore: ActivityStateStore
    private lateinit var accountRepository: AccountRepository

    private val notificationPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // SOS notifications are independent of voluntary location tracking.
        // If denied, the app remains usable and can explain the limitation in SOS UI.
    }

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val locationOk = result[Manifest.permission.ACCESS_FINE_LOCATION] == true || result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        val activityOk = Build.VERSION.SDK_INT < 29 || result[Manifest.permission.ACTIVITY_RECOGNITION] == true
        if (locationOk && activityOk) startTracking()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureSystemBars()
        // Authenticated profiles never open the historical, unowned lifetrack.db.
        // That database remains preserved as a separate legacy store.
        val session = SessionStore(this).read()
        val accountId = session?.first?.let { AccessTokenClaims.userId(it) }?.takeIf { it.isNotBlank() }
        // A malformed/unverifiable session must never fall back to the unowned legacy store.
        val localScopeId = when {
            session == null -> AccountDatabaseProvider.GUEST_SCOPE_ID
            accountId != null -> accountId
            else -> "unidentified-session"
        }
        db = if (session == null) AccountDatabaseProvider.guest(this)
            else AccountDatabaseProvider.forAccount(this, localScopeId)
        stateStore = ActivityStateStore(this, localScopeId)
        accountRepository = AccountRepository(this, BuildConfig.API_BASE_URL)
        requestSosNotificationPermissionIfNeeded()
        SyncScheduler.schedulePeriodic(this)
        observeData()
        setContent {
            LifeTrackApp(
                authenticated = session != null,
                tracking = tracking,
                activity = currentActivity,
                latest = lastLocation,
                trips = trips,
                totalDistance = totalDistance,
                completedTrips = completedTrips,
                recentSamples = recentSamples,
                database = db,
                routeForTrip = { tripId -> db.locationDao().observeForTrip(tripId) },
                loadRemoteRoute = { clientTripId -> accountRepository.tripRoute(clientTripId).toLocationSamples() },
                onToggle = ::toggleTracking,
                onSessionChanged = {
                    // Recreate a fresh task after authentication. Activity.recreate() restores the
                    // previous PROFILE/ACCESS rememberSaveable state and can reopen the access form.
                    startService(Intent(this, TrackingService::class.java).setAction(TrackingService.ACTION_STOP))
                    val freshTaskIntent = Intent(this, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    }
                    startActivity(freshTaskIntent)
                }
            )
        }
    }

    /** Mantiene los colores de barras compatibles con Android 10 y versiones posteriores. */
    @Suppress("DEPRECATION")
    private fun configureSystemBars() {
        window.statusBarColor = android.graphics.Color.rgb(13, 11, 18)
        window.navigationBarColor = android.graphics.Color.rgb(18, 16, 26)
    }

    private fun observeData() {
        lifecycleScope.launch { tracking = stateStore.isTracking(); currentActivity = stateStore.load().label }
        lifecycleScope.launch { db.locationDao().observeLatest().collectLatest { lastLocation = it } }
        lifecycleScope.launch { db.tripDao().observeRecent().collectLatest { trips = it } }
        lifecycleScope.launch { db.tripDao().observeCompletedDistance().collectLatest { totalDistance = it } }
        lifecycleScope.launch { db.tripDao().observeCompletedCount().collectLatest { completedTrips = it } }
        lifecycleScope.launch { db.locationDao().observeRecent().collectLatest { recentSamples = it } }
    }

    private fun requestSosNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun toggleTracking() { if (tracking) stopTracking() else requestPermissionsAndStart() }

    private fun requestPermissionsAndStart() {
        val permissions = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 29) permissions += Manifest.permission.ACTIVITY_RECOGNITION
        permissionLauncher.launch(permissions.toTypedArray())
    }

    private fun startTracking() {
        ContextCompat.startForegroundService(this, Intent(this, TrackingService::class.java))
        tracking = true
    }

    private fun stopTracking() {
        startService(Intent(this, TrackingService::class.java).setAction(TrackingService.ACTION_STOP))
        tracking = false
    }

    // Room instances are process-scoped in AccountDatabaseProvider and may still be used by
    // TrackingService or WorkManager after this Activity is recreated/destroyed.
    override fun onDestroy() { super.onDestroy() }
}

/** Paleta central para mantener una identidad visual consistente en toda la aplicación. */
private object LifeTrackColors {
    val Background = Color(0xFF0D0B12)
    val Surface = Color(0xFF17131F)
    val SurfaceElevated = Color(0xFF211A2B)
    val Navigation = Color(0xFF12101A)
    val Accent = Color(0xFF9C4DFF)
    val AccentSoft = Color(0xFFC49AFF)
    val Orange = Color(0xFFFF8A3D)
    val TextPrimary = Color(0xFFF7F3FC)
    val TextSecondary = Color(0xFFC5BDCF)
    val TextMuted = Color(0xFF93899F)
    val Success = Color(0xFF65D99A)
    val Danger = Color(0xFFFF777F)
    val Outline = Color(0xFF352B43)
}

@Composable
private fun LifeTrackTheme(content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = LifeTrackColors.Accent,
        onPrimary = Color.White,
        primaryContainer = Color(0xFF392052),
        onPrimaryContainer = LifeTrackColors.AccentSoft,
        secondary = LifeTrackColors.Orange,
        onSecondary = Color(0xFF241307),
        background = LifeTrackColors.Background,
        onBackground = LifeTrackColors.TextPrimary,
        surface = LifeTrackColors.Surface,
        onSurface = LifeTrackColors.TextPrimary,
        surfaceVariant = LifeTrackColors.SurfaceElevated,
        onSurfaceVariant = LifeTrackColors.TextSecondary,
        outline = LifeTrackColors.Outline,
        error = LifeTrackColors.Danger
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

enum class MainTab { MAP, TRIPS, ACTIVITY, PROFILE }

@Composable
private fun LifeTrackApp(
    authenticated: Boolean,
    tracking: Boolean,
    activity: String,
    latest: LocationSample?,
    trips: List<TripEntity>,
    totalDistance: Double,
    completedTrips: Int,
    recentSamples: List<LocationSample>,
    database: LifeTrackDatabase,
    routeForTrip: (Long) -> kotlinx.coroutines.flow.Flow<List<LocationSample>>,
    loadRemoteRoute: suspend (String) -> List<LocationSample>,
    onToggle: () -> Unit,
    onSessionChanged: () -> Unit
) {
    var tab by rememberSaveable(authenticated) { mutableStateOf(if (authenticated) MainTab.MAP else MainTab.PROFILE) }
    var selectedTripId by rememberSaveable { mutableStateOf<Long?>(null) }

    LifeTrackTheme {
        Surface(Modifier.fillMaxSize(), color = LifeTrackColors.Background) {
            if (selectedTripId != null) {
                val selectedTrip = trips.firstOrNull { it.id == selectedTripId }
                if (selectedTrip != null) {
                    // Ruta local si el dispositivo conserva los puntos; si no, se recupera del servidor.
                    val localRoute = routeForTrip(selectedTrip.id)
                        .collectAsState<List<LocationSample>, List<LocationSample>?>(initial = null).value
                    val clientTripId = selectedTrip.clientTripId
                    var remoteRoute by remember(selectedTrip.id) {
                        mutableStateOf<List<LocationSample>>(emptyList())
                    }
                    LaunchedEffect(selectedTrip.id, localRoute?.isEmpty(), clientTripId) {
                        // Fetch remotely only when the local database has no route to display.
                        // Preserve coroutine cancellation instead of treating it as a network error.
                        remoteRoute = if (
                            localRoute != null && localRoute.isEmpty() && clientTripId != null
                        ) {
                            try {
                                loadRemoteRoute(clientTripId)
                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                emptyList()
                            }
                        } else {
                            emptyList()
                        }
                    }
                    TripDetailScreen(
                        trip = selectedTrip,
                        route = if (!localRoute.isNullOrEmpty()) localRoute else remoteRoute,
                        onBack = { selectedTripId = null }
                    )
                    return@Surface
                }
            }
            BoxWithConstraints(Modifier.fillMaxSize()) {
                // Breakpoints basados en ancho disponible (dp), no en el modelo del dispositivo.
                // Compact <600: barra inferior. Medium 600-839: rail. Expanded >=840: rail + contenido centrado.
                val useNavigationRail = maxWidth >= 600.dp
                val expanded = maxWidth >= 840.dp
                val screen: @Composable () -> Unit = {
                    when (tab) {
                        MainTab.MAP -> MapHome(tracking, activity, latest, trips, totalDistance, completedTrips, recentSamples, routeForTrip)
                        MainTab.TRIPS -> TripsScreen(trips, totalDistance, onTripClick = { selectedTripId = it.id })
                        MainTab.ACTIVITY -> ActivityScreen(tracking, activity, latest, completedTrips, totalDistance, recentSamples, trips, database, onToggle)
                        MainTab.PROFILE -> ProfileScreen(tracking, latest, openAccessFirst = !authenticated) {
                            // Persist the destination before recreating the Activity so a successful
                            // login/register leaves the Access screen and opens the main map.
                            tab = MainTab.MAP
                            onSessionChanged()
                        }
                    }
                }
                if (!authenticated) {
                    Box(Modifier.fillMaxSize()) { screen() }
                } else if (useNavigationRail) {
                    Row(Modifier.fillMaxSize()) {
                        NavigationRail(
                            containerColor = LifeTrackColors.Navigation,
                            contentColor = LifeTrackColors.TextPrimary,
                            header = {
                                Text("LIFE", color = LifeTrackColors.AccentSoft, fontWeight = FontWeight.Black,
                                    modifier = Modifier.padding(top = 18.dp, bottom = 22.dp))
                            }
                        ) {
                            AdaptiveRailItem(tab == MainTab.MAP, { tab = MainTab.MAP }, Icons.Default.Map, "Mapa")
                            AdaptiveRailItem(tab == MainTab.TRIPS, { tab = MainTab.TRIPS }, Icons.Default.DirectionsCar, "Viajes")
                            AdaptiveRailItem(tab == MainTab.ACTIVITY, { tab = MainTab.ACTIVITY }, Icons.Default.Timeline, "Actividad")
                            AdaptiveRailItem(tab == MainTab.PROFILE, { tab = MainTab.PROFILE }, Icons.Default.Person, "Perfil")
                        }
                        Box(Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                            Box(Modifier.fillMaxSize().then(if (expanded) Modifier.widthIn(max = 1440.dp) else Modifier)) {
                                screen()
                            }
                        }
                    }
                } else {
                    Column(Modifier.fillMaxSize()) {
                        Box(Modifier.weight(1f).fillMaxWidth()) { screen() }
                        NavigationBar(
                            containerColor = LifeTrackColors.Navigation,
                            contentColor = LifeTrackColors.TextPrimary,
                            tonalElevation = 0.dp
                        ) {
                            val itemColors = NavigationBarItemDefaults.colors(
                                selectedIconColor = LifeTrackColors.TextPrimary,
                                selectedTextColor = LifeTrackColors.AccentSoft,
                                indicatorColor = LifeTrackColors.Accent.copy(alpha = 0.22f),
                                unselectedIconColor = LifeTrackColors.TextMuted,
                                unselectedTextColor = LifeTrackColors.TextMuted
                            )
                            NavigationBarItem(selected = tab == MainTab.MAP, onClick = { tab = MainTab.MAP }, icon = { Icon(Icons.Default.Map, null) }, label = { Text("Mapa") }, colors = itemColors)
                            NavigationBarItem(selected = tab == MainTab.TRIPS, onClick = { tab = MainTab.TRIPS }, icon = { Icon(Icons.Default.DirectionsCar, null) }, label = { Text("Viajes") }, colors = itemColors)
                            NavigationBarItem(selected = tab == MainTab.ACTIVITY, onClick = { tab = MainTab.ACTIVITY }, icon = { Icon(Icons.Default.Timeline, null) }, label = { Text("Actividad") }, colors = itemColors)
                            NavigationBarItem(selected = tab == MainTab.PROFILE, onClick = { tab = MainTab.PROFILE }, icon = { Icon(Icons.Default.Person, null) }, label = { Text("Perfil") }, colors = itemColors)
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun AdaptiveRailItem(selected: Boolean, onClick: () -> Unit, icon: androidx.compose.ui.graphics.vector.ImageVector, label: String) {
    NavigationRailItem(
        selected = selected,
        onClick = onClick,
        icon = { Icon(icon, contentDescription = label) },
        label = { Text(label) },
        alwaysShowLabel = true,
        colors = androidx.compose.material3.NavigationRailItemDefaults.colors(
            selectedIconColor = LifeTrackColors.TextPrimary,
            selectedTextColor = LifeTrackColors.AccentSoft,
            indicatorColor = LifeTrackColors.Accent.copy(alpha = 0.22f),
            unselectedIconColor = LifeTrackColors.TextMuted,
            unselectedTextColor = LifeTrackColors.TextMuted
        )
    )
}

@Composable
private fun MapHome(
    tracking: Boolean,
    activity: String,
    latest: LocationSample?,
    trips: List<TripEntity>,
    totalDistance: Double,
    completedTrips: Int,
    recentSamples: List<LocationSample>,
    routeForTrip: (Long) -> kotlinx.coroutines.flow.Flow<List<LocationSample>>
) {
    val purple = Color(0xFF9C4DFF)
    val orange = Color(0xFFFF8A3D)
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val accountRepository = remember { AccountRepository(context, BuildConfig.API_BASE_URL) }
    var circles by remember { mutableStateOf<List<CircleSummary>>(emptyList()) }
    var selectedCircleId by rememberSaveable { mutableStateOf<Long?>(null) }
    var circleLoading by remember { mutableStateOf(false) }
    var circleError by remember { mutableStateOf<String?>(null) }
    var showSosConfirmation by rememberSaveable { mutableStateOf(false) }
    var familySheetExpanded by rememberSaveable { mutableStateOf(false) }
    var familyClient by remember { mutableStateOf<CircleRealtimeClient?>(null) }
    val familyMembers by (familyClient?.members ?: remember { kotlinx.coroutines.flow.MutableStateFlow(emptyList<com.lifetrack.app.account.FamilyLocation>()) }).collectAsState(initial = emptyList())
    val familyConnection by (familyClient?.connection ?: remember { kotlinx.coroutines.flow.MutableStateFlow("Desconectado") }).collectAsState(initial = "Desconectado")
    val familySos by (familyClient?.sos ?: remember { kotlinx.coroutines.flow.MutableStateFlow(emptyList<com.lifetrack.app.account.FamilySos>()) }).collectAsState(initial = emptyList())
    val circleGone by (familyClient?.circleGone ?: remember { kotlinx.coroutines.flow.MutableStateFlow(false) }).collectAsState(initial = false)

    fun loadCircles() {
        if (circleLoading) return
        circleLoading = true
        circleError = null
        scope.launch {
            try {
                val array = accountRepository.circles()
                circles = (0 until array.length()).mapNotNull { i ->
                    array.optJSONObject(i)?.let { obj ->
                        CircleSummary(obj.optLong("id"), obj.optString("name", "Círculo"), obj.optBoolean("sharing_enabled", false))
                    }
                }
                if (selectedCircleId == null || circles.none { it.id == selectedCircleId }) {
                    selectedCircleId = circles.firstOrNull()?.id
                }
            } catch (e: Exception) {
                circleError = e.message ?: "No se pudo cargar tus círculos"
            } finally {
                circleLoading = false
            }
        }
    }

    LaunchedEffect(Unit) { loadCircles() }

    LaunchedEffect(selectedCircleId) {
        familyClient?.stop()
        familyClient = null
        val id = selectedCircleId ?: return@LaunchedEffect
        val client = CircleRealtimeClient(accountRepository, id)
        familyClient = client
        client.start()
    }

    // El círculo fue eliminado (evento circle_deleted) o ya no tengo acceso: recargar la lista y avisar.
    LaunchedEffect(circleGone) {
        if (circleGone) {
            loadCircles()
            circleError = "El círculo fue eliminado o ya no tienes acceso a él."
        }
    }

    val latestFamilyClient by rememberUpdatedState(familyClient)
    DisposableEffect(Unit) {
        onDispose { latestFamilyClient?.stop() }
    }

    val mapLocation = latest?.let { LatLng(it.latitude, it.longitude) } ?: LatLng(9.9281, -84.0907)
    val activeTrip = trips.firstOrNull { it.status == "ACTIVE" }
    val activeRoute = activeTrip?.let { routeForTrip(it.id).collectAsState(initial = emptyList()).value } ?: emptyList()
    val mapMarkers = buildList {
        latest?.let { location ->
            add(LifeTrackMapMarker(
                position = mapLocation,
                title = if (activity == "En vehículo") "🚗 Mi ubicación" else "🚶 Mi ubicación",
                subtitle = "Actualizado ${formatTime(location.timestamp)} · ±${location.accuracyMeters.toInt()} m",
                color = "#9C4DFF"
            ))
        }
        familyMembers.forEach { member ->
            val stale = isFamilyLocationStale(member.recordedAt)
            val details = buildString {
                append(if (stale) "Desactualizada" else "Actualizada")
                member.batteryPct?.let { append(" · 🔋${it}%") }
                member.speedKmh?.let { append(" · ${String.format(Locale.US, "%.0f km/h", it)}") }
            }
            add(LifeTrackMapMarker(
                position = LatLng(member.latitude, member.longitude),
                title = "${if (member.activity == "En vehículo") "🚗" else "🚶"} ${member.displayName}",
                subtitle = details,
                color = if (stale) "#93899F" else "#FF8A3D"
            ))
        }
    }
    val mapRoutes = if (activeRoute.size >= 2) {
        listOf(LifeTrackMapRoute(activeRoute.map { LatLng(it.latitude, it.longitude) }, "#9C4DFF"))
    } else emptyList()

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val collapsedSheetHeight = 190.dp.coerceAtMost(maxHeight)
        val expandedSheetHeight = (maxHeight * 0.68f).coerceAtLeast(280.dp).coerceAtMost(maxHeight)
        val sheetHeight by animateDpAsState(
            targetValue = if (familySheetExpanded) expandedSheetHeight else collapsedSheetHeight,
            label = "family sheet height"
        )
        LifeTrackMapView(
            modifier = Modifier.fillMaxSize(),
            center = mapLocation,
            zoom = 13.0,
            markers = mapMarkers,
            routes = mapRoutes
        )

        // Controles flotantes superiores: el mapa permanece visible como superficie principal.
        Row(
            Modifier.align(Alignment.TopStart).padding(start = 16.dp, top = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                onClick = { loadCircles() },
                shape = CircleShape,
                color = Color.White,
                shadowElevation = 7.dp
            ) {
                Icon(
                    Icons.Default.Settings,
                    contentDescription = "Actualizar círculos",
                    tint = Color(0xFF28232E),
                    modifier = Modifier.padding(13.dp).size(23.dp)
                )
            }
        }

        Column(
            Modifier.align(Alignment.TopEnd).padding(end = 16.dp, top = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                onClick = { loadCircles() },
                shape = CircleShape,
                color = Color.White,
                shadowElevation = 7.dp
            ) {
                Icon(
                    Icons.Default.Refresh,
                    contentDescription = "Actualizar mapa y círculos",
                    tint = Color(0xFF28232E),
                    modifier = Modifier.padding(13.dp).size(23.dp)
                )
            }
            Surface(
                shape = CircleShape,
                color = Color.White,
                shadowElevation = 7.dp
            ) {
                Icon(
                    Icons.Default.Map,
                    contentDescription = "Mapa",
                    tint = Color(0xFF28232E),
                    modifier = Modifier.padding(13.dp).size(23.dp)
                )
            }
        }

        if (showSosConfirmation) {
            AlertDialog(
                onDismissRequest = { showSosConfirmation = false },
                title = { Text("¿Enviar alerta SOS?") },
                text = { Text("Se avisará a los integrantes del círculo seleccionado con tu última ubicación disponible. Si estás en peligro inmediato, contacta también a los servicios de emergencia.") },
                confirmButton = {
                    TextButton(onClick = {
                        showSosConfirmation = false
                        scope.launch {
                            try {
                                val result = accountRepository.sendSos(
                                    selectedCircleId, latest?.latitude, latest?.longitude, "Necesito ayuda"
                                )
                                circleError = if (result.optBoolean("pending_delivery", false))
                                    "SOS guardada; se enviará al recuperar conexión."
                                else "Alerta SOS registrada."
                            } catch (error: Exception) {
                                circleError = "No se pudo enviar SOS: " + (error.message ?: "error de conexión")
                            }
                        }
                    }) { Text("Enviar SOS", color = Color(0xFFFF5252)) }
                },
                dismissButton = { TextButton(onClick = { showSosConfirmation = false }) { Text("Cancelar") } }
            )
        }


        // Panel inferior compacto/expandido: el mapa conserva espacio y los gestos
        // se capturan en el tirador para no competir con el scroll del contenido.
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(sheetHeight)
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(Color(0xFF17131F))
        ) {
            Box(
                Modifier.fillMaxWidth().height(30.dp)
                    .pointerInput(familySheetExpanded) {
                        var dragDistance = 0f
                        val threshold = 36.dp.toPx()
                        detectVerticalDragGestures(
                            onDragEnd = { dragDistance = 0f },
                            onVerticalDrag = { _, dragAmount ->
                                dragDistance += dragAmount
                                if (dragDistance > threshold) {
                                    familySheetExpanded = false
                                    dragDistance = 0f
                                } else if (dragDistance < -threshold) {
                                    familySheetExpanded = true
                                    dragDistance = 0f
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier.width(44.dp).height(5.dp).clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF665B72))
                        .clickable { familySheetExpanded = !familySheetExpanded }
                )
            }

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Mis círculos", color = Color(0xFFF7F3FC),
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                    Text(
                        when {
                            selectedCircleId == null -> "Selecciona o crea un círculo"
                            familyConnection == "En línea" -> "Círculo conectado"
                            familyConnection == "Conectando" -> "Conectando…"
                            else -> "Estado: $familyConnection"
                        },
                        color = Color(0xFFB9B2C1), style = MaterialTheme.typography.bodySmall
                    )
                }
                Surface(
                    onClick = {
                        if (selectedCircleId == null) circleError = "Selecciona un círculo para enviar una alerta SOS."
                        else showSosConfirmation = true
                    },
                    shape = RoundedCornerShape(22.dp), color = Color(0xFF3A1820)
                ) {
                    Row(Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.Warning, "Alerta SOS", tint = Color(0xFFFF6675), modifier = Modifier.size(19.dp))
                        Text("SOS", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    onClick = { familySheetExpanded = !familySheetExpanded },
                    shape = CircleShape, color = Color(0xFF292332)
                ) {
                    Icon(Icons.Default.Tune,
                        contentDescription = if (familySheetExpanded) "Contraer panel" else "Expandir panel",
                        tint = Color(0xFFC49AFF), modifier = Modifier.padding(9.dp).size(20.dp))
                }
            }

            if (circles.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    circles.forEach { circle ->
                        FilterChip(selected = selectedCircleId == circle.id,
                            onClick = { selectedCircleId = circle.id },
                            label = { Text(circle.name, maxLines = 1) })
                    }
                }
            } else {
                Text(
                    if (circleLoading) "Cargando círculos…" else "Inicia sesión y crea o únete a un círculo para ver a tu familia.",
                    color = Color(0xFFB9B2C1), style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 5.dp)
                )
            }

            circleError?.let {
                Text(it, color = Color(0xFFFF7D87), style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 3.dp))
            }

            if (familySheetExpanded) {
                Column(
                    Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    familySos.filter { it.status == "active" }.forEach { sos ->
                        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF3A1820)),
                            shape = RoundedCornerShape(16.dp)) {
                            Column(Modifier.fillMaxWidth().padding(13.dp)) {
                                Text("🚨 SOS ACTIVO", color = Color(0xFFFF6675), fontWeight = FontWeight.Black)
                                Text("${sos.displayName}: ${sos.message}", color = Color(0xFFFFB8BE))
                            }
                        }
                    }

                    if (familyMembers.isNotEmpty()) {
                        familyMembers.forEach { member ->
                            val stale = isFamilyLocationStale(member.recordedAt)
                            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF211B29)),
                                shape = RoundedCornerShape(20.dp),
                                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
                                Row(Modifier.fillMaxWidth().padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp))
                                        .background(Color(0xFFFF9500)), contentAlignment = Alignment.Center) {
                                        Text(member.displayName.take(1).uppercase(), color = Color(0xFF211B29),
                                            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
                                    }
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(member.displayName, color = Color(0xFFF7F3FC), fontWeight = FontWeight.Bold)
                                        Text(if (stale) "Última ubicación desactualizada" else "Ubicación actualizada",
                                            color = Color(0xFFB9B2C1), style = MaterialTheme.typography.bodySmall)
                                        Text(
                                            member.recordedAt?.let { recorded ->
                                                runCatching { "Desde ${formatTime(Instant.parse(recorded).toEpochMilli())}" }
                                                    .getOrDefault("Hora no disponible")
                                            } ?: "Hora no disponible",
                                            color = Color(0xFF93899F), style = MaterialTheme.typography.labelSmall)
                                    }
                                    member.batteryPct?.let { battery ->
                                        Surface(shape = RoundedCornerShape(18.dp), color = Color(0xFF302A38)) {
                                            Text("🔋${battery}%", color = Color(0xFFF7F3FC),
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                                style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF211B29)),
                            shape = RoundedCornerShape(18.dp)) {
                            Column(Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text("Tu familia aparecerá aquí", color = Color(0xFFF7F3FC), fontWeight = FontWeight.Bold)
                                Text("Cuando los integrantes compartan su ubicación, verás aquí su estado, batería y última actualización.",
                                    color = Color(0xFFB9B2C1), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }

                    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF211B29)),
                        shape = RoundedCornerShape(18.dp)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Mi ubicación", color = Color(0xFFF7F3FC), fontWeight = FontWeight.Bold)
                            Text(latest?.let {
                                "Actualizada ${formatTime(it.timestamp)} · precisión ±${it.accuracyMeters.toInt()} m"
                            } ?: "Esperando ubicación GPS",
                                color = Color(0xFFB9B2C1), style = MaterialTheme.typography.bodySmall)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column { Text("Viajes", color = Color(0xFFB9B2C1)); Text(completedTrips.toString(), color = Color(0xFFF7F3FC), fontWeight = FontWeight.Bold) }
                                Column { Text("Distancia", color = Color(0xFFB9B2C1)); Text(formatDistance(totalDistance), color = Color(0xFFF7F3FC), fontWeight = FontWeight.Bold) }
                                Column { Text("Seguimiento", color = Color(0xFFB9B2C1)); Text(if (tracking) "Activo" else "Pausado", color = Color(0xFFF7F3FC), fontWeight = FontWeight.Bold) }
                            }
                        }
                    }
                }
            } else {
                Text("${familyMembers.size} integrantes · desliza hacia arriba para ver detalles",
                    color = Color(0xFFB9B2C1), style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            }
        }

    }
}

private data class CircleSummary(val id: Long, val name: String, val sharingEnabled: Boolean)

private fun isFamilyLocationStale(recordedAt: String?): Boolean {
    if (recordedAt.isNullOrBlank()) return true
    return runCatching {
        Duration.between(Instant.parse(recordedAt), Instant.now()).seconds > 120
    }.getOrDefault(true)
}

@Composable private fun MiniStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) { Text(label, color = Color(0xFF8F8897)); Text(value, color = Color.White, fontWeight = FontWeight.Bold) }
}

@Composable
private fun TripsScreen(trips: List<TripEntity>, totalDistance: Double, onTripClick: (TripEntity) -> Unit) {
    val grouped = trips.filter { it.status == "COMPLETED" }.groupBy { formatDay(it.startTime) }
    LazyColumn(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Historial de viajes", color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("Viajes automáticos · selecciona uno para ver ruta y velocidad por tramos", color = Color(0xFFB9B2C1))
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatCard("Distancia", formatDistance(totalDistance), Modifier.weight(1f))
                StatCard("Viajes", trips.count { it.status == "COMPLETED" }.toString(), Modifier.weight(1f))
            }
        }
        if (trips.isEmpty()) item { Text("Todavía no hay viajes registrados.", color = Color(0xFFB9B2C1)) }
        grouped.forEach { (day, dayTrips) ->
            item { Text(day, color = Color(0xFFFF8A3D), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp)) }
            items(dayTrips, key = { it.id }) { trip -> TripRow(trip, onClick = { onTripClick(trip) }) }
        }
        trips.filter { it.status == "ACTIVE" }.forEach { trip ->
            item { Text("Ahora", color = Color(0xFF9C4DFF), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp)) }
            item(key = "active-${trip.id}") { TripRow(trip, onClick = { onTripClick(trip) }) }
        }
    }
}

@Composable
private fun TripRow(trip: TripEntity, onClick: () -> Unit) {
    val status = if (trip.status == "ACTIVE") "En curso" else "Completado"
    Card(onClick = onClick, colors = CardDefaults.cardColors(containerColor = Color(0xFF17131D)), shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(CircleShape).background(Color(0x221F9CFF)), contentAlignment = Alignment.Center) {
                Icon(if (trip.status == "ACTIVE") Icons.Default.Navigation else Icons.Default.DirectionsCar, null, tint = Color(0xFF9C4DFF))
            }
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("$status · ${formatDate(trip.startTime)}", color = Color.White, fontWeight = FontWeight.SemiBold)
                Text("${formatDistance(trip.distanceMeters)} · ${formatDuration(trip.durationSeconds)}", color = Color(0xFFB9B2C1))
                Text("Promedio ${formatSpeed(trip.averageSpeedMps)} · máx ${formatSpeed(trip.maxSpeedMps)}", color = Color(0xFFB9B2C1))
            }
            Icon(Icons.Default.Place, null, tint = Color(0xFFFF8A3D))
        }
    }
}

@Composable
private fun TripDetailScreen(trip: TripEntity, route: List<LocationSample>, onBack: () -> Unit) {
    val start = trip.startLatitude?.let { lat -> trip.startLongitude?.let { lon -> LatLng(lat, lon) } }
    val end = trip.endLatitude?.let { lat -> trip.endLongitude?.let { lon -> LatLng(lat, lon) } }
    val center = end ?: start ?: route.lastOrNull()?.let { LatLng(it.latitude, it.longitude) } ?: LatLng(9.9281, -84.0907)
    val segments = remember(route) { SpeedAnalyzer.buildSegments(route) }
    val tripMapRoutes = remember(route, segments) {
        if (segments.isNotEmpty()) {
            segments.mapNotNull { segment ->
                val points = route.filter { it.timestamp in segment.startTime..segment.endTime }
                    .map { LatLng(it.latitude, it.longitude) }
                if (points.size < 2) null else {
                    val color = String.format(Locale.US, "#%06X", 0xFFFFFF and speedColor(segment.averageSpeedMps).toArgb())
                    LifeTrackMapRoute(points, color)
                }
            }
        } else if (route.size >= 2) {
            listOf(LifeTrackMapRoute(route.map { LatLng(it.latitude, it.longitude) }, "#9C4DFF"))
        } else emptyList()
    }
    val tripMapMarkers = buildList {
        start?.let { add(LifeTrackMapMarker(it, "Inicio", color = "#65D99A")) }
        end?.let { add(LifeTrackMapMarker(it, "Fin", color = "#FF8A3D")) }
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().background(Color(0xFF12101A)).padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Color.White) }
            Column(Modifier.weight(1f)) {
                Text("Detalle del viaje", color = Color.White, fontWeight = FontWeight.Bold)
                Text(formatDate(trip.startTime), color = Color(0xFFB9B2C1))
            }
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Box(Modifier.fillMaxWidth().height(300.dp)) {
                    LifeTrackMapView(
                        modifier = Modifier.fillMaxSize(),
                        center = center,
                        zoom = 14.0,
                        markers = tripMapMarkers,
                        routes = tripMapRoutes
                    )
                }
            }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xF0161320)), shape = RoundedCornerShape(24.dp)) {
                    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(if (trip.status == "ACTIVE") "🚗 Viaje en curso" else "🚗 Viaje completado", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MiniStat("Distancia", formatDistance(trip.distanceMeters))
                            MiniStat("Duración", formatDuration(trip.durationSeconds))
                            MiniStat("Máxima", formatSpeed(trip.maxSpeedMps))
                        }
                        Text("Promedio ${formatSpeed(trip.averageSpeedMps)} · ${route.size} puntos GPS", color = Color(0xFFB9B2C1))
                    }
                }
            }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF17131D)), shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Velocidad durante el viaje", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                Text("Gráfica basada en los puntos GPS registrados", color = Color(0xFFB9B2C1))
                            }
                            Text("${segments.size} tramos", color = Color(0xFFFF8A3D), fontWeight = FontWeight.Bold)
                        }
                        SpeedChart(route)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            LegendDot("Lento", Color(0xFF5B8DEF))
                            LegendDot("Normal", Color(0xFF9C4DFF))
                            LegendDot("Rápido", Color(0xFFFF8A3D))
                            LegendDot("Muy rápido", Color(0xFFFF4D5E))
                        }
                    }
                }
            }
            item {
                Text("Velocidad por tramos", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp))
                Text("Cada tramo representa aproximadamente 1 km; el último puede ser menor.", color = Color(0xFFB9B2C1), modifier = Modifier.padding(horizontal = 4.dp))
            }
            items(segments, key = { it.index }) { segment ->
                SpeedSegmentCard(segment)
            }
            if (segments.isEmpty()) {
                item { Text("Aún no hay suficientes puntos GPS para calcular tramos de velocidad.", color = Color(0xFFB9B2C1)) }
            }
        }
    }
}

@Composable
private fun SpeedChart(route: List<LocationSample>) {
    val points = route.sortedBy { it.timestamp }.map { it.speedMps.toDouble() * 3.6 }.filter { it.isFinite() }
    val max = (points.maxOrNull() ?: 1.0).coerceAtLeast(10.0)
    Canvas(Modifier.fillMaxWidth().height(150.dp)) {
        if (points.size >= 2) {
            val path = Path()
            points.forEachIndexed { index, speed ->
                val x = size.width * index / (points.size - 1).toFloat()
                val y = size.height - (speed / max).toFloat().coerceIn(0f, 1f) * size.height
                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path = path, color = Color(0xFF9C4DFF), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 6f))
        }
    }
}

@Composable
private fun SpeedSegmentCard(segment: SpeedSegment) {
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF17131D)), shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).clip(CircleShape).background(speedColor(segment.averageSpeedMps)))
            Spacer(Modifier.size(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Tramo ${segment.index} · ${formatDistance(segment.distanceMeters)}", color = Color.White, fontWeight = FontWeight.SemiBold)
                Text("${formatTime(segment.startTime)} → ${formatTime(segment.endTime)}", color = Color(0xFFB9B2C1))
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${formatSpeed(segment.averageSpeedMps)}", color = Color.White, fontWeight = FontWeight.Bold)
                Text("máx ${formatSpeed(segment.maxSpeedMps)}", color = Color(0xFFB9B2C1))
            }
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.size(4.dp))
        Text(label, color = Color(0xFFB9B2C1), style = MaterialTheme.typography.labelSmall)
    }
}

private fun speedColor(mps: Double): Color {
    val kmh = mps * 3.6
    return when {
        kmh < 20 -> Color(0xFF5B8DEF)
        kmh < 50 -> Color(0xFF9C4DFF)
        kmh < 80 -> Color(0xFFFF8A3D)
        else -> Color(0xFFFF4D5E)
    }
}

@Composable private fun ActivityScreen(tracking: Boolean, activity: String, latest: LocationSample?, completedTrips: Int, totalDistance: Double, recentSamples: List<LocationSample>, trips: List<TripEntity>, db: LifeTrackDatabase, onToggle: () -> Unit) {
    val scope = rememberCoroutineScope()
    var period by rememberSaveable { mutableStateOf("7 días") }
    val now = System.currentTimeMillis()
    val periodStart = when (period) {
        "Hoy" -> java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        "7 días" -> now - 7L * 24 * 60 * 60 * 1000
        "30 días" -> now - 30L * 24 * 60 * 60 * 1000
        else -> 0L
    }
    val periodTrips = remember(trips, period) { trips.filter { it.status == "COMPLETED" && it.startTime >= periodStart } }
    val periodEvents = remember(recentSamples, period) { DrivingStats.events(recentSamples.filter { it.timestamp >= periodStart }) }
    val periodStats = remember(periodTrips) { DrivingStats.summarize(periodTrips) }
    val places = remember(recentSamples) { FrequentPlaceAnalyzer.analyze(recentSamples) }
    val savedPlaces by db.frequentPlaceDao().observeAll().collectAsState(initial = emptyList())
    val alertRules by db.alertDao().observeRules().collectAsState(initial = emptyList())
    val alertHistory by db.alertDao().observeHistory().collectAsState(initial = emptyList())
    var placeNames by remember { mutableStateOf(mapOf<Int, String>()) }
    var placeRadii by remember { mutableStateOf(mapOf<Int, Float>()) }
    LazyColumn(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Text("Actividad", color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold); Text("Estado y análisis local del historial", color = Color(0xFFB9B2C1)) }
        item { Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF17131D)), shape = RoundedCornerShape(20.dp)) { Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { Text(if (activity == "En vehículo") "🚗 En vehículo" else "🚶 A pie", color = Color.White, style = MaterialTheme.typography.headlineSmall); Text(latest?.let { "GPS: ±${it.accuracyMeters.toInt()} m · ${formatSpeed(it.speedMps.toDouble())}" } ?: "Esperando GPS", color = Color(0xFFB9B2C1)); Text("$completedTrips viajes · ${formatDistance(totalDistance)}", color = Color.White) } } }
        item { if (latest != null) OutlinedButton(onClick = { scope.launch { val place = db.frequentPlaceDao().findNear(latest.latitude, latest.longitude); val placeId = if (place == null) db.frequentPlaceDao().save(FrequentPlaceEntity(name = "Geocerca ${savedPlaces.size + 1}", latitude = latest.latitude, longitude = latest.longitude, radiusMeters = 150.0, visits = 1, lastVisit = latest.timestamp, userDefined = true)) else place.id; val stored = db.frequentPlaceDao().findNear(latest.latitude, latest.longitude) ?: return@launch; val baseId = 100000L + placeId * 2L; db.alertDao().saveRule(AlertRuleEntity(baseId, "Llegada a ${stored.name}", "ARRIVAL", true, latitude = stored.latitude, longitude = stored.longitude, radiusMeters = stored.radiusMeters)); db.alertDao().saveRule(AlertRuleEntity(baseId + 1L, "Salida de ${stored.name}", "DEPARTURE", true, latitude = stored.latitude, longitude = stored.longitude, radiusMeters = stored.radiusMeters)) } }, modifier = Modifier.fillMaxWidth()) { Text("Crear geocerca en mi ubicación actual") } }
        item { Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF17131D)), shape = RoundedCornerShape(20.dp)) { Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { Text("Estadísticas de conducción", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold); Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf("Hoy", "7 días", "30 días", "Todo").forEach { option -> FilterChip(selected = period == option, onClick = { period = option }, label = { Text(option) }) } }; Text("Resumen del período seleccionado.", color = Color(0xFFB9B2C1)); Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { StatCard("Viajes", periodStats.trips.toString(), Modifier.weight(1f)); StatCard("Distancia", formatDistance(periodStats.distanceMeters), Modifier.weight(1f)); StatCard("Eventos", periodEvents.size.toString(), Modifier.weight(1f)) }; Text("Duración: ${periodStats.durationSeconds / 3600} h · Velocidad media: ${formatSpeed(periodStats.averageSpeedMps)} · Máxima: ${formatSpeed(periodStats.maxSpeedMps)}", color = Color(0xFFB9B2C1)) } } }
        item { Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF17131D)), shape = RoundedCornerShape(20.dp)) { Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Text("Eventos de conducción", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold); if (periodEvents.isEmpty()) Text("No hay eventos detectados en los puntos recientes.", color = Color(0xFFB9B2C1)) else periodEvents.take(5).forEach { e -> Text("${when(e.type){DrivingStats.DrivingEvent.Type.HARSH_ACCELERATION->"Aceleración brusca"; DrivingStats.DrivingEvent.Type.HARSH_BRAKING->"Frenada brusca"; DrivingStats.DrivingEvent.Type.HIGH_SPEED->"Velocidad alta"}} · ${formatTime(e.timestamp)}", color = Color.White) } } } }
        item { Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF17131D)), shape = RoundedCornerShape(20.dp)) { Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Text("Lugares frecuentes", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold); if (places.isEmpty()) Text("Aún no hay suficientes visitas GPS para identificar lugares frecuentes.", color = Color(0xFFB9B2C1)) else places.take(5).forEachIndexed { index, p -> val saved = savedPlaces.minByOrNull { kotlin.math.abs(it.latitude-p.latitude) + kotlin.math.abs(it.longitude-p.longitude) }?.takeIf { kotlin.math.abs(it.latitude-p.latitude) < 0.002 && kotlin.math.abs(it.longitude-p.longitude) < 0.002 }; val value = placeNames[index] ?: saved?.name ?: "Lugar frecuente ${index+1}"; Text("${index + 1}. ${String.format(Locale.US, "%.5f, %.5f", p.latitude, p.longitude)} · ${p.visits} visitas", color = Color.White); OutlinedTextField(value = value, onValueChange = { placeNames = placeNames + (index to it) }, label = { Text("Nombre del lugar") }, singleLine = true); val radius = placeRadii[index] ?: (saved?.radiusMeters?.toFloat() ?: 150f); Text("Radio de detección: ${radius.toInt()} m", color = Color(0xFFB9B2C1)); Slider(value = radius, onValueChange = { placeRadii = placeRadii + (index to it) }, valueRange = 50f..500f, steps = 8); Row(verticalAlignment = Alignment.CenterVertically) { Spacer(Modifier.weight(1f)); Button(onClick = { scope.launch { val existing = db.frequentPlaceDao().findNear(p.latitude,p.longitude); if (existing == null) db.frequentPlaceDao().save(FrequentPlaceEntity(name=value.trim().ifBlank { "Lugar frecuente ${index+1}" }, latitude=p.latitude, longitude=p.longitude, radiusMeters=radius.toDouble(), visits=p.visits, lastVisit=p.lastVisit, userDefined=true)) else { db.frequentPlaceDao().rename(existing.id,value.trim().ifBlank { existing.name },radius.toDouble()) } } }) { Text("Guardar") }; Button(onClick = { scope.launch { val existing = db.frequentPlaceDao().findNear(p.latitude,p.longitude); if (existing != null) { val baseId = 100000L + existing.id * 2L; db.alertDao().saveRule(AlertRuleEntity(baseId,"Llegada a ${existing.name}","ARRIVAL",true,latitude=existing.latitude,longitude=existing.longitude,radiusMeters=existing.radiusMeters)); db.alertDao().saveRule(AlertRuleEntity(baseId+1,"Salida de ${existing.name}","DEPARTURE",true,latitude=existing.latitude,longitude=existing.longitude,radiusMeters=existing.radiusMeters)) } } }) { Text("Alertas llegada/salida") } }; Text("Última visita: ${formatDate(p.lastVisit)}", color = Color(0xFFB9B2C1)) } } } }
        item { Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF17131D)), shape = RoundedCornerShape(20.dp)) { Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Text("Lugares guardados", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold); if (savedPlaces.isEmpty()) Text("Guarda un lugar frecuente para administrar sus geocercas.", color = Color(0xFFB9B2C1)) else savedPlaces.forEach { place -> Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(place.name, color = Color.White, fontWeight = FontWeight.SemiBold); Text("${String.format(Locale.US, "%.5f, %.5f", place.latitude, place.longitude)} · ${place.visits} visitas · radio ${place.radiusMeters.toInt()} m", color = Color(0xFFB9B2C1)) }; TextButton(onClick = { scope.launch { db.frequentPlaceDao().delete(place.id); db.alertDao().deleteRule(100000L + place.id * 2L); db.alertDao().deleteRule(100001L + place.id * 2L) } }) { Text("Eliminar") } } } } } }
        item { Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF17131D)), shape = RoundedCornerShape(20.dp)) { Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Text("Alertas locales", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold); Text("Las alertas se guardan en el dispositivo y generan notificaciones mientras el seguimiento está activo.", color = Color(0xFFB9B2C1)); alertRules.forEach { rule -> Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(rule.name, color = Color.White); Text(if (rule.type == "SPEED") "Umbral: ${rule.speedKmh.toInt()} km/h" else if (rule.type == "LOW_BATTERY") "Umbral: ${rule.batteryPercent}%" else "Geocerca: ${rule.radiusMeters.toInt()} m", color = Color(0xFFB9B2C1)) }; Switch(checked = rule.enabled, onCheckedChange = { enabled -> scope.launch { db.alertDao().setEnabled(rule.id,enabled,System.currentTimeMillis()) } }); if (rule.type == "ARRIVAL" || rule.type == "DEPARTURE") TextButton(onClick = { scope.launch { db.alertDao().deleteRule(rule.id) } }) { Text("Quitar") } }; if (rule.type == "SPEED") { var threshold by remember(rule.id, rule.speedKmh) { mutableStateOf(rule.speedKmh.toFloat()) }; Text("Límite: ${threshold.toInt()} km/h", color = Color(0xFFB9B2C1)); Slider(value = threshold, onValueChange = { threshold = it }, valueRange = 30f..160f, steps = 12, onValueChangeFinished = { scope.launch { db.alertDao().setSpeedThreshold(rule.id,threshold.toDouble(),System.currentTimeMillis()) } }) }; if (rule.type == "LOW_BATTERY") { var threshold by remember(rule.id, rule.batteryPercent) { mutableStateOf(rule.batteryPercent.toFloat()) }; Text("Avisar al llegar a ${threshold.toInt()}%", color = Color(0xFFB9B2C1)); Slider(value = threshold, onValueChange = { threshold = it }, valueRange = 5f..50f, steps = 8, onValueChangeFinished = { scope.launch { db.alertDao().setBatteryThreshold(rule.id,threshold.toInt(),System.currentTimeMillis()) } }) } }; if (alertHistory.isNotEmpty()) { Text("Últimas alertas", color = Color.White, fontWeight = FontWeight.SemiBold); alertHistory.take(3).forEach { Text("${it.message} · ${formatTime(it.createdAt)}", color = Color(0xFFB9B2C1)) } } } } }
        item { Button(onClick = onToggle, modifier = Modifier.fillMaxWidth().height(54.dp), colors = ButtonDefaults.buttonColors(containerColor = if (tracking) Color(0xFFFF8A3D) else Color(0xFF9C4DFF))) { Text(if (tracking) "Detener seguimiento" else "Activar seguimiento") } }
    }
}

@Composable private fun ProfileScreen(tracking: Boolean, latestLocation: LocationSample?, openAccessFirst: Boolean = false, onSessionChanged: () -> Unit) {
    var section by rememberSaveable(openAccessFirst) { mutableStateOf(if (openAccessFirst) "access" else "profile") }
    var authMessage by rememberSaveable { mutableStateOf<String?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val accountRepository = remember { AccountRepository(context, BuildConfig.API_BASE_URL) }
    Column(Modifier.fillMaxSize().background(Color(0xFF0D0B12))) {
        // Before authentication, expose only the access form. Account, circles/SOS
        // and privacy are intentionally unreachable until a valid session exists.
        if (!openAccessFirst) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("profile" to "Cuenta", "access" to "Acceso", "circles" to "Círculos / SOS", "privacy" to "Privacidad").forEach { (key, label) ->
                    androidx.compose.material3.FilterChip(selected = section == key, onClick = { section = key }, label = { Text(label) })
                }
            }
        }
        when (section) {
            "access" -> AccountAccessScreen(
                statusMessage = authMessage,
                repository = accountRepository,
                onGoogleSignIn = { idToken ->
                    authMessage = "Verificando tu cuenta de Google…"
                    try {
                        accountRepository.googleSignIn(idToken)
                        accountRepository.registerCurrentFcmToken()
                        authMessage = "Sesión iniciada con Google correctamente."
                        section = "profile"
                        onSessionChanged()
                    } catch (error: Exception) {
                        authMessage = error.userMessage("No se pudo iniciar sesión con Google")
                        throw error
                    }
                }
            ) { email, password, displayName, isRegister ->
                authMessage = "Conectando con Life Track…"
                scope.launch {
                    try {
                        if (isRegister) accountRepository.register(email, displayName.orEmpty(), password)
                        else accountRepository.login(email, password)
                        accountRepository.registerCurrentFcmToken()
                        authMessage = if (isRegister) "Cuenta creada. Si el correo transaccional está configurado, revisa tu bandeja para verificarla." else "Sesión iniciada correctamente."
                        // Recreate the Activity only after tokens are durably stored so every
                        // screen/collector switches to the newly authenticated account database.
                        section = "profile"
                        onSessionChanged()
                    } catch (error: Exception) {
                        authMessage = if (isRegister && (error as? ApiException)?.statusCode == 409) {
                            "Esta cuenta ya está creada. ¿Deseas recuperarla?"
                        } else {
                            error.userMessage("No se pudo conectar con el servidor")
                        }
                    }
                }
            }
            "circles" -> CircleAndSafetyPanel(accountRepository, latestLocation?.latitude, latestLocation?.longitude)
            "privacy" -> PrivacyAndDataPanel(accountRepository) { notice ->
                authMessage = notice
                section = "access"
                onSessionChanged()
            }
            else -> LazyColumn(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item { Text("Perfil", color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold) }
                item { Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF17131D)), shape = RoundedCornerShape(20.dp)) { Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Text("Mi cuenta", color = Color.White, style = MaterialTheme.typography.titleLarge); Text("Seguimiento: ${if (tracking) "activo" else "detenido"}", color = Color(0xFFB9B2C1)); Text("Life Track · ubicación privada y compartida bajo tu control", color = Color(0xFFB9B2C1)) } } }
                item { Text("Configura tu acceso, círculos familiares y seguridad desde las pestañas superiores.", color = Color(0xFFB9B2C1)) }
                item { GoogleIdentityLinkButton { idToken -> accountRepository.linkGoogleIdentity(idToken) } }
            }
        }
    }
}

@Composable private fun StatCard(title: String, value: String, modifier: Modifier) { Card(modifier = modifier, colors = CardDefaults.cardColors(containerColor = Color(0xFF17131D)), shape = RoundedCornerShape(18.dp)) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { Text(title, color = Color(0xFFB9B2C1)); Text(value, color = Color.White, style = MaterialTheme.typography.titleLarge) } } }

private fun formatTime(timestamp: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault()).format(Date(timestamp))
private fun formatDay(timestamp: Long): String = DateFormat.getDateInstance(DateFormat.LONG, Locale.getDefault()).format(Date(timestamp))
private fun formatDate(timestamp: Long): String = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, Locale.getDefault()).format(Date(timestamp))
private fun formatDistance(meters: Double): String = if (meters < 1000) "${meters.toInt()} m" else String.format(Locale.US, "%.1f km", meters / 1000.0)
private fun formatSpeed(mps: Double): String = String.format(Locale.US, "%.0f km/h", mps * 3.6)
/** Convierte la respuesta de GET /trips/{id}/route en muestras para reutilizar la pantalla de detalle. */
private fun org.json.JSONArray.toLocationSamples(): List<LocationSample> =
    (0 until length()).mapNotNull { index ->
        optJSONObject(index)?.let { p ->
            LocationSample(
                id = p.optLong("sequence", index.toLong()),
                timestamp = p.optLong("recorded_at_ms"),
                latitude = p.optDouble("latitude"),
                longitude = p.optDouble("longitude"),
                accuracyMeters = p.optDouble("accuracy_m", 0.0).toFloat(),
                speedMps = (p.optDouble("speed_kmh", 0.0) / 3.6).toFloat(),
                activity = p.optString("activity", "A pie")
            )
        }
    }

private fun formatDuration(seconds: Long): String = if (seconds < 60) "${seconds}s" else "${seconds / 60} min"
