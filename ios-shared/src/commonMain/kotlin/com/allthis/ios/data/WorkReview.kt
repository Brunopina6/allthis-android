package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus

// Revisión de Trabajo (8-dic): horas extra, ausencias, pagas extra y turnos tipo, con los cálculos de `WorkMath` de Android.

data class OvertimeSummary(
    val totalMinutes: Int,
    /** Minutos por tipo: «Ordinaria», «Nocturna», «Festiva». */
    val byKind: Map<String, Int>,
    /** Importe estimado de las que se cobran (null si falta alguna tarifa). */
    val estimatedCents: Long?,
    val pendingPayMinutes: Int,
    val pendingPayCents: Long?,
    val timeOffMinutes: Int,
    val pendingTimeOffMinutes: Int,
)

object WorkMore {
    val reasons = listOf("Enfermedad", "Baja médica", "Cita médica", "Permiso retribuido", "Permiso no retribuido", "Asuntos personales", "Ausencia justificada")
    /** Motivos que Android protege siempre (información médica). */
    val sensitiveReasons = setOf("Enfermedad", "Baja médica", "Cita médica")
    val proofs = listOf("No requiere justificante", "Justificante pendiente", "Justificante entregado", "Aceptado", "Rechazado")
    const val PENDING_PROOF = "Justificante pendiente"
    val absenceKinds = setOf("Baja", "Ausencia", "Permiso")

    /**
     * Documentos que se pueden enlazar como justificante de una ausencia (el «Adjuntar justificante» de Android, aquí eligiendo
     * uno que ya esté en Documentos): los más recientes primero, buscando por título, categoría, etiquetas o nombre del archivo.
     */
    fun proofCandidates(docs: List<DocItem>, query: String, limit: Int = 20): List<DocItem> {
        val q = Norm.text(query).trim()
        return docs.asSequence()
            .filter { q.isEmpty() || Norm.text(listOf(it.title, it.category, it.fileName, it.tags.joinToString(" ")).joinToString(" ")).contains(q) }
            .sortedByDescending { maxOf(it.updatedAt, it.createdAt) }
            .take(limit).toList()
    }

    /** Título del documento enlazado, o null si ya no existe (se borró o está en la bóveda). */
    fun proofTitle(docs: List<DocItem>, docId: String): String? = docId.takeIf { it.isNotBlank() }?.let { id -> docs.firstOrNull { it.id == id }?.title }

    /** ¿Es un apunte de horas extra? (marcado así o con la tarifa «Extra»). */
    fun isOvertime(s: WorkShift): Boolean = s.kind == WorkCalc.WORK && (s.overtime || s.rate == "Extra")

    /** Tipo de hora extra según la tarifa: nocturna, festiva u ordinaria. */
    fun overtimeKind(s: WorkShift): String = when (s.rate) { "Nocturna" -> "Nocturna"; "Festiva" -> "Festiva"; else -> "Ordinaria" }

    /** Tarifa de la hora extra como Android: extra (o la normal); nocturna y festiva, la suya o la de la extra. */
    fun overtimeRate(job: Job, s: WorkShift): Long? {
        s.rateCents?.let { return it }
        val r = job.rates.associate { it.name to it.cents }
        val base = r["Extra"] ?: r["Normal"]
        return when (overtimeKind(s)) { "Nocturna" -> r["Nocturna"] ?: base; "Festiva" -> r["Festiva"] ?: base; else -> base }
    }

    /** `WorkMath.overtime`: total, por tipo, importe estimado y lo pendiente de cobrar o de disfrutar. */
    fun overtime(job: Job, entries: List<WorkShift>): OvertimeSummary {
        val l = entries.filter(::isOvertime)
        val pay = l.filter { it.comp != "time" }
        fun estimate(x: List<WorkShift>): Long? {
            var sum = 0L
            for (e in x) { val r = overtimeRate(job, e) ?: return null; sum += WorkCalc.amount(WorkCalc.minutes(e), r) }
            return sum
        }
        val pendingPay = pay.filter { !it.settled }
        val time = l.filter { it.comp == "time" }
        return OvertimeSummary(
            totalMinutes = l.sumOf { WorkCalc.minutes(it) },
            byKind = l.groupBy(::overtimeKind).mapValues { (_, x) -> x.sumOf { WorkCalc.minutes(it) } },
            estimatedCents = estimate(pay),
            pendingPayMinutes = pendingPay.sumOf { WorkCalc.minutes(it) },
            pendingPayCents = estimate(pendingPay),
            timeOffMinutes = time.sumOf { WorkCalc.minutes(it) },
            pendingTimeOffMinutes = time.filter { !it.settled }.sumOf { WorkCalc.minutes(it) },
        )
    }

    fun ofYear(shifts: List<WorkShift>, jobId: String, year: Int): List<WorkShift> = shifts.filter { it.jobId == jobId && it.date.startsWith("$year-") }

    /** Motivo que se enseña: el protegido nunca sale en las listas. */
    fun reasonLabel(s: WorkShift): String = if (s.sensitive) "Ausencia protegida" else s.reason.ifBlank { s.kind }

    /** `WorkMath.absenceDays`: días naturales de cada motivo dentro de [from]..[to] (los protegidos juntos). */
    fun absenceDays(shifts: List<WorkShift>, jobId: String, from: LocalDate, to: LocalDate): Map<String, Int> {
        val out = linkedMapOf<String, Int>()
        for (s in shifts.filter { it.jobId == jobId && it.kind in absenceKinds }) {
            val a0 = Days.parse(s.date) ?: continue
            val b0 = Days.parse(s.endDate)?.takeIf { it >= a0 } ?: a0
            val a = maxOf(a0, from); val b = minOf(b0, to)
            if (b < a) continue
            val key = if (s.sensitive) "Protegidas" else s.reason.ifBlank { s.kind }
            out[key] = (out[key] ?: 0) + a.daysUntil(b) + 1
        }
        return out
    }

    /** Ausencias con el justificante pendiente. */
    fun pendingProofs(shifts: List<WorkShift>, jobId: String): Int = shifts.count { it.jobId == jobId && it.kind in absenceKinds && it.proof == PENDING_PROOF }

    /** `WorkMath.nextExtraPays`: las [count] próximas pagas extra (año, mes) desde el mes de [today]. */
    fun nextExtraPays(today: LocalDate, months: List<Int>, count: Int = 2): List<Pair<Int, Int>> {
        if (months.isEmpty()) return emptyList()
        val out = mutableListOf<Pair<Int, Int>>()
        var d = LocalDate(today.year, today.month, 1)
        var guard = 0
        while (out.size < count && guard++ < 48) {
            if (d.month.ordinal + 1 in months) out += d.year to d.month.ordinal + 1
            d = d.plus(1, DateTimeUnit.MONTH)
        }
        return out
    }

    fun parseMonths(s: String): List<Int> = s.split(',', ' ', ';').mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..12 }.distinct().sorted()

    /** Lunes a viernes de la semana de [day] («Aplicar de lunes a viernes de esta semana»). */
    fun weekdays(day: LocalDate): List<LocalDate> {
        val monday = day.plus(-day.dayOfWeek.ordinal, DateTimeUnit.DAY)
        return (0..4).map { monday.plus(it, DateTimeUnit.DAY) }
    }

    /** Nómina: neto, bruto y desglose (claves de [Rec.extra] en céntimos). */
    val payslipParts = listOf("base" to "Salario base", "complements" to "Complementos", "overtime" to "Horas extra", "irpf" to "IRPF",
        "ss" to "Seguridad Social", "deductions" to "Total deducciones")

    /**
     * Bruto en céntimos. Manda el «Bruto (€)» de la ficha (lo que la persona ve y corrige); el bruto exacto guardado al leer la
     * nómina solo se usa si coincide con él o si el campo está vacío. Antes, corregir el bruto en la ficha no servía de nada:
     * el informe y el aviso «no cuadra» seguían usando el leído.
     */
    fun payslipGross(r: Rec): Long? {
        val exact = r.extra["gross"]?.toLongOrNull()
        val shown = r.target?.let { kotlin.math.round(it * 100).toLong() } ?: return exact
        return exact?.takeIf { it == shown } ?: shown
    }

    /** Aviso de Android: bruto − deducciones no coincide con el neto. */
    fun payslipMismatch(r: Rec): Long? {
        val g = payslipGross(r) ?: return null
        val de = r.extra["deductions"]?.toLongOrNull() ?: return null
        val n = r.amountCents ?: return null
        return (g - de).takeIf { it != n }
    }
}

// ---------------- Cambios ----------------

fun Store.saveShiftType(t: ShiftType): String {
    val id = t.id.ifBlank { newKey() }
    update { d -> d.copy(shiftTypes = d.shiftTypes.filterNot { it.id == id } + t.copy(id = id)) }
    return id
}

/** Quitar un turno tipo no cambia los días ya apuntados con él. */
fun Store.deleteShiftType(id: String) = update { d -> d.copy(shiftTypes = d.shiftTypes.filterNot { it.id == id }) }

/**
 * Pone el turno tipo [t] (o un día sin turno de [kind]) en [days]. Si el día ya tenía un apunte de trabajo con turno tipo o de ese
 * mismo tipo de día, se cambia en lugar de añadir otro (como `setDay` de Android, un día por empleo). Las horas extra no se tocan.
 */
fun Store.applyShiftType(jobId: String, days: List<LocalDate>, t: ShiftType?, kind: String) = update { d ->
    var shifts = d.workShifts
    for (day in days) {
        val iso = day.toString()
        val old = shifts.firstOrNull { it.jobId == jobId && it.date == iso && !WorkMore.isOvertime(it) && it.endDate == null && it.source.isBlank() }
        val s = WorkShift(old?.id ?: newKey(), jobId, iso, kind, start = t?.start, end = t?.end, breakMin = t?.breakMin ?: 0,
            rate = if (kind == WorkCalc.WORK) old?.rate?.ifBlank { "Normal" } ?: "Normal" else "", note = old?.note.orEmpty(), typeId = t?.id.orEmpty())
        shifts = if (old != null) shifts.map { if (it.id == old.id) s else it } else shifts + s
    }
    d.copy(workShifts = shifts)
}
