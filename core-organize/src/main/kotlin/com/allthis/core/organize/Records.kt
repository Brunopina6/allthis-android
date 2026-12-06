package com.allthis.core.organize

import com.allthis.core.common.text.TextNormalizer
import java.time.LocalDate
import java.time.temporal.ChronoUnit

// =====================================================================================================
// 0.9.18 · Registros personales: préstamos de objetos, dónde guardé las cosas, plantas, mascotas, regalos,
// dinero prestado, viajes, diario y objetivos/hábitos. Lógica pura, sin Android, probada en JVM.
// =====================================================================================================

// ---------------- Objetos prestados ----------------

enum class LendState(val label: String) { RETURNED("Devuelto"), OVERDUE("Pasó la fecha"), SOON("Vuelve pronto"), OUT("Prestado") }

object Lending {
    /** Estado de un préstamo de un objeto. «Pronto»: faltan 3 días o menos para la fecha de devolución. */
    fun state(due: LocalDate?, returned: Boolean, today: LocalDate): LendState = when {
        returned -> LendState.RETURNED
        due == null -> LendState.OUT
        due.isBefore(today) -> LendState.OVERDUE
        ChronoUnit.DAYS.between(today, due) <= 3 -> LendState.SOON
        else -> LendState.OUT
    }

    /** «Hace 12 días» desde que se prestó. */
    fun daysOut(since: LocalDate?, today: LocalDate): Long? = since?.let { ChronoUnit.DAYS.between(it, today).coerceAtLeast(0) }
}

// ---------------- Plantas: riego cada N días ----------------

enum class WaterState(val label: String) { DUE("Toca regar"), TODAY("Riego hoy"), SOON("Mañana"), OK("Regada") }

object Watering {
    /** Próximo riego: último riego + N días. Si nunca se ha regado, toca desde el día en que se apuntó. */
    fun next(lastWatered: LocalDate?, everyDays: Int?, since: LocalDate): LocalDate? {
        val n = everyDays?.takeIf { it > 0 } ?: return null
        return lastWatered?.plusDays(n.toLong()) ?: since
    }

    fun state(next: LocalDate?, today: LocalDate): WaterState = when {
        next == null -> WaterState.OK
        next.isBefore(today) -> WaterState.DUE
        next == today -> WaterState.TODAY
        next == today.plusDays(1) -> WaterState.SOON
        else -> WaterState.OK
    }
}

// ---------------- Dinero prestado y gastos compartidos ----------------

/** Un apunte entre personas: [owedToMe] true = «me deben»; false = «debo». */
data class DebtEntry(val person: String, val cents: Long, val owedToMe: Boolean, val settled: Boolean = false)

/** Saldo con una persona: positivo = te debe; negativo = le debes. */
data class PersonBalance(val person: String, val cents: Long, val open: Int)

object Balances {
    /**
     * Saldo neto por persona con los apuntes pendientes (los saldados no cuentan). El nombre se agrupa sin
     * mayúsculas ni acentos («Ána» y «ana» son la misma persona) y se muestra como se escribió la primera vez.
     * Orden: los saldos más grandes (en valor absoluto) primero; los que quedan a cero salen al final.
     */
    fun perPerson(entries: List<DebtEntry>): List<PersonBalance> =
        entries.filter { !it.settled && it.person.isNotBlank() }
            .groupBy { TextNormalizer.normalize(it.person.trim()) }
            .map { (_, l) -> PersonBalance(l.first().person.trim(), l.sumOf { if (it.owedToMe) it.cents else -it.cents }, l.size) }
            .sortedWith(compareBy<PersonBalance> { it.cents == 0L }.thenByDescending { kotlin.math.abs(it.cents) }.thenBy { it.person.lowercase() })

    /** Totales pendientes: (me deben, debo), cada uno en positivo. */
    fun totals(entries: List<DebtEntry>): Pair<Long, Long> {
        val b = perPerson(entries)
        return b.filter { it.cents > 0 }.sumOf { it.cents } to b.filter { it.cents < 0 }.sumOf { -it.cents }
    }
}

// ---------------- Hábitos: rachas ----------------

object Streaks {
    /**
     * Días seguidos hasta hoy. Si hoy aún no está marcado, la racha sigue viva desde ayer
     * (no se rompe hasta que termina el día).
     */
    fun current(days: Collection<LocalDate>, today: LocalDate): Int {
        val set = days.toSet()
        var d = if (today in set) today else today.minusDays(1)
        var n = 0
        while (d in set) { n++; d = d.minusDays(1) }
        return n
    }

    /** La racha más larga del historial. */
    fun best(days: Collection<LocalDate>): Int {
        val sorted = days.toSortedSet()
        var best = 0; var run = 0; var prev: LocalDate? = null
        for (d in sorted) {
            run = if (prev != null && prev.plusDays(1) == d) run + 1 else 1
            best = maxOf(best, run); prev = d
        }
        return best
    }

    /** Días marcados de los últimos [window] días (incluido hoy). */
    fun doneInLast(days: Collection<LocalDate>, today: LocalDate, window: Int = 7): Int =
        days.toSet().count { !it.isAfter(today) && it.isAfter(today.minusDays(window.toLong())) }
}

// ---------------- Objetivos con progreso ----------------

object Goals {
    /** Progreso de 0 a 100 (acotado). Sin objetivo válido, 0. */
    fun percent(progress: Long, target: Long): Int =
        if (target <= 0) 0 else ((progress.coerceAtLeast(0) * 100) / target).coerceIn(0, 100).toInt()

    fun reached(progress: Long, target: Long) = target > 0 && progress >= target
}

// ---------------- Viajes ----------------

enum class TripState(val label: String) { UPCOMING("Próximo"), ONGOING("De viaje"), PAST("Pasado"), UNDATED("Sin fechas") }

object Trips {
    /** Días del viaje contando el de ida y el de vuelta (del 1 al 3 = 3 días). */
    fun days(start: LocalDate?, end: LocalDate?): Int? {
        start ?: return null
        val e = end ?: start
        if (e.isBefore(start)) return null
        return ChronoUnit.DAYS.between(start, e).toInt() + 1
    }

    fun state(start: LocalDate?, end: LocalDate?, today: LocalDate): TripState = when {
        start == null -> TripState.UNDATED
        today.isBefore(start) -> TripState.UPCOMING
        !today.isAfter(end ?: start) -> TripState.ONGOING
        else -> TripState.PAST
    }

    /** Días que faltan para salir (null si ya ha empezado o no tiene fecha). */
    fun daysUntil(start: LocalDate?, today: LocalDate): Long? = start?.takeIf { it.isAfter(today) }?.let { ChronoUnit.DAYS.between(today, it) }

    /** Presupuesto por día, en céntimos. */
    fun perDay(budgetCents: Long?, start: LocalDate?, end: LocalDate?): Long? {
        val d = days(start, end) ?: return null
        return budgetCents?.takeIf { it > 0 }?.let { it / d }
    }
}

// ---------------- Diario: «Hace 1, 2 y 5 años» ----------------

object Memories {
    val YEARS = listOf(1, 2, 5)

    /**
     * Entradas escritas tal día como hoy hace 1, 2 y 5 años. El 29 de febrero aparece el 28 en los años
     * que no son bisiestos (para que no se pierda). Devuelve solo los años que tienen algo.
     */
    fun <T> onThisDay(entries: List<T>, date: (T) -> LocalDate, today: LocalDate, years: List<Int> = YEARS): Map<Int, List<T>> =
        years.associateWith { y ->
            val target = today.minusYears(y.toLong())
            entries.filter { e -> sameDay(date(e), target, today) }
        }.filterValues { it.isNotEmpty() }

    private fun sameDay(d: LocalDate, target: LocalDate, today: LocalDate): Boolean {
        if (d == target) return true
        // Hoy es 28-feb de un año no bisiesto: también vale una entrada de un 29-feb de hace N años.
        return d.monthValue == 2 && d.dayOfMonth == 29 && today.monthValue == 2 && today.dayOfMonth == 28 &&
            !today.isLeapYear && d.year == target.year
    }

    /** Agrupa por mes («diciembre de 2026») de lo más reciente a lo más antiguo, para la línea temporal. */
    fun <T> timeline(entries: List<T>, date: (T) -> LocalDate): List<Pair<java.time.YearMonth, List<T>>> =
        entries.groupBy { java.time.YearMonth.from(date(it)) }.toSortedMap(compareByDescending { it })
            .map { (k, v) -> k to v.sortedByDescending(date) }
}

// ---------------- Regalos y relaciones ----------------

object Relations {
    /** Días desde el último contacto (null si nunca se anotó). */
    fun daysSinceContact(last: LocalDate?, today: LocalDate): Long? = last?.let { ChronoUnit.DAYS.between(it, today).coerceAtLeast(0) }

    /** Toca escribir o llamar: más de [days] días sin contacto. */
    fun contactDue(last: LocalDate?, today: LocalDate, days: Int = 30): Boolean =
        last == null || ChronoUnit.DAYS.between(last, today) > days
}

// =====================================================================================================
// 0.9.19 · Despensa, lista de deseos, repartos entre varios e itinerario de viaje.
// =====================================================================================================

// ---------------- Despensa con caducidades ----------------

enum class PantryState(val label: String) { EXPIRED("Caducado"), SOON("Caduca pronto"), OK("En fecha"), UNDATED("Sin fecha") }

object Pantry {
    /** «Pronto»: caduca hoy o en los próximos 3 días. */
    fun state(expiry: LocalDate?, today: LocalDate): PantryState = when {
        expiry == null -> PantryState.UNDATED
        expiry.isBefore(today) -> PantryState.EXPIRED
        ChronoUnit.DAYS.between(today, expiry) <= 3 -> PantryState.SOON
        else -> PantryState.OK
    }

    /**
     * Día del aviso: el anterior a la caducidad. Si ya ha pasado ese día pero el producto aún no ha caducado
     * (se apuntó tarde), se avisa hoy. Caducado o sin fecha: sin aviso.
     */
    fun reminderDay(expiry: LocalDate?, today: LocalDate): LocalDate? {
        expiry ?: return null
        if (expiry.isBefore(today)) return null
        return maxOf(expiry.minusDays(1), today)
    }

    /** Orden de la lista: primero lo que caduca antes; lo que no tiene fecha, al final. */
    fun <T> sorted(items: List<T>, expiry: (T) -> LocalDate?, name: (T) -> String): List<T> =
        items.sortedWith(compareBy<T> { expiry(it) ?: LocalDate.MAX }.thenBy { name(it).lowercase() })
}

// ---------------- Lista de deseos con precio objetivo ----------------

object Wishes {
    /** El precio actual ya está en el objetivo o por debajo. */
    fun reached(currentCents: Long?, targetCents: Long?): Boolean =
        currentCents != null && targetCents != null && targetCents > 0 && currentCents <= targetCents

    /** Cuánto falta para llegar al objetivo (0 si ya ha llegado; null si falta algún precio). */
    fun gap(currentCents: Long?, targetCents: Long?): Long? {
        if (currentCents == null || targetCents == null || targetCents <= 0) return null
        return (currentCents - targetCents).coerceAtLeast(0)
    }
}

// ---------------- Repartos entre varias personas ----------------

/** Un gasto del grupo: quién pagó, cuánto (céntimos) y entre quién se reparte (vacío = entre todos). */
data class SplitExpense(val payer: String, val cents: Long, val among: List<String> = emptyList())

/** Saldo de una persona en el grupo: positivo = le deben; negativo = debe. [paid] y [share] para explicarlo. */
data class SplitBalance(val person: String, val paid: Long, val share: Long) {
    val cents get() = paid - share
}

/** Un pago para saldar: [from] paga [cents] a [to]. */
data class SplitTransfer(val from: String, val to: String, val cents: Long)

object Splits {
    private fun key(name: String) = TextNormalizer.normalize(name.trim())

    /**
     * Saldos por persona, siempre en céntimos enteros. Cada gasto se divide a partes iguales entre quienes lo
     * comparten; el resto de la división (los céntimos que sobran) se reparte de uno en uno siguiendo el orden de
     * los participantes del grupo, así que el resultado siempre es el mismo y la suma cuadra al céntimo.
     * Los nombres se comparan sin mayúsculas ni acentos. Quien pague o participe sin estar en la lista se añade al final.
     */
    fun balances(participants: List<String>, expenses: List<SplitExpense>): List<SplitBalance> {
        val order = LinkedHashMap<String, String>() // clave → nombre tal y como se escribió
        fun add(n: String) { if (n.isNotBlank()) order.getOrPut(key(n)) { n.trim() } }
        participants.forEach(::add)
        expenses.forEach { e -> add(e.payer); e.among.forEach(::add) }
        val paid = order.keys.associateWith { 0L }.toMutableMap()
        val share = order.keys.associateWith { 0L }.toMutableMap()
        val position = order.keys.withIndex().associate { it.value to it.index }
        for (e in expenses) {
            if (e.cents <= 0 || e.payer.isBlank()) continue
            val among = e.among.map(::key).filter { it.isNotEmpty() }.distinct().ifEmpty { order.keys.toList() }
                .sortedBy { position.getValue(it) }
            paid[key(e.payer)] = paid.getValue(key(e.payer)) + e.cents
            val base = e.cents / among.size
            val rest = (e.cents % among.size).toInt()
            among.forEachIndexed { i, k -> share[k] = share.getValue(k) + base + if (i < rest) 1 else 0 }
        }
        return order.map { (k, name) -> SplitBalance(name, paid.getValue(k), share.getValue(k)) }
    }

    /**
     * Pagos para quedar en paz: el que más debe paga al que más tiene que recibir, por la cantidad menor de las dos,
     * y se repite. Con N personas salen como mucho N − 1 pagos. Los empates se resuelven por el orden del grupo.
     */
    fun settle(balances: List<SplitBalance>): List<SplitTransfer> {
        val debt = balances.withIndex().filter { it.value.cents < 0 }.map { Triple(it.index, it.value.person, -it.value.cents) }.toMutableList()
        val credit = balances.withIndex().filter { it.value.cents > 0 }.map { Triple(it.index, it.value.person, it.value.cents) }.toMutableList()
        val out = mutableListOf<SplitTransfer>()
        val pick = compareByDescending<Triple<Int, String, Long>> { it.third }.thenBy { it.first }
        while (debt.isNotEmpty() && credit.isNotEmpty()) {
            val d = debt.sortedWith(pick).first()
            val c = credit.sortedWith(pick).first()
            val amount = minOf(d.third, c.third)
            out += SplitTransfer(d.second, c.second, amount)
            debt.remove(d); credit.remove(c)
            if (d.third > amount) debt += d.copy(third = d.third - amount)
            if (c.third > amount) credit += c.copy(third = c.third - amount)
        }
        return out
    }

    /** Lo gastado en total en el grupo. */
    fun total(expenses: List<SplitExpense>): Long = expenses.filter { it.cents > 0 }.sumOf { it.cents }
}

// ---------------- Itinerario de viaje ----------------

object Itinerary {
    private val TIME = Regex("""^([01]?\d|2[0-3])[:.h]([0-5]\d)$""")

    /** «9:30», «09.30» o «9h30» → 09:30. Cualquier otra cosa (o vacío) = sin hora. */
    fun parseTime(text: String?): java.time.LocalTime? {
        val m = TIME.find(text?.trim().orEmpty()) ?: return null
        return java.time.LocalTime.of(m.groupValues[1].toInt(), m.groupValues[2].toInt())
    }

    /** Agrupa por día (en orden) y, dentro de cada día, por hora; lo que no tiene hora va al final del día. Sin fecha, al final. */
    fun <T> byDay(items: List<T>, date: (T) -> LocalDate?, time: (T) -> String?): List<Pair<LocalDate?, List<T>>> =
        items.groupBy(date).toList()
            .sortedWith(compareBy<Pair<LocalDate?, List<T>>> { it.first ?: LocalDate.MAX })
            .map { (d, l) -> d to l.sortedWith(compareBy<T> { parseTime(time(it)) == null }.thenBy { parseTime(time(it)) }) }

    /** Número de día dentro del viaje (el de ida es el 1). */
    fun dayNumber(tripStart: LocalDate?, day: LocalDate?): Int? {
        if (tripStart == null || day == null || day.isBefore(tripStart)) return null
        return ChronoUnit.DAYS.between(tripStart, day).toInt() + 1
    }
}
