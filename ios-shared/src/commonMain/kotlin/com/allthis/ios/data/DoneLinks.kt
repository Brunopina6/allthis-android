package com.allthis.ios.data

/**
 * «Hecho hoy» desde fuera de la app (9-dic, 2.ª ronda): `allthis://hecho?registro=<id>` para un botón de la pantalla de inicio o
 * una pegatina NFC con Atajos (en la maceta, el pastillero o la caldera). Cubre en la práctica el nodo `tools.nfc` de Android,
 * que sigue planeado.
 *
 * Reglas: solo registros que existen y tienen acción rápida ([KindSpec.action]: «Hecha hoy», «Regada hoy», «Tomada hoy»,
 * «Mantenimiento hecho»…); se apunta con la misma lógica que el botón de la tarjeta ([Store.recAction]); si ya estaba hecho hoy no
 * se duplica; «Deshacer» quita solo lo que apuntó y respeta lo que se haya cambiado después en la ficha. Las secciones protegidas piden Face ID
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

    /** Lo que hizo un apunte: el registro justo antes ([before]) y justo después ([after]). Solo en memoria, para «Deshacer». */
    data class Applied(val before: Rec, val after: Rec)

    /** Apunta hoy si se puede. Devuelve el antes y el después (para «Deshacer») o null si no se ha tocado nada. */
    fun apply(store: Store, recordId: String): Applied? {
        val c = check(store.data.value, recordId) as? Check.Ready ?: return null
        store.recAction(recordId)
        val after = store.data.value.records.firstOrNull { it.id == recordId } ?: return null
        return Applied(c.rec, after)
    }

    /**
     * Deshace solo lo que cambió el apunte, sobre el registro tal como está ahora: quita del historial lo que se añadió y
     * devuelve la fecha y los datos que tocó la acción, pero solo si siguen como los dejó. Lo que se haya cambiado después
     * en la ficha (horas de las tomas, «Desde», un riego puesto a mano, mantenimientos nuevos…) se queda.
     * Devuelve true si algo que tocó la acción se había cambiado después y se ha mantenido (para decirlo en pantalla).
     */
    fun undo(store: Store, done: Applied): Boolean {
        var kept = false
        store.update { d ->
            d.copy(records = d.records.map { r ->
                if (r.id != done.before.id) r else revert(r, done).also { kept = it.second }.first
            })
        }
        return kept
    }

    /** [undo] sin guardar: (registro deshecho, si se ha mantenido algo cambiado después). */
    internal fun revert(current: Rec, done: Applied): Pair<Rec, Boolean> {
        val (before, after) = done
        var kept = false
        // Historial: fuera lo que añadió el apunte; lo demás (también lo añadido después) se queda.
        val added = after.history.toSet() - before.history.toSet()
        val history = current.history.filterNot { it in added }
        // Fecha: vuelve a la de antes solo si la acción la cambió y nadie la ha tocado después.
        val date = when {
            after.date == before.date -> current.date
            current.date == after.date -> before.date
            else -> { kept = true; current.date }
        }
        // Datos propios de la sección: clave a clave, con la misma regla. Los mantenimientos, uno a uno.
        var extra = current.extra
        for (k in before.extra.keys + after.extra.keys) {
            val b = before.extra[k]
            val a = after.extra[k]
            if (b == a || k == InventoryMaint.KEY) continue
            val now = current.extra[k]
            if (now == a) extra = if (b == null) extra - k else extra + (k to b) else kept = true
        }
        var out = current.copy(history = history, date = date, extra = extra)
        if (before.extra[InventoryMaint.KEY] != after.extra[InventoryMaint.KEY] && InventoryMaint.KEY in current.extra) {
            val (maints, keptMaint) = revertMaints(InventoryMaint.list(current), InventoryMaint.list(before), InventoryMaint.list(after))
            if (keptMaint) kept = true
            if (maints != InventoryMaint.list(current)) out = InventoryMaint.withList(out, maints)
        }
        return out to kept
    }

    /** Cada mantenimiento que tocó el apunte vuelve a su última vez e historial de antes; los añadidos o borrados después, como estén. */
    private fun revertMaints(current: List<Maint>, before: List<Maint>, after: List<Maint>): Pair<List<Maint>, Boolean> {
        var kept = false
        val b = before.associateBy { it.id }
        val a = after.associateBy { it.id }
        val list = current.map { m ->
            val mb = b[m.id] ?: return@map m
            val ma = a[m.id] ?: return@map m
            if (ma == mb) return@map m
            val added = ma.history.toSet() - mb.history.toSet()
            val last = when {
                ma.last == mb.last -> m.last
                m.last == ma.last -> mb.last
                else -> { kept = true; m.last }
            }
            m.copy(last = last, history = m.history.filterNot { it in added })
        }
        return list to kept
    }
}
