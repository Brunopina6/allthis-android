package com.allthis.core.alarms

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Identidad estable de cada PendingIntent mediante URI de datos:
 * reprogramar sustituye la alarma anterior en lugar de duplicarla.
 */
internal object AlarmContract {
    const val ACTION_FIRE_ALERT = "com.allthis.alarm.FIRE_ALERT"
    const val ACTION_FIRE_SNOOZE = "com.allthis.alarm.FIRE_SNOOZE"
    const val ACTION_FIRE_TASK = "com.allthis.alarm.FIRE_TASK"
    const val ACTION_ROLLOVER = "com.allthis.alarm.ROLLOVER"
    const val ACTION_FIRE_NAG = "com.allthis.alarm.FIRE_NAG"
    const val ACTION_FIRE_SUMMARY = "com.allthis.alarm.FIRE_SUMMARY"

    const val ACTION_STOP = "com.allthis.alarm.STOP"
    const val ACTION_SNOOZE = "com.allthis.alarm.SNOOZE"
    const val ACTION_TASK_DONE = "com.allthis.alarm.TASK_DONE"
    const val ACTION_TASK_SNOOZE = "com.allthis.alarm.TASK_SNOOZE"
    const val ACTION_TASK_PAUSE = "com.allthis.alarm.TASK_PAUSE"

    const val EXTRA_ALERT_ID = "alert_id"
    const val EXTRA_EVENT_ID = "event_id"
    const val EXTRA_TASK_ID = "task_id"
    const val EXTRA_CYCLE = "cycle"
    const val EXTRA_SUMMARY = "summary"

    /** Extras que entiende la Activity principal para abrir el elemento original. */
    const val EXTRA_OPEN_EVENT = "com.allthis.OPEN_EVENT"
    const val EXTRA_OPEN_TASKS = "com.allthis.OPEN_TASKS"

    fun alertUri(alertId: Long) = Uri.parse("allthis://alert/$alertId")
    fun snoozeUri(alertId: Long) = Uri.parse("allthis://snooze/$alertId")
    fun taskUri(taskId: Long) = Uri.parse("allthis://task/$taskId")
    fun rolloverUri(eventId: Long) = Uri.parse("allthis://rollover/$eventId")
    fun nagUri(taskId: Long) = Uri.parse("allthis://nag/$taskId")
    fun summaryUri(kind: String) = Uri.parse("allthis://summary/$kind")

    fun notificationIdForAlert(alertId: Long) = 100_000 + (alertId % 800_000).toInt()
    fun notificationIdForTask(taskId: Long) = 1_000_000 + (taskId % 800_000).toInt()
    fun notificationIdForSummary(kind: String) = if (kind == "MORNING") 2_000_001 else 2_000_002

    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    fun broadcast(context: Context, action: String, uri: Uri, extras: Intent.() -> Unit = {}): PendingIntent =
        PendingIntent.getBroadcast(context, 0, Intent(context, AlarmReceiver::class.java).setAction(action).setData(uri).apply(extras), FLAGS)

    fun actionBroadcast(context: Context, action: String, uri: Uri, extras: Intent.() -> Unit = {}): PendingIntent =
        PendingIntent.getBroadcast(context, 0, Intent(context, AlarmActionReceiver::class.java).setAction(action).setData(uri).apply(extras), FLAGS)

    fun existingBroadcast(context: Context, action: String, uri: Uri): PendingIntent? =
        PendingIntent.getBroadcast(context, 0, Intent(context, AlarmReceiver::class.java).setAction(action).setData(uri), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)

    fun openApp(context: Context, uri: Uri, extras: Intent.() -> Unit): PendingIntent {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: Intent(Intent.ACTION_MAIN).setPackage(context.packageName)
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        launch.data = uri
        launch.apply(extras)
        return PendingIntent.getActivity(context, 0, launch, FLAGS)
    }
}
