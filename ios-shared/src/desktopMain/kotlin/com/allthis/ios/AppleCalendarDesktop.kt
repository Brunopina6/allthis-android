package com.allthis.ios.data

/** En el ordenador no hay EventKit: el permiso y los eventos se fijan en las pruebas. */
actual object AppleCalendar {
    var access = CalAccess.UNKNOWN
    /** Qué contesta la persona cuando se le pide permiso. */
    var grantOnRequest = true
    var stored = mutableListOf<AppleEvent>()
    val added = mutableListOf<AppleDraft>()
    var requests = 0

    fun reset() { access = CalAccess.UNKNOWN; grantOnRequest = true; stored = mutableListOf(); added.clear(); requests = 0 }

    actual fun status(): String = access

    actual fun requestAccess(onResult: (Boolean, String?) -> Unit) {
        requests++
        if (access == CalAccess.UNKNOWN) access = if (grantOnRequest) CalAccess.GRANTED else CalAccess.DENIED
        onResult(access == CalAccess.GRANTED, if (access == CalAccess.GRANTED) null else CalAccess.explain(access))
    }

    actual fun events(from: String, to: String, onResult: (List<AppleEvent>, String?) -> Unit) {
        if (access != CalAccess.GRANTED) return onResult(emptyList(), CalAccess.explain(access))
        onResult(stored.filter { it.date in from..to }, null)
    }

    actual fun add(draft: AppleDraft, onResult: (String?, String?) -> Unit) {
        if (access == CalAccess.UNKNOWN) requestAccess { _, _ -> }
        if (access != CalAccess.GRANTED && access != CalAccess.WRITE_ONLY) return onResult(null, CalAccess.explain(access))
        added += draft
        val id = "apple-${added.size}"
        stored += AppleEvent(id, draft.title, draft.date, draft.time, draft.endDate, draft.endTime, draft.time == null, "Calendario", draft.place)
        onResult(id, null)
    }
}
