package com.muzrc.sempoamy.updater

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.muzrc.sempoamy.MainActivity
import com.muzrc.sempoamy.R
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class ApkDownloadService : Service() {

    interface StateListener {
        fun onDownloadStateChanged(state: DownloadState)
    }

    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val cancelled = AtomicBoolean(false)
    private val running = AtomicBoolean(false)

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                cancelled.set(true)
                publishState(DownloadState.Idle)
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_START -> {
                val url = intent.getStringExtra(EXTRA_DOWNLOAD_URL)?.trim().orEmpty()
                val version = intent.getStringExtra(EXTRA_VERSION_NAME)?.trim().orEmpty()
                if (url.isEmpty() || version.isEmpty()) {
                    stopSelf()
                    return START_NOT_STICKY
                }

                if (!running.compareAndSet(false, true)) {
                    return START_NOT_STICKY
                }

                cancelled.set(false)
                val initialNotif = buildProgressNotification(version, 0, true)
                startForegroundCompat(initialNotif)
                publishState(DownloadState.Downloading(version, 0, 0L, -1L))

                executor.execute {
                    performDownload(url, version)
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        cancelled.set(true)
        releaseLocks()
        stopForegroundCompat()
        stopSelf()
    }

    override fun onDestroy() {
        cancelled.set(true)
        releaseLocks()
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun performDownload(downloadUrl: String, versionName: String) {
        val targetApk = UpdateManager.getTargetApkFile(this, versionName)
        val partFile = File(targetApk.parentFile, "${targetApk.name}.part")

        acquireLocks()
        var conn: HttpURLConnection? = null
        try {
            UpdateManager.cleanupOldApks(this, keepFile = null)
            conn = openFollowingRedirects(downloadUrl)
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }

            val totalBytes = conn.contentLengthLong
            var downloadedBytes = 0L
            var lastNotifyTime = 0L
            var lastPercent = -1

            BufferedInputStream(conn.inputStream, BUFFER_SIZE).use { input ->
                FileOutputStream(partFile).use { output ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        if (cancelled.get()) {
                            partFile.delete()
                            publishState(DownloadState.Idle)
                            return
                        }
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloadedBytes += read

                        val percent = if (totalBytes > 0L) {
                            ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                        } else {
                            -1
                        }

                        val now = System.currentTimeMillis()
                        if (percent != lastPercent && (now - lastNotifyTime >= 350L || percent == 100)) {
                            lastPercent = percent
                            lastNotifyTime = now
                            updateProgressNotification(versionName, percent.coerceAtLeast(0), totalBytes <= 0L)
                            publishState(
                                DownloadState.Downloading(
                                    versionName = versionName,
                                    progressPercent = percent.coerceAtLeast(0),
                                    downloadedBytes = downloadedBytes,
                                    totalBytes = totalBytes
                                )
                            )
                        }
                    }
                    output.flush()
                }
            }

            if (cancelled.get()) {
                partFile.delete()
                publishState(DownloadState.Idle)
                return
            }

            if (!UpdateManager.isValidApkFile(partFile)) {
                partFile.delete()
                throw IllegalStateException("Invalid APK signature")
            }

            if (targetApk.exists()) targetApk.delete()
            if (!partFile.renameTo(targetApk)) {
                partFile.copyTo(targetApk, overwrite = true)
                partFile.delete()
            }

            UpdateManager.cleanupOldApks(this, keepFile = targetApk)
            publishState(DownloadState.ReadyToInstall(versionName, targetApk))
            showCompletedNotification(versionName)

            // Automatically launch installer safely without freezing app
            ApkInstaller.tryAutoInstallOnce(applicationContext, targetApk)
        } catch (e: Exception) {
            partFile.delete()
            if (!cancelled.get()) {
                publishState(DownloadState.Error(e.message ?: e.javaClass.simpleName))
                showErrorNotification()
            }
        } finally {
            conn?.disconnect()
            releaseLocks()
            running.set(false)
            stopForegroundCompat()
            stopSelf()
        }
    }

    private fun openFollowingRedirects(startUrl: String): HttpURLConnection {
        var currentUrl = startUrl
        var redirects = 0
        while (redirects < MAX_REDIRECTS) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 12_000
                readTimeout = 20_000
                setRequestProperty("User-Agent", "SempoaMY-Android-Updater")
            }
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_MOVED_PERM ||
                code == HttpURLConnection.HTTP_MOVED_TEMP ||
                code == HttpURLConnection.HTTP_SEE_OTHER ||
                code == 307 || code == 308
            ) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IllegalStateException("Redirect missing location")
                }
                currentUrl = URL(URL(currentUrl), location).toString()
                redirects++
            } else {
                return conn
            }
        }
        throw IllegalStateException("Too many redirects")
    }

    @Suppress("DEPRECATION")
    private fun acquireLocks() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (pm != null && wakeLock == null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG).apply {
                    setReferenceCounted(false)
                    acquire(WAKE_LOCK_TIMEOUT_MS)
                }
            }
        } catch (_: Exception) {
        }

        try {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            if (wm != null && wifiLock == null) {
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm.createWifiLock(mode, WIFI_LOCK_TAG).apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseLocks() {
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {
        }
        wakeLock = null

        try {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        } catch (_: Exception) {
        }
        wifiLock = null
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.updater_notif_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.updater_notif_channel_desc)
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun startForegroundCompat(notification: Notification) {
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIF_ID_PROGRESS, notification, fgsType)
    }

    private fun stopForegroundCompat() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    private fun buildProgressNotification(
        versionName: String,
        percent: Int,
        indeterminate: Boolean
    ): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, ApkDownloadService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val contentText = if (indeterminate) {
            getString(R.string.updater_notif_downloading_indeterminate, versionName)
        } else {
            getString(R.string.updater_notif_downloading_percent, versionName, percent)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_update)
            .setContentTitle(getString(R.string.updater_notif_title))
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setProgress(100, percent, indeterminate)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.btn_cancel), cancelIntent)
            .build()
    }

    private fun updateProgressNotification(versionName: String, percent: Int, indeterminate: Boolean) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        try {
            nm.notify(NOTIF_ID_PROGRESS, buildProgressNotification(versionName, percent, indeterminate))
        } catch (_: Exception) {
        }
    }

    private fun showCompletedNotification(versionName: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val openIntent = PendingIntent.getActivity(
            this,
            2,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_update)
            .setContentTitle(getString(R.string.updater_notif_done_title))
            .setContentText(getString(R.string.updater_notif_done_text, versionName))
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()
        try {
            nm.notify(NOTIF_ID_RESULT, notif)
        } catch (_: Exception) {
        }
    }

    private fun showErrorNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_update)
            .setContentTitle(getString(R.string.updater_notif_title))
            .setContentText(getString(R.string.updater_download_failed))
            .setAutoCancel(true)
            .build()
        try {
            nm.notify(NOTIF_ID_RESULT, notif)
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val ACTION_START = "com.muzrc.sempoamy.updater.ACTION_START"
        private const val ACTION_CANCEL = "com.muzrc.sempoamy.updater.ACTION_CANCEL"
        private const val EXTRA_DOWNLOAD_URL = "extra_download_url"
        private const val EXTRA_VERSION_NAME = "extra_version_name"

        private const val CHANNEL_ID = "sempoamy_updater_channel"
        private const val NOTIF_ID_PROGRESS = 4401
        private const val NOTIF_ID_RESULT = 4402

        private const val BUFFER_SIZE = 16 * 1024
        private const val MAX_REDIRECTS = 6
        private const val WAKE_LOCK_TAG = "SempoaMY:ApkDownloadWakeLock"
        private const val WIFI_LOCK_TAG = "SempoaMY:ApkDownloadWifiLock"
        private const val WAKE_LOCK_TIMEOUT_MS = 10 * 60 * 1000L

        private val mainHandler = Handler(Looper.getMainLooper())
        private val listeners = CopyOnWriteArraySet<StateListener>()

        @Volatile
        var currentState: DownloadState = DownloadState.Idle
            private set

        fun addListener(listener: StateListener) {
            listeners.add(listener)
            val snapshot = currentState
            mainHandler.post { listener.onDownloadStateChanged(snapshot) }
        }

        fun removeListener(listener: StateListener) {
            listeners.remove(listener)
        }

        private fun publishState(state: DownloadState) {
            currentState = state
            mainHandler.post {
                for (listener in listeners) {
                    listener.onDownloadStateChanged(state)
                }
            }
        }

        fun startDownload(context: Context, info: UpdateInfo) {
            val intent = Intent(context.applicationContext, ApkDownloadService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_DOWNLOAD_URL, info.downloadUrl)
                putExtra(EXTRA_VERSION_NAME, info.latestVersion)
            }
            ContextCompat.startForegroundService(context.applicationContext, intent)
        }

        fun cancelDownload(context: Context) {
            val intent = Intent(context.applicationContext, ApkDownloadService::class.java).apply {
                action = ACTION_CANCEL
            }
            context.applicationContext.startService(intent)
        }
    }
}
