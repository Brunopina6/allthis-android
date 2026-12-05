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

    val EVENT_MODULES = listOf(ModuleIds.COUNTDOWN, ModuleIds.CALENDAR)

    /** Módulos de los que depende el texto de una tarea: Recordatorios, Calendario y, si lo tiene, su módulo dueño. */
    fun taskModules(t: com.allthis.core.data.model.TaskItem?) = listOfNotNull(ModuleIds.REMINDERS, ModuleIds.CALENDAR, t?.ownerModule)

    /** Protección PERSISTENTE (no la sesión): la notificación puede verse con el teléfono bloqueado. */
    private suspend fun tasksProtected(data: AllThisData, t: com.allthis.core.data.model.TaskItem) =
        runCatching { val p = data.access.protectedModules(); taskModules(t).any { it in p } }.getOrDefault(true)

    /**
     * Oculta las notificaciones ya visibles que dependan de un módulo protegido. Se llama al cambiar la protección
     * y al arrancar. Para las publicadas por versiones anteriores (sin módulos guardados) se deducen por su id.
     */
    suspend fun refreshProtected(context: Context) {
        val data = AllThisData.get
        val protectedModules = runCatching { data.access.protectedModules() }.getOrDefault(emptySet())
        if (protectedModules.isEmpty()) return
        val legacy = HashMap<Int, Collection<String>>()
        // Se resuelven por adelantado (consultas a la base de datos) los ids de tareas de versiones anteriores.
        for (t in runCatching { data.tasks.allRaw() }.getOrDefault(emptyList())) {
            legacy[AlarmContract.notificationIdForTask(t.id)] = taskModules(t)
        }
        val n = com.allthis.core.notifications.ProtectedNotifications.mask(context, protectedModules) { id, _ ->
            when {
                id >= 0x4000_0000 -> listOf(ModuleIds.FINANCES)
                legacy.containsKey(id) -> legacy.getValue(id)
                id in 1_000_000 until 1_800_000 -> taskModules(null)
                id in 100_000 until 900_000 -> EVENT_MODULES
                else -> emptyList()
            }
        }
        if (n > 0) data.diagnostics.log("NODE-NOT", "INFO", "masked active notifications count=$n")
    }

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
                modules = EVENT_MODULES,
            ),
        )
        data.diagnostics.log("NODE-ALM", if (shown) "INFO" else "WARN", "alert #$alertId fired cycle=$cycle snooze=$isSnooze shown=$shown")
    }

    suspend fun onTaskFired(context: Context, taskId: Long) = showTask(context, taskId, null)

    /**
     * Publica el aviso de una tarea. [placeText] se usa en los recordatorios por ubicación («Al llegar a …»).
     * Con el módulo protegido (Recordatorios, Calendario o el dueño, p. ej. Finanzas) el texto es genérico.
     */
    suspend fun showTask(context: Context, taskId: Long, placeText: String?) {
        val data = AllThisData.get
        val t = data.tasks.get(taskId) ?: return
        if (t.done || (!t.notify && placeText == null)) return
        val prefs = data.prefs.current()
        val nags = placeText == null && t.persistent && !t.nagPaused
        val hidden = tasksProtected(data, t)
        val uri = { a: String -> android.net.Uri.parse("allthis://$a/$taskId") }
        val extras: Intent.() -> Unit = { putExtra(AlarmContract.EXTRA_TASK_ID, taskId) }
        // Temporizador (A2): abre Temporizadores y no ofrece «Posponer» (el temporizador y su aviso irían descuadrados).
        // Suena como una alarma (canal de alarmas, también con el móvil en silencio) y sigue sonando hasta «Hecho»:
        // con el canal de recordatorios no se oyó en el Redmi (5-dic).
        val timer = t.ownerModule == ModuleIds.TIMERS
        val shown = AllThisNotifications.show(
            context,
            AllThisNotifications.Content(
                id = AlarmContract.notificationIdForTask(taskId),
                title = if (hidden) "Recordatorio protegido" else t.title,
                text = if (hidden) "Abre AllThis para ver el detalle" else listOfNotNull(placeText, t.notes.takeIf { it.isNotBlank() }).joinToString(" · ").ifEmpty { "Recordatorio" },
                alarm = timer, vibrate = true, soundUri = null,
                publicText = if (timer) "Ha terminado un temporizador" else null,
                contentIntent = if (timer) AlarmContract.openApp(context, uri("timers")) { putExtra("com.allthis.OPEN_MODULE", ModuleIds.TIMERS) }
                    else AlarmContract.openApp(context, uri("tasks")) { putExtra(AlarmContract.EXTRA_OPEN_TASKS, true) },
                actions = listOf(
                    AllThisNotifications.Action("Hecho", AlarmContract.actionBroadcast(context, AlarmContract.ACTION_TASK_DONE, uri("taskdone"), extras)),
                ) + (if (timer) emptyList() else listOf(
                    AllThisNotifications.Action("Posponer ${prefs.snoozeMinutes} min", AlarmContract.actionBroadcast(context, AlarmContract.ACTION_TASK_SNOOZE, uri("tasksnooze"), extras)),
                )) + if (nags) listOf(AllThisNotifications.Action("Dejar de insistir", AlarmContract.actionBroadcast(context, AlarmContract.ACTION_TASK_PAUSE, uri("taskpause"), extras))) else emptyList(),
                hideOnLockScreen = prefs.hideSensitiveOnLockScreen,
                modules = taskModules(t),
            ),
        )
        data.diagnostics.log("NODE-REM", if (shown) "INFO" else "WARN", "task #$taskId fired shown=$shown nag=${if (nags) t.nagCount else -1}")
        // Cerrar la notificación no la completa ni la pospone: si insiste, vuelve a avisar hasta el límite.
        if (nags) AndroidReminderScheduler(context).nagAfterFire(t)
    }

    /**
     * NODE-RES · Resumen diario. Sin datos de módulos protegidos ni desactivados (ni de sus avisos).
     * Con la pantalla bloqueada se ve solo el título si así está configurado.
     */
    suspend fun showSummary(context: Context, kindName: String?) {
        val data = AllThisData.get
        val kind = com.allthis.core.data.repository.SummaryKind.entries.firstOrNull { it.name == kindName } ?: return
        val prefs = data.prefs.current()
        val hidden = prefs.disabledModules + runCatching { data.access.protectedModules() }.getOrDefault(com.allthis.core.common.modules.ModuleCatalog.all.map { it.id }.toSet())
        val blocks = data.summary.build(kind, java.time.LocalDateTime.now(), hidden, prefs.summaryOff)
        val nid = AlarmContract.notificationIdForSummary(kind.name)
        val shown = AllThisNotifications.show(
            context,
            AllThisNotifications.Content(
                id = nid, title = kind.label, text = com.allthis.core.data.repository.DailySummaryBuilder.long(blocks).ifBlank { com.allthis.core.data.repository.DailySummaryBuilder.short(blocks) },
                alarm = false, vibrate = false, soundUri = null,
                contentIntent = AlarmContract.openApp(context, android.net.Uri.parse("allthis://summary/${kind.name}")) {
                    putExtra("com.allthis.OPEN_MODULE", com.allthis.core.common.modules.ModuleIds.SUMMARY)
                },
                hideOnLockScreen = prefs.hideSensitiveOnLockScreen,
                category = androidx.core.app.NotificationCompat.CATEGORY_RECOMMENDATION,
                modules = blocks.map { it.section.module }.distinct(),
            ),
        )
        data.diagnostics.log("NODE-RES", if (shown) "INFO" else "WARN", "summary ${kind.name} blocks=${blocks.size} shown=$shown")
        AndroidReminderScheduler(context).scheduleSummaries()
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
