package com.example.notifications

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.telecom.ActiveCallActivity

object CallNotificationManager {
    const val CHANNEL_INCOMING = "channel_incoming_calls"
    const val CHANNEL_ACTIVE = "channel_active_calls"
    const val CHANNEL_SIP_BG = "channel_sip_background"
    const val CHANNEL_REMINDERS = "channel_call_reminders"

    const val NOTIFICATION_ID_CALL = 4101
    const val NOTIFICATION_ID_SIP_BG = 4102

    const val ACTION_ANSWER_CALL = "com.aistudio.universalsoftphone.ACTION_ANSWER"
    const val ACTION_REJECT_CALL = "com.aistudio.universalsoftphone.ACTION_REJECT"
    const val ACTION_HANGUP_CALL = "com.aistudio.universalsoftphone.ACTION_HANGUP"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return

        val ringtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        val incoming = NotificationChannel(
            CHANNEL_INCOMING,
            context.getString(R.string.notification_channel_incoming_calls),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            setSound(
                ringtoneUri,
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            enableVibration(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val active = NotificationChannel(
            CHANNEL_ACTIVE,
            context.getString(R.string.notification_channel_active_calls),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setSound(null, null)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val sipBg = NotificationChannel(
            CHANNEL_SIP_BG,
            context.getString(R.string.notification_channel_sip_service),
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            setSound(null, null)
        }

        val reminders = NotificationChannel(
            CHANNEL_REMINDERS,
            context.getString(R.string.notification_channel_reminders),
            NotificationManager.IMPORTANCE_HIGH
        )

        nm.createNotificationChannels(listOf(incoming, active, sipBg, reminders))
    }

    fun buildActiveOrIncomingCallNotification(
        context: Context,
        title: String,
        subtitle: String,
        isIncoming: Boolean
    ): Notification {
        ensureChannels(context)
        val fullScreenIntent = Intent(context, ActiveCallActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val fullScreenPi = PendingIntent.getActivity(
            context,
            100,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(
            context,
            if (isIncoming) CHANNEL_INCOMING else CHANNEL_ACTIVE
        )
            .setSmallIcon(R.mipmap.ic_launcher_round)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(if (isIncoming) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_LOW)
            .setContentIntent(fullScreenPi)

        if (isIncoming) {
            builder.setFullScreenIntent(fullScreenPi, true)
            val answerPi = PendingIntent.getBroadcast(
                context,
                101,
                Intent(ACTION_ANSWER_CALL).setPackage(context.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val rejectPi = PendingIntent.getBroadcast(
                context,
                102,
                Intent(ACTION_REJECT_CALL).setPackage(context.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Answer", answerPi)
            builder.addAction(0, "Decline", rejectPi)
        } else {
            val hangupPi = PendingIntent.getBroadcast(
                context,
                103,
                Intent(ACTION_HANGUP_CALL).setPackage(context.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "End Call", hangupPi)
        }

        return builder.build()
    }

    fun showCallNotification(context: Context, title: String, subtitle: String, isIncoming: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.notify(NOTIFICATION_ID_CALL, buildActiveOrIncomingCallNotification(context, title, subtitle, isIncoming))
    }

    fun cancelCallNotification(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.cancel(NOTIFICATION_ID_CALL)
    }

    fun scheduleReminderNotification(
        context: Context,
        reminderId: Long,
        contactName: String,
        number: String,
        note: String,
        triggerAtMs: Long
    ) {
        ensureChannels(context)
        val intent = Intent(context, CallReminderReceiver::class.java).apply {
            putExtra("reminder_id", reminderId.toInt())
            putExtra("contact_name", contactName)
            putExtra("number", number)
            putExtra("note", note)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            reminderId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        alarmManager?.set(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
    }

    fun showReminderFired(context: Context, id: Int, contactName: String, number: String, note: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannels(context)
        val openPi = PendingIntent.getActivity(
            context,
            id,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(R.mipmap.ic_launcher_round)
            .setContentTitle("Call Reminder: ${contactName.ifBlank { number }}")
            .setContentText(note.ifBlank { "Tap to call $number" })
            .setAutoCancel(true)
            .setContentIntent(openPi)
            .build()
        context.getSystemService(NotificationManager::class.java)?.notify(5000 + id, notification)
    }
}
