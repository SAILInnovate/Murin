package app.waymark.map

import android.annotation.SuppressLint
import android.graphics.PointF
import android.view.Gravity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.waymark.geo.LatLon
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.engine.LocationEngineRequest
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.location.modes.RenderMode
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.geojson.Feature

/** What the user is doing with the location puck / camera. */
enum class FollowMode { OFF, FOLLOW, COMPASS }

/** Handle the UI uses to drive the map. Valid once [ready] is true. */
class MapHandle {
    internal var map: MapLibreMap? = null
    internal var style: Style? = null
    var overlays: Overlays? = null
        internal set
    val ready get() = map != null && style != null

    fun flyTo(p: LatLon, zoom: Double? = null, bearing: Double? = null) {
        val m = map ?: return
        val cur = m.cameraPosition
        val b = CameraPosition.Builder().target(LatLng(p.lat, p.lon)).zoom(zoom ?: cur.zoom)
        bearing?.let { b.bearing(it) }
        m.animateCamera(CameraUpdateFactory.newCameraPosition(b.build()), 900)
    }

    fun fit(points: List<LatLon>, paddingPx: IntArray = intArrayOf(80, 260, 80, 420)) {
        val m = map ?: return
        if (points.isEmpty()) return
        if (points.size == 1) return flyTo(points[0], 15.0)
        val b = LatLngBounds.Builder().also { bb -> points.forEach { bb.include(LatLng(it.lat, it.lon)) } }.build()
        m.animateCamera(CameraUpdateFactory.newLatLngBounds(b, paddingPx[0], paddingPx[1], paddingPx[2], paddingPx[3]), 900)
    }

    fun resetNorth() {
        val m = map ?: return
        m.animateCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder(m.cameraPosition).bearing(0.0).tilt(0.0).build()), 400)
    }

    fun zoomBy(delta: Double) {
        map?.animateCamera(CameraUpdateFactory.zoomBy(delta), 250)
    }

    fun metersPerDp(lat: Double): Double = map?.projection?.getMetersPerPixelAtLatitude(lat) ?: 0.0

    fun center(): LatLon? = map?.cameraPosition?.target?.let { LatLon(it.latitude, it.longitude) }

    /** Rendered features of the given layers under a screen point (used to identify paths when tapped). */
    fun featuresAt(point: PointF, vararg layerIds: String): List<Feature> =
        map?.queryRenderedFeatures(point, *layerIds) ?: emptyList()

    fun screenOf(p: LatLon): PointF? = map?.projection?.toScreenLocation(LatLng(p.lat, p.lon))

    @SuppressLint("MissingPermission")
    fun lastLocation(): LatLon? = runCatching {
        val lc = map?.locationComponent
        if (lc != null && lc.isLocationComponentActivated) lc.lastKnownLocation?.let { LatLon(it.latitude, it.longitude) } else null
    }.getOrNull()

    internal var locationActive = false

    @SuppressLint("MissingPermission")
    fun setFollow(mode: FollowMode) {
        val lc = map?.locationComponent ?: return
        if (!locationActive) return
        lc.cameraMode = when (mode) { FollowMode.OFF -> CameraMode.NONE; FollowMode.FOLLOW -> CameraMode.TRACKING; FollowMode.COMPASS -> CameraMode.TRACKING_COMPASS }
        lc.renderMode = if (mode == FollowMode.COMPASS) RenderMode.COMPASS else RenderMode.COMPASS
    }
}

/**
 * The MapLibre MapView inside Compose, with its lifecycle wired up. [styleJson] changes re-style the map.
 */
@Composable
fun MapHost(
    modifier: Modifier,
    handle: MapHandle,
    styleJson: String,
    initialCamera: CameraPosition,
    locationGranted: Boolean,
    onStyleReady: (Overlays) -> Unit,
    onCameraMove: (CameraPosition) -> Unit,
    onCameraIdle: (CameraPosition) -> Unit,
    onTap: (LatLon, PointF) -> Boolean,
    onLongPress: (LatLon) -> Boolean,
    onUserPannedAway: () -> Unit,
) {
    val context = LocalContext.current
    val currentStyle by rememberUpdatedState(styleJson)
    val currentGranted by rememberUpdatedState(locationGranted)
    val onReady by rememberUpdatedState(onStyleReady)
    val move by rememberUpdatedState(onCameraMove)
    val idle by rememberUpdatedState(onCameraIdle)
    val tap by rememberUpdatedState(onTap)
    val longPress by rememberUpdatedState(onLongPress)
    val panned by rememberUpdatedState(onUserPannedAway)

    val mapView = remember {
        MapView(context, MapLibreMapOptions.createFromAttributes(context).camera(initialCamera).textureMode(false))
    }

    fun applyStyle(map: MapLibreMap) {
        handle.style = null
        map.setStyle(Style.Builder().fromJson(currentStyle)) { style ->
            handle.style = style
            handle.overlays = Overlays(style)
            handle.locationActive = false
            if (currentGranted) activateLocation(context, map, style, handle)
            onReady(handle.overlays!!)
        }
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, mapView) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_CREATE -> mapView.onCreate(null)
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> {}
            }
        }
        lifecycle.addObserver(obs)
        onDispose {
            lifecycle.removeObserver(obs)
            mapView.onPause(); mapView.onStop(); mapView.onDestroy()
            handle.map = null; handle.style = null; handle.overlays = null
        }
    }

    AndroidView(modifier = modifier, factory = {
        mapView.also { mv ->
            mv.getMapAsync { map ->
                handle.map = map
                map.uiSettings.apply {
                    isCompassEnabled = false
                    isLogoEnabled = false
                    isAttributionEnabled = true
                    attributionGravity = Gravity.BOTTOM or Gravity.END
                    isRotateGesturesEnabled = true
                    isTiltGesturesEnabled = true
                    isDoubleTapGesturesEnabled = true
                }
                map.setMinZoomPreference(4.0)
                map.setMaxZoomPreference(19.5)
                map.addOnCameraMoveListener { move(map.cameraPosition) }
                map.addOnCameraIdleListener { idle(map.cameraPosition) }
                map.addOnCameraMoveStartedListener { reason ->
                    if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) panned()
                }
                map.addOnMapClickListener { ll -> tap(LatLon(ll.latitude, ll.longitude), map.projection.toScreenLocation(ll)) }
                map.addOnMapLongClickListener { ll -> longPress(LatLon(ll.latitude, ll.longitude)) }
                applyStyle(map)
            }
        }
    })

    // re-style when the pack, variant or path visibility changes
    LaunchedEffect(styleJson) {
        val map = handle.map ?: return@LaunchedEffect
        if (handle.style != null) applyStyle(map)
    }
    // activate the location puck once permission arrives
    LaunchedEffect(locationGranted) {
        val map = handle.map ?: return@LaunchedEffect
        val style = handle.style ?: return@LaunchedEffect
        if (locationGranted && !handle.locationActive) activateLocation(context, map, style, handle)
    }
}

@SuppressLint("MissingPermission")
private fun activateLocation(context: android.content.Context, map: MapLibreMap, style: Style, handle: MapHandle) {
    runCatching {
        val lc = map.locationComponent
        lc.activateLocationComponent(
            LocationComponentActivationOptions.builder(context, style)
                .useDefaultLocationEngine(true)
                .locationEngineRequest(
                    LocationEngineRequest.Builder(1000).setFastestInterval(500).setPriority(LocationEngineRequest.PRIORITY_HIGH_ACCURACY).build(),
                ).build(),
        )
        lc.isLocationComponentEnabled = true
        lc.cameraMode = CameraMode.NONE
        lc.renderMode = RenderMode.COMPASS
        handle.locationActive = true
    }
}
