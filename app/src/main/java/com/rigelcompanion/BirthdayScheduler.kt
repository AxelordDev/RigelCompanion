package com.rigelcompanion

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import java.util.Calendar

private const val EXTRA_BIRTHDAY_ID = "birthday_id"

fun scheduleBirthdayReminder(context: Context, birthday: CompanionBirthday) {
    val pendingIntent = birthdayPendingIntent(
        context,
        birthday.id,
        PendingIntent.FLAG_UPDATE_CURRENT,
    ) ?: return
    context.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(
        AlarmManager.RTC_WAKEUP,
        nextBirthdayReminderTime(birthday, System.currentTimeMillis()),
        pendingIntent,
    )
}

fun cancelBirthdayReminder(context: Context, birthday: CompanionBirthday) {
    val pendingIntent = birthdayPendingIntent(
        context,
        birthday.id,
        PendingIntent.FLAG_NO_CREATE,
    ) ?: return
    context.getSystemService(AlarmManager::class.java).cancel(pendingIntent)
    pendingIntent.cancel()
}

fun birthdayDateForYear(birthday: CompanionBirthday, year: Int): Calendar =
    Calendar.getInstance().apply {
        set(year, birthday.month - 1, 1, 0, 0, 0)
        set(Calendar.MILLISECOND, 0)
        set(
            Calendar.DAY_OF_MONTH,
            birthday.day.coerceAtMost(getActualMaximum(Calendar.DAY_OF_MONTH)),
        )
    }

private fun nextBirthdayReminderTime(birthday: CompanionBirthday, nowMillis: Long): Long {
    val now = Calendar.getInstance().apply { timeInMillis = nowMillis }
    var year = now.get(Calendar.YEAR)
    while (true) {
        val birthdayDate = birthdayDateForYear(birthday, year).apply {
            set(Calendar.HOUR_OF_DAY, 9)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
        }
        birthdayDate.add(Calendar.DAY_OF_MONTH, -1)
        if (birthdayDate.timeInMillis > nowMillis) return birthdayDate.timeInMillis
        year++
    }
}

private fun birthdayPendingIntent(
    context: Context,
    birthdayId: String,
    flag: Int,
): PendingIntent? {
    val intent = Intent(context, BirthdayReceiver::class.java).apply {
        data = Uri.parse("rigelcompanion://birthday/$birthdayId")
        putExtra(EXTRA_BIRTHDAY_ID, birthdayId)
    }
    val immutableFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        PendingIntent.FLAG_IMMUTABLE
    } else 0
    return PendingIntent.getBroadcast(
        context,
        birthdayId.hashCode(),
        intent,
        flag or immutableFlag,
    )
}

class BirthdayReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val birthdayId = intent.getStringExtra(EXTRA_BIRTHDAY_ID) ?: return
        val birthday = LocalStore(context).getBirthday(birthdayId) ?: return
        val openApp = PendingIntent.getActivity(
            context,
            birthdayId.hashCode(),
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0,
        )
        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, MainActivity.CHANNEL_REMINDERS)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Mañana es el cumpleaños de ${birthday.name}")
            .setContentText("No olvides felicitarle.")
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .build()

        context.getSystemService(NotificationManager::class.java)
            .notify(birthdayId.hashCode(), notification)
        scheduleBirthdayReminder(context, birthday)
    }
}
