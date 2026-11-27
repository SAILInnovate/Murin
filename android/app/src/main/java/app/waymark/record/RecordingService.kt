package app.waymark.record

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.waymark.MainActivity
import app.waymark.R
import app.waymark.WaymarkApp
import app.waymark.data.AppDatabase
import app.waymark.data.AscentTracker
import app.waymark.data.StatsCalc
import app.waymark.data.TrackEntity
import app.waymark.data.TrackPointEntity
import app.waymark.data.TrackPt
import app.waymark.geo.Elevation
import app.waymark.geo.LatLon
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/**
 * Records a GPS track in the background. It runs as a foreground service (type `location`) so Android
 * keeps it alive with the screen off, and writes every point to the database as it arrives, so a crash
 * or a flat battery loses at most a few seconds. If the system kills and restarts the service it picks
 * the unfinished track back up.
 */
class RecordingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val main = Handler(Looper.getMainLooper())
    private lateinit var lm: LocationManager
    private var wake: PowerManager.WakeLock? = null
    private var elevation: Elevation? = null

    private val pts = ArrayList<TrackPt>()
    private val pending = ArrayList<TrackPointEntity>()
    private var ascent = AscentTracker()
    private var lastFlush = 0L
    private var trackId = 0L
    private val filter = FixFilter()
    private var distance = 0.0
    private var lastAcceptedTime = 0L
    private var running = false
    /** Database writes go through one thread so a delete can never overtake an earlier insert. */
    private val dbThread = Dispatchers.IO.limitedParallelism(1)

    private val listener = object : LocationListener {
        override fun onLocationChanged(l: Location) = handle(l)
        @Deprecated("required below API 29") override fun onStatusChanged(p: String?, s: Int, e: android.os.Bundle?) {}
        override fun onProviderEnabled(p: String) {}
        override fun onProviderDisabled(p: String) {}
    }

    private val ticker = object : Runnable {
        override fun run() {
            if (running) { notifyNow(); main.postDelayed(this, 5000) }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> start()
            ACTION_PAUSE -> pause()
            ACTION_RESUME -> resume()
            ACTION_STOP -> stop()
            else -> recoverAfterKill() // the system restarted us (START_STICKY) with no intent
        }
        return START_STICKY
    }

    private fun foreground() {
        val n = buildNotification()
        ServiceCompat.startForeground(
            this, NOTIF_ID, n,
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0,
        )
    }

    private fun start() {
        if (TrackRecorder.state.value.status != TrackRecorder.Status.IDLE) return
        val now = System.currentTimeMillis()
        elevation = WaymarkApp.instance.packs.active()?.dem?.let { Elevation.open(it) }
        val name = "Walk " + SimpleDateFormat("d MMM HH:mm", Locale.UK).format(Date(now))
        trackId = runBlocking(Dispatchers.IO) { AppDatabase.get(this@RecordingService).tracks().insert(TrackEntity(name = name, startedAt = now)) }
        pts.clear(); pending.clear(); ascent = AscentTracker(); distance = 0.0; filter.reset()
        TrackRecorder.update { TrackRecorder.State(TrackRecorder.Status.RECORDING, trackId, now, 0, now) }
        foreground()
        beginUpdates()
    }

    /** After a process kill: carry on with the unfinished track, keeping the points already saved. */
    private fun recoverAfterKill() {
        scope.launch {
            val db = AppDatabase.get(this@RecordingService)
            val t = db.tracks().unfinished().maxByOrNull { it.startedAt } ?: run { stopSelf(); return@launch }
            val saved = db.tracks().points(t.id)
            val now = System.currentTimeMillis()
            elevation = WaymarkApp.instance.packs.active()?.dem?.let { Elevation.open(it) }
            trackId = t.id
            pts.clear(); saved.forEach { pts += TrackPt(LatLon(it.lat, it.lon), it.ele, it.timeMs) }
            ascent = AscentTracker().also { a -> saved.forEach { p -> p.ele?.let(a::add) } }
            distance = StatsCalc.of(pts).distanceM
            filter.reset()
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                TrackRecorder.update {
                    TrackRecorder.State(TrackRecorder.Status.RECORDING, trackId, t.startedAt, t.movingMs, now, distance, ascent.ascent, ascent.descent,
                        line = pts.map { it.pos }, last = pts.lastOrNull()?.pos)
                }
                foreground()
                beginUpdates()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun beginUpdates() {
        running = true
        if (wake == null) {
            wake = (getSystemService(Context.POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "waymark:recording")
        }
        wake?.takeIf { !it.isHeld }?.acquire(12 * 60 * 60 * 1000L)
        runCatching { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener, Looper.getMainLooper()) }
        main.removeCallbacks(ticker); main.postDelayed(ticker, 5000)
    }

    private fun pause() {
        val s = TrackRecorder.state.value
        if (s.status != TrackRecorder.Status.RECORDING) return
        lm.removeUpdates(listener)
        flush()
        TrackRecorder.update { it.copy(status = TrackRecorder.Status.PAUSED, activeMs = it.elapsedMs(System.currentTimeMillis()), resumedAt = 0, speedMs = 0.0) }
        filter.reset(); lastAcceptedTime = 0L // don't draw a straight line across the pause
        notifyNow()
    }

    private fun resume() {
        if (TrackRecorder.state.value.status != TrackRecorder.Status.PAUSED) return
        TrackRecorder.update { it.copy(status = TrackRecorder.Status.RECORDING, resumedAt = System.currentTimeMillis()) }
        beginUpdates()
        notifyNow()
    }

    private fun stop() {
        running = false
        main.removeCallbacks(ticker)
        runCatching { lm.removeUpdates(listener) }
        val end = System.currentTimeMillis()
        val s = TrackRecorder.state.value
        val id = trackId
        val stats = StatsCalc.of(pts)
        val moving = stats.movingMs
        val active = s.elapsedMs(end)
        runBlocking(Dispatchers.IO) {
            val dao = AppDatabase.get(this@RecordingService).tracks()
            if (pending.isNotEmpty()) { dao.insertPoints(pending.toList()); pending.clear() }
            if (pts.size < 2) {
                dao.delete(id) // nothing worth keeping
            } else {
                dao.get(id)?.let {
                    dao.update(it.copy(endedAt = end, distanceM = stats.distanceM, movingMs = moving, elapsedMs = active, ascentM = stats.ascentM,
                        descentM = stats.descentM, maxEleM = stats.maxEleM, pointCount = pts.size))
                }
            }
        }
        elevation?.close(); elevation = null
        wake?.takeIf { it.isHeld }?.release()
        TrackRecorder.reset()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun handle(l: Location) {
        if (TrackRecorder.state.value.status != TrackRecorder.Status.RECORDING) return
        val pos = LatLon(l.latitude, l.longitude)
        val age = (SystemClock.elapsedRealtimeNanos() - l.elapsedRealtimeNanos) / 1_000_000
        val verdict = filter.consider(FixFilter.Fix(pos, l.time, if (l.hasAccuracy()) l.accuracy else 999f, age), pts.size)
        if (!verdict.accept) return
        if (verdict.resetTrack) resetTrackPoints()
        distance += verdict.addedM
        // phones give a speed; if this one doesn't, work it out from how far we moved since the last point
        val dtS = (l.time - lastAcceptedTime) / 1000.0
        val speed = if (l.hasSpeed()) l.speed.toDouble() else if (lastAcceptedTime > 0 && dtS > 0) verdict.addedM / dtS else 0.0
        lastAcceptedTime = l.time
        val ele = elevation?.at(pos, WaymarkApp.instance.ostn)
            ?: if (Build.VERSION.SDK_INT >= 34 && l.hasMslAltitude()) l.mslAltitudeMeters else if (l.hasAltitude()) l.altitude else null
        ele?.let(ascent::add)
        pts += TrackPt(pos, ele, l.time)
        pending += TrackPointEntity(trackId = trackId, lat = pos.lat, lon = pos.lon, ele = ele, timeMs = l.time, accuracyM = l.accuracy)
        val now = System.currentTimeMillis()
        if (pending.size >= 10 || now - lastFlush > 10_000) flush()
        TrackRecorder.update {
            it.copy(distanceM = distance, ascentM = ascent.ascent, descentM = ascent.descent, speedMs = speed,
                accuracyM = l.accuracy, last = pos, line = it.line + pos)
        }
    }

    /** Throw away what was recorded so far (it came from a wrong position) and start the track afresh. */
    private fun resetTrackPoints() {
        pts.clear(); pending.clear(); distance = 0.0; ascent = AscentTracker()
        TrackRecorder.update { it.copy(distanceM = 0.0, ascentM = 0.0, descentM = 0.0, line = emptyList()) }
        val id = trackId
        scope.launch(dbThread) { AppDatabase.get(this@RecordingService).tracks().deletePoints(id) }
    }

    private fun flush() {
        if (pending.isEmpty()) return
        val batch = pending.toList(); pending.clear(); lastFlush = System.currentTimeMillis()
        scope.launch(dbThread) { AppDatabase.get(this@RecordingService).tracks().insertPoints(batch) }
    }

    // ---- notification ----
    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.recording_channel), NotificationManager.IMPORTANCE_LOW))
    }

    private fun action(label: String, action: String, code: Int): NotificationCompat.Action {
        val pi = PendingIntent.getService(this, code, Intent(this, RecordingService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Action.Builder(0, label, pi).build()
    }

    private fun buildNotification(): Notification {
        val s = TrackRecorder.state.value
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val elapsed = s.elapsedMs(System.currentTimeMillis()) / 1000
        val text = "%.2f km · %d:%02d:%02d".format(Locale.UK, s.distanceM / 1000, elapsed / 3600, elapsed / 60 % 60, elapsed % 60)
        val b = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_murin)
            .setContentTitle(if (s.status == TrackRecorder.Status.PAUSED) "Recording paused" else getString(R.string.recording_title))
            .setContentText(text).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if (s.status == TrackRecorder.Status.PAUSED) b.addAction(action("Resume", ACTION_RESUME, 1)) else b.addAction(action("Pause", ACTION_PAUSE, 2))
        b.addAction(action("Stop", ACTION_STOP, 3))
        return b.build()
    }

    private fun notifyNow() {
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification())
    }

    override fun onDestroy() {
        running = false
        main.removeCallbacksAndMessages(null)
        runCatching { lm.removeUpdates(listener) }
        wake?.takeIf { it.isHeld }?.release()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "app.waymark.START"
        const val ACTION_PAUSE = "app.waymark.PAUSE"
        const val ACTION_RESUME = "app.waymark.RESUME"
        const val ACTION_STOP = "app.waymark.STOP"
        private const val CHANNEL = "recording"
        private const val NOTIF_ID = 17

        fun command(context: Context, action: String) {
            val i = Intent(context, RecordingService::class.java).setAction(action)
            if (action == ACTION_START) ContextCompat.startForegroundService(context, i) else context.startService(i)
        }
    }
}
