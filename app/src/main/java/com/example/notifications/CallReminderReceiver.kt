package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class CallReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra("reminder_id", 1)
        val name = intent.getStringExtra("contact_name").orEmpty()
        val number = intent.getStringExtra("number").orEmpty()
        val note = intent.getStringExtra("note").orEmpty()
        CallNotificationManager.showReminderFired(context, id, name, number, note)
    }
}
