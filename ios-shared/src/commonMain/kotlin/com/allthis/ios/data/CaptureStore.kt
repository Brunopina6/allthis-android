package com.allthis.ios.data

/** Tique revisado por la persona, listo para guardar. [docId]: foto o PDF guardado en Documentos (null = apuntado a mano). */
data class ReceiptDraft(
    val merchant: String,
    val date: String,
    val totalCents: Long,
    val category: String,
    val lines: List<ReceiptLine> = emptyList(),
    val docId: String? = null,
    val nif: String? = null,
    /** Guardar los precios de cada producto en el historial. */
    val keepPrices: Boolean = true,
)

/**
 * Guarda el tique: un gasto en Finanzas (origen «tique:<documento>», así el mismo tique no crea dos gastos), el documento enlazado
 * (título «Tique · comercio · fecha», categoría Facturas) y, si se quiere, los precios por producto. Devuelve el id del movimiento.
 */
fun Store.saveReceipt(r: ReceiptDraft): String {
    require(r.totalCents > 0 && Format.parseDate(r.date) != null)
    val merchant = r.merchant.trim().take(80)
    val source = "tique:" + (r.docId ?: newKey())
    val note = merchant.ifBlank { "Tique" } + if (r.lines.isNotEmpty()) " · ${r.lines.size} producto${if (r.lines.size == 1) "" else "s"}" else ""
    val id = linkMovement(source, r.totalCents, false, r.category, note, r.date)
    update { d ->
        val ms = d.movements.map { if (it.id == id) it.copy(category = r.category, merchant = merchant) else it }
        val docs = if (r.docId == null) d.docs else d.docs.map { doc ->
            if (doc.id != r.docId) doc else doc.copy(
                title = "Tique · ${merchant.ifBlank { "comercio" }} · ${Format.date(r.date)}", category = "Facturas",
                tags = (doc.tags + "tique").distinct(), reference = r.nif ?: doc.reference,
                note = listOf(doc.note, "Gasto de ${Format.money(r.totalCents)} en Finanzas (${r.category}).").filter { it.isNotBlank() }.distinct().joinToString("\n"),
                updatedAt = Store.now(),
            )
        }
        val prices = if (!r.keepPrices || r.lines.isEmpty()) d.prices
        else d.prices.filterNot { it.movementId == id } + PriceHistory.points(r.lines, merchant.ifBlank { "Sin comercio" }, r.date, id)
        d.copy(movements = ms, docs = docs, prices = prices.takeLast(5_000))
    }
    return id
}

/** El movimiento que ya se creó con este tique (para no guardarlo dos veces). */
fun AppData.receiptMovement(docId: String): Movement? = movements.firstOrNull { it.source == "tique:$docId" }

/** Gasto rápido (enlace `allthis://gasto` de Atajos o a mano). Devuelve el id del movimiento. */
fun Store.addQuickExpense(cents: Long, merchant: String, note: String, category: String, date: String): String {
    require(cents > 0 && Format.parseDate(date) != null)
    val id = newKey()
    val m = merchant.trim().take(IncomingLinks.MAX_MERCHANT)
    update { d ->
        d.copy(movements = d.movements + Movement(id, cents, false, category, note.trim().ifBlank { Merchant.display(m) }.take(IncomingLinks.MAX_NOTE), date, Store.now(),
            source = "atajo:$id", merchant = m))
    }
    return id
}

/** Nómina revisada por la persona. Los importes que no se leyeron quedan en null (no se inventan). */
data class PayslipDraft(
    val title: String,
    /** AAAA-MM-DD (día 1 del mes de la nómina) o null. */
    val date: String?,
    val company: String,
    val companyNif: String = "",
    val grossCents: Long?,
    val netCents: Long?,
    val irpfCents: Long?,
    val socialSecurityCents: Long?,
    val deductionsCents: Long?,
    val isExtra: Boolean = false,
    val docId: String? = null,
    /** Desglose leído de la nómina (salario base y horas extra), como Android. */
    val baseCents: Long? = null,
    val overtimeCents: Long? = null,
    /** Complementos (pluses) de la nómina, como `complementsCents` de Android. */
    val complementsCents: Long? = null,
)

/** Guarda la nómina como registro «payslip» (neto en el importe y bruto en euros, como las de Android) con el archivo enlazado. */
fun Store.savePayslip(p: PayslipDraft): String {
    require(p.title.isNotBlank())
    val noteLines = listOfNotNull(
        p.company.takeIf { it.isNotBlank() },
        p.irpfCents?.let { "IRPF ${Format.money(it)}" },
        p.socialSecurityCents?.let { "Seguridad Social ${Format.money(it)}" },
        p.deductionsCents?.let { "Total deducciones ${Format.money(it)}" },
        if (p.isExtra) "Paga extra" else null,
    )
    val extra = buildMap {
        if (p.company.isNotBlank()) put("company", p.company.trim())
        if (p.companyNif.isNotBlank()) put("nif", p.companyNif.trim())
        p.irpfCents?.let { put("irpf", it.toString()) }
        p.socialSecurityCents?.let { put("ss", it.toString()) }
        p.deductionsCents?.let { put("deductions", it.toString()) }
        p.grossCents?.let { put("gross", it.toString()) }
        p.baseCents?.let { put("base", it.toString()) }
        p.overtimeCents?.let { put("overtime", it.toString()) }
        p.complementsCents?.let { put("complements", it.toString()) }
        if (p.isExtra) put("extraPay", "1")
        p.docId?.let { put("doc", it) }
    }
    val id = saveRec(Rec(id = "", kind = "payslip", title = p.title.trim().take(80), amountCents = p.netCents, target = p.grossCents?.let { it / 100.0 },
        date = p.date?.let { Format.parseDate(it) }, note = noteLines.joinToString("\n"), extra = extra))
    if (p.docId != null) update { d ->
        d.copy(docs = d.docs.map { doc ->
            if (doc.id != p.docId) doc else doc.copy(title = "Nómina ${p.title.trim().lowercase()}" + (p.company.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                category = "Trabajo", tags = (doc.tags + "nómina").distinct(), updatedAt = Store.now())
        })
    }
    return id
}

// ── Bandeja «Vaciar mi mente» ──

/** Apunta en la bandeja (la primera línea es el título; el resto, los detalles). */
fun Store.captureInbox(text: String, note: String = ""): String {
    val t = text.trim()
    require(t.isNotBlank())
    val first = t.lineSequence().first().take(120)
    val rest = (t.substring(t.indexOf(first) + first.length).trim() + "\n" + note.trim()).trim()
    return saveRec(Rec(id = "", kind = "inbox", title = first, note = rest))
}

enum class InboxTarget(val label: String) { TASK("Tarea"), NOTE("Nota"), EVENT("Cita"), LINK("Enlace") }

/** Lo que se propone al convertir un apunte de la bandeja (con las mismas reglas que el asistente). */
fun inboxSuggestion(r: Rec, now: kotlinx.datetime.LocalDateTime): Organized = Capture.classify(r.title + if (r.note.isNotBlank()) "\n" + r.note else "", now)

/**
 * Convierte un apunte de la bandeja y lo marca como procesado (no se borra: sigue en la bandeja como «Procesado»).
 * [date] y [time] para tarea o cita. Devuelve un texto para la persona.
 */
fun Store.inboxTo(recId: String, target: InboxTarget, title: String, date: String?, time: String?): String {
    val r = data.value.records.firstOrNull { it.id == recId } ?: return "Ese apunte ya no está."
    val t = title.trim().ifBlank { r.title }
    val body = listOf(r.title.takeIf { it != t }.orEmpty(), r.note).filter { it.isNotBlank() }.joinToString("\n")
    val msg = when (target) {
        InboxTarget.TASK -> { saveTask(TaskItem("", t, Format.parseDate(date.orEmpty()), createdAt = Store.now(), time = HourMin.parse(time)?.let(HourMin::text), notes = body)); "Convertido en tarea." }
        InboxTarget.NOTE -> { saveNote(null, t.take(60), listOf(t, body).filter { it.isNotBlank() }.distinct().joinToString("\n")); "Convertido en nota." }
        InboxTarget.EVENT -> {
            val day = Format.parseDate(date.orEmpty()) ?: return "Elige el día de la cita."
            saveEntry(CalendarEntry("", "", t, day, time = HourMin.parse(time)?.let(HourMin::text), note = body)); "Convertido en cita del calendario."
        }
        InboxTarget.LINK -> {
            val url = Regex("(https?://\\S+|www\\.\\S+)", RegexOption.IGNORE_CASE).find(r.title + " " + r.note)?.value?.let { if (it.startsWith("www.", true)) "https://$it" else it }
                ?: return "No hay ningún enlace (http:// o www.) en este apunte."
            saveNote(null, "Enlace: " + t.replace(url, "").trim().ifBlank { url.removePrefix("https://").removePrefix("http://") }.take(50), listOf(url, body).filter { it.isNotBlank() }.distinct().joinToString("\n"))
            "Guardado como enlace en Notas."
        }
    }
    update { d -> d.copy(records = d.records.map { if (it.id == recId) it.copy(done = true, doneAt = Format.today().toString(), note = (it.note + "\n→ ${target.label}: $t").trim()) else it }) }
    return msg
}
