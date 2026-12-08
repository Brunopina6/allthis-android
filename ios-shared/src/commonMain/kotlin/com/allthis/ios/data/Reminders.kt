package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/** Un aviso programado en el iPhone. */
data class PlannedReminder(val id: String, val title: String, val body: String, val at: LocalDateTime, val place: PlaceTrigger? = null)

/** Aviso por ubicación: iOS lo lanza al entrar o salir del círculo. */
data class PlaceTrigger(val lat: Double, val lon: Double, val radius: Int, val onEntry: Boolean)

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
        // Lugares: no tienen hora; van siempre (iOS los vigila). Se cuentan dentro del máximo.
        val places = d.places.filter { it.enabled }.flatMap { p ->
            listOfNotNull(
                if (p.onArrive) Places.body(p, d, false).let { b -> PlannedReminder("${PREFIX}place.${p.id}.in", "Has llegado: ${p.name}", b ?: "Has llegado a ${p.name}", now, PlaceTrigger(p.lat, p.lon, p.radius, true)) } else null,
                if (p.onLeave) Places.body(p, d, true)?.let { b -> PlannedReminder("${PREFIX}place.${p.id}.out", "Al salir de ${p.name}", b, now, PlaceTrigger(p.lat, p.lon, p.radius, false)) } else null,
            )
        }.take(20)
        fun done(l: List<PlannedReminder>) = places + l.filter { it.at > now }.sortedBy { it.at }.take(MAX - places.size)
        if (!d.remindersOn) return done(out)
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
        // Documentos que caducan: aviso para renovarlos (la bóveda nunca avisa).
        d.docs.forEach { doc ->
            val day = Docs.renewDay(doc)?.let(::parse) ?: return@forEach
            out += PlannedReminder("${PREFIX}doc.${doc.id}", "Renovar documento", "«${doc.title}» caduca el ${Format.date(doc.expires!!)}", LocalDateTime(day, time))
        }
        val linked = d.docs.mapNotNull { it.recId }.toSet()
        d.records.forEach { r ->
            val (dayIso, text) = RecordSpecs.kind(r.kind)?.reminder?.invoke(r) ?: return@forEach
            if (r.done || r.id in linked) return@forEach
            val day = parse(dayIso) ?: return@forEach
            out += PlannedReminder("${PREFIX}rec.${r.id}", "AllThis", text, LocalDateTime(day, time))
        }
        return done(out)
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
    /** Elegir cualquier archivo y leerlo entero (copias .allthis de Android). */
    fun pickBytes(onPicked: (ByteArray?) -> Unit)
    /** Compartir un texto (traducción, resultado…) con la hoja de iOS. */
    fun shareText(text: String)
}

/** Face ID, Touch ID o el código del iPhone. */
expect object Biometrics {
    /** Nombre del método disponible, o null si el iPhone no tiene código. */
    fun kind(): String?
    fun authenticate(reason: String, onResult: (Boolean) -> Unit)
    /** Avisa cuando la app pasa a segundo plano; devuelve cómo dejar de escuchar. */
    fun onBackground(f: () -> Unit): () -> Unit
}
