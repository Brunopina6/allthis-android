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
import com.allthis.core.data.model.TaskItem
import com.allthis.core.data.repository.SummaryKind
import com.allthis.core.organize.Nag
import com.allthis.core.organize.Persistence
import com.allthis.core.organize.QuietHours
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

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
        val now = System.currentTimeMillis()
        val due = t.dueAt
        val overdue = due != null && due < now - AlertPlanner.LATE_TOLERANCE_MS
        val nagging = due != null && overdue && !t.done && t.notify && t.persistent && !t.nagPaused
        if (!nagging) cancelPi(AlarmContract.ACTION_FIRE_NAG, AlarmContract.nagUri(taskId))
        if (due == null || t.done || !t.notify) return
        if (overdue) {
            // Ya pasó su hora: si insiste, se retoma la repetición pendiente (tras reiniciar el móvil, p. ej.).
            if (nagging && AlarmContract.existingBroadcast(context, AlarmContract.ACTION_FIRE_NAG, AlarmContract.nagUri(taskId)) == null) resumeNag(t)
            return
        }
        val pi = AlarmContract.broadcast(context, AlarmContract.ACTION_FIRE_TASK, AlarmContract.taskUri(taskId)) {
            putExtra(AlarmContract.EXTRA_TASK_ID, taskId)
        }
        setAlarm(maxOf(due, now + 1_000), pi, alarmClock = false, ownerId = taskId)
    }

    override suspend fun cancelTask(taskId: Long) {
        cancelPi(AlarmContract.ACTION_FIRE_TASK, AlarmContract.taskUri(taskId))
        cancelPi(AlarmContract.ACTION_FIRE_NAG, AlarmContract.nagUri(taskId))
        com.allthis.core.notifications.AllThisNotifications.cancel(context, AlarmContract.notificationIdForTask(taskId))
    }

    override suspend fun rescheduleAll() {
        data.events.processDueCycles()
        data.events.getActive().forEach { scheduleEvent(it.id) }
        data.tasks.pendingWithNotification().forEach { scheduleTask(it.id) }
        runCatching { scheduleSummaries() }
        data.diagnostics.log("NODE-ALM", "INFO", "rescheduleAll exact=${canScheduleExact()}")
    }

    private suspend fun quiet(): QuietHours? = data.prefs.current().let { if (it.quietEnabled) QuietHours(it.quietStart, it.quietEnd) else null }

    private fun persistence(t: TaskItem) = Persistence(t.nagMinutes ?: 60, t.nagMax, t.nagEscalate)

    private fun local(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDateTime()
    private fun millis(d: LocalDateTime) = d.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private suspend fun setNag(taskId: Long, at: LocalDateTime) {
        val pi = AlarmContract.broadcast(context, AlarmContract.ACTION_FIRE_NAG, AlarmContract.nagUri(taskId)) {
            putExtra(AlarmContract.EXTRA_TASK_ID, taskId)
        }
        setAlarm(maxOf(millis(at), System.currentTimeMillis() + 1_000), pi, alarmClock = false, ownerId = taskId)
    }

    /**
     * Tras mostrar el aviso de una tarea que insiste, programa la siguiente repetición. Al llegar al límite marca la
     * tarea como agotada (nagMax + 1) para que ningún reinicio ni mantenimiento la vuelva a encender: sin bucles.
     */
    suspend fun nagAfterFire(t: TaskItem) {
        if (t.done || !t.notify || !t.persistent || t.nagPaused || t.nagCount > t.nagMax) return
        val at = Nag.next(local(System.currentTimeMillis()), persistence(t), t.nagCount, quiet())
        if (at == null) { data.tasks.setNagCount(t.id, t.nagMax + 1); return }
        setNag(t.id, at)
        data.tasks.setNagCount(t.id, t.nagCount + 1)
    }

    private suspend fun resumeNag(t: TaskItem) {
        if (t.nagCount > t.nagMax) return
        val at = Nag.next(local(System.currentTimeMillis()), persistence(t), (t.nagCount - 1).coerceAtLeast(0), quiet()) ?: return
        setNag(t.id, at)
        if (t.nagCount == 0) data.tasks.setNagCount(t.id, 1)
    }

    /** Programa el resumen de la mañana y el de la noche (o los quita si están apagados). Inexacto: unos minutos dan igual. */
    override suspend fun scheduleSummaries() {
        val p = data.prefs.current()
        for (kind in SummaryKind.entries) {
            val (on, minute) = if (kind == SummaryKind.MORNING) p.summaryMorning to p.summaryMorningMinute else p.summaryEvening to p.summaryEveningMinute
            val uri = AlarmContract.summaryUri(kind.name)
            cancelPi(AlarmContract.ACTION_FIRE_SUMMARY, uri)
            if (!on) continue
            val now = LocalDateTime.now()
            var at = now.toLocalDate().atTime(LocalTime.of(minute / 60, minute % 60))
            if (!at.isAfter(now.plusSeconds(30))) at = at.plusDays(1)
            val pi = AlarmContract.broadcast(context, AlarmContract.ACTION_FIRE_SUMMARY, uri) { putExtra(AlarmContract.EXTRA_SUMMARY, kind.name) }
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis(at), pi)
        }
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
