package com.allthis.core.alarms

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.data.AllThisData
import com.allthis.core.data.model.AlertMode
import com.allthis.core.data.model.EventStatus
import com.allthis.core.notifications.AllThisNotifications
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Lógica de disparo y de acciones del usuario (detener, posponer, hecho). */
internal object AlarmHandler {
    private val es = Locale.forLanguageTag("es-ES")
    private val dateFmt = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM, HH:mm", es)

    /** Un módulo protegido nunca revela su contenido en avisos (pueden verse con el teléfono bloqueado o por otra persona). */
    suspend fun eventsProtected(data: AllThisData) =
        runCatching { data.access.isProtected(ModuleIds.COUNTDOWN) || data.access.isProtected(ModuleIds.CALENDAR) }.getOrDefault(false)

    private suspend fun tasksProtected(data: AllThisData) =
        runCatching { data.access.isProtected(ModuleIds.REMINDERS) || data.access.isProtected(ModuleIds.CALENDAR) }.getOrDefault(false)

    suspend fun onAlertFired(context: Context, alertId: Long, cycle: Int, isSnooze: Boolean) {
        val data = AllThisData.get
        val alert = data.events.getAlert(alertId) ?: return
        val event = data.events.get(alert.eventId) ?: return
        if (event.status != EventStatus.ACTIVE || !event.alarmsEnabled || !alert.enabled) return
        if (cycle != event.cycleIndex) return // disparo obsoleto de un ciclo anterior
        if (!isSnooze && alert.firedCycle == event.cycleIndex) return // ya disparado: evita duplicados
        if (!isSnooze) data.events.markAlertFired(alertId, event.cycleIndex)

        val prefs = data.prefs.current()
        val whenText = Instant.ofEpochMilli(event.targetAt).atZone(event.zone).format(dateFmt).replaceFirstChar { it.uppercase() }
        val atTime = alert.offset.isAtEventTime
        val hidden = eventsProtected(data)
        val title = when {
            hidden -> if (atTime) "Ha llegado un evento protegido" else "Aviso de un evento protegido"
            atTime -> "¡Ha llegado! ${event.title}"
            else -> event.title
        }
        val text = when {
            hidden -> "Abre AllThis para ver el detalle"
            atTime -> whenText
            else -> "${alert.offset.describe().replaceFirstChar { it.uppercase() }} · $whenText"
        }
        val isAlarm = alert.mode == AlertMode.ALARM
        val nid = AlarmContract.notificationIdForAlert(alertId)
        val open = AlarmContract.openApp(context, android.net.Uri.parse("allthis://event/${event.id}")) {
            putExtra(AlarmContract.EXTRA_OPEN_EVENT, event.id)
        }
        val extras: Intent.() -> Unit = {
            putExtra(AlarmContract.EXTRA_ALERT_ID, alertId)
            putExtra(AlarmContract.EXTRA_EVENT_ID, event.id)
            putExtra(AlarmContract.EXTRA_CYCLE, event.cycleIndex)
        }
        val stop = AlarmContract.actionBroadcast(context, AlarmContract.ACTION_STOP, android.net.Uri.parse("allthis://stop/$alertId"), extras)
        val snooze = AlarmContract.actionBroadcast(context, AlarmContract.ACTION_SNOOZE, android.net.Uri.parse("allthis://snoozeaction/$alertId"), extras)
        val fullScreen = if (isAlarm && canUseFullScreen(context)) {
            PendingIntent.getActivity(
                context, 0,
                Intent(context, AlarmActivity::class.java).setData(android.net.Uri.parse("allthis://alarm/$alertId")).apply(extras)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        } else null
        val shown = AllThisNotifications.show(
            context,
            AllThisNotifications.Content(
                id = nid, title = title, text = text, alarm = isAlarm, vibrate = alert.vibrate, soundUri = alert.soundUri,
                contentIntent = if (isAlarm && fullScreen != null) fullScreen else open,
                fullScreenIntent = fullScreen,
                actions = listOf(
                    AllThisNotifications.Action("Detener", stop),
                    AllThisNotifications.Action("Posponer ${prefs.snoozeMinutes} min", snooze),
                ),
                hideOnLockScreen = prefs.hideSensitiveOnLockScreen,
                category = androidx.core.app.NotificationCompat.CATEGORY_EVENT,
            ),
        )
        data.diagnostics.log("NODE-ALM", if (shown) "INFO" else "WARN", "alert #$alertId fired cycle=$cycle snooze=$isSnooze shown=$shown")
    }

    suspend fun onTaskFired(context: Context, taskId: Long) {
        val data = AllThisData.get
        val t = data.tasks.get(taskId) ?: return
        if (t.done || !t.notify) return
        val prefs = data.prefs.current()
        val hidden = tasksProtected(data)
        val uri = { a: String -> android.net.Uri.parse("allthis://$a/$taskId") }
        val extras: Intent.() -> Unit = { putExtra(AlarmContract.EXTRA_TASK_ID, taskId) }
        val shown = AllThisNotifications.show(
            context,
            AllThisNotifications.Content(
                id = AlarmContract.notificationIdForTask(taskId),
                title = if (hidden) "Recordatorio protegido" else t.title,
                text = if (hidden) "Abre AllThis para ver el detalle" else if (t.notes.isNotBlank()) t.notes else "Recordatorio",
                alarm = false, vibrate = true, soundUri = null,
                contentIntent = AlarmContract.openApp(context, uri("tasks")) { putExtra(AlarmContract.EXTRA_OPEN_TASKS, true) },
                actions = listOf(
                    AllThisNotifications.Action("Hecho", AlarmContract.actionBroadcast(context, AlarmContract.ACTION_TASK_DONE, uri("taskdone"), extras)),
                    AllThisNotifications.Action("Posponer ${prefs.snoozeMinutes} min", AlarmContract.actionBroadcast(context, AlarmContract.ACTION_TASK_SNOOZE, uri("tasksnooze"), extras)),
                ),
                hideOnLockScreen = prefs.hideSensitiveOnLockScreen,
            ),
        )
        data.diagnostics.log("NODE-REM", if (shown) "INFO" else "WARN", "task #$taskId fired shown=$shown")
    }

    /**
     * DETENER: cierra la notificación y, si es el aviso del momento exacto y el objetivo ya llegó,
     * cierra el ciclo (recurrente → siguiente ciclo con cápsula vacía; único → completado).
     * Detener un aviso anticipado no afecta al ciclo.
     */
    suspend fun stop(context: Context, alertId: Long, eventId: Long) {
        AllThisNotifications.cancel(context, AlarmContract.notificationIdForAlert(alertId))
        val alert = AllThisData.get.events.getAlert(alertId)
        if (alert?.offset?.isAtEventTime == true) AllThisData.get.events.stopAlarm(eventId)
    }

    /** POSPONER: nunca avanza el ciclo. */
    suspend fun snooze(context: Context, alertId: Long, eventId: Long, cycle: Int) {
        AllThisNotifications.cancel(context, AlarmContract.notificationIdForAlert(alertId))
        val minutes = AllThisData.get.prefs.current().snoozeMinutes
        AndroidReminderScheduler(context).scheduleSnooze(alertId, eventId, cycle, minutes)
    }

    fun canUseFullScreen(context: Context): Boolean =
        Build.VERSION.SDK_INT < 34 || context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
}
