package app.waymark

import android.app.Application
import app.waymark.geo.Elevation
import app.waymark.geo.Ostn15
import app.waymark.data.Repo
import app.waymark.pack.PackManager
import org.maplibre.android.MapLibre

class WaymarkApp : Application() {
    lateinit var prefs: Prefs
        private set
    lateinit var packs: PackManager
        private set

    /** National Grid transform. ~4 MB asset; parsed once on first use. */
    val ostn: Ostn15 by lazy { Ostn15.parse(assets.open("ostn15.bin").use { it.readBytes() }) }

    val repo: Repo by lazy { Repo(this) }

    private var elevation: Elevation? = null
    private var elevationPath: String? = null

    /** Elevation grid of the active pack, opened once and shared. Null if the pack has none. */
    @Synchronized
    fun elevation(): Elevation? {
        val f = packs.active()?.dem
        if (f?.path != elevationPath) {
            elevation?.close()
            elevation = Elevation.open(f)
            elevationPath = f?.path
        }
        return elevation
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        MapLibre.getInstance(this)
        prefs = Prefs(this)
        packs = PackManager(this, prefs)
    }

    companion object {
        lateinit var instance: WaymarkApp
            private set
    }
}
