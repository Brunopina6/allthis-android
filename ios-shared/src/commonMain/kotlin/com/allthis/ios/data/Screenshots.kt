package com.allthis.ios.data

import kotlinx.datetime.LocalDateTime

/**
 * Capturas inteligentes (nodo mind.screenshots de Android, NODE-CAP): se lee el texto de una captura con el OCR del iPhone (Vision)
 * y se propone, con reglas locales, a qué convertirla. Nada se guarda sin que la persona lo confirme; la imagen solo se copia a
 * Documentos si ella lo elige (o si la convierte en documento).
 *
 * iOS no deja a las apps vigilar el carrete en segundo plano: las capturas se eligen a mano en Fotos.
 */
enum class ShotTarget(val label: String, val done: String) {
    TASK("Tarea", "tarea"), NOTE("Nota", "nota"), LINK("Enlace", "enlace en Notas"), EXPENSE("Gasto", "gasto en Finanzas"), DOCUMENT("Documento", "documento"),
}

/** Propuesta editable para una captura. */
data class ShotDraft(
    val target: ShotTarget,
    val title: String,
    /** Texto leído con OCR (ya limpio). */
    val text: String,
    val url: String? = null,
    /** AAAA-MM-DD (tarea o fecha del gasto). */
    val date: String? = null,
    /** HH:MM (tarea). */
    val time: String? = null,
    /** Importe del gasto en céntimos. */
    val cents: Long? = null,
    val merchant: String = "",
    /** Categoría del gasto ([Categories.expense]). */
    val category: String = "Otros",
    /** Categoría del documento ([Docs.categories]). */
    val docCategory: String = "Otros",
    /** Por qué se propone (se enseña a la persona). */
    val reason: String = "",
    /** 9-dic: número y caducidad leídos en un DNI, pasaporte, carné o póliza (se rellenan en la ficha del documento). */
    val docReference: String = "",
    val docExpires: String? = null,
    val docRemindDays: Int? = null,
)

object Screenshots {
    /** Como mucho, capturas a la vez (cada una pasa por OCR en el iPhone). */
    const val MAX = 10

    private val months = mapOf("enero" to 1, "febrero" to 2, "marzo" to 3, "abril" to 4, "mayo" to 5, "junio" to 6, "julio" to 7, "agosto" to 8,
        "septiembre" to 9, "setiembre" to 9, "octubre" to 10, "noviembre" to 11, "diciembre" to 12)
    private val monthDate = Regex("\\b(\\d{1,2}) de (${months.keys.joinToString("|")})(?: de (\\d{4}))?\\b")
    private val dayWords = Regex("\\b(hoy|manana|pasado manana|lunes|martes|miercoles|jueves|viernes|sabado|domingo)\\b|\\b\\d{1,2}[/-]\\d{1,2}(?:[/-]\\d{2,4})?\\b")
    private val agendaWords = Regex("\\b(cita|reunion|recordatorio|recordar|vence|vencimiento|plazo|entrega|examen|consulta|quedamos|evento)\\b")
    private val url = Regex("(https?://\\S+|www\\.\\S+|\\b[a-z0-9][a-z0-9-]*(?:\\.[a-z0-9-]+)*\\.(?:com|es|org|net|io|dev|app|eu|info|me|tv|co|gob\\.es)(?:/\\S*)?)", RegexOption.IGNORE_CASE)
    private val emailLike = Regex("\\S+@\\S+")
    /** Importe con símbolo de euro («12,50 €», «€12.50», «12,50 EUR»). */
    private val euros = Regex("(?:€\\s*(\\d{1,3}(?:[.\\s]\\d{3})*[.,]\\d{2}|\\d+[.,]\\d{2}))|(?:(\\d{1,3}(?:[.\\s]\\d{3})*[.,]\\d{2}|\\d+[.,]\\d{2})\\s*(?:€|eur\\b))", RegexOption.IGNORE_CASE)
    private val payWords = Regex("\\b(pago|pagado|has pagado|compra|cargo|bizum|transferencia|importe|total|cobro|recibo|pedido|has enviado|enviado)\\b")
    /** Barra de estado y restos sueltos de la captura («9:41», «87 %», «5G»…). */
    private val statusLine = Regex("^(\\d{1,2}[:.]\\d{2}|\\d{1,3} ?%|[45]g|lte|wifi|wi-fi|\\W+)$", RegexOption.IGNORE_CASE)

    /** Palabras de documento → categoría de Documentos. */
    private val docRules: List<Pair<Regex, String>> = listOf(
        Regex("\\b(dni|documento nacional de identidad|pasaporte|permiso de conducir|carne de conducir|carnet de conducir|nie|tarjeta de residencia)\\b") to "Identidad",
        Regex("\\b(tarjeta sanitaria|informe medico|receta medica|cartilla de vacunacion)\\b") to "Salud",
        Regex("\\b(poliza|aseguradora|numero de poliza)\\b") to "Seguros",
        Regex("\\b(permiso de circulacion|ficha tecnica|itv)\\b") to "Coche",
        Regex("\\b(factura|n de factura|numero de factura)\\b") to "Facturas",
        Regex("\\b(nomina|contrato de trabajo|vida laboral)\\b") to "Trabajo",
        Regex("\\b(iban|extracto|certificado bancario)\\b") to "Banco",
        Regex("\\b(titulo universitario|expediente academico|matricula)\\b") to "Estudios",
        Regex("\\b(contrato de alquiler|escritura|catastro|ibi)\\b") to "Casa",
        Regex("\\b(tarjeta de embarque|localizador|billete|certificado|justificante)\\b") to "Otros",
    )

    /** Líneas útiles: sin la barra de estado ni restos de una o dos letras. */
    fun usefulLines(text: String): List<String> = Docs.cleanOcr(text).lines().map { it.trim() }
        .filter { l -> l.isNotEmpty() && !statusLine.matches(l) && l.count { it.isLetterOrDigit() } >= 3 }

    /** Primera línea con letras, para el título. */
    private fun titleOf(lines: List<String>): String = lines.firstOrNull { l -> l.count { it.isLetter() } >= 3 && !url.matches(l.trim()) }?.take(60)?.trim().orEmpty()

    /** «15 de diciembre» → «15/12» (o «15/12/2027»), para que las reglas de fechas lo entiendan. */
    internal fun monthNamesToNumbers(norm: String): String = norm.replace(monthDate) { m ->
        "${m.groupValues[1]}/${months.getValue(m.groupValues[2])}" + m.groupValues[3].takeIf { it.isNotEmpty() }?.let { "/$it" }.orEmpty()
    }

    /** Importe en euros más probable: el que va junto a una palabra de pago o, si no, el mayor. */
    internal fun amount(lines: List<String>): Long? {
        val found = lines.flatMapIndexed { i, l ->
            euros.findAll(l).mapNotNull { m -> (m.groups[1] ?: m.groups[2])?.value?.replace(" ", "")?.let(BankCsv::amount)?.takeIf { it > 0 } }
                .map { c -> c to (payWords.containsMatchIn(TextNorm.normalize(l)) || payWords.containsMatchIn(TextNorm.normalize(lines.getOrNull(i - 1).orEmpty()))) }.toList()
        }
        return (found.filter { it.second }.ifEmpty { found }).maxOfOrNull { it.first }
    }

    /** Propone qué hacer con el texto de una captura. No inventa: lo que no se lee queda vacío para que la persona lo escriba. */
    fun propose(text: String, now: LocalDateTime, rules: List<MerchantRule> = emptyList()): ShotDraft {
        val clean = Docs.cleanOcr(text)
        val lines = usefulLines(clean)
        val today = now.date.toString()
        if (lines.isEmpty()) return ShotDraft(ShotTarget.DOCUMENT, "Captura ${Format.date(today)}", clean, reason = "No se ha leído texto: puedes guardar la imagen en Documentos.")
        val norm = TextNorm.normalize(lines.joinToString("\n"))
        val title = titleOf(lines).ifBlank { "Captura ${Format.date(today)}" }

        // 1. Documentos (DNI, póliza, factura…): se guarda la imagen con su texto para buscarla.
        docRules.firstOrNull { it.first.containsMatchIn(norm) }?.let { (re, cat) ->
            val word = re.find(norm)?.value.orEmpty()
            // 9-dic: número y caducidad (zona MRZ con sus dígitos de control, o «Válido hasta», «Fecha de caducidad», «4b.»…).
            val f = DocFields.extract(clean, now.date)
            val found = listOfNotNull(f.number?.let { "nº $it" }, f.expires?.let { "caduca el ${Format.date(it)}" })
            return ShotDraft(ShotTarget.DOCUMENT, f.kind ?: title, clean, docCategory = f.category ?: cat,
                reason = "Parece un documento («$word»)." + if (found.isEmpty()) "" else " Leído: ${found.joinToString(", ")}.",
                docReference = f.number.orEmpty(), docExpires = f.expires, docRemindDays = f.remindDays)
        }
        // 2. Gasto: un importe en euros con palabras de pago, o un tique con total.
        val receipt = ReceiptParser.parse(clean)
        val cents = amount(lines)?.takeIf { payWords.containsMatchIn(norm) } ?: receipt.totalCents
        if (cents != null) {
            val merchant = receipt.merchant ?: lines.firstOrNull { l -> l.count { it.isLetter() } >= 3 && !payWords.containsMatchIn(TextNorm.normalize(l)) }?.take(60).orEmpty()
            val cat = if (merchant.isNotBlank()) Classify.category(merchant, false, rules).takeIf { it in Categories.expense } ?: "Otros" else "Otros"
            return ShotDraft(ShotTarget.EXPENSE, merchant.ifBlank { title }, clean, cents = cents, merchant = merchant, date = receipt.date ?: today, category = cat,
                reason = "Hay un importe de ${Format.money(cents)} y palabras de pago.")
        }
        // 3. Enlace: una dirección web (no un correo).
        lines.asSequence().filterNot { emailLike.containsMatchIn(it) }.firstNotNullOfOrNull { url.find(it)?.value }?.let { raw ->
            val u = raw.trimEnd('.', ',', ')', ';').let { if (it.startsWith("http", true)) it else "https://$it" }
            val t = lines.firstOrNull { l -> !l.contains(raw) && l.count { it.isLetter() } >= 3 }?.take(60) ?: u.removePrefix("https://").removePrefix("http://").take(60)
            return ShotDraft(ShotTarget.LINK, t, clean, url = u, reason = "Hay una dirección web.")
        }
        // 4. Tarea: una línea con fecha («15 de diciembre», «el martes», «20/12») o con algo que hacer.
        for (l in lines.take(15)) {
            val n = monthNamesToNumbers(TextNorm.normalize(l))
            if (!dayWords.containsMatchIn(n) && !(agendaWords.containsMatchIn(n) && Regex("\\d").containsMatchIn(n))) continue
            val o = Capture.classify(n, now)
            if (o.type == CaptureType.TASK && o.due != null) {
                return ShotDraft(ShotTarget.TASK, l.take(80), clean, date = o.due.toString(), time = o.time?.let(HourMin::text),
                    reason = "Hay una fecha: ${Format.date(o.due.toString())}.")
            }
        }
        val first = Capture.classify(lines.first(), now)
        if (first.type == CaptureType.TASK) return ShotDraft(ShotTarget.TASK, lines.first().take(80), clean, reason = "Empieza por algo que hacer.")
        // 5. Nota con todo el texto.
        return ShotDraft(ShotTarget.NOTE, title, clean, reason = "Texto sin fecha, importe ni enlace.")
    }
}

/**
 * Guarda una captura ya revisada. [docId]: la imagen guardada en Documentos (obligatoria para [ShotTarget.DOCUMENT]).
 * Devuelve el texto para la persona o lanza si falta algo (se comprueba antes en la pantalla con [shotProblem]).
 */
fun Store.saveShot(d: ShotDraft, docId: String?): String {
    shotProblem(d, docId != null)?.let { throw IllegalArgumentException(it) }
    val title = d.title.trim()
    val body = d.text.trim()
    val docNote = docId?.let { id -> data.value.docs.firstOrNull { it.id == id }?.let { "Imagen en Documentos: «${it.title}»" } }
    when (d.target) {
        ShotTarget.TASK -> saveTask(TaskItem("", title, Format.parseDate(d.date.orEmpty()), createdAt = Store.now(), time = HourMin.parse(d.time)?.let(HourMin::text),
            notes = listOfNotNull(body.takeIf { it != title }, docNote).joinToString("\n\n")))
        ShotTarget.NOTE -> saveNote(null, title.take(60), listOfNotNull(body, docNote).joinToString("\n\n"))
        ShotTarget.LINK -> saveNote(null, "Enlace: " + title.take(50), listOfNotNull(d.url, body, docNote).joinToString("\n\n"))
        ShotTarget.EXPENSE -> {
            val id = newKey()
            val m = d.merchant.trim().take(IncomingLinks.MAX_MERCHANT)
            update { a ->
                a.copy(movements = a.movements + Movement(id, d.cents!!, false, d.category, title.ifBlank { Merchant.display(m) }.take(IncomingLinks.MAX_NOTE),
                    Format.parseDate(d.date.orEmpty())!!, Store.now(), source = "captura:" + (docId ?: id), merchant = m))
            }
        }
        ShotTarget.DOCUMENT -> update { a ->
            a.copy(docs = a.docs.map { if (it.id == docId) it.copy(title = title.ifBlank { it.title }, category = d.docCategory, tags = (it.tags + "captura").distinct(), updatedAt = Store.now(),
                reference = d.docReference.trim().ifBlank { it.reference }, expires = d.docExpires ?: it.expires,
                remindDays = if (d.docExpires != null) d.docRemindDays ?: it.remindDays else it.remindDays) else it })
        }
    }
    return "Guardada como ${d.target.done}."
}

/** Qué falta para poder guardar (null = se puede). */
fun shotProblem(d: ShotDraft, withImage: Boolean): String? = when {
    d.title.isBlank() && d.target != ShotTarget.EXPENSE -> "Escribe un título."
    d.target == ShotTarget.EXPENSE && (d.cents == null || d.cents <= 0) -> "Escribe el importe del gasto."
    d.target == ShotTarget.EXPENSE && Format.parseDate(d.date.orEmpty()) == null -> "Elige la fecha del gasto."
    d.target == ShotTarget.LINK && d.url.isNullOrBlank() -> "No hay ninguna dirección web en esta captura."
    d.target == ShotTarget.DOCUMENT && !withImage -> "Para guardarla como documento hay que guardar la imagen."
    else -> null
}
