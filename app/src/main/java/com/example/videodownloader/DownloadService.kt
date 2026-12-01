package com.example.videodownloader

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
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Keeps a download running in the background: while it works, Android shows a notification
 * with the progress (and a "Cancel" button), so the app may be closed or the screen turned off.
 * The download itself is done by [Downloader]; this service only keeps the app alive and shows it.
 */
class DownloadService : Service() {

    companion object {
        private const val CHANNEL_PROGRESS = "downloads"
        private const val CHANNEL_DONE = "downloads_done"
        private const val ID_PROGRESS = 1
        private const val ID_DONE = 2
        private const val ACTION_CANCEL = "cancel"

        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
            } catch (_: Exception) {
                // e.g. not allowed right now: the download still runs while the app is open
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, DownloadService::class.java))
        }

        /** A separate notification when the work is finished (shown when the app is in the background). */
        fun notifyFinished(context: Context, title: String, text: String) {
            createChannels(context)
            val notification = NotificationCompat.Builder(context, CHANNEL_DONE)
                .setSmallIcon(R.drawable.ic_download)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(openAppIntent(context))
                .setAutoCancel(true)
                .build()
            try {
                context.getSystemService(NotificationManager::class.java).notify(ID_DONE, notification)
            } catch (_: SecurityException) {
                // notifications not allowed by the user
            }
        }

        private fun openAppIntent(context: Context): PendingIntent =
            PendingIntent.getActivity(
                context, 0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

        private fun createChannels(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_PROGRESS, "Загрузка", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Прогресс загрузки в фоне"
                    setShowBadge(false)
                }
            )
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_DONE, "Готовые загрузки", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Сообщение, когда файл скачан"
                }
            )
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannels(this)
        val first = build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(ID_PROGRESS, first, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(ID_PROGRESS, first)
        }
        // keep the CPU awake while the screen is off (released when the download ends; 3 h at most)
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LoProDownloader:download")
            .apply { acquire(3 * 60 * 60 * 1000L) }
        // refresh the notification with the current progress
        scope.launch {
            val manager = getSystemService(NotificationManager::class.java)
            while (isActive) {
                delay(1000)
                if (!Downloader.busy) {
                    stopSelf()
                    break
                }
                try {
                    manager.notify(ID_PROGRESS, build())
                } catch (_: SecurityException) {
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) Downloader.cancel()
        return START_NOT_STICKY
    }

    private fun build() = NotificationCompat.Builder(this, CHANNEL_PROGRESS)
        .setSmallIcon(R.drawable.ic_download)
        .setContentTitle("Lo Pro Downloader")
        .setContentText(Downloader.status.lineSequence().firstOrNull() ?: "Работаю…")
        .setProgress(100, (Downloader.progress * 100).toInt(), Downloader.progress <= 0f)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setSilent(true)
        .setContentIntent(openAppIntent(this))
        .addAction(
            0, "Отмена",
            PendingIntent.getService(
                this, 1,
                Intent(this, DownloadService::class.java).setAction(ACTION_CANCEL),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        )
        .build()

    override fun onDestroy() {
        scope.cancel()
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        super.onDestroy()
    }
}
