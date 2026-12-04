package com.allthis.core.alarms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.allthis.core.data.AllThisData
import com.allthis.core.notifications.AllThisNotifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/** Ejecuta trabajo suspendido dentro de la ventana permitida a un BroadcastReceiver. */
private fun BroadcastReceiver.runAsync(block: suspend () -> Unit) {
    val pending = goAsync()
    receiverScope.launch {
        try {
            block()
        } catch (t: Throwable) {
            runCatching { AllThisData.get.diagnostics.log("NODE-ALM", "ERROR", "receiver: ${t::class.java.simpleName}") }
        } finally {
            pending.finish()
        }
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = runAsync {
        val alertId = intent.getLongExtra(AlarmContract.EXTRA_ALERT_ID, -1)
        val cycle = intent.getIntExtra(AlarmContract.EXTRA_CYCLE, -1)
        when (intent.action) {
            AlarmContract.ACTION_FIRE_ALERT -> AlarmHandler.onAlertFired(context, alertId, cycle, isSnooze = false)
            AlarmContract.ACTION_FIRE_SNOOZE -> AlarmHandler.onAlertFired(context, alertId, cycle, isSnooze = true)
            AlarmContract.ACTION_FIRE_TASK, AlarmContract.ACTION_FIRE_NAG -> AlarmHandler.onTaskFired(context, intent.getLongExtra(AlarmContract.EXTRA_TASK_ID, -1))
            AlarmContract.ACTION_FIRE_SUMMARY -> AlarmHandler.showSummary(context, intent.getStringExtra(AlarmContract.EXTRA_SUMMARY))
            AlarmContract.ACTION_ROLLOVER -> {
                AllThisData.get.events.processDueCycles()
            }
        }
    }
}

class AlarmActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = runAsync {
        val alertId = intent.getLongExtra(AlarmContract.EXTRA_ALERT_ID, -1)
        val eventId = intent.getLongExtra(AlarmContract.EXTRA_EVENT_ID, -1)
        val cycle = intent.getIntExtra(AlarmContract.EXTRA_CYCLE, -1)
        val taskId = intent.getLongExtra(AlarmContract.EXTRA_TASK_ID, -1)
        when (intent.action) {
            AlarmContract.ACTION_STOP -> AlarmHandler.stop(context, alertId, eventId)
            AlarmContract.ACTION_SNOOZE -> AlarmHandler.snooze(context, alertId, eventId, cycle)
            AlarmContract.ACTION_TASK_DONE -> {
                // Acción manual explícita del usuario desde la notificación.
                AllThisData.get.tasks.setDone(taskId, true)
                AllThisNotifications.cancel(context, AlarmContract.notificationIdForTask(taskId))
            }
            AlarmContract.ACTION_TASK_PAUSE -> {
                // Deja de insistir; la tarea sigue pendiente.
                AllThisNotifications.cancel(context, AlarmContract.notificationIdForTask(taskId))
                AllThisData.get.tasks.setNagPaused(taskId, true)
            }
            AlarmContract.ACTION_TASK_SNOOZE -> {
                AllThisNotifications.cancel(context, AlarmContract.notificationIdForTask(taskId))
                AllThisData.get.tasks.snooze(taskId, AllThisData.get.prefs.current().snoozeMinutes)
            }
        }
    }
}

/** Reinicio, actualización, cambio de hora/zona o de permiso de alarmas exactas → reprogramar todo. */
class SystemEventsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = runAsync {
        AllThisData.get.diagnostics.log("NODE-ALM", "INFO", "system event ${intent.action?.substringAfterLast('.')}")
        runCatching { AllThisData.get.health.refreshAllDoses() } // tras un cambio de hora o zona
        AllThisData.get.scheduler.rescheduleAll()
    }
}
