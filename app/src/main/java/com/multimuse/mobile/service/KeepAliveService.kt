package com.multimuse.mobile.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.multimuse.mobile.MainActivity
import com.multimuse.mobile.MultiMuseApp
import com.multimuse.mobile.R
import com.multimuse.mobile.data.AppPreferences

class KeepAliveService : Service() {

    private lateinit var prefs: AppPreferences

    override fun onCreate() {
        super.onCreate()
        prefs = AppPreferences(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                prefs.keepAliveEnabled = false
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_NEXT_SLOT -> {
                val nextId = (prefs.activeSlotId % AppPreferences.MAX_SLOTS) + 1
                prefs.activeSlotId = nextId
                sendBroadcast(Intent(BROADCAST_SWITCH_SLOT).apply {
                    setPackage(packageName)
                    putExtra(EXTRA_SLOT_ID, nextId)
                })
                startAsForeground()
                return START_STICKY
            }
            else -> {
                prefs.keepAliveEnabled = true
                startAsForeground()
                return START_STICKY
            }
        }
    }

    private fun startAsForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(): Notification {
        val slots = prefs.loadSlots()
        val activeSlot = slots.find { it.id == prefs.activeSlotId } ?: slots.first()
        val activeCount = slots.count { it.hasSession }.coerceAtLeast(1)

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val nextIntent = Intent(this, KeepAliveService::class.java).apply {
            action = ACTION_NEXT_SLOT
        }
        val nextPending = PendingIntent.getService(
            this, 1, nextIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, KeepAliveService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this, 2, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, MultiMuseApp.KEEP_ALIVE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_panda_mark)
            .setContentTitle(getString(R.string.notif_title, activeSlot.name))
            .setContentText(getString(R.string.notif_body, activeCount))
            .setContentIntent(openPending)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, getString(R.string.notif_action_next), nextPending)
            .addAction(0, getString(R.string.notif_action_stop), stopPending)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val NOTIFICATION_ID = 2101
        const val ACTION_START = "com.multimuse.mobile.action.START_KEEP_ALIVE"
        const val ACTION_UPDATE = "com.multimuse.mobile.action.UPDATE_KEEP_ALIVE"
        const val ACTION_NEXT_SLOT = "com.multimuse.mobile.action.NEXT_SLOT"
        const val ACTION_STOP = "com.multimuse.mobile.action.STOP_KEEP_ALIVE"
        const val BROADCAST_SWITCH_SLOT = "com.multimuse.mobile.broadcast.SWITCH_SLOT"
        const val EXTRA_SLOT_ID = "extra_slot_id"

        fun startOrUpdate(context: Context) {
            val intent = Intent(context, KeepAliveService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, KeepAliveService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
