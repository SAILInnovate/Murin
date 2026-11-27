package app.waymark.map

import android.content.Context
import app.waymark.pack.PackInfo
import org.json.JSONArray
import org.json.JSONObject

enum class StyleVariant(val asset: String, val label: String, val dark: Boolean = false) {
    OUTDOOR("outdoor", "Outdoor"),
    ROAD("road", "Road"),
    LIGHT("light", "Light"),
    NIGHT("night", "Night", dark = true),
}

/**
 * Builds the MapLibre style JSON for the active pack. The bundled style files (made by
 * tools/pipeline/build_style.py from OS's published Zoomstack styles) carry @ZOOMSTACK@ and @PATHS@
 * placeholders, which are replaced with the pack's real file locations here.
 */
object MapStyle {
    private val cache = HashMap<StyleVariant, String>()

    private fun template(context: Context, v: StyleVariant) = cache.getOrPut(v) {
        context.assets.open("styles/${v.asset}.json").bufferedReader().use { it.readText() }
    }

    /** A minimal blank style, used until a pack is installed so the map view still starts. */
    private const val EMPTY = """{"version":8,"name":"empty","sources":{},"layers":[{"id":"bg","type":"background","paint":{"background-color":"#eceae2"}}]}"""

    fun build(context: Context, pack: PackInfo?, variant: StyleVariant, showPaths: Boolean): String {
        if (pack?.basemap == null) return EMPTY
        val json = JSONObject(template(context, variant))
        val sources = json.getJSONObject("sources")
        sources.getJSONObject("zoomstack").put("url", "pmtiles://file://${pack.basemap.absolutePath}")
        val pathsFile = pack.paths
        if (pathsFile != null && showPaths) {
            sources.getJSONObject("paths").put("url", "pmtiles://file://${pathsFile.absolutePath}")
        } else {
            sources.remove("paths")
            val kept = JSONArray()
            val layers = json.getJSONArray("layers")
            for (i in 0 until layers.length()) {
                val l = layers.getJSONObject(i)
                if (l.optString("source") != "paths") kept.put(l)
            }
            json.put("layers", kept)
        }
        return json.toString()
    }
}
