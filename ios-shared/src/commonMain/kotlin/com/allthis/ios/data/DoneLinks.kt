package com.allthis.ios.data

/**
 * «Hecho hoy» desde fuera de la app (9-dic, 2.ª ronda): `allthis://hecho?registro=<id>` para un botón de la pantalla de inicio o
 * una pegatina NFC con Atajos (en la maceta, el pastillero o la caldera). Cubre en la práctica el nodo `tools.nfc` de Android,
 * que sigue planeado.
 *
 * Reglas: solo registros que existen y tienen acción rápida ([KindSpec.action]: «Hecha hoy», «Regada hoy», «Tomada hoy»,
 * «Mantenimiento hecho»…); se apunta con la misma lógica que el botón de la tarjeta ([Store.recAction]); si ya estaba hecho hoy no
 * se duplica; «Deshacer» devuelve el registro a como estaba (solo lo que toca la acción). Las secciones protegidas piden Face ID
 * antes (App.kt, con [nodeOf]).
 */
object DoneLinks {
    /** Ids de registro aceptados en el enlace (los del iPhone y los importados de Android, «a-plants-12»). */
    internal val idShape = Regex("^[A-Za-z0-9._-]{1,80}$")

    fun link(recordId: String): String = "allthis://hecho?registro=$recordId"

    /** El que hay que poner en Atajos mientras AllThis vive dentro de LiveContainer. */
    fun liveContainerLink(recordId: String): String = IncomingLinks.viaLiveContainer(link(recordId))

    sealed interface Check {
        /** Se puede apuntar: [action] es el texto del botón («Regada hoy»). */
        data class Ready(val rec: Rec, val action: String, val nodeId: String?) : Check
        data class AlreadyToday(val rec: Rec, val action: String, val nodeId: String?) : Check
        data class Missing(val reason: String) : Check
    }

    fun check(d: AppData, recordId: String, today: String = Format.today().toString()): Check {
        val r = d.records.firstOrNull { it.id == recordId }
            ?: return Check.Missing("Ese registro ya no está en AllThis (quizá se borró). No se ha apuntado nada.")
        val action = RecordSpecs.kind(r.kind)?.action
            ?: return Check.Missing("«${r.title.ifBlank { "Este registro" }}» no tiene «Hecho hoy». No se ha apuntado nada.")
        val node = NodeLock.nodeOfKind(r.kind)
        return if (today in r.history) Check.AlreadyToday(r, action, node) else Check.Ready(r, action, node)
    }

    /** Sección del registro del enlace (para pedir Face ID si está protegida); null si no existe. */
    fun nodeOf(d: AppData, recordId: String): String? = d.records.firstOrNull { it.id == recordId }?.let { NodeLock.nodeOfKind(it.kind) }

    /** Apunta hoy si se puede. Devuelve el registro de antes (para «Deshacer») o null si no se ha tocado nada. */
    fun apply(store: Store, recordId: String): Rec? {
        val c = check(store.data.value, recordId) as? Check.Ready ?: return null
        store.recAction(recordId)
        return c.rec
    }

    /** Deshace lo apuntado: historial, fecha y datos de la acción vuelven a como estaban; lo demás que se haya cambiado se queda. */
    fun undo(store: Store, before: Rec) = store.update { d ->
        d.copy(records = d.records.map { if (it.id == before.id) it.copy(history = before.history, date = before.date, extra = before.extra) else it })
    }
}
