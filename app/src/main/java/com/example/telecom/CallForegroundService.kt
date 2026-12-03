package com.example.telecom

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.R
import com.example.notifications.CallNotificationManager

class CallForegroundService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        CallNotificationManager.ensureChannels(this)
        val mode = intent?.getStringExtra(EXTRA_MODE) ?: MODE_ACTIVE_CALL
        val title = intent?.getStringExtra(EXTRA_TITLE) ?: "Universal Softphone"
        val subtitle = intent?.getStringExtra(EXTRA_SUBTITLE) ?: "Call session active"
        val isIncoming = intent?.getBooleanExtra(EXTRA_INCOMING, false) ?: false

        val notification = if (mode == MODE_SIP_LISTENER) {
            NotificationCompat.Builder(this, CallNotificationManager.CHANNEL_SIP_BG)
                .setSmallIcon(R.mipmap.ic_launcher_round)
                .setContentTitle(title)
                .setContentText(subtitle)
                .setOngoing(true)
                .build()
        } else {
            CallNotificationManager.buildActiveOrIncomingCallNotification(this, title, subtitle, isIncoming)
        }

        val notifId = if (mode == MODE_SIP_LISTENER) {
            CallNotificationManager.NOTIFICATION_ID_SIP_BG
        } else {
            CallNotificationManager.NOTIFICATION_ID_CALL
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(notifId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL)
        } else {
            startForeground(notifId, notification)
        }

        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        return START_STICKY
    }

    companion object {
        const val EXTRA_MODE = "extra_mode"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_SUBTITLE = "extra_subtitle"
        const val EXTRA_INCOMING = "extra_incoming"
        const val MODE_ACTIVE_CALL = "active_call"
        const val MODE_SIP_LISTENER = "sip_listener"
        const val ACTION_STOP = "com.aistudio.universalsoftphone.STOP_FGS"

        fun startForCall(context: Context, title: String, subtitle: String, isIncoming: Boolean) {
            val intent = Intent(context, CallForegroundService::class.java).apply {
                putExtra(EXTRA_MODE, MODE_ACTIVE_CALL)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_SUBTITLE, subtitle)
                putExtra(EXTRA_INCOMING, isIncoming)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun startForSipListener(context: Context, subtitle: String) {
            val intent = Intent(context, CallForegroundService::class.java).apply {
                putExtra(EXTRA_MODE, MODE_SIP_LISTENER)
                putExtra(EXTRA_TITLE, "SIP Listener Active")
                putExtra(EXTRA_SUBTITLE, subtitle)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, CallForegroundService::class.java))
        }
    }
}
