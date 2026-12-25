package com.communauto.tools.ui.map

import android.graphics.RectF
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.communauto.tools.data.model.VehicleWithDistance
import com.communauto.tools.ui.theme.ElectricBlue
import com.communauto.tools.ui.theme.GasGreen
import com.communauto.tools.ui.theme.UserBlue
import com.communauto.tools.ui.theme.VehicleGray
import com.communauto.tools.util.GeoPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression.color
import org.maplibre.android.style.expressions.Expression.get
import org.maplibre.android.style.expressions.Expression.literal
import org.maplibre.android.style.expressions.Expression.switchCase
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleOpacity
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeOpacity
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.fillColor
import org.maplibre.android.style.layers.PropertyFactory.fillOpacity
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineDasharray
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.sources.GeoJsonSource

// OpenStreetMap data from OpenFreeMap: no account or API key needed.
private const val LIGHT_STYLE = "https://tiles.openfreemap.org/styles/liberty"
private const val DARK_STYLE = "https://tiles.openfreemap.org/styles/dark"

private const val ZONES = "zones"
private const val RADIUS = "radius"
private const val VEHICLES = "vehicles"
private const val USER = "user"
private const val DEFAULT_ZOOM = 14.0

/**
 * @param recenter change this value to bring the camera back to [center].
 */
@Composable
fun VehicleMap(
    center: GeoPoint,
    radiusMeters: Float,
    vehicles: List<VehicleWithDistance>,
    zonesGeoJson: String?,
    recenter: Any,
    onVehicleClick: (VehicleWithDistance) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val styleUrl = if (isSystemInDarkTheme()) DARK_STYLE else LIGHT_STYLE
    val touchSlop = with(LocalDensity.current) { 14.dp.toPx() }

    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    val currentVehicles by rememberUpdatedState(vehicles)
    val currentOnClick by rememberUpdatedState(onVehicleClick)

    val mapView = remember {
        MapLibre.getInstance(context)
        MapView(context).apply {
            onCreate(null)
            getMapAsync { ready ->
                ready.cameraPosition = CameraPosition.Builder()
                    .target(center.toLatLng()).zoom(DEFAULT_ZOOM).build()
                ready.uiSettings.isRotateGesturesEnabled = false
                ready.uiSettings.isTiltGesturesEnabled = false
                ready.addOnMapClickListener { tap ->
                    val p = ready.projection.toScreenLocation(tap)
                    val area = RectF(
                        p.x - touchSlop, p.y - touchSlop, p.x + touchSlop, p.y + touchSlop,
                    )
                    val hits = ready.queryRenderedFeatures(area, VEHICLES)
                        .mapNotNull { it.getNumberProperty(PROP_CAR_ID)?.toInt() }
                    currentVehicles.filter { it.vehicle.carId in hits }
                        .minByOrNull {
                            tap.distanceTo(LatLng(it.vehicle.latitude, it.vehicle.longitude))
                        }
                        ?.let(currentOnClick) != null
                }
                map = ready
            }
        }
    }
    MapLifecycle(mapView)

    LaunchedEffect(map, styleUrl) {
        style = null
        map?.setStyle(styleUrl) { loaded ->
            loaded.addLayers()
            style = loaded
        }
    }
    LaunchedEffect(style, vehicles, radiusMeters) {
        val json = withContext(Dispatchers.Default) { vehiclesGeoJson(vehicles, radiusMeters) }
        style?.update(VEHICLES, json)
    }
    LaunchedEffect(style, center, radiusMeters) {
        style?.update(RADIUS, circleGeoJson(center, radiusMeters))
        style?.update(USER, pointGeoJson(center))
    }
    LaunchedEffect(style, zonesGeoJson) {
        style?.update(ZONES, zonesGeoJson ?: EMPTY)
    }
    LaunchedEffect(map, recenter) {
        map?.animateCamera(CameraUpdateFactory.newLatLngZoom(center.toLatLng(), DEFAULT_ZOOM))
    }

    AndroidView(factory = { mapView }, modifier = modifier)
}

private const val EMPTY = """{"type":"FeatureCollection","features":[]}"""

private fun GeoPoint.toLatLng() = LatLng(latitude, longitude)

private fun Style.update(source: String, geoJson: String) {
    // The style may have been replaced (dark mode) while the data was being prepared.
    if (isFullyLoaded) getSourceAs<GeoJsonSource>(source)?.setGeoJson(geoJson)
}

/** Bottom to top: zones, search radius, vehicles, user. */
private fun Style.addLayers() {
    listOf(ZONES, RADIUS, VEHICLES, USER).forEach { addSource(GeoJsonSource(it, EMPTY)) }

    addLayer(
        FillLayer("zones-fill", ZONES).withProperties(
            fillColor(UserBlue.toArgb()), fillOpacity(0.08f),
        )
    )
    addLayer(
        LineLayer("zones-line", ZONES).withProperties(
            lineColor(UserBlue.toArgb()), lineWidth(1.5f), lineDasharray(arrayOf(3f, 2f)),
        )
    )
    addLayer(
        FillLayer("radius-fill", RADIUS).withProperties(
            fillColor(UserBlue.toArgb()), fillOpacity(0.12f),
        )
    )
    addLayer(
        LineLayer("radius-line", RADIUS).withProperties(
            lineColor(UserBlue.toArgb()), lineWidth(2f),
        )
    )
    addLayer(
        CircleLayer(VEHICLES, VEHICLES).withProperties(
            circleRadius(switchCase(get(PROP_IN_RADIUS), literal(8f), literal(6f))),
            circleColor(
                switchCase(
                    get(PROP_IN_RADIUS), switchCase(
                        get(PROP_ELECTRIC), color(ElectricBlue.toArgb()), color(GasGreen.toArgb()),
                    ),
                    color(VehicleGray.toArgb()),
                )
            ),
            circleOpacity(switchCase(get(PROP_IN_RADIUS), literal(1f), literal(0.7f))),
            circleStrokeColor(Color.White.toArgb()),
            circleStrokeWidth(2f),
            circleStrokeOpacity(switchCase(get(PROP_IN_RADIUS), literal(1f), literal(0.7f))),
        )
    )
    addLayer(
        CircleLayer(USER, USER).withProperties(
            circleRadius(7f),
            circleColor(UserBlue.toArgb()),
            circleStrokeColor(Color.White.toArgb()),
            circleStrokeWidth(3f),
        )
    )
}

@Composable
private fun MapLifecycle(mapView: MapView) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        // Replays the events up to the current state.
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onPause()
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStop()
            mapView.onDestroy()
        }
    }
}
