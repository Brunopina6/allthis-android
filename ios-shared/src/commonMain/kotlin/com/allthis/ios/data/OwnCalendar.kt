package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

// Calendario «AllThis» dentro del Calendario de Apple (9-dic): el sustituto posible del widget dentro de LiveContainer.
// AllThis mantiene su propio calendario en el iPhone con los turnos, las cuentas atrás, los vencimientos y los cobros, y así salen
// en el widget de Calendario, en el Apple Watch y en Siri. Lógica pura aquí; EventKit en AppleCalendarIos.kt.

/**
 * Un evento del calendario «AllThis». [key] identifica de dónde sale («cd.<id>», «work.<id>»…) y no cambia entre
 * sincronizaciones. [repeat]/[every]: repetición sencilla ([Repeat]) que EventKit convierte en `EKRecurrenceRule`.
 */
data class OwnCalItem(
    val key: String,
    val title: String,
    /** AAAA-MM-DD. */
    val date: String,
    val time: String? = null,
    val endDate: String? = null,
    val endTime: String? = null,
    val note: String = "",
    val repeat: String = Repeat.NONE,
    val every: Int = 1,
) {
    val allDay: Boolean get() = time == null

    /** Huella de lo que se escribe: si no cambia, no se vuelve a escribir el evento. */
    fun signature(): String = OwnCalendar.hash(listOf(title, date, time.orEmpty(), endDate.orEmpty(), endTime.orEmpty(), note, repeat, every.toString()).joinToString("\u0001"))
}

/** Evento que hay que crear o actualizar: [eventId] es el que AllThis guardó la última vez (null = crearlo). */
data class OwnUpsert(val item: OwnCalItem, val eventId: String?)

/** Evento del calendario «AllThis» que hay que quitar ([key] es de dónde salió). */
data class OwnRemove(val key: String, val eventId: String)

/**
 * Lo que hay que hacer en el calendario «AllThis»: crear o cambiar unos eventos y quitar otros (solo de los que puso AllThis).
 * [links]/[sigs]: los enlaces y huellas que de verdad valen tras compararlos con el calendario ([OwnCalendar.plan]).
 */
data class OwnCalOps(
    val upserts: List<OwnUpsert>,
    val removes: List<OwnRemove>,
    val links: Map<String, String> = emptyMap(),
    val sigs: Map<String, String> = emptyMap(),
)

/**
 * Lo que hay ahora en el calendario «AllThis» del iPhone: [alive], los identificadores apuntados que siguen ahí (en ese
 * calendario), y [tagged], los eventos que llevan la marca de AllThis ([OwnCalendar.tagUrl]): identificador → clave.
 */
data class OwnCalState(val alive: Set<String>, val tagged: List<Pair<String, String>>)

/** Resultado de «Quitar el calendario»: [removed] si se borró de verdad; [error] si no se pudo. Ni una cosa ni otra = no estaba. */
data class OwnCalRemoved(val removed: Boolean, val error: String? = null)

/** Calendario listo: su identificador (null si no se pudo) y si se acaba de crear (entonces se escribe todo otra vez). */
data class OwnCalReady(val id: String?, val created: Boolean, val error: String? = null)

/** Resultado de escribir: clave → id del evento guardado, identificadores de los eventos quitados (o que ya no estaban) y claves que fallaron. */
data class OwnCalWrite(val saved: Map<String, String>, val removed: List<String>, val failed: List<String>, val error: String? = null)

internal object OwnCalendar {
    const val TITLE = "AllThis"
    const val COUNTDOWN = "countdown"
    const val WORK = "work"
    const val GARAGE = "garage"
    const val DOCS = "docs"
    const val WARRANTY = "warranty"
    const val SUBS = "subs"

    /** Qué se puede poner y cómo se llama en Ajustes. */
    val kinds = listOf(
        COUNTDOWN to "Cuentas atrás",
        WORK to "Turnos y vacaciones del trabajo",
        GARAGE to "ITV, seguro, impuesto y mantenimientos",
        DOCS to "Documentos que caducan",
        WARRANTY to "Fin de las garantías",
        SUBS to "Cobros de suscripciones",
    )
    val defaultKinds: List<String> = listOf(COUNTDOWN, WORK, GARAGE, DOCS, WARRANTY, SUBS)

    /** Días hacia atrás y hacia delante que se ponen (lo que se repite solo va con su regla). */
    const val BACK_DAYS = 7
    const val AHEAD_DAYS = 120
    /** Como mucho estos eventos (EventKit escribe en el hilo principal al abrir la app). */
    const val MAX_ITEMS = 300
    /**
     * Días hacia delante en los que se buscan eventos con la marca de AllThis (para encontrar los que se quedaron sin enlace): más
     * de un año, para que salga al menos una vez lo que se repite cada año.
     */
    const val SCAN_AHEAD_DAYS = 400

    /**
     * Marca que AllThis pone en la URL de cada evento suyo: así se reconocen aunque se pierdan los enlaces guardados (copia
     * restaurada, «Deshacer la última restauración», otro iPhone o una sincronización completa de iCloud, que cambia los
     * identificadores). Tocarla en Calendario abre la agenda de AllThis.
     */
    private const val TAG = "allthis://abrir?seccion=agenda&evento="

    fun tagUrl(key: String): String = TAG + buildString {
        for (b in key.encodeToByteArray()) {
            val c = b.toInt() and 0xff
            val ch = c.toChar()
            if (ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch == '.' || ch == '-' || ch == '_') append(ch)
            else append('%').append(c.toString(16).uppercase().padStart(2, '0'))
        }
    }

    /** Clave de un evento de AllThis a partir de su URL, o null si no lleva la marca. */
    fun keyFromUrl(url: String?): String? {
        if (url == null || !url.startsWith(TAG)) return null
        val raw = url.removePrefix(TAG)
        val bytes = ArrayList<Byte>()
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c == '%') {
                if (i + 2 > raw.lastIndex) return null
                bytes += (raw.substring(i + 1, i + 3).toIntOrNull(16) ?: return null).toByte()
                i += 3
            } else {
                if (c.code > 0x7f) return null
                bytes += c.code.toByte()
                i++
            }
        }
        return bytes.toByteArray().decodeToString().takeIf { it.isNotBlank() }
    }

    /**
     * Repeticiones que EventKit no hace como AllThis: mensual desde un día 29, 30 o 31, o anual desde el 29 de febrero. AllThis
     * las pone el último día de los meses (o años) cortos ([Repeat.nth]); la regla de iCalendar se salta esos meses.
     */
    fun clamps(date: String, repeat: String): Boolean {
        val d = Days.parse(date) ?: return false
        return when (repeat) {
            Repeat.MONTHLY -> d.day > 28
            Repeat.YEARLY -> d.month.ordinal == 1 && d.day == 29
            else -> false
        }
    }

    /** Lo que iría al calendario «AllThis» hoy. Nada de lo protegido con Face ID ni de salud, ni datos de ejemplo. */
    fun items(d: AppData, today: LocalDate): List<OwnCalItem> {
        // Nunca entra lo de las secciones protegidas (aunque ahora estén desbloqueadas): el Calendario de Apple no pide Face ID.
        val data = NodeLock.mask(d, d.lockedNodes.toSet())
        val on = d.ownCalKinds.toSet()
        val from = today.plus(-BACK_DAYS, DateTimeUnit.DAY)
        val to = today.plus(AHEAD_DAYS, DateTimeUnit.DAY)
        fun inWindow(iso: String?) = Days.parse(iso)?.let { it in from..to } == true
        val out = mutableListOf<OwnCalItem>()
        if (COUNTDOWN in on) data.events.filter { !it.isDemo }.forEach { e ->
            val repeats = Repeat.isOn(e.repeat)
            if (!repeats && !inWindow(e.date)) return@forEach
            if (repeats && clamps(e.date, e.repeat)) {
                // Una por una, con las mismas fechas que en AllThis (31-ene mensual → 28-feb → 31-mar; 29-feb anual → 28-feb).
                val start = Days.parse(e.date) ?: return@forEach
                Series(start, e.repeat, e.every.coerceAtLeast(1), null).between(from, to, 60).forEach { (_, day) ->
                    out += OwnCalItem("cd.${e.id}.$day", e.title, day.toString(), e.time, note = "Cuenta atrás de AllThis")
                }
                return@forEach
            }
            out += OwnCalItem("cd.${e.id}", e.title, e.date, e.time, note = "Cuenta atrás de AllThis", repeat = if (repeats) e.repeat else Repeat.NONE,
                every = e.every.coerceAtLeast(1))
        }
        if (WORK in on) {
            val jobs = data.jobs.associateBy { it.id }
            data.workShifts.forEach { s ->
                val job = jobs[s.jobId]?.name.orEmpty()
                val end = s.endDate ?: s.date
                // Un periodo cuenta si se cruza con la ventana.
                if (Days.parse(end)?.let { it < from } != false || Days.parse(s.date)?.let { it > to } != false) return@forEach
                when (s.kind) {
                    WorkCalc.WORK -> {
                        val start = s.start ?: return@forEach
                        val stop = s.end
                        val endDay = if (stop != null && stop < start) Days.plus(s.date, 1) else null
                        out += OwnCalItem("work.${s.id}", if (job.isBlank()) "Turno" else "Turno · $job", s.date, WorkCalc.clock(start),
                            endDate = endDay, endTime = stop?.let { WorkCalc.clock(it) }, note = "Calendario laboral de AllThis")
                    }
                    // Vacaciones, libres y festivos (las bajas, ausencias y permisos pueden ser privados: no se ponen).
                    "Vacaciones", "Festivo", "Libre" -> out += OwnCalItem("work.${s.id}", if (job.isBlank()) s.kind else "${s.kind} · $job", s.date,
                        endDate = s.endDate?.takeIf { it != s.date }, note = "Calendario laboral de AllThis")
                }
            }
        }
        if (GARAGE in on) data.records.filter { it.kind == "vehicle" && !it.done && !GarageMore.archived(it) }.forEach { v ->
            GarageCalc.dueDates(v, data.maintenance).filter { inWindow(it.date) }.forEach { item ->
                out += OwnCalItem("garage.${v.id}.${Norm.text(item.key).replace(' ', '-')}", "${item.what} · ${v.title}", item.date!!, note = "Garaje de AllThis")
            }
        }
        if (DOCS in on) data.docs.filter { inWindow(it.expires) }.forEach { doc ->
            out += OwnCalItem("doc.${doc.id}", "Caduca: ${doc.title}", doc.expires!!, note = "Documentos de AllThis")
        }
        if (WARRANTY in on) data.records.filter { it.kind == "order" && it.status != Orders.RETURNED && it.status != Orders.CANCELLED && inWindow(it.endDate) }.forEach { r ->
            out += OwnCalItem("war.${r.id}", "Fin de la garantía: ${r.title}", r.endDate!!, note = "Pedidos de AllThis")
        }
        if (SUBS in on) data.records.filter { it.kind == "subscription" && SubMath.counts(it) }.forEach { r ->
            Days.parse(r.extra[SubMath.TRIAL])?.takeIf { it in from..to }?.let { t ->
                out += OwnCalItem("sub.${r.id}.trial", "Termina la prueba de ${r.title}", t.toString(), note = "Suscripciones de AllThis")
            }
            var day = Subs.next(r, from) ?: return@forEach
            var guard = 0
            while (day <= to && guard++ < 60) {
                out += OwnCalItem("sub.${r.id}.$day", "Cobro de ${r.title}", day.toString(), note = "Suscripciones de AllThis")
                day = Subs.next(r, day.plus(1, DateTimeUnit.DAY)) ?: break
            }
        }
        return out.distinctBy { it.key }.sortedBy { it.date }.take(MAX_ITEMS)
    }

    /**
     * Qué cambiar. Lo apuntado ([links], [sigs]) se compara con lo que de verdad hay en el calendario ([state]; null = no se pudo
     * leer y se confía en lo apuntado), porque los enlaces pueden venir de una copia o de «Deshacer la última restauración»:
     * - un enlace cuyo evento ya no está en el calendario «AllThis» se olvida y el evento se vuelve a crear;
     * - un evento con la marca de AllThis que no está apuntado se adopta (y se reescribe) o, si su clave ya tiene otro, se quita;
     * - lo apuntado que ya no corresponde a nada de AllThis se quita.
     * Nunca se toca un evento sin la marca de AllThis que no esté apuntado (lo que la persona apunte a mano en ese calendario).
     */
    fun plan(items: List<OwnCalItem>, links: Map<String, String>, sigs: Map<String, String>, state: OwnCalState?): OwnCalOps {
        val keys = items.map { it.key }.toSet()
        val kept = linkedMapOf<String, String>()
        val keptSigs = mutableMapOf<String, String>()
        links.forEach { (k, id) -> if (state == null || id in state.alive) { kept[k] = id; sigs[k]?.let { keptSigs[k] = it } } }
        val removes = mutableListOf<OwnRemove>()
        state?.tagged?.distinctBy { it.first }?.forEach { (id, k) ->
            when {
                kept[k] == id || kept.containsValue(id) -> {}
                kept[k] == null -> kept[k] = id // sin huella: se reescribe
                else -> removes += OwnRemove(k, id) // la misma cosa dos veces: sobra
            }
        }
        kept.filterKeys { it !in keys }.forEach { (k, id) -> removes += OwnRemove(k, id) }
        val upserts = items.filter { kept[it.key] == null || keptSigs[it.key] != it.signature() }.map { OwnUpsert(it, kept[it.key]) }
        return OwnCalOps(upserts, removes.distinctBy { it.eventId }, kept, keptSigs)
    }

    /** Datos tras escribir: se apunta lo guardado y se olvida lo quitado, lo que ya no estaba y lo que no corresponde a nada. */
    fun apply(d: AppData, calendarId: String, items: List<OwnCalItem>, ops: OwnCalOps, write: OwnCalWrite, now: Long): AppData {
        val sigOf = items.associate { it.key to it.signature() }
        val gone = write.removed.toSet()
        val links = ops.links.filterValues { it !in gone } + write.saved
        val sigs = ops.sigs + write.saved.keys.associateWith { sigOf[it].orEmpty() }
        return d.copy(ownCalId = calendarId, ownCalLinks = links, ownCalSigs = sigs.filterKeys { it in links },
            ownCalSyncedAt = if (write.error == null && write.failed.isEmpty()) now else d.ownCalSyncedAt)
    }

    /** FNV-1a de 64 bits en hexadecimal (solo para saber si algo cambió; no es seguridad). */
    fun hash(s: String): String {
        var h = -0x340d631b7bdddcdbL
        for (b in s.encodeToByteArray()) { h = h xor (b.toLong() and 0xff); h *= 0x100000001b3L }
        return h.toULong().toString(16)
    }

    fun summary(w: OwnCalWrite): String = when {
        w.error != null -> w.error
        w.failed.isNotEmpty() -> "Calendario «AllThis» al día, salvo ${w.failed.size} evento${if (w.failed.size == 1) "" else "s"} que no se pudo guardar."
        w.saved.isEmpty() && w.removed.isEmpty() -> "Calendario «AllThis» al día: no había nada nuevo."
        else -> "Calendario «AllThis» al día: ${w.saved.size} guardado${if (w.saved.size == 1) "" else "s"}, ${w.removed.size} quitado${if (w.removed.size == 1) "" else "s"}."
    }
}

/** Sincroniza el calendario «AllThis» (al abrir la app y con «Sincronizar ahora»). Devuelve lo que ha pasado, para enseñarlo. */
internal object OwnCalendarSync {
    const val WRITE_ONLY_TEXT = "Para mantener el calendario «AllThis», AllThis necesita «Acceso total» a Calendarios (con «Solo añadir eventos» iOS no deja " +
        "crear un calendario ni cambiar después lo que puso). Cámbialo en Ajustes del iPhone › Privacidad y seguridad › Calendarios."

    fun run(store: Store, today: LocalDate = Format.today(), onDone: (String) -> Unit = {}) {
        val d = store.data.value
        if (!d.ownCalOn) return onDone("El calendario «AllThis» está apagado.")
        val st = AppleCalendar.status()
        if (st != CalAccess.GRANTED) {
            // Con «solo añadir», EventKit no deja crear calendarios ni encontrar después los eventos que puso AllThis.
            if (st == CalAccess.WRITE_ONLY) return onDone(WRITE_ONLY_TEXT)
            if (st == CalAccess.UNKNOWN) AppleCalendar.blocked()?.let { return onDone(it) }
            if (st == CalAccess.UNKNOWN) return AppleCalendar.requestAccess { ok, why ->
                // Solo se vuelve a intentar si de verdad hay acceso total (si no, se explica: nada de bucles).
                if (ok && AppleCalendar.status() == CalAccess.GRANTED) run(store, today, onDone) else onDone(why ?: CalAccess.explain(AppleCalendar.status()))
            }
            return onDone(CalAccess.explain(st))
        }
        val ready = AppleCalendar.ensureOwnCalendar(d.ownCalId)
        val id = ready.id ?: return onDone(ready.error ?: "No se pudo crear el calendario «AllThis».")
        val items = OwnCalendar.items(d, today)
        // Lo apuntado se comprueba con lo que hay de verdad en el calendario (uno recién creado está vacío).
        val state = if (ready.created) OwnCalState(emptySet(), emptyList())
            else AppleCalendar.ownState(id, d.ownCalLinks.values.toSet(), today.plus(-OwnCalendar.BACK_DAYS - 1, DateTimeUnit.DAY).toString(),
                today.plus(OwnCalendar.SCAN_AHEAD_DAYS, DateTimeUnit.DAY).toString())
        val ops = OwnCalendar.plan(items, d.ownCalLinks, d.ownCalSigs, state)
        val write = if (ops.upserts.isEmpty() && ops.removes.isEmpty()) OwnCalWrite(emptyMap(), emptyList(), emptyList())
            else AppleCalendar.writeOwn(id, ops)
        store.update { OwnCalendar.apply(it, id, items, ops, write, Store.now()) }
        onDone(OwnCalendar.summary(write))
    }
}

fun Store.setOwnCalendar(on: Boolean) = update { it.copy(ownCalOn = on) }
fun Store.setOwnCalendarKind(kind: String, on: Boolean) = update { d ->
    d.copy(ownCalKinds = if (on) (d.ownCalKinds + kind).distinct() else d.ownCalKinds - kind)
}

/**
 * Quita el calendario «AllThis» del iPhone (solo ese: lo creó AllThis) y olvida sus eventos. Los datos de AllThis no se tocan.
 * Devuelve lo que ha pasado: quitado, no estaba (y entonces no se dice que se haya quitado) o por qué no se pudo.
 */
internal fun Store.removeOwnCalendar(): String {
    val r = AppleCalendar.removeOwnCalendar(data.value.ownCalId)
    if (r.error != null) return r.error
    update { it.copy(ownCalOn = false, ownCalId = "", ownCalLinks = emptyMap(), ownCalSigs = emptyMap(), ownCalSyncedAt = 0) }
    return if (r.removed) "Calendario «AllThis» quitado del iPhone."
    else "No estaba el calendario «AllThis» en este iPhone (puede que ya lo borraras en la app Calendario): no había nada que quitar. AllThis deja de mantenerlo."
}
