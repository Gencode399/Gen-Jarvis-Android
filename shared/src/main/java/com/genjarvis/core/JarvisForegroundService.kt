package com.genjarvis.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log

object JarvisRuntime {
    @Volatile var server: LocalServer? = null
    @Volatile var serverError: String? = null
}

class JarvisForegroundService : Service() {
    private var publisher: NsdPublisher? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForeground(NOTIFICATION_ID, serviceNotification())
        try {
            val server = LocalServer(applicationContext)
            server.start()
            JarvisRuntime.server = server
            JarvisRuntime.serverError = null
            try { publisher = NsdPublisher(this).also { it.register(server.port) } }
            catch (e: Exception) { Log.w(TAG, "mDNS advertisement unavailable; HTTP remains active", e) }
        } catch (e: Exception) {
            JarvisRuntime.server = null
            JarvisRuntime.serverError = e.message ?: e.javaClass.simpleName
            Log.e(TAG, "Could not start local Jarvis server", e)
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        publisher?.close()
        publisher = null
        JarvisRuntime.server?.close()
        JarvisRuntime.server = null
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(CHANNEL_ID, "Gen Jarvis", NotificationManager.IMPORTANCE_LOW))
        }
    }

    @Suppress("DEPRECATION")
    private fun notificationBuilder(): Notification.Builder =
        if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL_ID) else Notification.Builder(this)

    private fun serviceNotification(): Notification {
        val openIntent = packageManager.getLaunchIntentForPackage(packageName)
        val pending = openIntent?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        return notificationBuilder().setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Gen Jarvis çalışıyor")
            .setContentText("Yerel ağ asistanı • HTTP 8787")
            .setOngoing(true)
            .setContentIntent(pending)
            .build()
    }

    companion object {
        private const val TAG = "JarvisService"
        private const val CHANNEL_ID = "jarvis_service"
        private const val NOTIFICATION_ID = 8787

        fun start(context: Context) {
            val intent = Intent(context, JarvisForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
        }
    }
}

/** DNS-SD advertisement. Android does not let apps reserve the OS hostname `jarvis.local`; clients
 * should discover this service or use the phone's local IP. */
private class NsdPublisher(context: Context) {
    private val manager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private var registration: NsdManager.RegistrationListener? = null

    fun register(port: Int) {
        val info = NsdServiceInfo().apply {
            serviceName = "GenJarvis"
            serviceType = "_http._tcp."
            setPort(port)
            setAttribute("path", "/api/status")
            setAttribute("protocol", "jarvis-local-v1")
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) { Log.i("JarvisNSD", "Registered ${serviceInfo.serviceName}") }
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) { Log.w("JarvisNSD", "Registration failed: $errorCode") }
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) { }
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) { Log.w("JarvisNSD", "Unregister failed: $errorCode") }
        }
        registration = listener
        manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
    }

    fun close() {
        registration?.let { runCatching { manager.unregisterService(it) } }
        registration = null
    }
}
