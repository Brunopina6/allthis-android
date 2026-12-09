package com.allthis.ios.data

/** En el ordenador no hay Recordatorios: las listas, los recordatorios y el permiso se fijan en las pruebas. */
actual object AppleReminders {
    var access = CalAccess.UNKNOWN
    var grantOnRequest = true
    /** Motivo para no pedir el permiso (como dentro de LiveContainer sin la clave); null = se puede pedir. */
    var blockedReason: String? = null
    val listsStored = mutableListOf(ReminderListInfo("l1", "Recordatorios"), ReminderListInfo("l2", "Compras"))
    val stored = mutableListOf<AppleReminder>()
    val completed = mutableListOf<String>()
    var requests = 0
    private var seq = 0

    fun reset() {
        access = CalAccess.UNKNOWN; grantOnRequest = true; blockedReason = null; stored.clear(); completed.clear(); requests = 0; seq = 0
        listsStored.clear(); listsStored += listOf(ReminderListInfo("l1", "Recordatorios"), ReminderListInfo("l2", "Compras"))
    }

    actual fun status(): String = access
    actual fun blocked(): String? = blockedReason?.takeIf { access == CalAccess.UNKNOWN }

    actual fun requestAccess(onResult: (Boolean, String?) -> Unit) {
        blocked()?.let { return onResult(false, it) }
        requests++
        if (access == CalAccess.UNKNOWN) access = if (grantOnRequest) CalAccess.GRANTED else CalAccess.DENIED
        onResult(access == CalAccess.GRANTED, if (access == CalAccess.GRANTED) null else RemindersText.explain(access))
    }

    actual fun lists(): List<ReminderListInfo> = if (access == CalAccess.GRANTED) listsStored.toList() else emptyList()

    actual fun incomplete(listIds: List<String>, onResult: (List<AppleReminder>, String?) -> Unit) {
        if (access != CalAccess.GRANTED) return onResult(emptyList(), RemindersText.explain(access))
        onResult(stored.filter { it.id !in completed && (listIds.isEmpty() || it.listId in listIds) }, null)
    }

    actual fun complete(id: String): String? {
        if (access != CalAccess.GRANTED) return RemindersText.explain(access)
        if (stored.none { it.id == id }) return "Ese recordatorio ya no está en Recordatorios."
        completed += id
        return null
    }

    actual fun add(listId: String?, title: String, due: String?, time: String?, notes: String): Pair<String?, String?> {
        if (access != CalAccess.GRANTED && access != CalAccess.WRITE_ONLY) return null to RemindersText.explain(access)
        val list = listsStored.firstOrNull { it.id == listId } ?: listsStored.first()
        val id = "r-${++seq}"
        stored += AppleReminder(id, title, due, time, list.title, list.id)
        return id to null
    }
}
