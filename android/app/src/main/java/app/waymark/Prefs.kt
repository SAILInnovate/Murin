package app.waymark

import android.content.Context
import android.content.SharedPreferences
import app.waymark.map.StyleVariant

/** Small settings store. SharedPreferences is plenty for a handful of values. */
class Prefs(context: Context) {
    private val sp: SharedPreferences = context.getSharedPreferences("waymark", Context.MODE_PRIVATE)

    var activePack: String?
        get() = sp.getString("activePack", null)
        set(v) = sp.edit().putString("activePack", v).apply()

    var styleVariant: StyleVariant
        get() = StyleVariant.entries.firstOrNull { it.name == sp.getString("style", null) } ?: StyleVariant.OUTDOOR
        set(v) = sp.edit().putString("style", v.name).apply()

    /** Digits per axis in grid references shown to the user: 3 = 100 m, 4 = 10 m, 5 = 1 m. */
    var gridDigits: Int
        get() = sp.getInt("gridDigits", 4)
        set(v) = sp.edit().putInt("gridDigits", v.coerceIn(0, 5)).apply()

    var imperial: Boolean
        get() = sp.getBoolean("imperial", false)
        set(v) = sp.edit().putBoolean("imperial", v).apply()

    var keepScreenOn: Boolean
        get() = sp.getBoolean("keepScreenOn", false)
        set(v) = sp.edit().putBoolean("keepScreenOn", v).apply()

    var showPaths: Boolean
        get() = sp.getBoolean("showPaths", true)
        set(v) = sp.edit().putBoolean("showPaths", v).apply()

    var snapToPaths: Boolean
        get() = sp.getBoolean("snapToPaths", true)
        set(v) = sp.edit().putBoolean("snapToPaths", v).apply()

    fun saveCamera(lat: Double, lon: Double, zoom: Double, bearing: Double) {
        sp.edit().putFloat("camLat", lat.toFloat()).putFloat("camLon", lon.toFloat())
            .putFloat("camZoom", zoom.toFloat()).putFloat("camBearing", bearing.toFloat()).apply()
    }

    /** lat, lon, zoom, bearing – or null if the user has never moved the map. */
    fun savedCamera(): DoubleArray? {
        if (!sp.contains("camLat")) return null
        return doubleArrayOf(sp.getFloat("camLat", 0f).toDouble(), sp.getFloat("camLon", 0f).toDouble(),
            sp.getFloat("camZoom", 8f).toDouble(), sp.getFloat("camBearing", 0f).toDouble())
    }
}
