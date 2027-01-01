package com.example.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import java.util.concurrent.ConcurrentHashMap

object LocalNotifier {
    const val CHANNEL_PROGRESS = "hachihi_scan_progress"
    const val CHANNEL_ALERTS = "hachihi_alerts"

    private const val COOLDOWN_MS = 120_000L
    private val lastNotifiedMap = ConcurrentHashMap<String, Long>()
    private var nextId = 2000

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val progressCh = NotificationChannel(
            CHANNEL_PROGRESS,
            context.getString(R.string.notif_channel_progress_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.notif_channel_progress_desc)
        }
        val alertsCh = NotificationChannel(
            CHANNEL_ALERTS,
            context.getString(R.string.notif_channel_alerts_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.notif_channel_alerts_desc)
        }
        nm.createNotificationChannel(progressCh)
        nm.createNotificationChannel(alertsCh)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= 33) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    /**
     * Pure helper for rate-limiting / deduplication by event key.
     */
    internal fun shouldEmit(key: String, nowMs: Long = System.currentTimeMillis(), cooldownMs: Long = COOLDOWN_MS): Boolean {
        val prev = lastNotifiedMap[key]
        if (prev != null && nowMs - prev < cooldownMs) return false
        lastNotifiedMap[key] = nowMs
        return true
    }

    fun notifyAlert(
        context: Context,
        dedupKey: String,
        title: String,
        message: String,
        isCritical: Boolean = false,
        cooldownMs: Long = COOLDOWN_MS
    ) {
        if (!hasNotificationPermission(context)) return
        if (!shouldEmit(dedupKey, cooldownMs = cooldownMs)) return
        ensureChannels(context)

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            dedupKey.hashCode(),
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(if (isCritical) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pi)

        try {
            val id = 2000 + ((nextId++ - 2000) % 50)
            NotificationManagerCompat.from(context).notify(id, builder.build())
        } catch (_: SecurityException) {
        }
    }
}
