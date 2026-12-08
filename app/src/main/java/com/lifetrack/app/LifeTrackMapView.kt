package com.lifetrack.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.gson.JsonObject
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

internal data class LifeTrackMapMarker(
    val position: LatLng,
    val title: String,
    val subtitle: String = "",
    val color: String = "#9C4DFF"
)

internal data class LifeTrackMapRoute(
    val points: List<LatLng>,
    val color: String
)

/**
 * MapLibre Native host for Compose.
 *
 * The MapView lifecycle is forwarded from the current Compose lifecycle owner.
 * Location collection remains outside this composable; map rendering never polls GPS.
 */
@Composable
internal fun LifeTrackMapView(
    modifier: Modifier = Modifier,
    center: LatLng,
    zoom: Double,
    markers: List<LifeTrackMapMarker>,
    routes: List<LifeTrackMapRoute>
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val mapView = remember(context) {
        MapLibre.getInstance(context.applicationContext)
        MapView(context).apply {
            onCreate(null)
            // Limit animation/rendering refresh rate; this does not affect GPS sampling.
            setMaximumFps(30)
        }
    }

    var mapLibreMap by remember(mapView) { mutableStateOf<MapLibreMap?>(null) }
    var styleLoaded by remember(mapView) { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onDestroy()
        }
    }

    AndroidView(
        factory = {
            mapView.apply {
                getMapAsync { readyMap ->
                    mapLibreMap = readyMap
                    readyMap.setStyle(Style.Builder().fromUri(STYLE_URL)) { style ->
                        style.addSource(GeoJsonSource(ROUTE_SOURCE_ID, FeatureCollection.fromFeatures(arrayOf<Feature>())))
                        style.addSource(GeoJsonSource(MARKER_SOURCE_ID, FeatureCollection.fromFeatures(arrayOf<Feature>())))
                        style.addLayer(
                            LineLayer(ROUTE_LAYER_ID, ROUTE_SOURCE_ID).withProperties(
                                PropertyFactory.lineColor(Expression.get("color")),
                                PropertyFactory.lineWidth(5f),
                                PropertyFactory.lineCap("round"),
                                PropertyFactory.lineJoin("round")
                            )
                        )
                        style.addLayer(
                            CircleLayer(MARKER_CIRCLE_LAYER_ID, MARKER_SOURCE_ID).withProperties(
                                PropertyFactory.circleColor(Expression.get("color")),
                                PropertyFactory.circleRadius(7f),
                                PropertyFactory.circleStrokeColor("#FFFFFF"),
                                PropertyFactory.circleStrokeWidth(2f)
                            )
                        )
                        style.addLayer(
                            SymbolLayer(MARKER_LABEL_LAYER_ID, MARKER_SOURCE_ID).withProperties(
                                PropertyFactory.textField("{title}\n{subtitle}"),
                                PropertyFactory.textSize(11f),
                                PropertyFactory.textColor("#FFFFFF"),
                                PropertyFactory.textHaloColor("#17131F"),
                                PropertyFactory.textHaloWidth(1.5f),
                                PropertyFactory.textOffset(arrayOf(0f, 1.3f))
                            )
                        )
                        styleLoaded = true
                    }
                }
            }
        },
        modifier = modifier
    )

    LaunchedEffect(mapLibreMap, styleLoaded, center, zoom) {
        val map = mapLibreMap ?: return@LaunchedEffect
        if (!styleLoaded) return@LaunchedEffect
        map.cameraPosition = CameraPosition.Builder().target(center).zoom(zoom).build()
    }

    LaunchedEffect(mapLibreMap, styleLoaded, markers) {
        if (!styleLoaded) return@LaunchedEffect
        mapLibreMap?.style?.getSourceAs<GeoJsonSource>(MARKER_SOURCE_ID)
            ?.setGeoJson(markerCollection(markers))
    }

    LaunchedEffect(mapLibreMap, styleLoaded, routes) {
        if (!styleLoaded) return@LaunchedEffect
        mapLibreMap?.style?.getSourceAs<GeoJsonSource>(ROUTE_SOURCE_ID)
            ?.setGeoJson(routeCollection(routes))
    }
}

private fun markerCollection(markers: List<LifeTrackMapMarker>): FeatureCollection {
    val features = markers.map { marker ->
        val properties = JsonObject().apply {
            addProperty("title", marker.title)
            addProperty("subtitle", marker.subtitle)
            addProperty("color", marker.color)
        }
        Feature.fromGeometry(Point.fromLngLat(marker.position.longitude, marker.position.latitude), properties)
    }
    return FeatureCollection.fromFeatures(features.toTypedArray())
}

private fun routeCollection(routes: List<LifeTrackMapRoute>): FeatureCollection {
    val features = routes.mapNotNull { route ->
        if (route.points.size < 2) return@mapNotNull null
        val properties = JsonObject().apply { addProperty("color", route.color) }
        val coordinates = route.points.map { Point.fromLngLat(it.longitude, it.latitude) }
        Feature.fromGeometry(LineString.fromLngLats(coordinates), properties)
    }
    return FeatureCollection.fromFeatures(features.toTypedArray())
}

private const val STYLE_URL = "https://tiles.openfreemap.org/styles/dark"
private const val ROUTE_SOURCE_ID = "lifetrack-route-source"
private const val ROUTE_LAYER_ID = "lifetrack-route-layer"
private const val MARKER_SOURCE_ID = "lifetrack-marker-source"
private const val MARKER_CIRCLE_LAYER_ID = "lifetrack-marker-circles"
private const val MARKER_LABEL_LAYER_ID = "lifetrack-marker-labels"
