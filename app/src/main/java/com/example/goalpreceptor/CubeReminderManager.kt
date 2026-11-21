package com.example.goalpreceptor

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import com.example.goalpreceptor.cube.Cube
import com.example.goalpreceptor.cube.CubeEngine
import com.example.goalpreceptor.cube.LocalCubeEngine
import com.example.goalpreceptor.cube.ReminderType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

internal data class CubeReminder(
    val cubeId: String,
    val title: String,
    val label: String,
    val at: Instant,
    val type: ReminderType,
    val contact: String?,
    val deadlineAlert: Boolean = false,
) {
    fun alarmKey(zone: ZoneId): String = if (deadlineAlert) "deadline:${at.atZone(zone).toLocalDate()}" else cubeId
    val notificationTag: String get() = if (deadlineAlert) "deadline:$cubeId" else cubeId
    companion object {
        fun from(cube: Cube): CubeReminder? {
            val details = cube.details
            val at = details.reminder ?: return null
            if (details.done || details.archived) return null
            return CubeReminder(cube.id, details.title, details.label, at, details.reminderType, details.reminderContact)
        }
        fun deadline(cube: Cube, zone: ZoneId): CubeReminder? {
            val details = cube.details
            val morning = details.deadlineMorning(zone) ?: return null
            return CubeReminder(cube.id, details.title, details.label, morning, ReminderType.Notification, null, deadlineAlert = true)
        }

    }
}

internal object CubeReminderManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val scheduled = mutableMapOf<String, CubeReminder>()

    fun observe(context: Context, engine: CubeEngine) {
        scope.launch {
            engine.cubes.collect { refresh(context, engine) }
        }
    }

    fun notificationsAllowed(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED &&
            context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()

    fun exactAlarmsAllowed(context: Context): Boolean =
        context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    fun fullScreenAllowed(context: Context): Boolean =
        context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

    @Synchronized
    fun refresh(context: Context, engine: CubeEngine, reset: Boolean = false) {
        val alarm = context.getSystemService(AlarmManager::class.java)
        val preferences = context.getSharedPreferences("cube_reminders", Context.MODE_PRIVATE)
        val previouslyScheduled = preferences.getStringSet("scheduled", emptySet()).orEmpty()
        val notifications = notificationsAllowed(context)
        val exact = exactAlarmsAllowed(context)
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val today = now.atZone(zone).toLocalDate()
        val reminders = if (notifications && exact) {
            engine.cubes.value.flatMap { cube ->
                listOfNotNull(CubeReminder.from(cube), CubeReminder.deadline(cube, zone))
            }.filter { reminder ->
                (reminder.at.isAfter(now) ||
                    (reminder.deadlineAlert && reminder.alarmKey(zone) in previouslyScheduled &&
                        reminder.at.atZone(zone).toLocalDate() == today)) &&
                    (reminder.type != ReminderType.ContactCall || !reminder.contact.isNullOrBlank())
            }.associateBy { it.alarmKey(zone) }
        } else emptyMap()

        (previouslyScheduled - reminders.keys).forEach { id ->
            alarmIntent(context, id, create = false)?.let(alarm::cancel)
            scheduled.remove(id)
        }
        val successful = mutableSetOf<String>()
        for ((id, reminder) in reminders) {
            if (!reminder.at.isAfter(now) || (!reset && scheduled[id] == reminder)) {
                successful.add(id)
                continue
            }
            val request = requireNotNull(alarmIntent(context, id, create = true))
            try {
                val trigger = reminder.at.toEpochMilli()
                alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, request)
                scheduled[id] = reminder
                successful.add(id)
            } catch (_: SecurityException) {
                scheduled.remove(id)
                alarm.cancel(request)
            }
        }
        preferences.edit().putStringSet("scheduled", successful).apply()
    }

    private fun alarmIntent(context: Context, key: String, create: Boolean): PendingIntent? {
        val deadline = key.startsWith("deadline:")
        val id = if (deadline) key.removePrefix("deadline:") else key
        return PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, CubeReminderReceiver::class.java)
                .setAction(if (deadline) CubeReminderReceiver.DELIVER_DEADLINE else CubeReminderReceiver.DELIVER)
                .setData(Uri.Builder().scheme("goalpreceptor").authority("reminder").appendPath(id).build()),
            PendingIntent.FLAG_IMMUTABLE or (if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE),
        )
    }

    fun deliver(context: Context, reminder: CubeReminder) {
        if (!notificationsAllowed(context)) return
        if (reminder.type == ReminderType.ContactCall && reminder.contact.isNullOrBlank()) return
        val now = Instant.now()
        if (reminder.at.isAfter(now)) return
        if (reminder.deadlineAlert) {
            val zone = ZoneId.systemDefault()
            if (reminder.at.atZone(zone).toLocalDate() != now.atZone(zone).toLocalDate()) return
        }
        val manager = context.getSystemService(NotificationManager::class.java)
        val channelId = if (reminder.deadlineAlert) "cube_deadline_alerts" else "cube_reminder_${reminder.type.name}"
        val channel = NotificationChannel(
            channelId,
            context.getString(if (reminder.deadlineAlert) R.string.deadline_alert_channel else reminder.type.label),
            if (reminder.type == ReminderType.Notification) NotificationManager.IMPORTANCE_DEFAULT
            else NotificationManager.IMPORTANCE_HIGH,
        )
        val soundType = when (reminder.type) {
            ReminderType.Notification -> RingtoneManager.TYPE_NOTIFICATION
            ReminderType.Alarm -> RingtoneManager.TYPE_ALARM
            ReminderType.ContactCall -> RingtoneManager.TYPE_RINGTONE
        }
        val usage = when (reminder.type) {
            ReminderType.Notification -> AudioAttributes.USAGE_NOTIFICATION
            ReminderType.Alarm -> AudioAttributes.USAGE_ALARM
            ReminderType.ContactCall -> AudioAttributes.USAGE_NOTIFICATION_RINGTONE
        }
        channel.setSound(RingtoneManager.getDefaultUri(soundType), AudioAttributes.Builder().setUsage(usage).build())
        manager.createNotificationChannel(channel)
        val launch = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val summary = "${reminder.title} · ${reminder.label}"
        val notification = Notification.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(if (reminder.type == ReminderType.ContactCall) {
                reminder.contact.orEmpty()
            } else summary)
            .setContentText(when {
                reminder.deadlineAlert -> context.getString(R.string.deadline_alert_message)
                reminder.type == ReminderType.ContactCall -> null
                else -> context.getString(reminder.type.label)
            })
            .setCategory(if (reminder.type == ReminderType.Alarm) Notification.CATEGORY_ALARM else Notification.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(launch)
        if (reminder.type == ReminderType.ContactCall) {
            val open = callIntent(context, reminder, "show")
            val answer = callIntent(context, reminder, "answer")
            val decline = PendingIntent.getBroadcast(
                context, 0, Intent(context, CubeReminderReceiver::class.java)
                    .setAction(CubeReminderReceiver.DECLINE).setData(callUri(reminder.cubeId, "decline")),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val caller = Person.Builder().setName(
                reminder.contact.orEmpty(),
            ).build()
            notification.setStyle(Notification.CallStyle.forIncomingCall(caller, decline, answer))
                .setCategory(Notification.CATEGORY_CALL)
                .setContentIntent(open)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setTimeoutAfter(45_000)
            if (fullScreenAllowed(context)) notification.setFullScreenIntent(open, true)
        }
        try {
            manager.notify(reminder.notificationTag, 1, notification.build())
        } catch (_: SecurityException) {
            // Notification access can change after the permission check.
        }
    }
    private fun callIntent(context: Context, reminder: CubeReminder, action: String): PendingIntent =
        PendingIntent.getActivity(
            context, 0, Intent(context, CubeCallActivity::class.java)
                .setData(callUri(reminder.cubeId, action))
                .putExtra("contact", reminder.contact)
                .putExtra("title", reminder.title)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun callUri(id: String, action: String): Uri =
        Uri.Builder().scheme("goalpreceptor").authority("call").appendPath(action).appendPath(id).build()

}

internal val ReminderType.label: Int
    get() = when (this) {
        ReminderType.Notification -> R.string.reminder_notification
        ReminderType.Alarm -> R.string.reminder_alarm
        ReminderType.ContactCall -> R.string.reminder_contact_call
    }

class CubeReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == DECLINE) {
            context.getSystemService(NotificationManager::class.java).cancel(intent.data?.lastPathSegment, 1)
            return
        }
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val engine = LocalCubeEngine.open(context)
                when (intent.action) {
                    DELIVER -> {
                        val reminder = intent.data?.lastPathSegment?.let(engine::findCube)?.let(CubeReminder::from)
                        if (reminder != null) CubeReminderManager.deliver(context, reminder)
                    }
                    DELIVER_DEADLINE -> {
                        val zone = ZoneId.systemDefault()
                        val day = LocalDate.now(zone)
                        if (intent.data?.lastPathSegment == day.toString()) {
                            engine.cubes.value.forEach { cube ->
                                val reminder = CubeReminder.deadline(cube, zone)
                                if (reminder != null && reminder.at.atZone(zone).toLocalDate() == day) {
                                    CubeReminderManager.deliver(context, reminder)
                                }
                            }
                        }
                    }
                    else -> CubeReminderManager.refresh(context, engine, reset = true)
                }
            } catch (failure: Exception) {
                android.util.Log.w("CubeReminderReceiver", "Could not process cube reminder", failure)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val DECLINE = "com.example.goalpreceptor.DECLINE_CUBE_REMINDER"
        const val DELIVER_DEADLINE = "com.example.goalpreceptor.DELIVER_CUBE_DEADLINE"
        const val DELIVER = "com.example.goalpreceptor.DELIVER_CUBE_REMINDER"
    }
}
