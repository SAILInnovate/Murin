package app.waymark.pack

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.text.format.Formatter
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.waymark.MainActivity
import app.waymark.R
import app.waymark.WaymarkApp
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground service (`dataSync`) that downloads the Great Britain offline map pack in the background
 * so locking the phone or switching apps won't interrupt the download. Progress is published via
 * [PackDownloadBus] and shown in the notification tray with a Cancel button.
 */
class PackDownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private val cancelled = AtomicBoolean(false)
    private var wake: PowerManager.WakeLock? = null
    private var lastNotifyMs = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> beginDownload()
            ACTION_CANCEL -> cancelDownload()
            else -> if (job?.isActive != true) stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun beginDownload() {
        if (job?.isActive == true) return
        cancelled.set(false)
        val initial = DownloadState(status = DownloadState.Status.CHECKING, currentLabel = "Checking map details…")
        PackDownloadBus.update { initial }
        startForegroundSafe(buildNotification(initial))

        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "murin:mapdownload").apply {
            acquire(60 * 60 * 1000L) // 1 hour ceiling
        }

        val app = WaymarkApp.instance
        val downloader = PackDownloader(app.packs.root)
        job = scope.launch {
            try {
                val catalog = downloader.download(cancelled) { state ->
                    PackDownloadBus.update { state }
                    val now = System.currentTimeMillis()
                    if (state.status != DownloadState.Status.DOWNLOADING || now - lastNotifyMs >= 800L) {
                        lastNotifyMs = now
                        updateNotification(state)
                    }
                }
                app.packs.setActive(catalog.id)
                PackDownloadBus.update {
                    DownloadState(
                        status = DownloadState.Status.DONE,
                        downloadedBytes = catalog.totalBytes,
                        totalBytes = catalog.totalBytes,
                        currentLabel = "${catalog.name} map ready",
                    )
                }
            } catch (_: CancelledException) {
                PackDownloadBus.update {
                    it.copy(status = DownloadState.Status.CANCELLED, error = null)
                }
            } catch (e: Exception) {
                val friendly = e.message?.takeIf { it.isNotBlank() } ?: "Download interrupted — check your Wi-Fi and tap Resume."
                PackDownloadBus.update {
                    it.copy(status = DownloadState.Status.ERROR, error = friendly)
                }
            } finally {
                releaseWakeLock()
                ServiceCompat.stopForeground(this@PackDownloadService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun cancelDownload() {
        cancelled.set(true)
        job?.cancel()
        PackDownloadBus.update { it.copy(status = DownloadState.Status.CANCELLED, error = null) }
        releaseWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startForegroundSafe(notification: Notification) {
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        ServiceCompat.startForeground(this, NOTIF_ID, notification, type)
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.download_channel), NotificationManager.IMPORTANCE_LOW),
        )
    }

    private fun buildNotification(s: DownloadState): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val cancelPi = PendingIntent.getService(
            this, 1,
            Intent(this, PackDownloadService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val pct = (s.fraction * 1000).toInt().coerceIn(0, 1000)
        val indeterminate = s.status == DownloadState.Status.CHECKING || s.totalBytes <= 0L
        val body = if (indeterminate) {
            s.currentLabel.ifBlank { "Preparing download…" }
        } else {
            val done = Formatter.formatShortFileSize(this, s.downloadedBytes)
            val total = Formatter.formatShortFileSize(this, s.totalBytes)
            "$done of $total · ${s.currentLabel}"
        }
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_murin)
            .setContentTitle("Downloading Great Britain map")
            .setContentText(body)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(1000, pct, indeterminate)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, "Cancel", cancelPi)
            .build()
    }

    private fun updateNotification(s: DownloadState) {
        runCatching { getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification(s)) }
    }

    private fun releaseWakeLock() {
        runCatching { wake?.takeIf { it.isHeld }?.release() }
        wake = null
    }

    override fun onDestroy() {
        cancelled.set(true)
        releaseWakeLock()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "app.murin.DOWNLOAD_START"
        const val ACTION_CANCEL = "app.murin.DOWNLOAD_CANCEL"
        private const val CHANNEL = "map_downloads"
        private const val NOTIF_ID = 18

        fun start(context: Context) {
            val i = Intent(context, PackDownloadService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, i)
        }

        fun cancel(context: Context) {
            val i = Intent(context, PackDownloadService::class.java).setAction(ACTION_CANCEL)
            runCatching { context.startService(i) }
        }
    }
}
