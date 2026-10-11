package com.germanflow.app.core

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.germanflow.app.R
import com.germanflow.app.ui.i18n.Strings
import java.util.Calendar

/**
 * Daily study reminder — inexact repeating alarm (no SCHEDULE_EXACT_ALARM
 * permission needed, battery-kind). Alarms are cleared on reboot; the
 * next app open re-arms them (HomeViewModel/ProfileViewModel call
 * [schedule] when the preference is on).
 */
object ReminderScheduler {
    private const val REQUEST_CODE = 4711
    const val CHANNEL_ID = "reminders"

    private fun pendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, ReminderReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    fun schedule(context: Context, hour: Int, minute: Int) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val first = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        alarmManager.setRepeating(
            AlarmManager.RTC_WAKEUP,
            first.timeInMillis,
            AlarmManager.INTERVAL_DAY,
            pendingIntent(context)
        )
    }

    fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(pendingIntent(context))
    }
}

/** Fires daily → posts the study nudge. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        runCatching {
            // Not a composable, so no LocalStrings — this is the one place
            // in the app that has to read the string table by hand. It was
            // hardcoded German, which meant an English UI fired a German
            // notification: chrome belongs to the app's language, not the
            // lesson's.
            val reminder = Strings.load(context).reminder
            val notification = NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_flame)
                .setContentTitle(reminder.title)
                .setContentText(reminder.body)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            NotificationManagerCompat.from(context).notify(1001, notification)
        }.onFailure { Logger.w("Reminder", "notify failed: ${it.message}") }
    }
}

/** Create the notification channel once (API 26+, our minSdk). */
fun createReminderChannel(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        // Channel name/description are shown verbatim in system settings,
        // so they come from the string table too — a half-translated
        // notification is not really translated.
        val reminder = Strings.load(context).reminder
        val channel = android.app.NotificationChannel(
            ReminderScheduler.CHANNEL_ID,
            reminder.channelName,
            android.app.NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = reminder.channelDescription
        }
        context.getSystemService(android.app.NotificationManager::class.java)
            ?.createNotificationChannel(channel)
    }
}
