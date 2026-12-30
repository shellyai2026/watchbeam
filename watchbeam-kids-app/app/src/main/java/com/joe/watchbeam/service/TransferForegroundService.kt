package com.joe.watchbeam.service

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
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.joe.watchbeam.kids.R
import com.joe.watchbeam.kids.KidsMainActivity

/**
 * Lightweight `dataSync` foreground service that keeps the Wi-Fi ADB socket alive during
 * large APK, split-bundle, or file transfers even if the phone screen turns off under
 * Samsung One UI battery optimization.
 */
class TransferForegroundService : Service() {

    companion object {
        private const val CHANNEL_ID = "watchbeam_transfers"
        private const val NOTIFICATION_ID = 4201
        private const val ACTION_UPDATE = "com.joe.watchbeam.action.TRANSFER_UPDATE"
        private const val ACTION_STOP = "com.joe.watchbeam.action.TRANSFER_STOP"
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_STATUS = "extra_status"
        private const val EXTRA_PROGRESS = "extra_progress"

        fun startOrUpdate(context: Context, title: String, status: String, progress: Int) {
            runCatching {
                val intent = Intent(context, TransferForegroundService::class.java).apply {
                    action = ACTION_UPDATE
                    putExtra(EXTRA_TITLE, title)
                    putExtra(EXTRA_STATUS, status)
                    putExtra(EXTRA_PROGRESS, progress.coerceIn(0, 100))
                }
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                val intent = Intent(context, TransferForegroundService::class.java).apply {
                    action = ACTION_STOP
                }
                context.startService(intent)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val title = intent?.getStringExtra(EXTRA_TITLE) ?: "WatchBeam Transfer"
        val status = intent?.getStringExtra(EXTRA_STATUS) ?: "Transferring to Watch8..."
        val progress = intent?.getIntExtra(EXTRA_PROGRESS, 0) ?: 0

        val notification = buildNotification(title, status, progress)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }.onFailure {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "WatchBeam Transfers",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Shows progress while beaming APKs or files to your Galaxy Watch."
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(title: String, status: String, progress: Int): Notification {
        val openIntent = Intent(this, KidsMainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_kids)
            .setContentTitle(title)
            .setContentText(status)
            .setContentIntent(pi)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setProgress(100, progress, progress <= 0)
            .build()
    }
}
