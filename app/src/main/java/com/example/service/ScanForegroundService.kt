package com.example.service

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.core.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class ScanForegroundService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collectorJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        LocalNotifier.ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            ScanCoordinator.stopAll()
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }

        startForegroundCompat(buildNotification(ScanCoordinator.taskState.value))
        if (collectorJob == null) {
            collectorJob = serviceScope.launch {
                ScanCoordinator.taskState.collect { st ->
                    if (!st.isAnyActive) {
                        stopForegroundCompat()
                        stopSelf()
                    } else {
                        startForegroundCompat(buildNotification(st))
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        AppLogger.warn("FGS", "DataSync foreground service timeout reached (type=$fgsType); stopping cleanly")
        ScanCoordinator.stopAll()
        LocalNotifier.notifyAlert(
            context = this,
            dedupKey = "fgs_timeout_data_sync",
            title = getString(R.string.fgs_timeout_title),
            message = getString(R.string.fgs_timeout_body),
            isCritical = false,
            cooldownMs = 5_000L
        )
        stopForegroundCompat()
        stopSelf(startId)
        super.onTimeout(startId, fgsType)
    }

    private fun buildNotification(st: BackgroundTaskState): android.app.Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            this,
            101,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, ScanForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPi = PendingIntent.getService(
            this,
            102,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = st.title.ifBlank { getString(R.string.fgs_scanning_title) }
        val text = st.subtitle.ifBlank { getString(R.string.fgs_scanning_subtitle) }
        val indeterminate = st.isMonitoring && !st.isLanScanning

        return NotificationCompat.Builder(this, LocalNotifier.CHANNEL_PROGRESS)
            .setSmallIcon(android.R.drawable.ic_menu_search)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(st.maxProgress.coerceAtLeast(1), st.progress.coerceIn(0, st.maxProgress.coerceAtLeast(1)), indeterminate)
            .setContentIntent(openPi)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, getString(R.string.action_stop), stopPi)
            .build()
    }

    private fun startForegroundCompat(notification: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= 24) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    override fun onDestroy() {
        collectorJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.example.action.START_FGS"
        const val ACTION_STOP = "com.example.action.STOP_FGS"
        const val NOTIF_ID = 1001

        fun start(context: Context) {
            val intent = Intent(context, ScanForegroundService::class.java).apply { action = ACTION_START }
            try {
                if (Build.VERSION.SDK_INT >= 26) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: Exception) {
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, ScanForegroundService::class.java).apply { action = ACTION_STOP }
            try {
                context.startService(intent)
            } catch (_: Exception) {
            }
        }
    }
}
