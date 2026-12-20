package com.gen.tvos27

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.util.concurrent.CopyOnWriteArrayList

/** Only collects notifications after the user explicitly enables Notification access in Android settings. */
class NotificationCollector : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val extras = sbn.notification.extras
        val title = extras.getCharSequence("android.title")?.toString()?.take(100).orEmpty()
        val body = (extras.getCharSequence("android.text") ?: extras.getCharSequence("android.bigText"))?.toString()?.take(240).orEmpty()
        if (title.isNotBlank() || body.isNotBlank()) {
            val item = Triple(sbn.key, title.ifBlank { sbn.packageName }, body)
            notifications.removeIf { it.first == item.first }
            notifications.add(0, item)
            while (notifications.size > 30) notifications.removeAt(notifications.lastIndex)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        notifications.removeIf { it.first == sbn.key }
    }

    companion object {
        private val notifications = CopyOnWriteArrayList<Triple<String, String, String>>()
        fun snapshot(): List<Pair<String, String>> = notifications.map { it.second to it.third }
    }
}
