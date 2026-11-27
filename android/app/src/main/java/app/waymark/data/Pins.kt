package app.waymark.data

import app.waymark.geo.LatLon
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** What kind of place a saved pin marks. The colour is how it shows on the map. */
enum class PinCategory(val id: String, val label: String, val colorHex: String, private val keywords: List<String>) {
    PLACE("place", "Place", "#D32F2F", emptyList()),
    PARKING("parking", "Parking", "#1565C0", listOf("parking", "car park", "carpark", "trailhead")),
    VIEWPOINT("viewpoint", "Viewpoint", "#6A1B9A", listOf("viewpoint", "summit", "peak", "scenic", "overlook", "view")),
    WATER("water", "Water", "#00838F", listOf("water", "spring", "well", "trough", "drinking", "fountain")),
    GATE("gate", "Gate", "#EF6C00", listOf("gate", "stile", "kissing", "barrier", "cattle grid")),
    HAZARD("hazard", "Hazard", "#F9A825", listOf("hazard", "danger", "warning", "caution", "avoid")),
    CAMP("camp", "Camp", "#2E7D32", listOf("camp", "tent", "bivvy", "bivouac")),
    BUILDING("building", "Building", "#5D4037", listOf("building", "house", "hut", "lodge", "barn", "farm", "bothy", "residence"));

    companion object {
        fun byId(id: String?): PinCategory = entries.firstOrNull { it.id == id } ?: PLACE

        private fun guess(text: String?): PinCategory? {
            val t = text?.lowercase(Locale.UK)?.trim().orEmpty()
            if (t.isEmpty()) return null
            entries.firstOrNull { it.id == t }?.let { return it }
            return entries.firstOrNull { c -> c.keywords.any { it in t } }
        }

        /**
         * Other apps describe waypoints with free text ("Parking Area", "Summit", "Flag, Blue"). Use the symbol if it says
         * something we recognise, else the waypoint's name, else a plain place.
         */
        fun fromGpx(sym: String?, name: String?): PinCategory = guess(sym) ?: guess(name) ?: PLACE
    }
}

object Pins {
    /** "Waypoint 14:32": the name given to a pin dropped with one tap while walking. */
    fun autoName(timeMs: Long, zone: TimeZone = TimeZone.getDefault()): String =
        "Waypoint " + SimpleDateFormat("HH:mm", Locale.UK).apply { timeZone = zone }.format(timeMs)

    /** True if [existing] already holds a pin of the same name within [radiusM] of [pos]: re-importing a file must not double up. */
    fun isDuplicate(existing: List<PinEntity>, name: String, pos: LatLon, radiusM: Double = 5.0): Boolean =
        existing.any { it.name.equals(name, ignoreCase = true) && LatLon(it.lat, it.lon).distanceTo(pos) <= radiusM }
}
