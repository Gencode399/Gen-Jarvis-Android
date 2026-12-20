package com.genjarvis.core

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

object ReminderScheduler {
    private const val CHANNEL_ID = "jarvis_reminders"

    @Suppress("MissingPermission")
    fun schedule(context: Context, id: Long, text: String, dueAt: Long) {
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, ReminderReceiver::class.java)
            .putExtra("id", id).putExtra("text", text)
        val pending = PendingIntent.getBroadcast(
            context, id.toInt(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        // Inexact alarms avoid requesting the special exact-alarm permission. Android may defer them in Doze.
        alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, dueAt, pending)
    }

    @Suppress("DEPRECATION")
    private fun notificationBuilder(context: Context): android.app.Notification.Builder =
        if (Build.VERSION.SDK_INT >= 26) android.app.Notification.Builder(context, CHANNEL_ID)
        else android.app.Notification.Builder(context)

    fun show(context: Context, id: Long, text: String) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Jarvis hatırlatıcıları", NotificationManager.IMPORTANCE_HIGH))
        }
        val notification = notificationBuilder(context).setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Gen Jarvis hatırlatması")
            .setContentText(text)
            .setAutoCancel(true)
            .build()
        val posted = runCatching { manager.notify(id.toInt(), notification); true }.getOrDefault(false)
        if (posted) CoreStore(context).also { it.markReminderDone(id); it.close() }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra("id", -1L)
        val text = intent.getStringExtra("text") ?: return
        if (id >= 0) ReminderScheduler.show(context, id, text)
    }
}
