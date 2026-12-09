package com.allthis.ios.data

/**
 * Nóminas leídas con OCR (equivale a `PayslipParser` de Android, `core-finance`). Solo propone valores: la persona confirma o corrige.
 * Nunca se inventa nada: lo que no aparece en el texto queda vacío (tampoco se calcula el neto a partir del bruto).
 */
data class ParsedPayslip(
    val year: Int?,
    val month: Int?,
    val company: String?,
    val companyNif: String?,
    val baseCents: Long?,
    val overtimeCents: Long?,
    val grossCents: Long?,
    val deductionsCents: Long?,
    val irpfCents: Long?,
    val socialSecurityCents: Long?,
    val netCents: Long?,
    val isExtra: Boolean,
    /** Complementos (pluses): bruto − base − horas extra si se leen bruto y base, o la línea «Complementos»/«Plus», como Android. */
    val complementsCents: Long? = null,
) {
    val foundAnything get() = listOf(year, month, company, baseCents, grossCents, netCents, deductionsCents, irpfCents).any { it != null }
}

object PayslipParser {
    val months = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")
    private val amount = Regex("(\\d{1,3}(?:[.\\s]\\d{3})+,\\d{2}|\\d{1,3}(?:,\\d{3})+\\.\\d{2}|\\d+[.,]\\d{2})")
    private val period = Regex("\\b(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{2,4})\\b")
    private val monthYear = Regex("\\b(\\d{1,2})[/.-](\\d{4})\\b")
    private val nif = Regex("\\b(?:N\\.?I\\.?F\\.?|C\\.?I\\.?F\\.?)\\s*[:.]?\\s*([A-HJNPQRSUVW]-?\\d{7}[0-9A-J])\\b", RegexOption.IGNORE_CASE)

    private fun lastAmountIn(line: String): Long? = amount.findAll(line).lastOrNull()?.value?.let { BankCsv.amount(it) }?.takeIf { it >= 0 }

    private fun valueFor(lines: List<String>, vararg keys: String): Long? {
        for ((i, l) in lines.withIndex()) {
            val n = TextNorm.normalize(l)
            if (keys.any { k -> n.contains(k) }) {
                lastAmountIn(l)?.let { return it }
                lines.getOrNull(i + 1)?.let { next -> lastAmountIn(next)?.let { return it } }
            }
        }
        return null
    }

    fun parse(ocr: String): ParsedPayslip {
        val lines = ocr.take(60_000).lines().map { it.trim() }.filter { it.isNotEmpty() }.take(800)
        val norm = TextNorm.normalize(lines.joinToString("\n"))
        var month: Int? = null
        var year: Int? = null
        // «JULIO 2027», «JULIO DE 2027», «Periodo: del 01/07/2027 al 31/07/2027», «Mes: 07/2027».
        Regex("\\b(${months.joinToString("|")}|setiembre)\\b(?:\\s+de)?\\s+(\\d{4})").find(norm)?.let { m ->
            month = if (m.groupValues[1] == "setiembre") 9 else months.indexOf(m.groupValues[1]) + 1; year = m.groupValues[2].toInt()
        }
        if (month == null) {
            val periodLine = lines.firstOrNull { TextNorm.normalize(it).let { n -> "periodo" in n || "liquidacion" in n } && period.containsMatchIn(it) }
                ?: lines.firstOrNull { period.containsMatchIn(it) }
            periodLine?.let { l -> period.find(l)?.let { m ->
                val mo = m.groupValues[2].toInt()
                if (mo in 1..12) { month = mo; year = m.groupValues[3].toInt().let { if (it < 100) 2000 + it else it } }
            } }
        }
        if (month == null) lines.firstOrNull { TextNorm.normalize(it).let { n -> "periodo" in n || "mes" in n } }?.let { l ->
            monthYear.find(l)?.let { m -> m.groupValues[1].toInt().takeIf { it in 1..12 }?.let { month = it; year = m.groupValues[2].toInt() } }
        }
        val company = lines.firstOrNull { TextNorm.normalize(it).let { n -> n.startsWith("empresa") || n.startsWith("razon social") } }?.let { l ->
            l.substringAfter(':', l.substringAfter(' ', "")).trim().takeIf { it.length >= 3 && amount.find(it) == null }?.take(80)
        }
        val companyNif = lines.firstNotNullOfOrNull { nif.find(it)?.groupValues?.get(1)?.replace("-", "")?.uppercase() }
        val gross = valueFor(lines, "total devengado", "total devengos", "devengado total", "total bruto", "bruto")
        val deductions = valueFor(lines, "total a deducir", "total deducciones", "total deducido")
        val net = valueFor(lines, "liquido total a percibir", "liquido a percibir", "total liquido", "neto a percibir", "liquido", "importe neto", "total neto")
        val base = valueFor(lines, "salario base", "sueldo base")
        val overtime = valueFor(lines, "horas extraordinarias", "horas extra")
        val irpf = valueFor(lines, "irpf", "retencion")
        val ss = listOf("contingencias comunes", "desempleo", "formacion profesional", "mei").mapNotNull { valueFor(lines, it) }.takeIf { it.isNotEmpty() }?.sum()
        // Como `PayslipParser` de Android: con bruto y base, complementos = bruto − base − horas extra (solo si sale positivo);
        // sin ellos, la línea «Complementos» o «Plus» si aparece.
        val complements = if (gross != null && base != null) (gross - base - (overtime ?: 0)).takeIf { it > 0 } else valueFor(lines, "complementos", "plus")
        val isExtra = Regex("\\b(paga extra|paga extraordinaria|gratificacion extraordinaria|extra de (junio|julio|navidad|diciembre|verano))\\b").containsMatchIn(norm)
        return ParsedPayslip(year?.takeIf { it in 1990..2100 }, month, company, companyNif, base, overtime, gross, deductions, irpf, ss, net, isExtra, complements)
    }

    fun monthName(m: Int) = months.getOrNull(m - 1)?.replaceFirstChar { it.uppercase() } ?: ""

    /** Título del registro de nómina: «Julio 2027» (vacío si no se leyó el periodo: lo escribe la persona). */
    fun title(p: ParsedPayslip): String = if (p.month != null && p.year != null) "${monthName(p.month)} ${p.year}" + if (p.isExtra) " (paga extra)" else "" else ""
}
