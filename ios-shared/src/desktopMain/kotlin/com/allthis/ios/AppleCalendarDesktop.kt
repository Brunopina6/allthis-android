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
        calendars.clear(); ownEvents.clear(); failKeys.clear(); writes = 0; seq = 0; blockedReason = null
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

    actual fun ensureOwnCalendar(savedId: String): OwnCalReady {
        if (savedId.isNotBlank() && savedId in calendars) return OwnCalReady(savedId, created = false)
        val id = "cal-${++seq}"
        calendars[id] = OwnCalendar.TITLE
        return OwnCalReady(id, created = true)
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
            saved[u.item.key] = id
        }
        val removed = ops.removes.filter { (_, id) -> ownEvents[id]?.first.let { it == null || it == calendarId } }.onEach { (_, id) -> ownEvents.remove(id) }.keys.toList()
        return OwnCalWrite(saved, removed, failed)
    }

    actual fun removeOwnCalendar(calendarId: String): String? {
        if (calendars[calendarId] != OwnCalendar.TITLE) return "Ese calendario no es el de AllThis."
        calendars.remove(calendarId)
        ownEvents.entries.removeAll { it.value.first == calendarId }
        return null
    }
}
