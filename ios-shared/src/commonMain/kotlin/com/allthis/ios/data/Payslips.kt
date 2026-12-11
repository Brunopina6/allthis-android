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

    private val percentAfter = Regex("^\\s*%")
    private val percent = Regex("\\d+(?:[.,]\\d+)?\\s*%")

    /** Último importe de la línea. Los porcentajes («4,70 %», «12,00%») no son importes: antes «IRPF 12,00%» sin más leía 12 €. */
    internal fun lastAmountIn(line: String): Long? = amount.findAll(line).filterNot { m -> percentAfter.containsMatchIn(line.substring(m.range.last + 1)) }
        .lastOrNull()?.value?.let { BankCsv.amount(it) }?.takeIf { it >= 0 }

    private fun valueFor(lines: List<String>, vararg keys: String): Long? = valueWhere(lines, { n -> keys.any { k -> n.contains(k) } })

    /** Como [valueFor], con la clave como palabra entera («mei» no vale dentro de otra palabra) y sin las líneas que [skip] descarta. */
    private fun wordValue(lines: List<String>, keys: List<String>, skip: (String) -> Boolean = ::isBaseOrEmployer): Long? =
        valueWhere(lines, { n -> keys.any { k -> hasWord(n, k) } }, skip)

    private fun valueWhere(lines: List<String>, hit: (String) -> Boolean, skip: (String) -> Boolean = { false }): Long? {
        for ((i, l) in lines.withIndex()) {
            val n = TextNorm.normalize(l)
            if (hit(n) && !skip(n)) {
                lastAmountIn(l)?.let { return it }
                lines.getOrNull(i + 1)?.let { next -> lastAmountIn(next)?.let { return it } }
            }
        }
        return null
    }

    /** ¿[k] aparece como palabra (o frase) entera en el texto ya normalizado [n]? */
    internal fun hasWord(n: String, k: String) = Regex("(^|[^a-z0-9])" + Regex.escape(k) + "($|[^a-z0-9])").containsMatchIn(n)

    /**
     * «Base IRPF», «Base de cotización», «Base contingencias comunes», «Base sujeta a retención»… son bases, no lo que se descuenta;
     * y lo que paga la empresa («aportación de la empresa») tampoco sale de la nómina de la persona.
     */
    private fun isBaseOrEmployer(n: String) = hasWord(n, "base") || hasWord(n, "bases") || n.contains("empresa")

    /**
     * Líneas de los descuentos: todo lo anterior al cuadro de abajo («Determinación de las bases de cotización… y aportación de la
     * empresa»), donde las mismas palabras (contingencias comunes, desempleo…) llevan lo que paga la empresa.
     */
    private fun deductionLines(lines: List<String>): List<String> {
        val cut = lines.indexOfFirst { l -> TextNorm.normalize(l).let { n -> "determinacion de las bases" in n || "aportacion de la empresa" in n || "aportacion empresa" in n } }
        return if (cut > 0) lines.take(cut) else lines
    }

    /** Palabras de cada concepto de Seguridad Social que paga la persona (se suma uno de cada). */
    private val ssConcepts = listOf(
        listOf("contingencias comunes", "cont. comunes", "cont comunes", "c. comunes"),
        listOf("desempleo"),
        listOf("formacion profesional", "formacion prof", "form. profesional", "form. prof"),
        listOf("mei", "m.e.i", "mecanismo de equidad", "equidad intergeneracional"),
    )
    private val overtimeWords = listOf("horas extraordinarias", "horas extra", "horas extras", "h. extra", "h. extras", "hh.ee", "fuerza mayor", "horas estructurales")

    /**
     * Cotización de la persona: contingencias comunes, desempleo, formación profesional y MEI (una línea de cada) y, si van aparte,
     * las de horas extra (fuerza mayor y resto). Sin las horas extra no cuadraba con los gastos deducibles del certificado 10-T.
     */
    internal fun socialSecurity(all: List<String>): Long? {
        val lines = deductionLines(all)
        // Una línea con «horas extra» va a su apartado, aunque diga también «desempleo» o «contingencias comunes».
        val parts = ssConcepts.mapNotNull { keys -> wordValue(lines, keys) { n -> isBaseOrEmployer(n) || overtimeWords.any { w -> hasWord(n, w) } } }
        // Horas extra: solo las líneas de cotización (llevan un tipo en % o dicen «cotización»); la del devengo no se suma.
        val overtime = lines.filter { l -> TextNorm.normalize(l).let { n ->
            overtimeWords.any { hasWord(n, it) } && (percent.containsMatchIn(n) || "cotiz" in n || hasWord(n, "cot")) && !isBaseOrEmployer(n)
        } }.mapNotNull { lastAmountIn(it) }
        return (parts + overtime).takeIf { it.isNotEmpty() }?.sum()
    }

    /** Retención de IRPF: nunca la «Base IRPF» ni la «Base sujeta a retención», ni un porcentaje suelto. */
    internal fun irpf(all: List<String>): Long? {
        val keys = listOf("irpf", "i.r.p.f", "retencion", "retenciones")
        return wordValue(deductionLines(all), keys) ?: wordValue(all, keys)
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
        // Horas extra cobradas (devengo): no la línea de su cotización, que lleva un tipo en % o dice «cotización».
        val overtime = valueWhere(lines, { n -> "horas extraordinarias" in n || "horas extra" in n }) { n -> percent.containsMatchIn(n) || "cotiz" in n || isBaseOrEmployer(n) }
        val irpf = irpf(lines)
        val ss = socialSecurity(lines)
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
