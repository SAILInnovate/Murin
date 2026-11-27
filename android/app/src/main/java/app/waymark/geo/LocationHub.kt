package app.waymark.geo

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * One shared GPS subscription for the screens that need the user's position while the app is open
 * (following a route). Reference-counted so the GPS is only on while somebody is listening.
 * Recording uses its own subscription inside the foreground service, so it keeps working with the screen off.
 */
object LocationHub {
    private val _last = MutableStateFlow<Location?>(null)
    val last: StateFlow<Location?> = _last.asStateFlow()
    private var users = 0
    private var lm: LocationManager? = null
    private val listener = object : LocationListener {
        override fun onLocationChanged(l: Location) { _last.value = l }
        @Deprecated("required below API 29") override fun onStatusChanged(p: String?, s: Int, e: android.os.Bundle?) {}
        override fun onProviderEnabled(p: String) {}
        override fun onProviderDisabled(p: String) {}
    }

    @SuppressLint("MissingPermission")
    @Synchronized
    fun acquire(context: Context): Boolean {
        val m = lm ?: (context.applicationContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager).also { lm = it }
        if (users == 0) {
            val ok = runCatching { m.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener, Looper.getMainLooper()) }.isSuccess
            if (!ok) return false
            _last.value = runCatching { m.getLastKnownLocation(LocationManager.GPS_PROVIDER) }.getOrNull()
        }
        users++
        return true
    }

    @Synchronized
    fun release() {
        if (users == 0) return
        users--
        if (users == 0) runCatching { lm?.removeUpdates(listener) }
    }
}
