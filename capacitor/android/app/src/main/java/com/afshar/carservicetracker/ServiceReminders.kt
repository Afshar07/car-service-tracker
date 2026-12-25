package com.afshar.carservicetracker

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import android.Manifest
import android.content.pm.PackageManager

class ServiceReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED ->
                ServiceReminders.reconcile(context)
            "service-reminder-soon" -> ServiceReminders.deliver(context, "soon", intent.getStringExtra("cycle"), intent.getLongExtra("at", 0))
            "service-reminder-due" -> ServiceReminders.deliver(context, "due", intent.getStringExtra("cycle"), intent.getLongExtra("at", 0))
        }
    }
}

/** At most two inexact, one-shot alarms per service interval; no foreground work. */
internal object ServiceReminders {
    private const val CHANNEL = "service-reminders"
    private const val NOTIFICATION_ID = 4211
    private val stages = listOf("soon", "due")
    private fun prefs(context: Context) = context.getSharedPreferences("service-reminders", Context.MODE_PRIVATE)
    private fun alarms(context: Context) = context.getSystemService(AlarmManager::class.java)
    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)
    fun enabled(context: Context) = prefs(context).getBoolean("enabled", false)
    fun permitted(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        return Build.VERSION.SDK_INT < 26 || manager(context).getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    @Synchronized fun enable(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean("enabled", value).commit()
        if (!value) manager(context).cancel(NOTIFICATION_ID)
        reconcile(context)
    }

    @Synchronized fun sync(context: Context, cycle: String, soon: Long, due: Long) {
        val p = prefs(context)
        val changed = p.getString("cycle", "") != cycle
        val edit = p.edit().putString("cycle", cycle).putLong("soon", soon).putLong("due", due)
        if (changed) {
            stages.forEach { edit.remove(it + "-sent") }
            manager(context).cancel(NOTIFICATION_ID)
        }
        edit.commit()
        reconcile(context)
    }

    private fun pending(context: Context, stage: String, cycle: String = "", at: Long = 0L): PendingIntent =
        PendingIntent.getBroadcast(context, if (stage == "soon") 4212 else 4213,
            Intent(context, ServiceReminderReceiver::class.java).setAction("service-reminder-" + stage)
                .putExtra("cycle", cycle).putExtra("at", at),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    @Synchronized fun reconcile(context: Context) {
        val p = prefs(context)
        val cycle = p.getString("cycle", "") ?: ""
        val now = System.currentTimeMillis()
        stages.forEach { stage ->
            alarms(context).cancel(pending(context, stage))
            val at = p.getLong(stage, 0)
            if (!enabled(context) || !permitted(context) || cycle.isEmpty() || at <= 0 ||
                p.getBoolean(stage + "-sent", false) ||
                (stage == "soon" && (p.getBoolean("due-sent", false) || p.getLong("due", 0).let { it in 1L..now }))) return@forEach
            // Past estimates notify just once, without an exact-alarm permission.
            alarms(context).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, maxOf(now + 1000, at), pending(context, stage, cycle, at))
        }
    }

    @Synchronized fun deliver(context: Context, stage: String, cycle: String?, at: Long) {
        val p = prefs(context)
        if (!enabled(context) || !permitted(context) || cycle.isNullOrEmpty() || cycle != p.getString("cycle", "") ||
            at <= 0 || at != p.getLong(stage, 0) || p.getBoolean(stage + "-sent", false)) return
        if (stage == "soon" && (p.getBoolean("due-sent", false) || p.getLong("due", 0).let { it in 1L..System.currentTimeMillis() })) return
        if (Build.VERSION.SDK_INT >= 26) {
            manager(context).createNotificationChannel(NotificationChannel(CHANNEL, "Service reminders", NotificationManager.IMPORTANCE_DEFAULT))
        }
        val open = PendingIntent.getActivity(context, NOTIFICATION_ID, Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val title = if (stage == "soon") "Service coming up" else "Service estimated due"
        val body = if (stage == "soon") "Your estimated mileage is approaching the service interval. Check your odometer." else "Your mileage forecast reached the service interval. Check your odometer and record your service."
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(title).setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body)).setContentIntent(open)
            .setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build()
        try {
            manager(context).notify(NOTIFICATION_ID, notification)
            p.edit().putBoolean(stage + "-sent", true).commit()
        } catch (_: SecurityException) { /* permission may have been revoked */ }
    }
}
