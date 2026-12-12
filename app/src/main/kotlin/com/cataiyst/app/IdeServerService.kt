package com.cataiyst.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * Keeps the loopback server alive while the app is in the background, because a PC driving the IDE
 * over `adb forward` should not have to keep the phone's screen on.
 *
 * The notification is the honest part: a listener that can write files is not a thing to run
 * silently, and the port is the one fact a person needs to forward.
 */
class IdeServerService : Service() {

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val config = ServerConfig.get(this)
        startForeground(NOTIFICATION_ID, notification(config.port))
        val server = LocalServer.get(this)
        if (!server.start()) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        LocalServer.get(this).stop()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun notification(port: Int): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Cataiyst 本地服务")
            .setContentText("127.0.0.1:$port · adb forward tcp:$port tcp:$port")
            .setOngoing(true)
            .setContentIntent(open)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "本地服务", NotificationManager.IMPORTANCE_LOW).apply {
                description = "保持本地 HTTP 服务运行"
                setShowBadge(false)
            },
        )
    }

    companion object {
        private const val CHANNEL = "local-server"
        private const val NOTIFICATION_ID = 8737

        fun start(context: Context) {
            val intent = Intent(context, IdeServerService::class.java)
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, IdeServerService::class.java))
        }
    }
}

/** Starts the server after a reboot if the user left it enabled. */
class BootReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (ServerConfig.get(context).enabled) IdeServerService.start(context)
    }
}
