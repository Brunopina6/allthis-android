package com.allthis.ios.data

// Certificado 10-T (11-dic): el «Certificado de retenciones e ingresos a cuenta del IRPF» que la empresa da antes de la renta
// (Reglamento del IRPF, art. 108.3). En territorio común es el modelo de la AEAT; en Álava y Gipuzkoa «10-T» es el nombre oficial.
// Se lee por ETIQUETAS (no por posición, porque cada empresa lo ordena a su manera), se revisa antes de guardar y se compara con
// la suma de las nóminas de ese año y esa empresa. El cuadre nunca se da por bueno si algo difiere más de 1 €.

/** Certificado 10-T de un año y una empresa. Importes en céntimos; null = no aparece en el certificado (nunca se inventa). */
data class Cert10T(
    val year: Int? = null,
    val company: String = "",
    /** NIF de la empresa (pagador o retenedor). */
    val payerNif: String = "",
    /** Rendimientos dinerarios: importe íntegro satisfecho. */
    val grossCents: Long? = null,
    /** Rendimientos dinerarios: retenciones practicadas. */
    val withholdingCents: Long? = null,
    /** En especie: valoración. */
    val inKindCents: Long? = null,
    /** En especie: ingresos a cuenta efectuados. */
    val inKindPrepaidCents: Long? = null,
    /** Incapacidad laboral (baja): importe íntegro. */
    val sickPayCents: Long? = null,
    /** Incapacidad laboral (baja): retenciones. */
    val sickWithholdingCents: Long? = null,
    /** Gastos fiscalmente deducibles: cotizaciones a la Seguridad Social. */
    val socialSecurityCents: Long? = null,
    /** Reducciones (territorio común) o «importe no integrable» (forales). */
    val reductionsCents: Long? = null,
    /** Atrasos de años anteriores. */
    val arrearsCents: Long? = null,
    /** Aportaciones a planes de pensiones o EPSV. */
    val pensionCents: Long? = null,
    /** Dietas y asignaciones para gastos de viaje exentas. */
    val dietsCents: Long? = null,
    /** Otras rentas exentas. */
    val exemptCents: Long? = null,
    /** «Común», «Álava», «Gipuzkoa», «Bizkaia» o vacío si no se sabe (solo informativo). */
    val territory: String = "",
) {
    fun amount(key: String): Long? = when (key) {
        "gross" -> grossCents; "withholding" -> withholdingCents; "inKind" -> inKindCents; "inKindPrepaid" -> inKindPrepaidCents
        "sick" -> sickPayCents; "sickWithholding" -> sickWithholdingCents; "ss" -> socialSecurityCents; "reductions" -> reductionsCents
        "arrears" -> arrearsCents; "pension" -> pensionCents; "diets" -> dietsCents; "exempt" -> exemptCents
        else -> null
    }

    fun withAmount(key: String, v: Long?): Cert10T = when (key) {
        "gross" -> copy(grossCents = v); "withholding" -> copy(withholdingCents = v); "inKind" -> copy(inKindCents = v)
        "inKindPrepaid" -> copy(inKindPrepaidCents = v); "sick" -> copy(sickPayCents = v); "sickWithholding" -> copy(sickWithholdingCents = v)
        "ss" -> copy(socialSecurityCents = v); "reductions" -> copy(reductionsCents = v); "arrears" -> copy(arrearsCents = v)
        "pension" -> copy(pensionCents = v); "diets" -> copy(dietsCents = v); "exempt" -> copy(exemptCents = v)
        else -> this
    }

    val foundAnything: Boolean get() = year != null || company.isNotBlank() || payerNif.isNotBlank() || Cert10TParser.amountFields.any { amount(it.first) != null }
}

/** Lector del 10-T por etiquetas sobre el texto del PDF o del OCR. */
object Cert10TParser {
    /** Importes del certificado: clave (la de [Cert10T.amount] y de [Rec.extra]) y nombre en la pantalla. */
    val amountFields = listOf(
        "gross" to "Íntegro dinerario", "withholding" to "Retenciones (dinerario)",
        "inKind" to "En especie: valoración", "inKindPrepaid" to "En especie: ingresos a cuenta",
        "sick" to "Baja (incapacidad laboral): íntegro", "sickWithholding" to "Baja: retenciones",
        "ss" to "Gastos deducibles (Seguridad Social)", "reductions" to "Reducciones o importe no integrable",
        "arrears" to "Atrasos de otros años", "pension" to "Aportaciones a EPSV o planes de pensiones",
        "diets" to "Dietas exentas", "exempt" to "Rentas exentas",
    )

    private enum class Label { Integro, Retencion, Valoracion, IngresoCuenta, Repercutido, Ss, Reduccion, Atrasos, Aportacion, Dietas, Exentas, Tipo }
    private enum class Mode { Normal, Sick, Arrears }

    private val labels: List<Pair<Label, Regex>> = listOf(
        Label.Repercutido to "ingresos? a cuenta repercutidos?|repercutidos?",
        Label.IngresoCuenta to "ingresos? a cuenta(?: efectuados?)?",
        Label.Integro to "importe integro satisfecho|importes? integros?|integro dinerario|rendimientos? integros?|retribuciones? dinerarias?|retribuciones? integras?|percepciones? integras?|integros?",
        // «Retenciones e ingresos a cuenta» es un rótulo de columna de las retenciones, no de la especie (gana por ser la más larga).
        Label.Retencion to "retenciones e ingresos a cuenta(?: practicad[ao]s| efectuad[ao]s)?|retenciones practicadas|retenciones|retencion|retenido",
        Label.Valoracion to "valoracion",
        Label.Ss to "gastos fiscalmente deducibles|gastos deducibles|cotizaciones a la seguridad social|cotizaciones seguridad social|cuotas? a la seguridad social|seguridad social",
        Label.Reduccion to "importe no integrable|no integrable|reducciones|reduccion",
        Label.Atrasos to "atrasos",
        Label.Aportacion to "aportaciones? a (?:planes? de pensiones|sistemas? de prevision social|epsv|entidades de prevision social voluntaria)|epsv|planes? de pensiones|sistemas? de prevision social|prevision social",
        Label.Dietas to "dietas(?: y asignaciones)?(?: para gastos de viaje)?(?: exentas| exceptuad[ao]s(?: de gravamen)?)?|asignaciones para gastos de viaje(?: exceptuad[ao]s(?: de gravamen)?)?",
        Label.Exentas to "rentas exentas|exentas|exento",
    ).map { (l, p) -> l to Regex("\\b(?:$p)\\b") } +
        // «Tipo de retención 14,00», «% IRPF 11,00»: un porcentaje sin «%» detrás. Se queda con su número para que no pase por importe.
        (Label.Tipo to Regex("(?:\\b(?:tipo(?: de)? (?:retencion|irpf)|porcentaje(?: de retencion)?)|%\\s?(?:de )?(?:retencion|irpf))\\b"))

    private val cif = Regex("\\b([ABCDEFGHJNPQRSUVW])[- ]?(\\d{7})[- ]?([0-9A-J])\\b")
    private val dni = Regex("\\b(\\d{8})[- ]?([A-Z])\\b")
    private val yearRx = Regex("\\b(?:ejercicio(?: fiscal)?|periodo impositivo|ano|urtea)\\s*:?\\s*(?:de |del )?((?:19|20)\\d{2})\\b")
    private val companySuffix = Regex("\\b(?:S\\.?\\s?L\\.?\\s?U?\\.?|S\\.?\\s?A\\.?\\s?U?\\.?|S\\.?\\s?COOP\\.?|S\\.?\\s?L\\.?\\s?L\\.?)(?=\\s|$|,)", RegexOption.IGNORE_CASE)
    /** Rótulos partidos en dos líneas («Gastos fiscalmente / deducibles 1.587,50»): se leen juntos. */
    private val splitPrefixes = listOf("gastos fiscalmente", "aportaciones a planes de", "aportaciones a planes", "aportaciones a sistemas de",
        "dietas y asignaciones para")
    /** Apartados que abren los rendimientos de siempre (cierran el de la baja o el de atrasos). */
    private val normalOpeners = listOf("rendimientos del trabajo", "retribuciones dinerarias", "percepciones dinerarias")
    private val closers = setOf(Label.Ss, Label.Reduccion, Label.Aportacion, Label.Dietas, Label.Exentas)

    private data class Hit(val start: Int, val end: Int, val label: Label)
    private data class Num(val start: Int, val cents: Long)
    /** Una etiqueta (o varias seguidas del mismo dato, ya juntas) y el dato que le toca; null = se lee, pero no se guarda. */
    private data class Keyed(val start: Int, val end: Int, val key: String?)

    private fun hits(n: String): List<Hit> {
        val all = labels.flatMap { (l, rx) -> rx.findAll(n).map { Hit(it.range.first, it.range.last + 1, l) }.toList() }
        // Sin solapes: gana la etiqueta más larga («ingresos a cuenta repercutidos» antes que «ingresos a cuenta»).
        val kept = mutableListOf<Hit>()
        for (h in all.sortedWith(compareByDescending<Hit> { it.end - it.start }.thenBy { it.start })) {
            if (kept.none { h.start < it.end && it.start < h.end }) kept += h
        }
        return kept.sortedBy { it.start }
    }

    /**
     * Etiquetas de la línea, sin las que van entre paréntesis si hay otra fuera: «Gastos fiscalmente deducibles (cotizaciones a la
     * Seguridad Social)» o «Importe íntegro (incluidos atrasos)» son aclaraciones, no otra columna.
     */
    private fun visibleHits(n: String): List<Hit> {
        val hs = hits(n)
        val depth = IntArray(n.length + 1)
        var d = 0
        for ((i, ch) in n.withIndex()) { if (ch == '(') d++; depth[i] = d; if (ch == ')' && d > 0) d-- }
        val outside = hs.filter { depth[it.start] == 0 }
        return outside.ifEmpty { hs }
    }

    /** Importes de la línea con su signo: un negativo ocupa su sitio en la tabla, pero nunca se guarda en el 10-T. */
    private fun nums(n: String): List<Num> = MoneyText.all(n).mapNotNull { m -> MoneyText.cents(m)?.let { Num(m.range.first, it) } }

    /** Junta las etiquetas seguidas del mismo dato sin ningún importe entre ellas («Retribuciones dinerarias: Íntegro»). */
    private fun merge(ks: List<Keyed>, own: List<Num>): List<Keyed> {
        val out = mutableListOf<Keyed>()
        for (k in ks) {
            val last = out.lastOrNull()
            if (last != null && k.key != null && last.key == k.key && own.none { it.start >= last.end && it.start < k.start }) out[out.lastIndex] = last.copy(end = k.end)
            else out += k
        }
        return out
    }

    /** ¿Parece un certificado de retenciones (10-T)? Para avisar si se ha elegido otro papel. */
    fun looksLikeCertificate(text: String): Boolean {
        val n = TextNorm.normalize(text)
        return "10-t" in n || "10 t " in n || "modelo 10t" in n || ("certificado" in n && ("retenciones" in n || "ingresos a cuenta" in n))
    }

    fun territory(text: String): String {
        val n = TextNorm.normalize(text)
        // Una provincia foral solo cuenta junto a su Hacienda foral («foral», «foru», «ogasuna», «aldundia»): una empresa de territorio
        // común con domicilio en «Bilbao (Bizkaia)» no hace foral el certificado. «Araba» solo como palabra («preparaba» no es Álava).
        val foral = Regex("\\b(?:foral|forales|foru|ogasun\\w*|aldundia)\\b").containsMatchIn(n)
        return when {
            foral && Regex("gipuzko|guipuzcoa").containsMatchIn(n) -> "Gipuzkoa"
            foral && Regex("\\b(?:araba|arabako|alava)\\b").containsMatchIn(n) -> "Álava"
            foral && Regex("bizkai|vizcaya").containsMatchIn(n) -> "Bizkaia"
            Regex("agencia tributaria|\\baeat\\b|administracion tributaria").containsMatchIn(n) -> "Común"
            else -> ""
        }
    }

    /** Líneas limpias, con los rótulos partidos en dos líneas ya juntos: (originales, normalizadas). */
    private fun splitLines(ocr: String): Pair<List<String>, List<String>> {
        val src = ocr.take(80_000).lines().map { it.trim() }.filter { it.isNotEmpty() }.take(1_200)
        val raw = mutableListOf<String>()
        val norm = mutableListOf<String>()
        var i = 0
        while (i < src.size) {
            val n = TextNorm.normalize(src[i])
            if (i + 1 < src.size && hits(n).isEmpty() && nums(n).isEmpty() && splitPrefixes.any { n.endsWith(it) }) {
                val joined = src[i] + " " + src[i + 1]
                raw += joined; norm += TextNorm.normalize(joined); i += 2
            } else { raw += src[i]; norm += n; i++ }
        }
        return raw to norm
    }

    fun parse(ocr: String): Cert10T {
        val (raw, norm) = splitLines(ocr)
        // Primera pasada: el apartado de cada línea (la misma etiqueta «importe íntegro» es dinero, baja o atrasos según dónde
        // aparezca) y sus etiquetas con el dato que les toca.
        var mode = Mode.Normal
        var inKind = false
        val keyed = arrayOfNulls<List<Keyed>>(norm.size)
        val own = arrayOfNulls<List<Num>>(norm.size)
        for ((i, n) in norm.withIndex()) {
            // Títulos y datos de afiliación: llevan palabras de las etiquetas pero ningún importe del certificado.
            if ("certificado" in n || "afiliacion" in n) continue
            val hs = visibleHits(n)
            when {
                "incapacidad" in n && "excepto" !in n -> { mode = Mode.Sick; inKind = false }
                // Solo si la línea empieza por «atrasos» (no «Importe íntegro (incluidos atrasos)»).
                hs.firstOrNull()?.label == Label.Atrasos -> mode = Mode.Arrears
                "excepto incapacidad" in n || normalOpeners.any { it in n } || hs.any { it.label in closers } -> { mode = Mode.Normal; inKind = false }
                // La especie o los rendimientos dinerarios que vienen después de los atrasos ya no son atrasos.
                mode == Mode.Arrears && ("especie" in n || "rendimientos dinerarios" in n) -> mode = Mode.Normal
            }
            if ("especie" in n) inKind = true
            if ("dinerari" in n) inKind = false
            val ns = nums(n)
            own[i] = ns
            keyed[i] = merge(hs.map { Keyed(it.start, it.end, keyFor(it.label, mode, inKind)) }, ns)
        }
        val found = mutableMapOf<String, Long>()
        fun put(k: String?, v: Long?) { if (k != null && v != null && v >= 0 && k !in found) found[k] = v }
        fun labelOnly(j: Int) = keyed.getOrNull(j)?.isNotEmpty() == true && own[j].isNullOrEmpty()
        var i = 0
        while (i < norm.size) {
            val ks = keyed[i].orEmpty()
            val ns = own[i].orEmpty()
            when {
                ks.isEmpty() -> i++
                ns.isNotEmpty() -> { ks.zip(assignInLine(ks, ns)).forEach { (k, v) -> put(k.key, v) }; i++ }
                else -> {
                    // Cabecera de tabla: una o varias líneas de etiquetas sin importe y, debajo, las líneas que solo llevan importes. Se
                    // emparejan en orden solo si hay tantos importes como etiquetas: mejor vacío que adivinar.
                    var b = i
                    while (labelOnly(b + 1)) b++
                    val block = mutableListOf<Keyed>()
                    (i..b).flatMap { keyed[it].orEmpty() }.forEach { k -> if (block.isEmpty() || k.key == null || block.last().key != k.key) block += k }
                    val values = mutableListOf<Long>()
                    var k = b + 1
                    while (k < norm.size && keyed[k]?.isEmpty() == true && MoneyText.numbersOnly(norm[k])) { values += own[k].orEmpty().map { it.cents }; k++ }
                    if (values.size == block.size) block.zip(values).forEach { (key, v) -> put(key.key, v) }
                    i = b + 1
                }
            }
        }
        var c = Cert10T(year = yearRx.find(norm.joinToString("\n"))?.groupValues?.get(1)?.toInt(), territory = territory(ocr))
        found.forEach { (k, v) -> c = c.withAmount(k, v) }
        val (company, nif) = payer(raw, norm)
        return c.copy(company = company, payerNif = nif)
    }

    private fun keyFor(l: Label, mode: Mode, inKind: Boolean): String? = when (l) {
        Label.Integro -> when (mode) { Mode.Sick -> if (inKind) null else "sick"; Mode.Arrears -> "arrears"; Mode.Normal -> if (inKind) "inKind" else "gross" }
        Label.Retencion -> when (mode) { Mode.Sick -> if (inKind) null else "sickWithholding"; Mode.Arrears -> null; Mode.Normal -> if (inKind) "inKindPrepaid" else "withholding" }
        Label.Valoracion -> if (mode == Mode.Normal) "inKind" else null
        Label.IngresoCuenta -> if (mode == Mode.Normal) "inKindPrepaid" else null
        Label.Repercutido, Label.Tipo -> null
        Label.Ss -> "ss"
        Label.Reduccion -> "reductions"
        Label.Atrasos -> "arrears"
        Label.Aportacion -> "pension"
        Label.Dietas -> "diets"
        Label.Exentas -> "exempt"
    }

    /** Importes de una línea con sus etiquetas: el de cada etiqueta es el último que va detrás de ella y antes de la siguiente. */
    private fun assignInLine(hs: List<Keyed>, own: List<Num>): List<Long?> {
        val between = hs.dropLast(1).indices.any { k -> own.any { it.start >= hs[k].end && it.start < hs[k + 1].start } }
        val trailing = own.filter { it.start >= hs.last().end }
        // «Importe íntegro  Retenciones  25.000,00  3.750,00»: todas las etiquetas primero y los importes detrás, en orden.
        if (hs.size > 1 && !between && trailing.size >= hs.size) return trailing.takeLast(hs.size).map { it.cents }
        return hs.mapIndexed { k, h ->
            val end = hs.getOrNull(k + 1)?.start ?: Int.MAX_VALUE
            own.lastOrNull { it.start >= h.end && it.start < end }?.cents
        }
    }

    private val payerLabel = Regex("\\b(?:raz[oóÓ]n social|denominaci[oóÓ]n(?: social)?|empresa|pagadora?|retenedora?)\\s*:", RegexOption.IGNORE_CASE)
    private val nameLabel = Regex("\\bnombre\\s*:", RegexOption.IGNORE_CASE)
    private val nextLabel = Regex("\\b(?:nombre|apellidos|n\\.?i\\.?f\\.?|c\\.?i\\.?f\\.?|domicilio|direcci[oóÓ]n)\\s*:", RegexOption.IGNORE_CASE)

    /**
     * Lo que va detrás del rótulo de la empresa en [s]: el último «Razón social:» o «Denominación:» (o, si no hay, el último
     * «Nombre:») y hasta el siguiente rótulo. Con dos columnas («Nombre: PERSONA … Razón social: EMPRESA»), la persona no cuenta.
     */
    private fun afterPayerLabel(s: String): String? {
        val m = payerLabel.findAll(s).lastOrNull() ?: nameLabel.findAll(s).lastOrNull() ?: return null
        val rest = s.substring(m.range.last + 1)
        return nextLabel.find(rest)?.let { rest.substring(0, it.range.first) } ?: rest
    }

    /**
     * Empresa y NIF del pagador: el NIF de empresa (letra + 7 cifras + control) que va en los datos del pagador (no el de una
     * Administración de la cabecera) o, si es una persona, el que va en sus datos; si no hay, el primero del certificado.
     */
    private fun payer(raw: List<String>, norm: List<String>): Pair<String, String> {
        var section = ""
        var company = ""
        var firstCif = ""
        var payerCif = ""
        var payerDni = ""
        fun cleanName(s: String): String = s.replace(cif, "").replace(dni, "").replace(Regex("(?i)\\b(?:N\\.?I\\.?F\\.?|C\\.?I\\.?F\\.?)\\s*:?"), "")
            .trim().trim(':', '-', ',', ';').trim().take(80)
        fun usable(s: String) = s.length >= 3 && s.any { it.isLetter() } && MoneyText.all(s).isEmpty()
        for ((i, n) in norm.withIndex()) {
            val up = raw[i].uppercase()
            if ("perceptor" in n || "trabajador" in n || "contribuyente" in n || "datos personales" in n) section = "persona"
            if ("retenedor" in n || "pagador" in n || "pagadora" in n || n.startsWith("empresa") || "entidad" in n) section = "pagador"
            val cifHere = cif.find(up)?.groupValues?.drop(1)?.joinToString("").orEmpty()
            if (firstCif.isEmpty()) firstCif = cifHere
            if (payerCif.isEmpty() && section == "pagador") payerCif = cifHere
            if (payerDni.isEmpty() && section == "pagador") dni.find(up)?.let { m -> payerDni = m.groupValues.drop(1).joinToString("") }
            if (company.isEmpty() && section == "pagador" && Regex("\\b(?:razon social|denominacion|nombre|empresa|pagador|retenedor)\\b").containsMatchIn(n)) {
                val after = (afterPayerLabel(raw[i]) ?: raw[i].substringAfter(':', "")).let(::cleanName)
                company = when {
                    usable(after) -> after
                    else -> raw.getOrNull(i + 1)?.let(::cleanName)?.takeIf { usable(it) && hits(TextNorm.normalize(it)).isEmpty() && ':' !in it }.orEmpty()
                }
            }
        }
        // Sin rótulo: la primera línea con «S.L.», «S.A.»… (nunca la de la persona).
        if (company.isEmpty()) company = raw.firstOrNull { companySuffix.containsMatchIn(it) && "certificado" !in TextNorm.normalize(it) }
            ?.let { cleanName(it.substringAfter(':')) }?.takeIf(::usable).orEmpty()
        return company to payerCif.ifEmpty { payerDni.ifEmpty { firstCif } }
    }
}

/** Guardar y recuperar los 10-T (registros «cert10t» de Trabajo, por año y empresa). */
object Cert10TLogic {
    internal const val KIND = "cert10t"

    fun title(c: Cert10T): String = "10-T ${c.year ?: "sin año"} · ${c.company.trim().ifBlank { c.payerNif.ifBlank { "empresa" } }}"

    fun fromRec(r: Rec): Cert10T {
        fun l(k: String) = r.extra[k]?.toLongOrNull()
        var c = Cert10T(year = r.extra["year"]?.toIntOrNull(), company = r.extra["company"].orEmpty(), payerNif = r.extra["nif"].orEmpty(),
            territory = r.extra["territory"].orEmpty())
        Cert10TParser.amountFields.forEach { (k, _) -> c = c.withAmount(k, l(k)) }
        return c
    }

    fun subtitle(r: Rec): String {
        val c = fromRec(r)
        return listOfNotNull(c.grossCents?.let { "íntegro ${Format.money(it)}" }, c.withholdingCents?.let { "retenciones ${Format.money(it)}" },
            c.territory.takeIf { it.isNotBlank() }).joinToString(" · ")
    }

    fun nifKey(s: String) = s.uppercase().filter { it.isLetterOrDigit() }

    /** Nombre comparable: sin acentos, signos ni la forma jurídica («Empresa Ficticia, S.L.» = «EMPRESA FICTICIA SL»). */
    fun nameKey(s: String): String = TextNorm.normalize(s).replace(Regex("[^a-z0-9 ]"), " ")
        .split(' ').filter { it.isNotBlank() && it !in setOf("s", "l", "a", "u", "sl", "sa", "slu", "sau", "coop", "sll", "de", "del", "la", "el", "y") }.joinToString(" ")

    /**
     * ¿Dos nombres ya pasados por [nameKey] son la misma empresa? Iguales, o todas las palabras del más corto (al menos dos) están en el
     * otro. Antes se comparaban trozos de texto: «NORTE SL» era «TRANSPORTES NORTE SUR SL» y «ALTA», «ALTAMIRA».
     */
    fun sameName(a: String, b: String): Boolean {
        if (a == b) return true
        val wa = a.split(' ').filter { it.isNotBlank() }.toSet()
        val wb = b.split(' ').filter { it.isNotBlank() }.toSet()
        val (short, long) = if (wa.size <= wb.size) wa to wb else wb to wa
        return short.size >= 2 && long.containsAll(short)
    }

    /** Otro 10-T del mismo año y empresa (para avisar antes de guardar uno repetido). */
    fun sameYearCompany(records: List<Rec>, c: Cert10T, exceptId: String?): Rec? = records.firstOrNull { r ->
        r.kind == KIND && r.id != exceptId && fromRec(r).let { o ->
            o.year == c.year && (nifKey(o.payerNif).isNotEmpty() && nifKey(o.payerNif) == nifKey(c.payerNif) ||
                nameKey(o.company).isNotEmpty() && nameKey(o.company) == nameKey(c.company))
        }
    }
}

/**
 * Guarda el 10-T revisado (nuevo o cambiando [id]) con el PDF en Documentos, categoría «Nóminas». Devuelve el id del registro.
 * [note] es la nota de la persona (null = se deja la que tuviera): los importes van en sus campos y nunca la pisan.
 */
fun Store.saveCert10T(c: Cert10T, docId: String?, id: String? = null, note: String? = null): String {
    val prev = id?.let { i -> data.value.records.firstOrNull { it.id == i } }
    val doc = docId ?: prev?.extra?.get("doc")
    val extra = buildMap {
        prev?.extra?.let { putAll(it) }
        listOf("year", "company", "nif", "territory", "doc").forEach { remove(it) }
        Cert10TParser.amountFields.forEach { (k, _) -> remove(k) }
        c.year?.let { put("year", it.toString()) }
        if (c.company.isNotBlank()) put("company", c.company.trim().take(80))
        if (c.payerNif.isNotBlank()) put("nif", Cert10TLogic.nifKey(c.payerNif))
        if (c.territory.isNotBlank()) put("territory", c.territory)
        Cert10TParser.amountFields.forEach { (k, _) -> c.amount(k)?.let { put(k, it.toString()) } }
        doc?.let { put("doc", it) }
    }
    val rec = (prev ?: Rec(id = "", kind = Cert10TLogic.KIND, title = "")).copy(kind = Cert10TLogic.KIND, title = Cert10TLogic.title(c).take(80),
        amountCents = c.grossCents, note = note ?: prev?.note.orEmpty(), extra = extra)
    val saved = saveRec(rec)
    if (docId != null) update { d ->
        d.copy(docs = d.docs.map { item ->
            if (item.id != docId) item else item.copy(title = "Certificado " + Cert10TLogic.title(c).take(70), category = "Nóminas",
                tags = (item.tags + "10-T").distinct(), reference = Cert10TLogic.nifKey(c.payerNif).ifBlank { item.reference }, inInbox = false, updatedAt = Store.now())
        })
    }
    return saved
}

/** Cómo sale cada comparación del cuadre. */
enum class BalanceState { Ok, Different, Incomplete }

/** Una comparación: lo del certificado, la suma de las nóminas y cuántas nóminas no traen ese dato. */
data class BalanceLine(val label: String, val short: String, val certCents: Long?, val payslipCents: Long, val missing: Int, val state: BalanceState, val certDetail: String = "") {
    val diffCents: Long? get() = certCents?.let { it - payslipCents }
}

/** Una posible causa de la diferencia; [likely] si un importe del certificado o de otra nómina coincide con ella (±1 €). */
data class BalanceCause(val text: String, val likely: Boolean = false)

data class Cert10TBalance(
    val lines: List<BalanceLine>,
    val payslips: List<Rec>,
    val ordinary: Int,
    val extras: Int,
    val monthsMissing: List<Int>,
    /** Nóminas de ese año sin empresa ni NIF (solo cuentan si la persona lo pide). */
    val unassigned: Int,
    /** Nóminas sin mes: no se sabe de qué año son. */
    val undated: Int,
    val causes: List<BalanceCause>,
) {
    /** Solo cuadra si las tres comparaciones cuadran (diferencia de 1 € como mucho y todas las nóminas con el dato). */
    val ok: Boolean get() = lines.isNotEmpty() && lines.all { it.state == BalanceState.Ok }
}

/** Cuadre del 10-T con las nóminas guardadas de ese año y empresa. */
object Cert10TBalancer {
    internal const val TOLERANCE = 100L

    private fun gross(r: Rec) = WorkMore.payslipGross(r)
    private fun irpf(r: Rec) = r.extra["irpf"]?.toLongOrNull()
    private fun ss(r: Rec) = r.extra["ss"]?.toLongOrNull()

    /** ¿La nómina es de esta empresa? null = la nómina no dice de qué empresa es. */
    fun sameCompany(c: Cert10T, r: Rec): Boolean? {
        val pn = Cert10TLogic.nifKey(r.extra["nif"].orEmpty()); val cn = Cert10TLogic.nifKey(c.payerNif)
        if (pn.isNotEmpty() && cn.isNotEmpty()) return pn == cn
        val pName = Cert10TLogic.nameKey(r.extra["company"].orEmpty()); val cName = Cert10TLogic.nameKey(c.company)
        if (pName.isNotEmpty() && cName.isNotEmpty()) return Cert10TLogic.sameName(pName, cName)
        // La nómina no dice la empresa, o el certificado tampoco (o uno trae solo el NIF y el otro solo el nombre): no se puede saber.
        // Antes, un certificado sin empresa ni NIF sumaba las nóminas de todas las empresas de ese año.
        return null
    }

    private fun state(cert: Long?, sum: Long, n: Int, missing: Int): BalanceState = when {
        cert == null || n == 0 || missing > 0 -> BalanceState.Incomplete
        kotlin.math.abs(cert - sum) <= TOLERANCE -> BalanceState.Ok
        else -> BalanceState.Different
    }

    private fun near(a: Long, b: Long) = kotlin.math.abs(kotlin.math.abs(a) - kotlin.math.abs(b)) <= TOLERANCE

    fun balance(c: Cert10T, records: List<Rec>, includeUnassigned: Boolean = false): Cert10TBalance {
        val year = c.year
        val all = records.filter { it.kind == "payslip" }
        val undated = all.count { Format.parseDate(it.date.orEmpty()) == null }
        val ofYear = if (year == null) emptyList() else all.filter { it.date?.startsWith("$year-") == true }
        val unassignedList = ofYear.filter { sameCompany(c, it) == null }
        val mine = ofYear.filter { sameCompany(c, it) == true } + if (includeUnassigned) unassignedList else emptyList()
        val ordinary = mine.filter { it.extra["extraPay"] != "1" }
        val months = ordinary.mapNotNull { it.date?.drop(5)?.take(2)?.toIntOrNull() }.toSet()
        val missingMonths = if (mine.isEmpty()) emptyList() else (1..12).filter { it !in months }

        fun line(label: String, short: String, cert: Long?, pick: (Rec) -> Long?, detail: String = ""): BalanceLine {
            val values = mine.map(pick)
            val sum = values.filterNotNull().sum()
            val missing = values.count { it == null }
            return BalanceLine(label, short, cert, sum, missing, state(cert, sum, mine.size, missing), detail)
        }
        val certGross = c.grossCents?.let { it + (c.sickPayCents ?: 0) }
        val certIrpf = c.withholdingCents?.let { it + (c.sickWithholdingCents ?: 0) }
        val lines = listOf(
            line("Bruto de las nóminas e íntegro del certificado", "bruto", certGross, { gross(it) }, if ((c.sickPayCents ?: 0) > 0) "íntegro dinerario + baja" else "íntegro dinerario"),
            line("IRPF de las nóminas y retenciones", "IRPF", certIrpf, { irpf(it) }, if ((c.sickWithholdingCents ?: 0) > 0) "retenciones + retenciones de la baja" else "retenciones"),
            line("Seguridad Social y gastos deducibles", "Seguridad Social", c.socialSecurityCents, { ss(it) }, "gastos deducibles"),
        )
        val causes = causes(c, lines, mine, all, missingMonths, unassignedList.size, includeUnassigned, undated)
        return Cert10TBalance(lines, mine, ordinary.size, mine.size - ordinary.size, missingMonths, unassignedList.size, undated, causes)
    }

    private fun causes(c: Cert10T, lines: List<BalanceLine>, mine: List<Rec>, all: List<Rec>, missingMonths: List<Int>, unassigned: Int,
                       includeUnassigned: Boolean, undated: Int): List<BalanceCause> {
        val out = mutableListOf<BalanceCause>()
        val year = c.year ?: return listOf(BalanceCause("Falta el año del certificado: escríbelo para poder buscar las nóminas."))
        if (mine.isEmpty()) out += BalanceCause("No hay nóminas guardadas de $year de esta empresa. Léelas o apúntalas en Trabajo › Nóminas para poder cuadrar.", true)
        val g = lines[0].diffCents ?: 0
        val r = lines[1].diffCents ?: 0
        val s = lines[2].diffCents ?: 0
        val grossOff = kotlin.math.abs(g) > TOLERANCE
        if (missingMonths.isNotEmpty() && mine.isNotEmpty()) out += BalanceCause("Faltan las nóminas de " + missingMonths.joinToString(", ") { PayslipParser.monthName(it).lowercase() } +
            ". Si las cobraste, añádelas (o empezaste o dejaste la empresa a mitad de año).", g > TOLERANCE)
        lines.filter { it.missing > 0 }.forEach { l -> out += BalanceCause("${l.missing} nómina${if (l.missing == 1) "" else "s"} sin el dato «${l.short}»: revísala${if (l.missing == 1) "" else "s"} y complétala${if (l.missing == 1) "" else "s"}.", true) }
        if (unassigned > 0 && !includeUnassigned) out += BalanceCause("Hay $unassigned nómina${if (unassigned == 1) "" else "s"} de $year sin empresa: no se han sumado. Puedes incluirlas si son de esta empresa.", g > TOLERANCE)
        if (undated > 0) out += BalanceCause("$undated nómina${if (undated == 1) "" else "s"} sin mes: no se sabe de qué año ${if (undated == 1) "es" else "son"}.")
        // Diciembre cobrada en enero: la de diciembre del año anterior o la de enero del siguiente pueden haber caído en otro certificado.
        if (grossOff) {
            val neighbours = all.filter { (it.date?.startsWith("${year - 1}-12") == true || it.date?.startsWith("${year + 1}-01") == true) && sameCompany(c, it) != false }
            val hit = neighbours.firstOrNull { p -> gross(p)?.let { near(it, g) } == true }
            out += if (hit != null) BalanceCause("La nómina «${hit.title}» (${Format.money(gross(hit)!!)}) coincide con la diferencia: puede que la empresa la contara en otro año por la fecha de pago.", true)
            else BalanceCause("La nómina de diciembre pudo cobrarse en enero y contarse en el certificado del año siguiente (o la de diciembre de ${year - 1} en este).")
        }
        val arrears = c.arrearsCents ?: 0
        if (arrears > 0) out += BalanceCause("El certificado trae ${Format.money(arrears)} de atrasos de otros años: pueden estar en las nóminas de $year y no en el íntegro, o al revés.", grossOff && near(arrears, g))
        else if (g < -TOLERANCE) out += BalanceCause("Si cobraste atrasos de otros años, la empresa los declara aparte y no en el íntegro de $year.")
        val inKind = c.inKindCents ?: 0
        if (inKind > 0) out += BalanceCause("${Format.money(inKind)} en especie (seguro médico, vales, coche…): en unas nóminas suman al bruto y en otras no.", grossOff && near(inKind, g))
        val prepaid = c.inKindPrepaidCents ?: 0
        if (prepaid > 0) out += BalanceCause("${Format.money(prepaid)} de ingresos a cuenta de la especie: pueden ir dentro del IRPF de la nómina o aparte.", kotlin.math.abs(r) > TOLERANCE && near(prepaid, r))
        val exempt = (c.dietsCents ?: 0) + (c.exemptCents ?: 0)
        if (exempt > 0) out += BalanceCause("${Format.money(exempt)} de dietas y rentas exentas: suelen venir en la nómina pero no cuentan en el íntegro.", g < -TOLERANCE && near(exempt, g))
        else if (g < -TOLERANCE) out += BalanceCause("Dietas, kilometraje u otras rentas exentas: vienen en la nómina pero no en el íntegro del certificado.")
        val sick = c.sickPayCents ?: 0
        if (sick > 0) out += BalanceCause("Baja médica: la prestación (${Format.money(sick)}) va aparte en el certificado y ya está sumada en esta comparación.")
        else if (grossOff) out += BalanceCause("Si estuviste de baja, la prestación pudo pagarla la Seguridad Social o la mutua y no la empresa.")
        val pension = c.pensionCents ?: 0
        if (pension > 0) out += BalanceCause("${Format.money(pension)} de aportaciones a EPSV o planes: si las paga la empresa, pueden figurar como especie y no en la nómina.", grossOff && near(pension, g))
        if (grossOff && g > TOLERANCE && mine.none { it.extra["extraPay"] == "1" }) out += BalanceCause("No hay pagas extra apuntadas: si cobras 14 pagas, faltan las extras.", true)
        if (kotlin.math.abs(s) > TOLERANCE) out += BalanceCause("Seguridad Social: alguna nómina puede no traer desglosada la cotización de horas extra, desempleo, formación o MEI.")
        return out.sortedByDescending { it.likely }
    }
}
