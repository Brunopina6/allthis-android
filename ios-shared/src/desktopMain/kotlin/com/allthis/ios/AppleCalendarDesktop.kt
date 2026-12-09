package com.allthis.ios.data

/** En el ordenador no hay EventKit: el permiso y los eventos se fijan en las pruebas. */
actual object AppleCalendar {
    var access = CalAccess.UNKNOWN
    /** Qué contesta la persona cuando se le pide permiso. */
    var grantOnRequest = true
    var stored = mutableListOf<AppleEvent>()
    val added = mutableListOf<AppleDraft>()
    var requests = 0

    /** Calendarios del iPhone de mentira: id → nombre. «casa» es un calendario de la persona (AllThis nunca debe tocarlo). */
    val calendars = linkedMapOf<String, String>()
    /** Eventos por id: (id del calendario, lo escrito). */
    val ownEvents = linkedMapOf<String, Pair<String, OwnCalItem>>()
    /** Claves que fallan al guardar (para probar los errores). */
    val failKeys = mutableSetOf<String>()
    var writes = 0
    /** Motivo para no pedir el permiso (como dentro de LiveContainer sin la clave); null = se puede pedir. */
    var blockedReason: String? = null
    private var seq = 0

    fun reset() {
        access = CalAccess.UNKNOWN; grantOnRequest = true; stored = mutableListOf(); added.clear(); requests = 0
        calendars.clear(); ownEvents.clear(); tags.clear(); failKeys.clear(); writes = 0; seq = 0; blockedReason = null
    }

    actual fun status(): String = access

    actual fun requestAccess(onResult: (Boolean, String?) -> Unit) {
        requests++
        if (access == CalAccess.UNKNOWN) access = if (grantOnRequest) CalAccess.GRANTED else CalAccess.DENIED
        onResult(access == CalAccess.GRANTED, if (access == CalAccess.GRANTED) null else CalAccess.explain(access))
    }

    actual fun events(from: String, to: String, onResult: (List<AppleEvent>, String?) -> Unit) {
        if (access != CalAccess.GRANTED) return onResult(emptyList(), CalAccess.explain(access))
        val own = ownEvents.map { (id, v) -> AppleEvent(id, v.second.title, v.second.date, v.second.time, calendar = calendars[v.first].orEmpty(), calendarId = v.first) }
        onResult((stored + own).filter { it.date in from..to }, null)
    }

    actual fun add(draft: AppleDraft, onResult: (String?, String?) -> Unit) {
        if (access == CalAccess.UNKNOWN) requestAccess { _, _ -> }
        if (access != CalAccess.GRANTED && access != CalAccess.WRITE_ONLY) return onResult(null, CalAccess.explain(access))
        added += draft
        val id = "apple-${added.size}"
        stored += AppleEvent(id, draft.title, draft.date, draft.time, draft.endDate, draft.endTime, draft.time == null, "Calendario", draft.place)
        onResult(id, null)
    }

    actual fun blocked(): String? = blockedReason?.takeIf { access == CalAccess.UNKNOWN }

    /** Marca de AllThis de cada evento (la URL que pone EventKit en iOS): id del evento → URL. Lo apuntado a mano no la lleva. */
    val tags = linkedMapOf<String, String>()

    actual fun ensureOwnCalendar(savedId: String): OwnCalReady {
        if (savedId.isNotBlank() && savedId in calendars) return OwnCalReady(savedId, created = false)
        // Identificador perdido: el que ya se llama «AllThis», antes que crear otro.
        calendars.entries.firstOrNull { it.value == OwnCalendar.TITLE }?.let { return OwnCalReady(it.key, created = false) }
        val id = "cal-${++seq}"
        calendars[id] = OwnCalendar.TITLE
        return OwnCalReady(id, created = true)
    }

    actual fun ownState(calendarId: String, linked: Set<String>, from: String, to: String): OwnCalState? {
        if (calendarId !in calendars) return null
        val mine = ownEvents.filterValues { it.first == calendarId }
        val tagged = mine.keys.mapNotNull { id -> OwnCalendar.keyFromUrl(tags[id])?.let { id to it } }
        return OwnCalState(linked.filter { it in mine }.toSet(), tagged)
    }

    actual fun writeOwn(calendarId: String, ops: OwnCalOps): OwnCalWrite {
        writes++
        if (calendarId !in calendars) return OwnCalWrite(emptyMap(), emptyList(), ops.upserts.map { it.item.key }, "No está el calendario «AllThis».")
        val saved = linkedMapOf<String, String>()
        val failed = mutableListOf<String>()
        ops.upserts.forEach { u ->
            if (u.item.key in failKeys) { failed += u.item.key; return@forEach }
            // Solo se reutiliza un evento si es del calendario «AllThis»; si no, se crea otro (nunca se toca uno ajeno).
            val id = u.eventId?.takeIf { ownEvents[it]?.first == calendarId } ?: "ev-${++seq}"
            ownEvents[id] = calendarId to u.item
            tags[id] = OwnCalendar.tagUrl(u.item.key)
            saved[u.item.key] = id
        }
        val removed = ops.removes.filter { r -> ownEvents[r.eventId]?.first.let { it == null || it == calendarId } }
            .onEach { r -> ownEvents.remove(r.eventId); tags.remove(r.eventId) }.map { it.eventId }
        return OwnCalWrite(saved, removed, failed)
    }

    actual fun removeOwnCalendar(calendarId: String): OwnCalRemoved {
        val id = calendarId.takeIf { calendars[it] != null } ?: calendars.entries.firstOrNull { it.value == OwnCalendar.TITLE }?.key
            ?: return OwnCalRemoved(removed = false)
        if (calendars[id] != OwnCalendar.TITLE) return OwnCalRemoved(false, "Ese calendario no es el de AllThis.")
        calendars.remove(id)
        ownEvents.entries.removeAll { it.value.first == id }
        return OwnCalRemoved(removed = true)
    }
}
