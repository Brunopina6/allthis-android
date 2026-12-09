package com.allthis.ios.data

// Funciones nuevas de Trabajo (9-dic): fichar con un enlace `allthis://fichar?accion=…` desde una automatización de Atajos («Al llegar
// a», «Al salir de», una pegatina NFC). Se aplica al momento con la hora real y siempre se puede deshacer.

/** Qué pide el enlace de fichaje. */
enum class ClockAction(val label: String) { IN("entrada"), OUT("salida"), PAUSE("pausa"), TOGGLE("alternar") }

/**
 * Resultado de fichar por enlace. [before] es el fichaje como estaba (null si se creó uno nuevo) y [after] como ha quedado; con los
 * dos se deshace. [done] es false si no se ha cambiado nada (entrada repetida, salida a los pocos segundos…), con el motivo en [text].
 */
data class ClockLinkResult(val done: Boolean, val text: String, val before: ClockEntry? = null, val after: ClockEntry? = null)

object ClockLinks {
    /** Una salida a menos de 2 minutos de la entrada se ignora (la automatización «Al salir» salta a veces nada más llegar). */
    internal const val MIN_OUT_MS = 2 * 60_000L

    fun parseAction(raw: String?): ClockAction? = when (Norm.text(raw.orEmpty())) {
        "", "alternar", "toggle", "cambiar" -> ClockAction.TOGGLE
        "entrada", "entrar", "in", "llegar", "llegada" -> ClockAction.IN
        "salida", "salir", "out", "irse" -> ClockAction.OUT
        "pausa", "pause", "descanso" -> ClockAction.PAUSE
        else -> null
    }

    /** Enlace de AllThis para cada acción (el que se pone en Atajos, dentro del de LiveContainer). */
    fun url(a: ClockAction) = "allthis://fichar?accion=${a.label}"

    /** Lo que haría [a] con los fichajes de [clock] a la hora [now] (sin guardar nada). */
    fun apply(clock: List<ClockEntry>, a: ClockAction, now: Long, newId: String): ClockLinkResult {
        val open = clock.filter { it.end == null }.maxByOrNull { it.start }
        val action = if (a == ClockAction.TOGGLE) (if (open == null) ClockAction.IN else ClockAction.OUT) else a
        val at = Time.hhmm(now)
        return when (action) {
            ClockAction.IN -> if (open != null) ClockLinkResult(false, "Ya estabas dentro desde las ${Time.hhmm(open.start)}: no se ha fichado otra entrada.")
            else ClockEntry(newId, now).let { ClockLinkResult(true, "Entrada fichada a las $at.", null, it) }
            ClockAction.OUT -> when {
                open == null -> ClockLinkResult(false, "No había ninguna entrada abierta: no se ha fichado la salida.")
                now - open.start < MIN_OUT_MS -> ClockLinkResult(false, "La entrada es de hace menos de 2 minutos (${Time.hhmm(open.start)}): no se ha fichado la salida.")
                else -> {
                    val pause = open.pauseFrom?.let { ((now - it) / 60_000).toInt().coerceAtLeast(0) } ?: 0
                    val closed = open.copy(end = now, pauseFrom = null, pauseMinutes = open.pauseMinutes + pause)
                    ClockLinkResult(true, "Salida fichada a las $at · ${Time.hours(ClockMath.worked(closed, now))} trabajadas." +
                        if (pause > 0) " La pausa abierta se ha cerrado ($pause min)." else "", open, closed)
                }
            }
            ClockAction.PAUSE -> when {
                open == null -> ClockLinkResult(false, "No estás dentro: no se ha fichado la pausa.")
                open.pauseFrom == null -> open.copy(pauseFrom = now).let { ClockLinkResult(true, "Pausa empezada a las $at.", open, it) }
                else -> {
                    val mins = ((now - open.pauseFrom) / 60_000).toInt().coerceAtLeast(0)
                    open.copy(pauseFrom = null, pauseMinutes = open.pauseMinutes + mins).let { ClockLinkResult(true, "Pausa terminada a las $at ($mins min).", open, it) }
                }
            }
            ClockAction.TOGGLE -> error("no llega")
        }
    }
}

/** Ficha por enlace (o por el botón de pausa) y guarda el cambio. */
fun Store.clockByLink(a: ClockAction, now: Long = Store.now()): ClockLinkResult {
    var res = ClockLinkResult(false, "")
    update { d ->
        res = ClockLinks.apply(d.clock, a, now, newKey())
        val after = res.after
        when {
            !res.done || after == null -> d
            res.before == null -> d.copy(clock = d.clock + after)
            else -> d.copy(clock = d.clock.map { if (it.id == after.id) after else it })
        }
    }
    return res
}

/**
 * Deshace un fichaje por enlace: quita la entrada creada o deja el fichaje como estaba. Solo si nadie lo ha cambiado después (si se
 * corrigió a mano, se respeta y devuelve false).
 */
fun Store.undoClockLink(r: ClockLinkResult): Boolean {
    val after = r.after ?: return false
    var ok = false
    update { d ->
        val cur = d.clock.firstOrNull { it.id == after.id }
        if (cur != after) d else {
            ok = true
            val before = r.before
            if (before == null) d.copy(clock = d.clock.filterNot { it.id == after.id }) else d.copy(clock = d.clock.map { if (it.id == after.id) before else it })
        }
    }
    return ok
}
