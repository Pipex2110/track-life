package com.lifetrack.app.maps

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.io.File
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.maplibre.android.MapLibre
import org.maplibre.android.module.http.HttpRequestUtil
import okhttp3.Cache
import okhttp3.OkHttpClient
import org.json.JSONObject
import com.lifetrack.app.BuildConfig
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.annotations.MarkerOptions
import org.maplibre.android.annotations.PolylineOptions
import android.graphics.Color as AndroidColor

/**
 * Compose host for MapLibre. Location samples remain owned by Life Track's Room/backend layers;
 * this view only renders them and never requests or uploads device location.
 */
@Composable
fun LifeTrackMap(
    modifier: Modifier = Modifier,
    latitude: Double,
    longitude: Double,
    hasCurrentLocation: Boolean,
    currentTitle: String,
    currentSnippet: String,
    familyMarkers: List<FamilyMapMarker>,
    route: List<LatLng>,
    routeSegments: List<MapRouteSegment> = emptyList(),
    startMarker: LatLng? = null,
    endMarker: LatLng? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mapView = remember(context) { createMapView(context) }
    val mapState = remember(mapView) { mutableStateOf<MapLibreMap?>(null) }
    val styleReady = remember(mapView) { mutableStateOf(false) }
    val mapRequested = remember(mapView) { mutableStateOf(false) }
    val mapError = remember(mapView) { mutableStateOf<String?>(null) }

    DisposableEffect(mapView, lifecycleOwner) {
        var started = false
        var resumed = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> { mapView.onStart(); started = true }
                Lifecycle.Event.ON_RESUME -> { mapView.onResume(); resumed = true }
                Lifecycle.Event.ON_PAUSE -> { if (resumed) mapView.onPause(); resumed = false }
                Lifecycle.Event.ON_STOP -> { if (started) mapView.onStop(); started = false }
                else -> Unit
            }
        }
        val mapFailureListener = MapView.OnDidFailLoadingMapListener { error -> mapError.value = error }
        mapView.addOnDidFailLoadingMapListener(mapFailureListener)
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.removeOnDidFailLoadingMapListener(mapFailureListener)
            if (resumed) mapView.onPause()
            if (started) mapView.onStop()
            mapState.value = null
            styleReady.value = false
            mapView.onDestroy()
        }
    }

    Box(modifier = modifier) {
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { mapView },
        update = { view ->
            if (mapState.value == null && !mapRequested.value) {
                mapRequested.value = true
                view.getMapAsync { map ->
                    map.uiSettings.isCompassEnabled = true
                    map.uiSettings.isZoomControlsEnabled = false
                    val styleJson = view.context.assets.open("map_style_osm_dark.json")
                        .bufferedReader().use { it.readText() }
                        .replace("\\\"__MAP_TILE_URL__\\\"", JSONObject.quote(BuildConfig.MAP_TILE_URL))
                    map.setStyle(Style.Builder().fromJson(styleJson)) {
                        mapState.value = map
                        styleReady.value = true
                        map.moveCamera(
                            CameraUpdateFactory.newLatLngZoom(
                                LatLng(latitude, longitude),
                                14.5
                            )
                        )
                    }
                }
            }
            val map = mapState.value
            if (styleReady.value && map != null) {
                map.clear()
                if (routeSegments.isNotEmpty()) {
                    routeSegments.filter { it.points.size >= 2 }.forEach { segment ->
                        map.addPolyline(
                            PolylineOptions()
                                .addAll(segment.points)
                                .color(segment.color)
                                .width(7f)
                        )
                    }
                } else if (route.size >= 2) {
                    map.addPolyline(
                        PolylineOptions()
                            .addAll(route)
                            .color(AndroidColor.rgb(156, 77, 255))
                            .width(7f)
                    )
                }
                if (hasCurrentLocation) {
                    map.addMarker(
                        MarkerOptions()
                            .position(LatLng(latitude, longitude))
                            .title(currentTitle)
                            .snippet(currentSnippet)
                    )
                }
                startMarker?.let { point ->
                    map.addMarker(MarkerOptions().position(point).title("Inicio del viaje"))
                }
                endMarker?.let { point ->
                    map.addMarker(MarkerOptions().position(point).title("Fin del viaje"))
                }
                familyMarkers.forEach { member ->
                    map.addMarker(
                        MarkerOptions()
                            .position(LatLng(member.latitude, member.longitude))
                            .title(member.title)
                            .snippet(member.snippet)
                    )
                }
            }
        }
    )
    Column(
        modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        mapError.value?.let {
            Text(
                text = "Mapa no disponible. Comprueba tu conexión.",
                color = Color.White,
                modifier = Modifier.background(Color(0xDD5B1722)).padding(6.dp)
            )
        }
        Text(
            text = "© OpenStreetMap contributors",
            color = Color.White,
            textAlign = TextAlign.End,
            modifier = Modifier
                .background(Color(0xAA17131F))
                .clickable {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://www.openstreetmap.org/copyright"))
                    )
                }
                .padding(horizontal = 7.dp, vertical = 4.dp)
        )
    }
    }

    LaunchedEffect(latitude, longitude, hasCurrentLocation, styleReady.value) {
        val map = mapState.value
        if (hasCurrentLocation && styleReady.value && map != null) {
            map.animateCamera(
                CameraUpdateFactory.newLatLng(LatLng(latitude, longitude))
            )
        }
    }
}

data class FamilyMapMarker(
    val latitude: Double,
    val longitude: Double,
    val title: String,
    val snippet: String
)

private fun createMapView(context: Context): MapView {
    MapLibreBootstrap.initialize(context.applicationContext)
    return MapView(context).apply {
        onCreate(null)
    }
}

/**
 * Configures a stable application User-Agent and HTTP caching before MapLibre starts any request.
 * OSMF requires identifiable app traffic and cache-respecting requests; do not remove this.
 */
private object MapLibreBootstrap {
    @Volatile private var initialized = false

    @Synchronized
    fun initialize(context: Context) {
        if (initialized) return
        MapLibre.getInstance(context)
        val tileCache = Cache(File(context.cacheDir, "maplibre-http"), 64L * 1024L * 1024L)
        val client = OkHttpClient.Builder()
            .cache(tileCache)
            .addInterceptor { chain ->
                val request = chain.request().newBuilder()
                    .header("User-Agent", "LifeTrack/0.32.19-dev (+https://github.com/Pipex2110/track-life)")
                    .build()
                chain.proceed(request)
            }
            .addNetworkInterceptor { chain ->
                val response = chain.proceed(chain.request())
                val isOsmTile = chain.request().url.host == "tile.openstreetmap.org"
                if (isOsmTile &&
                    response.header("Cache-Control") == null &&
                    response.header("Expires") == null
                ) {
                    response.newBuilder()
                        .header("Cache-Control", "public, max-age=604800")
                        .build()
                } else {
                    response
                }
            }
            .build()
        HttpRequestUtil.setOkHttpClient(client)
        initialized = true
    }
}

/** One speed-coloured section of a recorded trip polyline. */
data class MapRouteSegment(val points: List<LatLng>, val color: Int)
