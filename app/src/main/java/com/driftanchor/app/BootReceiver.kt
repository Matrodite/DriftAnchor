package com.driftanchor.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (!Prefs.isEnabled(context)) return
        if (!Prefs.hasUsageStatsPermission(context) || !Settings.canDrawOverlays(context)) return

        try {
            ContextCompat.startForegroundService(context, Intent(context, MonitorService::class.java))
        } catch (_: Exception) {
            showResumeReminder(context)
        }
    }

    private fun showResumeReminder(context: Context) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channelId = "driftanchor_boot"
            nm.createNotificationChannel(
                NotificationChannel(channelId, "Restart Reminder", NotificationManager.IMPORTANCE_DEFAULT)
            )
            val openIntent = PendingIntent.getActivity(
                context,
                1,
                Intent(context, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val notif = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_anchor)
                .setContentTitle("Phone restarted")
                .setContentText("Tap to resume DriftAnchor protection")
                .setContentIntent(openIntent)
                .setAutoCancel(true)
                .build()
            nm.notify(102, notif)
        } catch (_: Exception) {
        }
    }
}
