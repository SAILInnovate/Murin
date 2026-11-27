package app.waymark.ui

import java.util.Locale

/** Number formatting for the UI. Everything is stored in metres/seconds; units are applied only here. */
object Fmt {
    fun distance(m: Double, imperial: Boolean): String {
        if (imperial) {
            val mi = m / 1609.344
            return if (mi < 0.1) "%d ft".format(Locale.UK, Math.round(m * 3.28084)) else "%.2f mi".format(Locale.UK, mi)
        }
        return if (m < 1000) "%d m".format(Locale.UK, Math.round(m)) else "%.2f km".format(Locale.UK, m / 1000)
    }

    fun height(m: Double, imperial: Boolean) =
        if (imperial) "%,d ft".format(Locale.UK, Math.round(m * 3.28084)) else "%,d m".format(Locale.UK, Math.round(m))

    fun duration(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(Locale.UK, s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(Locale.UK, s / 60, s % 60)
    }

    fun minutes(min: Double): String {
        val m = Math.round(min).toInt()
        return if (m >= 60) "%d h %02d min".format(Locale.UK, m / 60, m % 60) else "$m min"
    }

    fun speed(mps: Double, imperial: Boolean) =
        if (imperial) "%.1f mph".format(Locale.UK, mps * 2.23694) else "%.1f km/h".format(Locale.UK, mps * 3.6)
}
