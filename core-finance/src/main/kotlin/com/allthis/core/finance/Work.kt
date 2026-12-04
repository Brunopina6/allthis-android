package com.allthis.core.finance

import com.allthis.core.common.text.TextNormalizer
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth

enum class DayKind(val label: String, val worked: Boolean) {
    WORK("Trabajo", true), OFF("Libre", false), VACATION("Vacaciones", false), HOLIDAY("Festivo", false),
    HOLIDAY_WORKED("Festivo trabajado", true), ABSENCE("Ausencia", false);

    companion object { fun of(s: String?) = entries.firstOrNull { it.name == s } ?: WORK }
}

enum class OvertimeKind(val label: String) { NORMAL("Ordinaria"), NIGHT("Nocturna"), HOLIDAY("Festiva"); companion object { fun of(s: String?) = entries.firstOrNull { it.name == s } ?: NORMAL } }
enum class Compensation(val label: String) { PAY("Se cobran"), TIME("Descanso"); companion object { fun of(s: String?) = entries.firstOrNull { it.name == s } ?: PAY } }

enum class AbsenceReason(val label: String, val sensitive: Boolean) {
    ILLNESS("Enfermedad", true), SICK_LEAVE("Baja médica", true), MEDICAL_APPOINTMENT("Cita médica", true),
    PAID_LEAVE("Permiso retribuido", false), UNPAID_LEAVE("Permiso no retribuido", false),
    PERSONAL("Asuntos personales", false), JUSTIFIED("Ausencia justificada", false), CUSTOM("Otro motivo", false);

    companion object { fun of(s: String?) = entries.firstOrNull { it.name == s } ?: CUSTOM }
}

enum class Justification(val label: String) {
    NOT_REQUIRED("No requiere justificante"), PENDING("Justificante pendiente"), SUBMITTED("Justificante entregado"),
    ACCEPTED("Aceptado"), REJECTED("Rechazado");

    companion object { fun of(s: String?) = entries.firstOrNull { it.name == s } ?: PENDING }
}

/** Tarifas por hora en céntimos. Lo no configurado queda null y no se estima (no se inventa). */
data class Rates(val normal: Long?, val night: Long?, val holiday: Long?) {
    fun of(kind: OvertimeKind): Long? = when (kind) { OvertimeKind.NORMAL -> normal; OvertimeKind.NIGHT -> night ?: normal; OvertimeKind.HOLIDAY -> holiday ?: normal }
}

data class OvertimeEntry(val date: LocalDate, val minutes: Int, val kind: OvertimeKind, val rateOverrideCents: Long?, val compensation: Compensation, val settled: Boolean)

data class OvertimeSummary(
    val totalMinutes: Int,
    val byKind: Map<OvertimeKind, Int>,
    /** Importe estimado de las horas que se cobran (null si falta alguna tarifa). */
    val estimatedCents: Long?,
    val pendingPayMinutes: Int,
    val pendingPayCents: Long?,
    val timeOffMinutes: Int,
    val pendingTimeOffMinutes: Int,
)

data class AbsenceSpan(val start: LocalDate, val end: LocalDate, val reason: AbsenceReason)

/** Cálculos laborales deterministas. Nada se deduce sobre efectos salariales sin parámetros (no se inventa). */
object WorkMath {
    /** Minutos trabajados en un turno (admite turnos que cruzan la medianoche). */
    fun shiftMinutes(startMinute: Int, endMinute: Int, breakMinutes: Int = 0): Int {
        val raw = if (endMinute >= startMinute) endMinute - startMinute else 24 * 60 - startMinute + endMinute
        return (raw - breakMinutes).coerceAtLeast(0)
    }

    fun hhmm(minutes: Int): String {
        val sign = if (minutes < 0) "−" else ""
        val m = kotlin.math.abs(minutes)
        return "$sign${m / 60} h" + if (m % 60 != 0) " ${m % 60} min" else ""
    }

    fun clock(minuteOfDay: Int): String = "%02d:%02d".format((minuteOfDay / 60) % 24, minuteOfDay % 60)

    /** Importe = minutos × tarifa/60 (céntimos, redondeo bancario). */
    fun amount(minutes: Int, rateCents: Long): Long =
        BigDecimal(rateCents).multiply(BigDecimal(minutes)).divide(BigDecimal(60), 0, RoundingMode.HALF_EVEN).toLong()

    fun overtime(entries: List<OvertimeEntry>, rates: Rates): OvertimeSummary {
        val pay = entries.filter { it.compensation == Compensation.PAY }
        fun estimate(l: List<OvertimeEntry>): Long? {
            var sum = 0L
            for (e in l) { val r = e.rateOverrideCents ?: rates.of(e.kind) ?: return null; sum += amount(e.minutes, r) }
            return sum
        }
        val pendingPay = pay.filter { !it.settled }
        val time = entries.filter { it.compensation == Compensation.TIME }
        return OvertimeSummary(
            totalMinutes = entries.sumOf { it.minutes },
            byKind = entries.groupBy { it.kind }.mapValues { (_, l) -> l.sumOf { it.minutes } },
            estimatedCents = estimate(pay),
            pendingPayMinutes = pendingPay.sumOf { it.minutes },
            pendingPayCents = estimate(pendingPay),
            timeOffMinutes = time.sumOf { it.minutes },
            pendingTimeOffMinutes = time.filter { !it.settled }.sumOf { it.minutes },
        )
    }

    /** Días naturales de cada ausencia que caen dentro de [from]..[to]. */
    fun absenceDays(spans: List<AbsenceSpan>, from: LocalDate, to: LocalDate): Map<AbsenceReason, Int> {
        val out = mutableMapOf<AbsenceReason, Int>()
        for (s in spans) {
            val a = maxOf(s.start, from); val b = minOf(s.end, to)
            if (b.isBefore(a)) continue
            out[s.reason] = (out[s.reason] ?: 0) + (java.time.temporal.ChronoUnit.DAYS.between(a, b).toInt() + 1)
        }
        return out
    }

    /** Próximas pagas extra según los meses configurados (por defecto junio y diciembre). */
    fun nextExtraPays(today: LocalDate, months: List<Int>, count: Int = 2): List<YearMonth> {
        if (months.isEmpty()) return emptyList()
        val out = mutableListOf<YearMonth>()
        var ym = YearMonth.from(today)
        var guard = 0
        while (out.size < count && guard++ < 48) {
            if (ym.monthValue in months) out += ym
            ym = ym.plusMonths(1)
        }
        return out
    }
}

data class ParsedPayslip(
    val year: Int?,
    val month: Int?,
    val company: String?,
    val baseCents: Long?,
    val complementsCents: Long?,
    val overtimeCents: Long?,
    val grossCents: Long?,
    val deductionsCents: Long?,
    val irpfCents: Long?,
    val socialSecurityCents: Long?,
    val netCents: Long?,
    val isExtra: Boolean,
) {
    val foundAnything get() = listOf(year, month, company, baseCents, grossCents, netCents, deductionsCents).any { it != null }
}

/**
 * Lectura de nóminas españolas desde el OCR (modelo oficial de recibo de salarios y variantes habituales).
 * Solo propone valores: el usuario confirma o corrige antes de guardar.
 */
object PayslipParser {
    private val months = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")
    private val amount = Regex("(\\d{1,3}(?:[.\\s]\\d{3})*,\\d{2}|\\d+[.,]\\d{2})")
    private val period = Regex("\\b(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{2,4})\\b")

    private fun lastAmountIn(line: String): Long? = amount.findAll(line).lastOrNull()?.value?.let(Money::parse)

    private fun valueFor(lines: List<String>, vararg keys: String): Long? {
        for ((i, l) in lines.withIndex()) {
            val n = TextNormalizer.normalize(l)
            if (keys.any { k -> n.contains(k) }) {
                lastAmountIn(l)?.let { return it }
                lines.getOrNull(i + 1)?.let { next -> lastAmountIn(next)?.let { return it } }
            }
        }
        return null
    }

    fun parse(ocr: String): ParsedPayslip {
        val lines = ocr.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val norm = TextNormalizer.normalize(ocr)
        var month: Int? = null
        var year: Int? = null
        // «Periodo de liquidación: del 01/07/2027 al 31/07/2027» o «JULIO 2027» / «JULIO DE 2027».
        Regex("\\b(${months.joinToString("|")})\\b(?:\\s+de)?\\s+(\\d{4})").find(norm)?.let { m ->
            month = months.indexOf(m.groupValues[1]) + 1; year = m.groupValues[2].toInt()
        }
        if (month == null) {
            val periodLine = lines.firstOrNull { TextNormalizer.normalize(it).let { n -> "periodo" in n || "liquidacion" in n } && period.containsMatchIn(it) }
                ?: lines.firstOrNull { period.containsMatchIn(it) }
            periodLine?.let { l -> period.find(l)?.let { m ->
                month = m.groupValues[2].toInt().takeIf { it in 1..12 }
                year = m.groupValues[3].toInt().let { if (it < 100) 2000 + it else it }
            } }
        }
        val company = lines.firstOrNull { TextNormalizer.normalize(it).startsWith("empresa") }?.let { l ->
            l.substringAfter(':', l.substringAfter(' ', "")).trim().takeIf { it.length >= 3 && amount.find(it) == null }
        }
        val gross = valueFor(lines, "total devengado", "total devengos", "devengado total", "bruto")
        val deductions = valueFor(lines, "total a deducir", "total deducciones", "total deducido")
        val net = valueFor(lines, "liquido total a percibir", "liquido a percibir", "total liquido", "neto a percibir", "liquido")
        val base = valueFor(lines, "salario base", "sueldo base")
        val overtime = valueFor(lines, "horas extraordinarias", "horas extra")
        val irpf = valueFor(lines, "irpf", "retencion")
        val ss = listOf("contingencias comunes", "desempleo", "formacion profesional", "mei").mapNotNull { valueFor(lines, it) }.takeIf { it.isNotEmpty() }?.sum()
        val complements = if (gross != null && base != null) (gross - base - (overtime ?: 0)).takeIf { it > 0 } else valueFor(lines, "complementos", "plus")
        val isExtra = Regex("\\b(paga extra|paga extraordinaria|gratificacion extraordinaria|extra de (junio|julio|navidad|diciembre|verano))\\b").containsMatchIn(norm)
        return ParsedPayslip(year, month, company, base, complements, overtime, gross, deductions, irpf, ss, net ?: if (gross != null && deductions != null) gross - deductions else null, isExtra)
    }

    fun monthName(m: Int) = months.getOrNull(m - 1)?.replaceFirstChar { it.uppercase() } ?: ""
}
