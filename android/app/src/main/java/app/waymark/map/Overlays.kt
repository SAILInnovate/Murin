package app.waymark.map

import android.graphics.Color
import app.waymark.data.PinCategory
import app.waymark.data.PinEntity
import app.waymark.geo.LatLon
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.circleOpacity
import org.maplibre.android.style.layers.PropertyFactory.textAnchor
import org.maplibre.android.style.layers.PropertyFactory.textColor
import org.maplibre.android.style.layers.PropertyFactory.textField
import org.maplibre.android.style.layers.PropertyFactory.textFont
import org.maplibre.android.style.layers.PropertyFactory.textHaloColor
import org.maplibre.android.style.layers.PropertyFactory.textHaloWidth
import org.maplibre.android.style.layers.PropertyFactory.textOffset
import org.maplibre.android.style.layers.PropertyFactory.textOptional
import org.maplibre.android.style.layers.PropertyFactory.textSize
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineOpacity
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/**
 * The app's own drawing on top of the basemap: planned route, live recording, a saved track being
 * viewed, route anchors and the dropped pin. They are GeoJSON sources so updating them is cheap.
 * A new instance is made each time the style is (re)loaded, because a style change discards them.
 */
class Overlays(private val style: Style) {
    private val route = GeoJsonSource(ROUTE)
    private val track = GeoJsonSource(TRACK)
    private val viewing = GeoJsonSource(VIEW)
    private val anchors = GeoJsonSource(ANCHORS)
    private val pin = GeoJsonSource(PIN)
    private val progress = GeoJsonSource(PROGRESS)
    private val savedPins = GeoJsonSource(SAVED_PINS)
    private val selectedPin = GeoJsonSource(SELECTED_PIN)

    init {
        listOf(route, track, viewing, anchors, pin, progress, savedPins, selectedPin).forEach { style.addSource(it) }
        line(ROUTE_CASING, ROUTE, "#faf8f2", 9f, 0.92f)
        line(ROUTE_LINE, ROUTE, "#6b2d8b", 5f, 1f)
        line(VIEW_CASING, VIEW, "#faf8f2", 8f, 0.92f)
        line(VIEW_LINE, VIEW, "#1f5c99", 4.5f, 1f)
        line(TRACK_CASING, TRACK, "#faf8f2", 8f, 0.92f)
        line(TRACK_LINE, TRACK, "#c84b24", 4.5f, 1f)
        line(PROGRESS_LINE, PROGRESS, "#1e8e5a", 6f, 1f)
        // saved pins: a brass-gold ring marks the selected one, a coloured dot per category, and the name once zoomed in
        style.addLayer(
            CircleLayer(SELECTED_RING, SELECTED_PIN).withProperties(
                circleRadius(15f), circleColor(Color.TRANSPARENT), circleOpacity(1f),
                circleStrokeColor(Color.parseColor("#DFA85A")), circleStrokeWidth(3.5f),
            ),
        )
        style.addLayer(
            CircleLayer(SAVED_PINS_LAYER, SAVED_PINS).withProperties(
                circleRadius(8.5f), circleColor(Expression.toColor(Expression.get("c"))),
                circleStrokeColor(Color.parseColor("#FAF8F2")), circleStrokeWidth(2.5f),
            ),
        )
        style.addLayer(
            SymbolLayer(SAVED_PINS_LABELS, SAVED_PINS).withProperties(
                textField(Expression.get("n")), textFont(arrayOf("SourceSansPro-SemiBold")), textSize(12.5f),
                textColor(Color.parseColor("#1A201D")), textHaloColor(Color.parseColor("#FAF8F2")), textHaloWidth(1.8f),
                textAnchor(Property.TEXT_ANCHOR_TOP), textOffset(arrayOf(0f, 1f)), textOptional(true),
            ).also { it.minZoom = 11f },
        )
        style.addLayer(
            CircleLayer(ANCHORS_LAYER, ANCHORS).withProperties(
                circleRadius(7f), circleColor(Expression.toColor(Expression.get("c"))),
                circleStrokeColor(Color.parseColor("#1A201D")), circleStrokeWidth(2f),
            ),
        )
        style.addLayer(
            CircleLayer(PIN_LAYER, PIN).withProperties(
                circleRadius(9f), circleColor(Color.parseColor("#C0382B")),
                circleStrokeColor(Color.parseColor("#FAF8F2")), circleStrokeWidth(3f),
            ),
        )
    }

    private fun line(id: String, src: String, color: String, width: Float, opacity: Float) {
        style.addLayer(
            LineLayer(id, src).withProperties(
                lineColor(Color.parseColor(color)), lineWidth(width), lineOpacity(opacity),
                lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
            ),
        )
    }

    private fun lineFeature(points: List<LatLon>): FeatureCollection =
        if (points.size < 2) FeatureCollection.fromFeatures(emptyList<Feature>())
        else FeatureCollection.fromFeature(Feature.fromGeometry(LineString.fromLngLats(points.map { Point.fromLngLat(it.lon, it.lat) })))

    fun setRoute(points: List<LatLon>) = route.setGeoJson(lineFeature(points))
    fun setTrack(points: List<LatLon>) = track.setGeoJson(lineFeature(points))
    fun setViewing(points: List<LatLon>) = viewing.setGeoJson(lineFeature(points))
    fun setProgress(points: List<LatLon>) = progress.setGeoJson(lineFeature(points))

    fun setAnchors(points: List<LatLon>) {
        val feats = points.mapIndexed { i, p ->
            Feature.fromGeometry(Point.fromLngLat(p.lon, p.lat)).also {
                it.addStringProperty("c", when (i) { 0 -> "#2e7d32"; points.lastIndex -> "#c62828"; else -> "#ffffff" })
            }
        }
        anchors.setGeoJson(FeatureCollection.fromFeatures(feats))
    }

    fun setSavedPins(pins: List<PinEntity>) {
        val feats = pins.map { p ->
            Feature.fromGeometry(Point.fromLngLat(p.lon, p.lat)).also {
                it.addNumberProperty("id", p.id); it.addStringProperty("n", p.name); it.addStringProperty("c", PinCategory.byId(p.category).colorHex)
            }
        }
        savedPins.setGeoJson(FeatureCollection.fromFeatures(feats))
    }

    fun setSelectedPin(p: LatLon?) {
        selectedPin.setGeoJson(
            if (p == null) FeatureCollection.fromFeatures(emptyList<Feature>())
            else FeatureCollection.fromFeature(Feature.fromGeometry(Point.fromLngLat(p.lon, p.lat))),
        )
    }

    fun setPin(p: LatLon?) {
        pin.setGeoJson(
            if (p == null) FeatureCollection.fromFeatures(emptyList<Feature>())
            else FeatureCollection.fromFeature(Feature.fromGeometry(Point.fromLngLat(p.lon, p.lat))),
        )
    }

    companion object {
        const val ROUTE = "wm-route"; const val TRACK = "wm-track"; const val VIEW = "wm-view"
        const val ANCHORS = "wm-anchors"; const val PIN = "wm-pin"; const val PROGRESS = "wm-progress"
        const val SAVED_PINS = "wm-saved-pins"; const val SELECTED_PIN = "wm-selected-pin"
        /** The layer to query when the user taps near a saved pin. */
        const val SAVED_PINS_LAYER = "wm-saved-pins-dots"
        private const val SAVED_PINS_LABELS = "wm-saved-pins-labels"; private const val SELECTED_RING = "wm-selected-ring"
        private const val ROUTE_CASING = "wm-route-casing"; private const val ROUTE_LINE = "wm-route-line"
        private const val VIEW_CASING = "wm-view-casing"; private const val VIEW_LINE = "wm-view-line"
        private const val TRACK_CASING = "wm-track-casing"; private const val TRACK_LINE = "wm-track-line"
        private const val PROGRESS_LINE = "wm-progress-line"
        private const val ANCHORS_LAYER = "wm-anchors-layer"; private const val PIN_LAYER = "wm-pin-layer"
    }
}
