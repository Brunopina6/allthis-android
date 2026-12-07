package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/** Un aviso programado en el iPhone. */
data class PlannedReminder(val id: String, val title: String, val body: String, val at: LocalDateTime)

/** Qué avisos tocan según los datos: tareas pendientes con fecha y cuentas atrás (el día antes y el mismo día). */
object ReminderPlan {
    const val PREFIX = "allthis."
    /** iOS solo guarda 64 avisos pendientes por app; se dejan los más próximos. */
    const val MAX = 60

    fun plan(d: AppData, now: LocalDateTime): List<PlannedReminder> {
        val out = mutableListOf<PlannedReminder>()
        // Temporizadores en marcha: avisan siempre (la persona los acaba de poner).
        d.timers.filter { it.endsAt != null }.forEach { t ->
            out += PlannedReminder("${PREFIX}timer.${t.id}", "Temporizador", "${t.label}: se acabó el tiempo", Time.local(t.endsAt!!))
        }
        if (d.dailyOn) {
            val dt = LocalTime(d.dailyHour.coerceIn(0, 23), 0)
            for (i in 0..6) {
                val day = now.date.plus(i, DateTimeUnit.DAY)
                val lines = Daily.lines(d, day)
                if (lines.isNotEmpty()) out += PlannedReminder("${PREFIX}daily.$day", "Tu día", lines.joinToString("\n"), LocalDateTime(day, dt))
            }
        }
        if (!d.remindersOn) return out.filter { it.at > now }.sortedBy { it.at }.take(MAX)
        val time = LocalTime(d.reminderHour.coerceIn(0, 23), 0)
        d.tasks.filter { !it.done && it.due != null }.forEach { t ->
            val day = parse(t.due!!) ?: return@forEach
            out += PlannedReminder("${PREFIX}task.${t.id}", "Tarea para hoy", t.title, LocalDateTime(day, time))
        }
        d.events.forEach { e ->
            val day = parse(e.date) ?: return@forEach
            out += PlannedReminder("${PREFIX}event.${e.id}.1", e.title, "Es mañana", LocalDateTime(day.minus(1, DateTimeUnit.DAY), time))
            out += PlannedReminder("${PREFIX}event.${e.id}.0", e.title, "Es hoy", LocalDateTime(day, time))
        }
        d.records.forEach { r ->
            val (dayIso, text) = RecordSpecs.kind(r.kind)?.reminder?.invoke(r) ?: return@forEach
            if (r.done) return@forEach
            val day = parse(dayIso) ?: return@forEach
            out += PlannedReminder("${PREFIX}rec.${r.id}", "AllThis", text, LocalDateTime(day, time))
        }
        return out.filter { it.at > now }.sortedBy { it.at }.take(MAX)
    }

    private fun parse(iso: String): LocalDate? = runCatching { LocalDate.parse(iso) }.getOrNull()
}

/** Avisos del sistema (iPhone: centro de notificaciones de iOS). */
expect object Notifier {
    /** Pide permiso a iOS; [onResult] llega en el hilo principal. */
    fun requestPermission(onResult: (Boolean) -> Unit)
    /** Sustituye los avisos de AllThis pendientes por [list] (no toca los de otras apps). */
    fun schedule(list: List<PlannedReminder>)
}

/** Descargas sencillas por HTTPS (tipos de cambio, gasolineras…). [onResult] llega en el hilo principal; null si falla. */
expect object Net {
    fun get(url: String, onResult: (String?) -> Unit)
    /** Solo comprueba si responde (petición HEAD, 8 s): código HTTP y tipo, o null si no hay respuesta. */
    fun probe(url: String, onResult: (Int?, String?) -> Unit)
}

/** Copia de seguridad: compartir un archivo y elegir uno para importarlo. */
expect object BackupFiles {
    fun share(fileName: String, text: String)
    /** Elegir un archivo de texto cualquiera (listas M3U, TXT…). */
    fun pickText(onPicked: (String?) -> Unit)
    /** [onPicked] recibe el texto del archivo elegido, o null si se cancela o no se puede leer. */
    fun pick(onPicked: (String?) -> Unit)
}
