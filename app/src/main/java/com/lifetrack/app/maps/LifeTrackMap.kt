package com.lifetrack.app.maps

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.maplibre.android.MapLibre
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
    route: List<LatLng>
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mapView = remember(context) { createMapView(context) }
    val mapState = remember(mapView) { mutableStateOf<MapLibreMap?>(null) }
    val styleReady = remember(mapView) { mutableStateOf(false) }

    DisposableEffect(mapView, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            mapView.onStart()
        }
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            mapView.onResume()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapState.value = null
            styleReady.value = false
            mapView.onDestroy()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { mapView },
        update = { view ->
            if (mapState.value == null) {
                view.getMapAsync { map ->
                    map.uiSettings.isCompassEnabled = true
                    map.uiSettings.isZoomControlsEnabled = false
                    map.setStyle(Style.Builder().fromUri("asset://map_style_osm_dark.json")) {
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
                if (route.size >= 2) {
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
    MapLibre.getInstance(context.applicationContext)
    return MapView(context).apply {
        onCreate(null)
    }
}
