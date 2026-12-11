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

/**
 * Importes escritos en una nómina o en un certificado 10-T (revisión del 11-dic). El número entero, con su signo: antes
 * «SALARIO BASE 1.600» (sin céntimos) se leía como 1,60 €, «-150,00» o «150,00-» como +150 € y «24 000,00» con espacio duro como 0 €.
 * Los miles van con punto o con espacio duro; nunca con un espacio normal («PLUS TRANSPORTE 22 100,00» no son 22.100 €).
 */
internal object MoneyText {
    private const val NUM = "\\d{1,3}(?:[.\u00A0\u202F]\\d{3})+,\\d{2}|\\d{1,3}(?:,\\d{3})+\\.\\d{2}|\\d+[.,]\\d{2}|\\d{1,3}(?:\\.\\d{3})+"
    private const val WHOLE = "(?:$NUM)(?![\\d,.]?\\d)"
    /** «(150,00)», «-150,00» (el signo pegado y sin una letra delante) o «150,00-»; nada que lo haga parte de otro número. */
    val amount = Regex("(?<![\\d.,])(?:\\($WHOLE\\)|(?:(?<![\\p{L}\\d])[-\u2212])?$WHOLE(?:-(?!\\d))?)")
    private val percentAfter = Regex("^\\s*%")

    /** Importes de [line] en orden, sin los porcentajes («4,70 %», «12,00%»). */
    fun all(line: String): List<MatchResult> = amount.findAll(line).filterNot { m -> percentAfter.containsMatchIn(line.substring(m.range.last + 1)) }.toList()

    /** Céntimos con signo. */
    fun cents(m: MatchResult): Long? = BankCsv.amount(m.value.replace('\u202F', '\u00A0'))

    private val eur = Regex("\\beur(?:os)?\\b", RegexOption.IGNORE_CASE)

    /** ¿La línea es solo importes (sin palabras; «€» y «EUR» valen)? Es la fila de valores de una tabla. */
    fun numbersOnly(line: String): Boolean = all(line).isNotEmpty() && line.replace(eur, "").none { it.isLetter() }
}

object PayslipParser {
    val months = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")
    private val amount = MoneyText.amount
    private val period = Regex("\\b(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{2,4})\\b")
    private val monthYear = Regex("\\b(\\d{1,2})[/.-](\\d{4})\\b")
    private val nif = Regex("\\b(?:N\\.?I\\.?F\\.?|C\\.?I\\.?F\\.?)\\s*[:.]?\\s*([A-HJNPQRSUVW]-?\\d{7}[0-9A-J])\\b", RegexOption.IGNORE_CASE)

    private val percent = Regex("\\d+(?:[.,]\\d+)?\\s*%")
    private val percentAtEnd = Regex("(\\d+(?:[.,]\\d+)?)\\s*%\\s*$")

    /** Último importe de la línea. Los porcentajes («4,70 %», «12,00%») no son importes: antes «IRPF 12,00%» sin más leía 12 €. */
    internal fun lastAmountIn(line: String): Long? = signedLastAmount(line)?.takeIf { it >= 0 }

    private fun signedLastAmount(line: String): Long? = MoneyText.all(line).lastOrNull()?.let(MoneyText::cents)

    /**
     * Texto para buscar las claves: sin acentos, en minúsculas y sin puntos («CONT.COMUNES», «FORM.PROFESIONAL» o «I.R.P.F.»,
     * como los escriben algunos programas de nóminas, quedan «cont comunes», «form profesional» e «i r p f»).
     */
    internal fun keyNorm(s: String): String = TextNorm.normalize(s.replace('.', ' '))

    /** ¿[k] aparece como palabra (o frase) entera en el texto ya normalizado [n]? */
    internal fun hasWord(n: String, k: String) = wordAt(n, k) != null

    private fun wordAt(n: String, k: String): Int? =
        Regex("(^|[^a-z0-9])" + Regex.escape(k) + "($|[^a-z0-9])").find(n)?.let { it.range.first + it.groupValues[1].length }

    /** «Base contingencias comunes», «Base IRPF», «Base sujeta a retención»: la palabra «base» va antes del concepto (no si va detrás). */
    private fun baseBefore(n: String, keys: List<String>): Boolean {
        val k = keys.mapNotNull { wordAt(n, it) }.minOrNull() ?: return false
        val b = listOfNotNull(wordAt(n, "base"), wordAt(n, "bases")).minOrNull() ?: return false
        return b < k
    }

    /** Lo que paga la empresa («aportación de la empresa», «cotización empresarial») no sale de la nómina de la persona. */
    private fun employer(n: String) = "empresa" in n

    /**
     * ¿Es una línea de cotización? Dice «cotización» o lleva justo antes del importe un tipo de hasta el 12 % (los de la persona).
     * «HORAS EXTRA (RECARGO 75%) 150,00» es lo cobrado, no lo cotizado.
     */
    internal fun isContribution(line: String): Boolean {
        val n = keyNorm(line)
        if ("cotiz" in n || hasWord(n, "cot")) return true
        val last = MoneyText.all(line).lastOrNull() ?: return false
        val rate = percentAtEnd.find(line.substring(0, last.range.first))?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull() ?: return false
        return rate <= 12.0
    }

    /**
     * Importe de la línea [i] o, si no lleva, el que le toca debajo. Solo se mira debajo si las líneas siguientes son únicamente
     * importes; y si [i] forma parte de un bloque de etiquetas sin importe («CONTINGENCIAS COMUNES / DESEMPLEO / FORMACIÓN»
     * seguidas de «84,60 / 27,90 / 1,80»), se emparejan en orden solo si hay tantos importes como etiquetas. Si no, vacío.
     */
    private fun amountAt(lines: List<String>, i: Int, signed: Boolean): Long? {
        val own = MoneyText.all(lines[i])
        val v = if (own.isNotEmpty()) MoneyText.cents(own.last()) else {
            fun labelOnly(k: Int) = lines.getOrNull(k)?.let { MoneyText.all(it).isEmpty() && isLabel(keyNorm(it)) } == true
            var a = i
            while (labelOnly(a - 1)) a--
            var b = i
            while (labelOnly(b + 1)) b++
            val below = mutableListOf<Long?>()
            var k = b + 1
            while (k < lines.size && MoneyText.numbersOnly(lines[k])) { below += MoneyText.all(lines[k]).map(MoneyText::cents); k++ }
            if (below.size != b - a + 1) null else below[i - a]
        }
        return if (signed) v else v?.takeIf { it >= 0 }
    }

    private fun valueWhere(lines: List<String>, hit: (String) -> Boolean, skip: (n: String, line: String) -> Boolean = { _, _ -> false }, signed: Boolean = false): Long? {
        for ((i, l) in lines.withIndex()) {
            val n = keyNorm(l)
            if (hit(n) && !skip(n, l)) amountAt(lines, i, signed)?.let { return it }
        }
        return null
    }

    private fun valueFor(lines: List<String>, vararg keys: String): Long? = valueWhere(lines, { n -> keys.any { k -> n.contains(k) } })

    /** Como [valueFor], con la clave como palabra entera, sin bases ni lo de la empresa, y sin las líneas que [skip] descarta. */
    private fun wordValue(lines: List<String>, keys: List<String>, signed: Boolean = false, skip: (n: String, line: String) -> Boolean = { _, _ -> false }): Long? =
        valueWhere(lines, { n -> keys.any { k -> hasWord(n, k) } }, { n, l -> baseBefore(n, keys) || employer(n) || skip(n, l) }, signed)

    /** Palabras de cada concepto de Seguridad Social que paga la persona (se suma uno de cada). */
    private val ssConcepts: List<List<String>> = listOf(
        listOf("contingencias comunes", "cont comunes", "c comunes", "cont comu"),
        listOf("desempleo"),
        listOf("formacion profesional", "formacion prof", "form profesional", "form prof", "formacion"),
        listOf("mei", "m e i", "mecanismo de equidad", "equidad intergeneracional"),
    )
    private val overtimeWords = listOf("horas extraordinarias", "horas extra", "horas extras", "h extra", "h extras", "hh ee", "fuerza mayor", "horas estructurales")
    private val irpfWords = listOf("irpf", "i r p f", "impuesto sobre la renta")
    private val withholdingWords = listOf("retencion", "retenciones")
    private val grossWords = listOf("total devengado", "total devengos", "devengado total", "total bruto", "bruto")
    private val deductionWords = listOf("total a deducir", "total deducciones", "total deducido")
    private val netWords = listOf("liquido total a percibir", "liquido a percibir", "total liquido", "neto a percibir", "liquido", "importe neto", "total neto")
    private val baseWords = listOf("salario base", "sueldo base")

    /** Cualquier concepto conocido: una línea con uno de ellos y sin importe es una etiqueta (para los bloques de [amountAt]). */
    private val labelWords: List<String> by lazy {
        ssConcepts.flatten() + overtimeWords + irpfWords + withholdingWords + grossWords + deductionWords + netWords + baseWords + listOf("complementos", "plus")
    }

    private fun isLabel(n: String) = labelWords.any { hasWord(n, it) }

    /**
     * Líneas de los descuentos: todo lo anterior al cuadro de abajo («Determinación de las bases de cotización… y aportación de la
     * empresa», «Aportaciones de la empresa», «Cotización empresarial»), donde las mismas palabras (contingencias comunes,
     * desempleo…) llevan lo que paga la empresa. Solo se corta después de algún descuento (el «código de cuenta de cotización» de
     * la cabecera no corta).
     */
    private fun deductionLines(lines: List<String>): List<String> {
        val employerTable = Regex("(?<!cuenta )(?<!cuenta de )cotizacion|aportacion|\\bbases\\b")
        val deductionKeys = ssConcepts.flatten() + irpfWords
        val cut = lines.indices.firstOrNull { i ->
            val n = keyNorm(lines[i])
            ("determinacion de las bases" in n || employer(n) && employerTable.containsMatchIn(n)) &&
                lines.take(i).any { l -> keyNorm(l).let { p -> deductionKeys.any { k -> hasWord(p, k) } } }
        }
        return if (cut != null && cut > 0) lines.take(cut) else lines
    }

    /**
     * Cotización de la persona: contingencias comunes, desempleo, formación profesional y MEI (una línea de cada) y, si van aparte,
     * las de horas extra (fuerza mayor y resto). Sin las horas extra no cuadraba con los gastos deducibles del certificado 10-T.
     * Sin contingencias comunes no se da una suma: sería parcial y parecería completa.
     */
    internal fun socialSecurity(all: List<String>): Long? {
        val lines = deductionLines(all)
        // Una línea con «horas extra» va a su apartado, aunque diga también «desempleo» o «contingencias comunes». «Formación» a secas
        // solo si es una línea de cotización (un «plus de formación» es un devengo).
        val weak = "formacion"
        val parts = ssConcepts.map { keys ->
            wordValue(lines, keys) { n, l ->
                overtimeWords.any { w -> hasWord(n, w) } || (weak in keys && keys.none { it != weak && hasWord(n, it) } && !isContribution(l))
            }
        }
        if (parts.first() == null) return null
        // Horas extra: solo las líneas de cotización; la del devengo no se suma.
        val overtime = lines.filter { l -> keyNorm(l).let { n -> overtimeWords.any { hasWord(n, it) } && isContribution(l) && !employer(n) && !baseBefore(n, overtimeWords) } }
            .mapNotNull { lastAmountIn(it) }
        return (parts.filterNotNull() + overtime).sum()
    }

    /** «Tipo IRPF 11,00», «% IRPF 11,00», «Porcentaje de retención 11,00»: un tipo sin «%» detrás, no un importe. */
    private fun rateOnly(n: String, line: String): Boolean =
        (hasWord(n, "tipo") || hasWord(n, "porcentaje") || Regex("%\\s*(?:de\\s+)?(?:irpf|i r p f|retencion)").containsMatchIn(n)) &&
            !percent.containsMatchIn(line) && MoneyText.all(line).size <= 1

    /**
     * Retención de IRPF: nunca la «Base IRPF» ni la «Base sujeta a retención», ni un tipo, ni una retención judicial o un embargo.
     * Primero «IRPF» o «Impuesto sobre la renta» (como el modelo oficial de nómina); «retención» solo si no aparece ninguna. Una
     * regularización (que puede ser negativa) se suma a la retención del mes.
     */
    internal fun irpf(all: List<String>): Long? {
        val skip = { n: String, l: String -> "judicial" in n || "embargo" in n || rateOnly(n, l) }
        val notRegularization = { n: String, l: String -> skip(n, l) || "regulariz" in n }
        fun find(lines: List<String>, keys: List<String>): Long? {
            val main = wordValue(lines, keys, signed = true, skip = notRegularization)
            val regularizations = lines.filter { l -> keyNorm(l).let { n -> "regulariz" in n && keys.any { hasWord(n, it) } && !skip(n, l) && !baseBefore(n, keys) && !employer(n) } }
                .mapNotNull { signedLastAmount(it) }
            return if (main == null && regularizations.isEmpty()) null else (main ?: 0) + regularizations.sum()
        }
        val deductions = deductionLines(all)
        return find(deductions, irpfWords) ?: find(all, irpfWords) ?: find(deductions, withholdingWords) ?: find(all, withholdingWords)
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
        val gross = valueFor(lines, *grossWords.toTypedArray())
        val deductions = valueFor(lines, *deductionWords.toTypedArray())
        val net = valueFor(lines, *netWords.toTypedArray())
        val base = valueFor(lines, *baseWords.toTypedArray())
        // Horas extra cobradas (devengo): no la línea de su cotización (dice «cotización» o lleva un tipo de hasta el 12 %).
        val overtime = valueWhere(lines, { n -> "horas extraordinarias" in n || "horas extra" in n }, { n, l -> isContribution(l) || baseBefore(n, overtimeWords) || employer(n) })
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
