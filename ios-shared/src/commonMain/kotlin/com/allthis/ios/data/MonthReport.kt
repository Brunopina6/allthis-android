package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

// Funciones nuevas de Finanzas (9-dic): informe del mes (y exportación). Sale de FinMath, SubMath, WorkMore/WorkCalc, el garaje y
// los trayectos. Sin salud, sin bóveda, sin las secciones protegidas con Face ID y sin datos de ejemplo.

/** Una línea del PDF: [text] a la izquierda y [value] a la derecha (opcional). [style]: título, encabezado, normal o nota. */
data class PdfLine(val text: String, val value: String = "", val style: PdfStyle = PdfStyle.BODY)

enum class PdfStyle(val size: Double, val bold: Boolean) { TITLE(20.0, true), HEADING(13.0, true), BODY(11.0, false), NOTE(9.0, false) }

/** Documento sencillo de texto para [PdfRender]: A4 vertical, una línea debajo de otra, con saltos de página. */
data class PdfDoc(val title: String, val lines: List<PdfLine>)

/**
 * Convierte un [PdfDoc] en un PDF (iPhone: dibujo de UIKit en un contexto PDF, en el propio teléfono). Null si no se pudo hacer.
 * Lo podrán usar también Documentos y Garaje.
 */
expect object PdfRender {
    fun render(doc: PdfDoc): ByteArray?
}

data class MonthReport(
    val year: Int,
    val month: Int,
    val spent: Long,
    val income: Long,
    val refunds: Long,
    val prevSpent: Long,
    /** Cambio del gasto frente al mes anterior (%), null si el anterior no tiene gasto. */
    val change: Int?,
    val topCategories: List<Slice>,
    /** Categorías que más han subido: (categoría, este mes, mes anterior). */
    val rises: List<Triple<String, Long, Long>>,
    /** Suscripciones activas y lo que cuestan al mes (en pausa y de baja no). */
    val subscriptions: List<Pair<String, Long>>,
    /** Trabajo (null si está protegido o no hay empleos): horas extra del mes, importe estimado y vacaciones del año. */
    val work: List<String>?,
    /** Coche (null si está protegido o no hay nada ese mes): combustible, mantenimiento, otros gastos y km de los trayectos. */
    val car: List<Pair<String, String>>?,
) {
    val savings: Long get() = income - spent
    val title: String get() = Format.month(year, month)
}

object MonthReports {
    private fun lastDay(y: Int, m: Int) = LocalDate(y, m, ExpectedCharges.lastDay(y, m))

    /**
     * Secciones que no entran: las protegidas con Face ID, aunque estén desbloqueadas ahora (el PDF sale del iPhone). Finanzas sí,
     * porque el informe solo se abre desde Finanzas, que ya lo pide.
     */
    fun hidden(d: AppData): Set<String> = d.lockedNodes.toSet() - "finance.main"

    /** Datos que se pueden enseñar: sin lo protegido (como el buscador y el resumen) y sin los movimientos de ejemplo. */
    fun visible(d: AppData): AppData = NodeLock.mask(d, hidden(d)).let { it.copy(movements = it.movements.filter { m -> !m.isDemo }) }

    /** Sin salud: el gasto de la categoría «Salud» va junto con el resto en «Otras categorías». */
    private fun noHealth(l: List<Slice>): List<Slice> {
        val (health, rest) = l.partition { it.key.equals("Salud", ignoreCase = true) }
        if (health.isEmpty()) return l
        val others = rest.firstOrNull { it.key == OTHERS }
        val merged = Slice(OTHERS, health.sumOf { it.cents } + (others?.cents ?: 0), health.sumOf { it.count } + (others?.count ?: 0))
        return (rest.filter { it.key != OTHERS } + merged).sortedByDescending { it.cents }
    }
    private const val OTHERS = "Otras categorías"

    fun build(all: AppData, year: Int, month: Int): MonthReport {
        val d = visible(all)
        val locked = hidden(all)
        val from = LocalDate(year, month, 1)
        val to = lastDay(year, month)
        val pFrom = from.plus(-1, DateTimeUnit.MONTH)
        val pTo = lastDay(pFrom.year, pFrom.month.ordinal + 1)
        val t = FinMath.totals(d.movements, from, to)
        val p = FinMath.totals(d.movements, pFrom, pTo)
        val cats = noHealth(FinMath.byCategory(d.movements, from, to))
        val before = noHealth(FinMath.byCategory(d.movements, pFrom, pTo)).associate { it.key to it.cents }
        val rises = cats.mapNotNull { s -> (s.cents - (before[s.key] ?: 0)).takeIf { it >= 1_000 }?.let { Triple(s.key, s.cents, before[s.key] ?: 0L) } }
            .sortedByDescending { it.second - it.third }.take(3)
        val subs = if ("finance.subscriptions" in locked) emptyList() else
            d.records.filter { it.kind == "subscription" && SubMath.counts(it) }.map { it.title to Subs.monthly(it) }.sortedByDescending { it.second }
        val ym = "$year-${month.toString().padStart(2, '0')}"
        val work = d.jobs.filter { it.active }.takeIf { it.isNotEmpty() }?.flatMap { job ->
            val shifts = d.workShifts.filter { it.jobId == job.id && it.date.startsWith(ym) }
            val ot = WorkMore.overtime(job, shifts)
            val vac = WorkCalc.vacationUsed(d.workShifts, job.id, year)
            listOfNotNull(
                "${job.name}: horas extra ${WorkCalc.hours(ot.totalMinutes)}" + (ot.estimatedCents?.takeIf { ot.totalMinutes > 0 }?.let { " (unos ${Format.moneyShort(it)})" } ?: ""),
                job.vacationDays?.let { Vacations.text(year, vac, it) } ?: if (vac > 0) "Vacaciones de $year: $vac días" else null,
            )
        }
        val car = if ("garage.vehicles" in locked) null else {
            val vehicles = d.records.filter { it.kind == "vehicle" }
            val fuel = d.records.filter { it.kind == "refuel" && it.date?.startsWith("$ym-") == true }.sumOf { it.amountCents ?: 0 }
            val maint = d.maintenance.flatMap { it.history }.filter { it.date.startsWith("$ym-") }.sumOf { it.cents ?: 0 }
            val other = vehicles.flatMap { it.entries }.filter { it.date.startsWith("$ym-") && (it.cents ?: 0) > 0 }.sumOf { it.cents ?: 0 }
            val trips = if ("garage.trips" in locked) emptyList() else Trips.ofMonth(d.records, ym)
            val km = trips.mapNotNull { Trips.kmOf(it) }.sum()
            listOfNotNull(
                ("Combustible y recargas" to Format.money(fuel)).takeIf { fuel > 0 },
                ("Mantenimiento" to Format.money(maint)).takeIf { maint > 0 },
                ("Otros gastos del coche" to Format.money(other)).takeIf { other > 0 },
                ("Trayectos (${trips.size})" to "${kotlin.math.round(km).toLong()} km").takeIf { trips.isNotEmpty() },
            ).takeIf { it.isNotEmpty() }
        }
        return MonthReport(year, month, t.netExpenses, t.income, t.refunds, p.netExpenses, FinMath.change(p.netExpenses, t.netExpenses),
            cats.take(6), rises, subs, work, car)
    }

    /** Texto para compartir o para la pantalla (lo mismo que el PDF). */
    fun lines(r: MonthReport): List<PdfLine> = buildList {
        add(PdfLine("Tu ${r.title.lowercase()} en AllThis", style = PdfStyle.TITLE))
        add(PdfLine("Resumen hecho en el iPhone con tus datos de AllThis. Importes en euros; lo previsto o estimado se indica.", style = PdfStyle.NOTE))
        add(PdfLine("Dinero", style = PdfStyle.HEADING))
        add(PdfLine("Gastado (con devoluciones restadas)", Format.money(r.spent)))
        add(PdfLine("Ingresado", Format.money(r.income)))
        add(PdfLine(if (r.savings >= 0) "Ahorro" else "Has gastado más de lo que ha entrado", Format.money(r.savings)))
        add(PdfLine("Mes anterior: gastado", Format.money(r.prevSpent)))
        r.change?.let { add(PdfLine(if (it > 0) "Has gastado un $it % más que el mes anterior." else if (it < 0) "Has gastado un ${-it} % menos que el mes anterior." else "Has gastado lo mismo que el mes anterior.")) }
        if (r.topCategories.isNotEmpty()) {
            add(PdfLine("Dónde se fue el dinero", style = PdfStyle.HEADING))
            r.topCategories.forEach { add(PdfLine("${it.key} (${it.count})", Format.money(it.cents))) }
        }
        if (r.rises.isNotEmpty()) {
            add(PdfLine("Lo que más ha subido", style = PdfStyle.HEADING))
            r.rises.forEach { (c, now, before) -> add(PdfLine(c, "${Format.money(now)} (antes ${Format.money(before)})")) }
        }
        if (r.subscriptions.isNotEmpty()) {
            add(PdfLine("Suscripciones", style = PdfStyle.HEADING))
            r.subscriptions.forEach { (t, c) -> add(PdfLine(t, "${Format.money(c)} al mes")) }
            add(PdfLine("Total al mes", Format.money(r.subscriptions.sumOf { it.second })))
        }
        r.work?.takeIf { it.isNotEmpty() }?.let { l ->
            add(PdfLine("Trabajo", style = PdfStyle.HEADING))
            l.forEach { add(PdfLine(it)) }
        }
        r.car?.let { l ->
            add(PdfLine("Coche", style = PdfStyle.HEADING))
            l.forEach { (k, v) -> add(PdfLine(k, v)) }
        }
    }

    fun doc(r: MonthReport): PdfDoc = PdfDoc("Informe de ${r.title.lowercase()}", lines(r))

    /** Texto plano del informe (para la vista previa y para compartir sin PDF). */
    fun text(r: MonthReport): String = lines(r).joinToString("\n") { l -> if (l.value.isBlank()) l.text else "${l.text}: ${l.value}" }

    /** Nombre del archivo: «AllThis-informe-2026-11.pdf». */
    fun fileName(r: MonthReport) = "AllThis-informe-${r.year}-${r.month.toString().padStart(2, '0')}.pdf"

    /** Rango de fechas de un mes o de un año entero (para el CSV). */
    fun range(year: Int, month: Int?): Pair<LocalDate, LocalDate> =
        if (month == null) LocalDate(year, 1, 1) to LocalDate(year, 12, 31) else LocalDate(year, month, 1) to lastDay(year, month)
}

/**
 * Guarda el PDF del informe en Documentos (categoría Banco, «allthis») y devuelve el documento. No lo duplica si ya existe el mismo.
 */
suspend fun Store.saveMonthReportPdf(bytes: ByteArray, r: MonthReport): Docs.Imported =
    Docs.import(this, bytes, MonthReports.fileName(r), DocSource.APP).also { res ->
        if (res is Docs.Imported.Added) saveDoc(res.doc.copy(title = "Informe de ${r.title.lowercase()}", category = "Banco"))
    }

/** Reparte las líneas del PDF en renglones que caben en el ancho de un A4 (a ojo, por número de letras; no se cortan palabras). */
object PdfLayout {
    const val PAGE_W = 595.0
    const val PAGE_H = 842.0
    const val MARGIN = 48.0

    /** Letras que caben en [width] puntos con la letra de [style] (ancho medio de una letra ≈ 0,52 × tamaño). */
    fun chars(style: PdfStyle, width: Double): Int = (width / (style.size * 0.52)).toInt().coerceAtLeast(10)

    /** Renglones: el valor de la derecha va solo en el último renglón de cada línea. */
    fun wrap(doc: PdfDoc): List<PdfLine> = doc.lines.flatMap { l ->
        val width = (PAGE_W - 2 * MARGIN) * (if (l.value.isBlank()) 1.0 else 0.62)
        val max = chars(l.style, width)
        val out = mutableListOf<String>()
        var cur = StringBuilder()
        for (w in l.text.split(' ').filter { it.isNotEmpty() }) {
            if (cur.isNotEmpty() && cur.length + 1 + w.length > max) { out += cur.toString(); cur = StringBuilder() }
            if (cur.isNotEmpty()) cur.append(' ')
            cur.append(if (w.length > max) w.take(max) else w)
        }
        if (cur.isNotEmpty() || out.isEmpty()) out += cur.toString()
        out.mapIndexed { i, t -> PdfLine(t, if (i == out.lastIndex) l.value else "", l.style) }
    }

    /** Alto de un renglón con su espacio. */
    fun lineHeight(style: PdfStyle): Double = style.size * 1.45 + when (style) { PdfStyle.HEADING -> 6.0; PdfStyle.TITLE -> 4.0; else -> 0.0 }
}
