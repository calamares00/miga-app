package org.calamares.miga.data.cook

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.provider.Settings
import androidx.core.net.toUri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.bestEffort
import org.calamares.miga.data.local.AppContext
import org.calamares.miga.resourceId

/**
 * A system alarm that posts a notification. Exact alarms are used when Android allows them;
 * otherwise the system may deliver the alarm a little late.
 */
actual object TimerAlarms {
    private const val CHANNEL_ID = "cook_timers"
    internal const val EXTRA_ID = "timer_id"
    internal const val EXTRA_NAME = "timer_name"

    actual fun set(timer: CookTimer) = scheduleAlarm(AppContext.app, timer)

    actual fun remove(id: Int) {
        val app = AppContext.app
        alarmManager(app)?.cancel(alarmIntent(app, id, ""))
        NotificationManagerCompat.from(app).cancel(notificationId(id))
    }

    /** From Android 12 the user can deny exact alarms. */
    actual fun areExact(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager(AppContext.app)?.canScheduleExactAlarms() == true

    actual fun askToBeExact() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        bestEffort {
            AppContext.app.startActivity(
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:${AppContext.app.packageName}".toUri())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    private fun alarmManager(context: Context) = context.getSystemService(AlarmManager::class.java)

    private fun notificationId(id: Int) = 7_000 + id

    private fun alarmIntent(context: Context, id: Int, name: String): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            id,
            Intent(context, CookTimerReceiver::class.java).putExtra(EXTRA_ID, id).putExtra(EXTRA_NAME, name),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun scheduleAlarm(context: Context, timer: CookTimer) {
        val manager = alarmManager(context) ?: return
        val intent = alarmIntent(context, timer.id, timer.name)
        try {
            if (areExact()) manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, timer.endsAt, intent)
            else manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, timer.endsAt, intent)
        } catch (e: SecurityException) {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, timer.endsAt, intent)
        }
    }

    /** Posts "<name> is ready" with the alarm sound; tapping it opens the app. */
    fun notifyFinished(context: Context, id: Int, name: String) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(CHANNEL_ID, L10n.str(R.string.cook_timers_channel), NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
            )
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            PendingIntent.getActivity(context, id, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_timer.resourceId)
            .setContentTitle(L10n.str(R.string.cook_timer_done_x, name.ifBlank { L10n.str(R.string.cook_timer) }))
            .setContentText(L10n.str(R.string.cook_timer_done_body))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .apply { open?.let { setContentIntent(it) } }
            .build()
        try {
            manager.notify(notificationId(id), notification)
        } catch (e: SecurityException) {
            // Notifications not allowed: the timer still shows as finished in cook mode.
        }
    }
}

/** Receives the alarm of a finished timer (see CookTimers). */
class CookTimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(TimerAlarms.EXTRA_ID, 0)
        TimerAlarms.notifyFinished(context, id, intent.getStringExtra(TimerAlarms.EXTRA_NAME).orEmpty())
    }
}
