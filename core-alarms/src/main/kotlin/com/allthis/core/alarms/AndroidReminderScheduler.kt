package com.allthis.core.alarms

import android.app.AlarmManager
import android.content.Context
import android.os.Build
import com.allthis.core.common.time.CyclePolicy
import com.allthis.core.data.AllThisData
import com.allthis.core.data.ReminderScheduler
import com.allthis.core.data.model.AlertMode
import com.allthis.core.data.model.AlertPlanner
import com.allthis.core.data.model.EventStatus

/**
 * Nodo NODE-ALM. Implementación real del contrato [ReminderScheduler] con AlarmManager.
 * - Exactas cuando Android lo permite (SCHEDULE_EXACT_ALARM); si no, inexactas y se registra en diagnóstico.
 * - Modo ALARMA usa setAlarmClock (visible en el reloj del sistema y prioritario en Doze).
 */
class AndroidReminderScheduler(private val context: Context) : ReminderScheduler {
    private val am = context.getSystemService(AlarmManager::class.java)
    private val data get() = AllThisData.get

    override fun canScheduleExact(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()

    override suspend fun scheduleEvent(eventId: Long) {
        val event = data.events.get(eventId) ?: return
        val alerts = data.events.getAlerts(eventId)
        alerts.forEach { cancelPi(AlarmContract.ACTION_FIRE_ALERT, AlarmContract.alertUri(it.id)) }
        cancelPi(AlarmContract.ACTION_ROLLOVER, AlarmContract.rolloverUri(eventId))
        if (event.status != EventStatus.ACTIVE) return
        val now = System.currentTimeMillis()
        for (p in AlertPlanner.plan(event, alerts, now)) {
            val pi = AlarmContract.broadcast(context, AlarmContract.ACTION_FIRE_ALERT, AlarmContract.alertUri(p.alertId)) {
                putExtra(AlarmContract.EXTRA_ALERT_ID, p.alertId)
                putExtra(AlarmContract.EXTRA_EVENT_ID, eventId)
                putExtra(AlarmContract.EXTRA_CYCLE, p.cycleIndex)
            }
            setAlarm(maxOf(p.triggerAt, now + 1_000), pi, p.mode == AlertMode.ALARM, eventId)
        }
        // El cambio de ciclo nunca depende de que la alarma se atienda.
        val rollover = AlarmContract.broadcast(context, AlarmContract.ACTION_ROLLOVER, AlarmContract.rolloverUri(eventId)) {
            putExtra(AlarmContract.EXTRA_EVENT_ID, eventId)
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, maxOf(event.targetAt + CyclePolicy.GRACE_MS + 60_000, now + 60_000), rollover)
    }

    override suspend fun cancelEvent(eventId: Long, alertIds: List<Long>) {
        alertIds.forEach {
            cancelPi(AlarmContract.ACTION_FIRE_ALERT, AlarmContract.alertUri(it))
            cancelPi(AlarmContract.ACTION_FIRE_SNOOZE, AlarmContract.snoozeUri(it))
            com.allthis.core.notifications.AllThisNotifications.cancel(context, AlarmContract.notificationIdForAlert(it))
        }
        cancelPi(AlarmContract.ACTION_ROLLOVER, AlarmContract.rolloverUri(eventId))
    }

    override suspend fun scheduleTask(taskId: Long) {
        val t = data.tasks.get(taskId) ?: return
        cancelPi(AlarmContract.ACTION_FIRE_TASK, AlarmContract.taskUri(taskId))
        val due = t.dueAt ?: return
        if (t.done || !t.notify) return
        val now = System.currentTimeMillis()
        if (due < now - AlertPlanner.LATE_TOLERANCE_MS) return
        val pi = AlarmContract.broadcast(context, AlarmContract.ACTION_FIRE_TASK, AlarmContract.taskUri(taskId)) {
            putExtra(AlarmContract.EXTRA_TASK_ID, taskId)
        }
        setAlarm(maxOf(due, now + 1_000), pi, alarmClock = false, ownerId = taskId)
    }

    override suspend fun cancelTask(taskId: Long) {
        cancelPi(AlarmContract.ACTION_FIRE_TASK, AlarmContract.taskUri(taskId))
        com.allthis.core.notifications.AllThisNotifications.cancel(context, AlarmContract.notificationIdForTask(taskId))
    }

    override suspend fun rescheduleAll() {
        data.events.processDueCycles()
        data.events.getActive().forEach { scheduleEvent(it.id) }
        data.tasks.pendingWithNotification().forEach { scheduleTask(it.id) }
        data.diagnostics.log("NODE-ALM", "INFO", "rescheduleAll exact=${canScheduleExact()}")
    }

    suspend fun scheduleSnooze(alertId: Long, eventId: Long, cycle: Int, minutes: Int) {
        val at = System.currentTimeMillis() + minutes * 60_000L
        val pi = AlarmContract.broadcast(context, AlarmContract.ACTION_FIRE_SNOOZE, AlarmContract.snoozeUri(alertId)) {
            putExtra(AlarmContract.EXTRA_ALERT_ID, alertId)
            putExtra(AlarmContract.EXTRA_EVENT_ID, eventId)
            putExtra(AlarmContract.EXTRA_CYCLE, cycle)
        }
        val alert = data.events.getAlert(alertId)
        setAlarm(at, pi, alert?.mode == AlertMode.ALARM, eventId)
    }

    private suspend fun setAlarm(at: Long, pi: android.app.PendingIntent, alarmClock: Boolean, ownerId: Long) {
        if (canScheduleExact()) {
            if (alarmClock) {
                val show = AlarmContract.openApp(context, android.net.Uri.parse("allthis://event/$ownerId")) {
                    putExtra(AlarmContract.EXTRA_OPEN_EVENT, ownerId)
                }
                am.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), pi)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
        } else {
            // Sin permiso de alarmas exactas: Android puede retrasar el aviso unos minutos.
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            data.diagnostics.log("NODE-ALM", "WARN", "inexact alarm used (no exact permission)")
        }
    }

    private fun cancelPi(action: String, uri: android.net.Uri) {
        AlarmContract.existingBroadcast(context, action, uri)?.let { am.cancel(it); it.cancel() }
    }
}
