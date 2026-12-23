package com.rigelcompanion

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

class ScheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra("event_title") ?: return
        val kind = intent.getStringExtra("event_kind") ?: MainActivity.KIND_REMINDER
        val channel = if (kind == MainActivity.KIND_ALARM) {
            MainActivity.CHANNEL_ALARMS
        } else {
            MainActivity.CHANNEL_REMINDERS
        }
        val openApp = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0,
        )
        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, channel)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (kind == MainActivity.KIND_ALARM) "Es la hora" else "No lo olvides")
            .setContentText(title)
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .build()

        context.getSystemService(NotificationManager::class.java)
            .notify(intent.getStringExtra("event_id").hashCode(), notification)
        intent.getStringExtra("event_id")?.let(LocalStore(context)::removeEvent)
    }
}
