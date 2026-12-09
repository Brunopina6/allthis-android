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

/** Lo que hay que hacer en el calendario «AllThis»: crear o cambiar unos eventos y quitar otros (solo de los que AllThis apuntó como suyos). */
data class OwnCalOps(val upserts: List<OwnUpsert>, val removes: Map<String, String>)

/** Calendario listo: su identificador (null si no se pudo) y si se acaba de crear (entonces se escribe todo otra vez). */
data class OwnCalReady(val id: String?, val created: Boolean, val error: String? = null)

/** Resultado de escribir: clave → id del evento guardado, claves quitadas y claves que fallaron. */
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
     * Qué cambiar. Con [rewriteAll] (el calendario se acaba de crear, p. ej. porque la persona lo borró en Calendario) se escribe
     * todo otra vez. Solo se quitan eventos que AllThis apuntó como suyos en [links].
     */
    fun plan(items: List<OwnCalItem>, links: Map<String, String>, sigs: Map<String, String>, rewriteAll: Boolean = false): OwnCalOps {
        val keys = items.map { it.key }.toSet()
        val upserts = items.filter { rewriteAll || links[it.key] == null || sigs[it.key] != it.signature() }
            .map { OwnUpsert(it, if (rewriteAll) null else links[it.key]) }
        val removes = if (rewriteAll) emptyMap() else links.filterKeys { it !in keys }
        return OwnCalOps(upserts, removes)
    }

    /** Datos tras escribir: se apunta lo guardado, se olvida lo quitado y lo que ya no existe. */
    fun apply(d: AppData, calendarId: String, items: List<OwnCalItem>, write: OwnCalWrite, rewriteAll: Boolean, now: Long): AppData {
        val sigOf = items.associate { it.key to it.signature() }
        val baseLinks = if (rewriteAll) emptyMap() else d.ownCalLinks
        val baseSigs = if (rewriteAll) emptyMap() else d.ownCalSigs
        val links = (baseLinks - write.removed.toSet()) + write.saved
        val sigs = (baseSigs - write.removed.toSet()) + write.saved.keys.associateWith { sigOf[it].orEmpty() }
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
        val ops = OwnCalendar.plan(items, d.ownCalLinks, d.ownCalSigs, rewriteAll = ready.created)
        val write = if (ops.upserts.isEmpty() && ops.removes.isEmpty()) OwnCalWrite(emptyMap(), emptyList(), emptyList())
            else AppleCalendar.writeOwn(id, ops)
        store.update { OwnCalendar.apply(it, id, items, write, ready.created, Store.now()) }
        onDone(OwnCalendar.summary(write))
    }
}

fun Store.setOwnCalendar(on: Boolean) = update { it.copy(ownCalOn = on) }
fun Store.setOwnCalendarKind(kind: String, on: Boolean) = update { d ->
    d.copy(ownCalKinds = if (on) (d.ownCalKinds + kind).distinct() else d.ownCalKinds - kind)
}

/** Quita el calendario «AllThis» del iPhone (solo ese: lo creó AllThis) y olvida sus eventos. Los datos de AllThis no se tocan. */
internal fun Store.removeOwnCalendar(): String? {
    val d = data.value
    val err = if (d.ownCalId.isBlank()) null else AppleCalendar.removeOwnCalendar(d.ownCalId)
    if (err == null) update { it.copy(ownCalOn = false, ownCalId = "", ownCalLinks = emptyMap(), ownCalSigs = emptyMap(), ownCalSyncedAt = 0) }
    return err
}
