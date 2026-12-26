package com.rigelcompanion

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        LocalStore(context).getEvents()
            .filter { it.timeMillis > System.currentTimeMillis() }
            .forEach { scheduleEvent(context, it) }
        LocalStore(context).getBirthdays()
            .forEach { scheduleBirthdayReminder(context, it) }
    }
}
