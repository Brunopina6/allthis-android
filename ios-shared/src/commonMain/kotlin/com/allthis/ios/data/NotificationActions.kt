package com.allthis.ios.data

import kotlinx.datetime.LocalDateTime

/**
 * Botones de los avisos de tareas («Posponer 10 min», «Posponer 1 h» y «Hecho»). iOS los registra como categoría
 * (`UNNotificationCategory`, en iosMain) y, al pulsarlos, el delegado de avisos llama a [handle]. Aquí solo está la
 * lógica pura: posponer mueve [TaskItem.snoozeUntil] (no cambia la fecha ni la repetición) y «Hecho» marca la tarea
 * como en la app (si se repite, avanza al siguiente ciclo).
 */
object NotificationActions {
    const val taskCategory = "allthis.task"
    const val snooze10 = "allthis.snooze10"
    const val snooze60 = "allthis.snooze60"
    const val done = "allthis.done"

    /** Botones de la categoría de tareas, en orden: identificador y texto. */
    val taskButtons: List<Pair<String, String>> get() = taskButtons(10)

    /**
     * Botones con el «Posponer» corto elegido en Ajustes ([AppData.snoozeMinutes]). El identificador sigue siendo [snooze10]
     * (iOS ya lo tiene registrado); lo que cambia es el texto y lo que dura.
     */
    fun taskButtons(shortMinutes: Int): List<Pair<String, String>> =
        listOf(snooze10 to "Posponer ${Prefs.minutesText(shortMinutes)}", snooze60 to "Posponer 1 h", done to "Hecho")

    private val nagSuffix = Regex("""\.n\d+$""")

    /** Id de la tarea a partir del identificador del aviso («allthis.task.<id>» o una insistencia «….n2»). */
    fun taskId(requestId: String): String? {
        val prefix = ReminderPlan.PREFIX + "task."
        if (!requestId.startsWith(prefix)) return null
        // También el aviso por ubicación de la tarea («….place»).
        return requestId.removePrefix(prefix).removeSuffix(".place").replace(nagSuffix, "").takeIf { it.isNotBlank() }
    }

    /** Enlace que abre al tocar el aviso (no un botón): el del repaso semanal abre su pantalla. Null = solo abre la app. */
    fun linkFor(requestId: String): String? = if (requestId.startsWith(ReminderPlan.PREFIX + WeekReview.ID)) WeekReview.LINK else null

    /** Datos tras pulsar [action] en el aviso [requestId], o null si no hay nada que cambiar (tarea borrada o ya hecha). */
    fun apply(d: AppData, requestId: String, action: String, now: LocalDateTime, nowMs: Long): AppData? {
        val id = taskId(requestId) ?: return null
        val t = d.tasks.firstOrNull { it.id == id } ?: return null
        if (t.done) return null
        return when (action) {
            snooze10, snooze60 -> {
                val s = if (action == snooze10) Snooze.MIN10 else Snooze.HOUR
                d.copy(tasks = d.tasks.map { if (it.id == id) Tasks.snooze(it, s, now, d.reminderHour, d.snoozeMinutes) else it })
            }
            done -> {
                val repl = Tasks.toggle(t, now.date, nowMs)
                val extra = repl.drop(1)
                val ids = extra.map { it.id }.toSet()
                d.copy(tasks = d.tasks.filterNot { it.id in ids }.flatMap { if (it.id == id) listOf(repl.first()) else listOf(it) } + extra)
            }
            else -> null
        }
    }

    /**
     * Aplica el botón pulsado, guarda y reprograma los avisos (la app puede estar cerrada: iOS la despierta solo para esto).
     * Devuelve true si cambió algo.
     */
    fun handle(store: Store, requestId: String, action: String, now: LocalDateTime = Format.nowLocal(), nowMs: Long = Store.now()): Boolean {
        if (apply(store.data.value, requestId, action, now, nowMs) == null) return false
        store.update { d -> apply(d, requestId, action, now, nowMs) ?: d }
        runCatching { Notifier.schedule(ReminderPlan.plan(store.data.value, now)) }
        return true
    }
}

/** Datos de la app compartidos por la pantalla y el delegado de avisos (un solo [Store] para el mismo archivo). */
object AppStore {
    val shared: Store by lazy { Store() }
}
