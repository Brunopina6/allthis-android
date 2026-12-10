package com.allthis.ios.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlin.math.abs

// Captura automática de gastos con Apple Pay (10-dic; plan 3.1 y docs/IOS_CAPTURA_GASTOS_ENCARGO.md). Todo se calcula en el
// iPhone: nada sale de él. Lo que llega (de un atajo de Apple por el buzón de Recordatorios «AllThis · Gastos», de la acción
// «Registrar gasto en AllThis» o de un enlace) pasa por:
//   1. el lector de avisos por plantillas ([CaptureTemplates]: Wallet, Transacción, Kutxabank y genérico), que entiende importes
//      europeos en céntimos y descarta códigos, OTP y avisos que no son pagos;
//   2. la conciliación entre fuentes ([CaptureMatch]): el mismo pago avisado por dos vías se junta; si hay duda, «posible
//      duplicado» para revisar; dos compras reales iguales nunca se borran;
//   3. la clasificación local que aprende de las correcciones ([Classify] con las reglas por comercio de la persona).
// Portado de Android: `core-finance/.../BankNotifications.kt` (lector y deduplicación conservadora).

/** Fuentes de un gasto capturado (en el JSON del buzón, «fuente»). */
object CaptureSource {
    /** Aviso de Wallet tras pagar con Apple Pay (automatización «Notificación» con la app Cartera). */
    internal const val WALLET = "wallet-aviso"
    /** Automatización «Transacción» de Atajos (al acercar el iPhone). Solo «detectado» hasta que lo confirma un aviso. */
    internal const val TRANSACTION = "transaccion"
    /** Aviso «Cargos en tarjeta» de la app de Kutxabank (automatización «Notificación»). */
    internal const val KUTXABANK = "kutxabank"
    /** Aviso de otra app de banco (lectura genérica). */
    internal const val BANK = "banco"
    /** Apuntado a mano o con el gasto rápido. */
    internal const val MANUAL = "manual"
    /** Extracto del banco importado en CSV. */
    internal const val CSV = "csv"
    /** El botón «Probar». */
    internal const val TEST = "prueba"

    /** Las que se pueden apagar en la pantalla, con su nombre. */
    val switchable = listOf(WALLET, TRANSACTION, KUTXABANK, BANK)

    fun label(s: String): String = when (s) {
        WALLET -> "Aviso de Wallet (Apple Pay)"
        TRANSACTION -> "Automatización «Transacción»"
        KUTXABANK -> "Aviso de Kutxabank «Cargos en tarjeta»"
        BANK -> "Aviso de otro banco"
        MANUAL -> "Apuntado a mano"
        CSV -> "Extracto del banco (CSV)"
        TEST -> "Prueba"
        else -> "Otra"
    }

    /**
     * La fuente que dice el atajo («wallet», «Transacción», «Kutxa»…) o, si no dice nada, la que se deduce: con cuerpo de aviso,
     * un aviso de Wallet; con importe suelto, la automatización «Transacción».
     */
    fun normalize(raw: String, hasNotice: Boolean, hasAmount: Boolean): String {
        val n = Norm.text(raw)
        return when {
            n.isEmpty() -> if (hasNotice) WALLET else if (hasAmount) TRANSACTION else BANK
            n.contains("kutxa") -> KUTXABANK
            n.contains("transac") || n == "tap" || n.contains("wallet transaccion") -> TRANSACTION
            n.contains("wallet") || n.contains("cartera") || n.contains("apple pay") -> WALLET
            n == "manual" || n == "atajo" || n == "a mano" -> MANUAL
            n == "prueba" || n == "test" -> TEST
            else -> BANK
        }
    }
}

/** Cómo llegó a AllThis. */
object CaptureVia {
    internal const val REMINDER = "recordatorio"
    internal const val ACTION = "accion"
    internal const val LINK = "enlace"
    internal const val TEST = "prueba"

    fun label(v: String): String = when (v) {
        REMINDER -> "buzón de Recordatorios"
        ACTION -> "acción «Registrar gasto en AllThis»"
        LINK -> "enlace allthis://gasto"
        TEST -> "botón «Probar»"
        else -> v
    }
}

/** Ajustes de la captura (en [AppData.capture]). */
@Serializable
data class CaptureSettings(
    /** Pausada: lo que llega se descarta (queda completado en Recordatorios, sin borrar) hasta que se vuelve a activar. */
    val paused: Boolean = false,
    /** Fuentes apagadas ([CaptureSource.switchable]). */
    val offSources: List<String> = emptyList(),
    /** Aviso local «Gasto anotado» al guardar uno (enseña importe y comercio en la pantalla bloqueada: apagado por defecto). */
    val notify: Boolean = false,
    /** Enlace de iCloud del atajo «Registrar gasto en AllThis» que comparte el propietario (vacío = ninguno). */
    val shortcutLink: String = "",
)

/**
 * Una línea del historial de importaciones (sin importe ni comercio: esos están en el movimiento enlazado). [fields]: qué campos
 * traía el mensaje («titulo,cuerpo»), para el diagnóstico.
 */
@Serializable
data class CaptureEntry(
    val id: String,
    val at: Long,
    val source: String,
    val via: String,
    val outcome: String,
    val movementId: String = "",
    val fields: String = "",
    val isDemo: Boolean = false,
)

/** Lo que llega de un atajo, ya limpio. Solo en memoria. */
data class CaptureInput(
    val source: String,
    val via: String,
    val title: String = "",
    val subtitle: String = "",
    val body: String = "",
    val amount: String = "",
    val merchant: String = "",
    val card: String = "",
    val date: String? = null,
    /** Cuándo pasó (la fecha de creación del recordatorio o del archivo), en ms. */
    val at: Long,
    /** Identificador estable del mensaje (huella del recordatorio o nombre del archivo). */
    val msgId: String = "",
    val isDemo: Boolean = false,
) {
    /** Los campos que traía, sin su contenido. */
    fun fieldNames(): String = listOf("titulo" to title, "subtitulo" to subtitle, "cuerpo" to body, "importe" to amount, "comercio" to merchant,
        "tarjeta" to card, "fecha" to (date ?: "")).filter { it.second.isNotBlank() }.joinToString(",") { it.first }
}

/** Resultado del lector de avisos. */
sealed interface CaptureParse {
    /**
     * Un pago (o una devolución si [refund]). [status]: vacío = confirmado; [MoveKind.PENDING] = «detectado» (Transacción) o
     * pendiente según el banco; [MoveKind.REVIEW] = por revisar (falta el comercio o el lector duda). [declined]: el banco dice que
     * se rechazó.
     */
    data class Payment(
        val cents: Long,
        val currency: String,
        val merchant: String,
        val card: String,
        val refund: Boolean,
        val status: String,
        val declined: Boolean = false,
    ) : CaptureParse
    /** No se guarda: [code] para el historial; [sensitive] = traía códigos o claves (se vacían las notas del recordatorio). */
    data class Skip(val code: String, val sensitive: Boolean = false) : CaptureParse
}

/** Importes europeos («12,50 €», «1.234,56 EUR», «12.50 EUR», «€4.80», «+12,34 €») en céntimos. */
object CaptureAmount {
    data class Found(val cents: Long, val currency: String, val plus: Boolean, val minus: Boolean)

    private const val NUM = "\\d{1,3}(?:[. ]\\d{3})+(?:[.,]\\d{1,2})?|\\d+(?:[.,]\\d{1,2})?"
    private val after = Regex("([+\\-−]?) ?($NUM) ?(€|eur(?:os)?\\b|usd\\b|\\$|gbp\\b|£)", RegexOption.IGNORE_CASE)
    private val before = Regex("([+\\-−]?) ?(€|eur\\b|usd\\b|\\$|gbp\\b|£) ?([+\\-−]?) ?($NUM)", RegexOption.IGNORE_CASE)

    private fun spaces(s: String) = s.replace(' ', ' ').replace(' ', ' ').replace('\t', ' ')

    private fun cur(s: String) = when (s.lowercase().trim()) { "$", "usd" -> "USD"; "£", "gbp" -> "GBP"; else -> "EUR" }

    private fun cents(num: String): Long? {
        val c = BankCsv.amount(num.replace(" ", "")) ?: return null
        return abs(c).takeIf { it in 1..IncomingLinks.MAX_CENTS }
    }

    /** El primer importe con moneda de un texto (aviso del banco o de Wallet). */
    fun find(text: String): Found? {
        val t = spaces(text)
        val a = after.find(t)
        val b = before.find(t)
        val first = listOfNotNull(a, b).minByOrNull { it.range.first } ?: return null
        return if (first === a) {
            val c = cents(a.groupValues[2]) ?: return null
            Found(c, cur(a.groupValues[3]), a.groupValues[1] == "+", a.groupValues[1].let { it == "-" || it == "−" })
        } else {
            val m = b!!
            val c = cents(m.groupValues[4]) ?: return null
            val sign = m.groupValues[1].ifEmpty { m.groupValues[3] }
            Found(c, cur(m.groupValues[2]), sign == "+", sign == "-" || sign == "−")
        }
    }

    /** El campo «Importe» de Atajos: con símbolo («12,34 €») o sin él («12.50»). */
    fun field(raw: String): Found? {
        val t = spaces(raw).trim().take(40)
        if (t.isEmpty()) return null
        find(t)?.let { return it }
        var s = t.replace(" ", "")
        var plus = false; var minus = false
        if (s.startsWith("+")) { plus = true; s = s.drop(1) } else if (s.startsWith("-") || s.startsWith("−")) { minus = true; s = s.drop(1) }
        if (!Regex("^(\\d{1,3}(\\.\\d{3})+(,\\d{1,2})?|\\d{1,3}(,\\d{3})+(\\.\\d{1,2})?|\\d+([.,]\\d{1,2})?)$").matches(s)) return null
        val c = cents(s) ?: return null
        return Found(c, "EUR", plus, minus)
    }
}

/** Lector de avisos por plantillas. Si duda, deja el gasto «Por revisar»; nunca inventa importes ni comercios. */
object CaptureTemplates {
    /** Códigos, claves y OTP: se descartan sin guardar nada (como Android). */
    private val sensitive = Regex(
        "\\b(otp|c[oó]digo|codigo|clave|contrase[nñ]a|pin|cvv|cvc|verificaci[oó]n|firma|token|password|passcode|n[uú]mero secreto)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val info = Regex("\\b(saldo disponible|tu saldo|saldo actual|limite|promocion|oferta|gana|sorteo|financia)\\b")
    private val payWords = Regex("\\b(compra|pago|cargo|has pagado|has gastado|gastado|devolucion|abono|paid|payment|spent|tarjeta|operacion|apple pay)\\b")
    private val incomeWords = Regex("\\b(has recibido|te han enviado|transferencia recibida|abono de nomina|nomina|bizum recibido|ingreso recibido)\\b")
    private val refundWords = Regex("\\b(devolucion|reembolso|abono de (?:la )?compra|te han devuelto|reintegro de compra|refund|refunded)\\b")
    private val declinedWords = Regex("\\b(anulad[ao]|anulacion|cancelad[ao]|denegad[ao]|rechazad[ao]|no autorizad[ao]|fallid[ao]|declined)\\b")
    private val pendingWords = Regex("\\b(pendiente|retenid[ao]|retencion|preautorizacion|en proceso)\\b")
    private val card = Regex("(?:tarjeta|card|visa|mastercard|maestro|amex|d[eé]bito|cr[eé]dito)[^\\d\\n]{0,20}?(?:[*•·x.]{2,}|termina(?:da)? en|acabada en|final)\\s?(\\d{4})", RegexOption.IGNORE_CASE)
    private val maskedCard = Regex("(?:[*•·]{1,}|x{2,})\\s?(\\d{4})\\b", RegexOption.IGNORE_CASE)
    private val longDigits = Regex("\\d{9,}")
    private val merchantPatterns = listOf(
        Regex("\\b(?:compra|pago|cargo|operaci[oó]n|has pagado|pagado|pagaste|gasto)\\b[^\\n]{0,40}?\\ben\\s+(.+?)(?=\\s+(?:por|con|el|de|a las|por importe|importe|fecha|\\d{1,2}[/:-])\\b|[.,;\\n(]|$)", RegexOption.IGNORE_CASE),
        Regex("\\ben\\s+([A-ZÁÉÍÓÚÑ0-9][A-ZÁÉÍÓÚÑ0-9 &'._*-]{2,40})(?=\\s+(?:por|con|el)\\b|[.,;\\n]|$)"),
        Regex("\\b(?:comercio|establecimiento|merchant)\\s*:?\\s+(.+?)(?=[.,;\\n]|$)", RegexOption.IGNORE_CASE),
        Regex("\\bat\\s+([A-ZÁÉÍÓÚÑ0-9][A-Za-zÁÉÍÓÚÑáéíóúñ0-9 &'._*-]{1,40}?)(?=\\s+(?:with|for|on|using)\\b|[.,;\\n(]|$)"),
    )

    private fun all(i: CaptureInput) = listOf(i.title, i.subtitle, i.body).filter { it.isNotBlank() }.distinct().joinToString("\n")

    fun parse(i: CaptureInput): CaptureParse {
        val full = all(i)
        val joined = listOf(full, i.amount, i.merchant).filter { it.isNotBlank() }.joinToString("\n")
        if (joined.isBlank()) return CaptureParse.Skip("vacio")
        if (sensitive.containsMatchIn(joined)) return CaptureParse.Skip("sensible", sensitive = true)
        return when (i.source) {
            CaptureSource.WALLET -> wallet(i, full)
            CaptureSource.TRANSACTION -> transaction(i, full)
            CaptureSource.MANUAL, CaptureSource.TEST -> direct(i, full)
            else -> bank(i, full)
        }
    }

    /** Comercio del subtítulo de Wallet: lo de antes de «,», «·» o «–» (lo de después suele ser la ciudad o el tipo). */
    fun walletMerchant(subtitle: String): String {
        val cut = subtitle.split(',', '·', '–', '—', '|').first().substringBefore(" - ")
        return cleanMerchant(cut) ?: ""
    }

    private fun cleanMerchant(raw: String): String? {
        val v = IncomingLinks.clean(raw, 120, multiline = false).trim().trim('.', ',', ';', ':', '-', '*').replace(Regex("\\s+"), " ")
            .replace(Regex("(?i)\\s+(por|con)\\s*$"), "")
        if (v.length < 2 || v.length > 60) return null
        if (CaptureAmount.find(v) != null || longDigits.containsMatchIn(v)) return null
        if (Regex("(?i)^(tu|su|la|el) (tarjeta|cuenta)").containsMatchIn(v)) return null
        return v.take(IncomingLinks.MAX_MERCHANT)
    }

    private fun cardOf(vararg texts: String): String {
        for (t in texts) {
            card.find(t)?.let { return it.groupValues[1] }
            maskedCard.find(t)?.let { return it.groupValues[1] }
        }
        return ""
    }

    private fun flags(norm: String) = Triple(refundWords.containsMatchIn(norm), declinedWords.containsMatchIn(norm), pendingWords.containsMatchIn(norm))

    /** Título = tarjeta o banco; subtítulo = comercio; cuerpo = importe («+» delante = devolución). */
    private fun wallet(i: CaptureInput, full: String): CaptureParse {
        val norm = Norm.text(full)
        val amount = CaptureAmount.find(i.body) ?: CaptureAmount.find(i.subtitle) ?: CaptureAmount.find(i.title) ?: CaptureAmount.field(i.amount)
            ?: return CaptureParse.Skip("sin-importe")
        val (refundW, declined, pending) = flags(norm)
        var merchant = walletMerchant(i.subtitle).ifBlank { cleanMerchant(i.merchant) ?: "" }
        if (merchant.isBlank()) merchant = merchantFrom(full) ?: ""
        val refund = amount.plus || refundW
        val status = when { pending -> MoveKind.PENDING; merchant.isBlank() && !refund -> MoveKind.REVIEW; else -> "" }
        return CaptureParse.Payment(amount.cents, amount.currency, merchant, cardOf(i.title, i.body, i.card), refund, status, declined)
    }

    /** Importe (texto con símbolo), Comercio y Tarjeta: «detectado» hasta que lo confirme un aviso (puede ser un pago rechazado). */
    private fun transaction(i: CaptureInput, full: String): CaptureParse {
        val amount = CaptureAmount.field(i.amount) ?: CaptureAmount.find(full) ?: return CaptureParse.Skip("sin-importe")
        val merchant = cleanMerchant(i.merchant) ?: merchantFrom(full) ?: ""
        val (_, declined, _) = flags(Norm.text(full))
        // La automatización «Transacción» no avisa de devoluciones: un «+» aquí no se toma como devolución.
        return CaptureParse.Payment(amount.cents, amount.currency, merchant, cardOf(i.card, full), refund = false, status = MoveKind.PENDING, declined = declined)
    }

    /** A mano o la prueba: importe y comercio sueltos, confirmado. */
    private fun direct(i: CaptureInput, full: String): CaptureParse {
        val amount = CaptureAmount.field(i.amount) ?: CaptureAmount.find(full) ?: return CaptureParse.Skip("sin-importe")
        val merchant = cleanMerchant(i.merchant) ?: merchantFrom(full) ?: ""
        val refund = amount.plus || refundWords.containsMatchIn(Norm.text(full))
        return CaptureParse.Payment(amount.cents, amount.currency, merchant, cardOf(i.card, full), refund, if (merchant.isBlank() && !refund) MoveKind.REVIEW else "")
    }

    /**
     * Kutxabank y otros bancos: lectura genérica y tolerante (la de Android) hasta tener un aviso real de cada uno. Sin palabras
     * de pago, o sin comercio, queda «Por revisar».
     */
    private fun bank(i: CaptureInput, full: String): CaptureParse {
        val norm = Norm.text(full)
        val amount = CaptureAmount.find(full) ?: CaptureAmount.field(i.amount) ?: return CaptureParse.Skip("sin-importe")
        if (info.containsMatchIn(norm) && !payWords.containsMatchIn(norm)) return CaptureParse.Skip("no-es-un-pago")
        val (refundW, declined, pending) = flags(norm)
        if (incomeWords.containsMatchIn(norm) && !refundW) return CaptureParse.Skip("no-es-un-gasto")
        val merchant = cleanMerchant(i.merchant) ?: merchantFrom(full) ?: titleMerchant(i) ?: ""
        val refund = refundW || amount.plus
        val doubt = !payWords.containsMatchIn(norm) && !refund
        val status = when { pending -> MoveKind.PENDING; doubt || (merchant.isBlank() && !refund) -> MoveKind.REVIEW; else -> "" }
        return CaptureParse.Payment(amount.cents, amount.currency, merchant, cardOf(full, i.card), refund, status, declined)
    }

    private fun merchantFrom(full: String): String? {
        for (p in merchantPatterns) {
            val m = p.find(full) ?: continue
            cleanMerchant(m.groupValues[1])?.let { return it }
        }
        return null
    }

    /** Un subtítulo corto sin importe que no es el nombre del banco («Kutxabank», «Pago con tarjeta»). */
    private fun titleMerchant(i: CaptureInput): String? {
        val t = cleanMerchant(i.subtitle) ?: return null
        val n = Norm.text(t)
        if (Regex("\\b(kutxabank|kutxa|wallet|cartera|banco|bank|pago|compra|aviso|notificacion|movimiento|tarjeta|cargo|cargos|operacion|bizum)\\b").containsMatchIn(n)) return null
        return t
    }
}

/** Qué hacer con un pago nuevo frente a lo que ya hay. */
sealed interface MatchDecision {
    data object New : MatchDecision
    /** Es el mismo pago avisado por otra vía: se junta con [movementId]. */
    data class Merge(val movementId: String) : MatchDecision
    /** Mismo importe a la vez pero el comercio no cuadra: «posible duplicado» de [movementId], para revisar. */
    data class Doubt(val movementId: String) : MatchDecision
}

/** Conciliación entre fuentes (Wallet, Transacción, Kutxabank, a mano, CSV): conservadora, como la de Android. */
object CaptureMatch {
    /** Ventana entre fuentes distintas: 10 minutos. */
    internal const val WINDOW_MS = 10 * 60_000L
    internal const val PREFIX = "auto:"

    /** Fuente de un movimiento según su origen ([Movement.source]); null = no participa (repostajes, suscripciones…). */
    fun sourceOf(m: Movement): String? = when {
        m.source.startsWith(PREFIX) -> m.source.removePrefix(PREFIX).substringBefore(':')
        m.source.isEmpty() || m.source.startsWith("atajo:") -> CaptureSource.MANUAL
        m.source.startsWith("csv:") -> CaptureSource.CSV
        else -> null
    }

    /** Todas las fuentes que ya avisaron de [m] (la suya y las que se le juntaron). */
    fun sourcesOf(d: AppData, m: Movement): Set<String> =
        setOfNotNull(sourceOf(m)) + d.captureLog.filter { it.movementId == m.id && it.outcome == CaptureOutcome.MERGED }.map { it.source }

    /** Compatibles si falta uno de los dos o si comparten la primera palabra significativa (Android `merchantsCompatible`). */
    fun merchantsCompatible(a: String?, b: String?): Boolean {
        if (a.isNullOrBlank() || b.isNullOrBlank()) return true
        val ka = Merchant.key(a); val kb = Merchant.key(b)
        if (ka.isEmpty() || kb.isEmpty()) return true
        if (ka == kb) return true
        val ba = ka.substringBefore(' '); val bb = kb.substringBefore(' ')
        return ba == bb || ka.contains(bb) || kb.contains(ba)
    }

    private fun near(m: Movement, src: String, at: Long, date: String): Boolean = when (src) {
        // El extracto no trae la hora: vale el mismo día o el de al lado (el banco apunta a veces al día siguiente).
        CaptureSource.CSV -> {
            val a = Days.parse(m.date); val b = Days.parse(date)
            a != null && b != null && abs(daysBetween(a, b)) <= 1
        }
        else -> abs(m.createdAt - at) <= WINDOW_MS
    }

    fun decide(d: AppData, p: CaptureParse.Payment, source: String, at: Long, date: String, isDemo: Boolean): MatchDecision {
        val candidates = d.movements.filter { m ->
            val src = sourceOf(m) ?: return@filter false
            m.isDemo == isDemo && m.cents == p.cents && MoveKind.counts(m) &&
                (if (p.refund) m.kind == MoveKind.REFUND else !m.income && m.kind != MoveKind.REFUND) &&
                (m.currency.ifEmpty { "EUR" } == p.currency) &&
                source !in sourcesOf(d, m) && near(m, src, at, date) &&
                (m.card.isEmpty() || p.card.isEmpty() || m.card == p.card)
        }
        if (candidates.isEmpty()) return MatchDecision.New
        fun dist(m: Movement) = if (sourceOf(m) == CaptureSource.CSV) Long.MAX_VALUE / 2 else abs(m.createdAt - at)
        candidates.filter { merchantsCompatible(FinMath.merchantOf(it), p.merchant) }.minByOrNull(::dist)?.let { return MatchDecision.Merge(it.id) }
        // Duda solo con lo que pasó a la vez: un extracto del mismo día con otro comercio es otra compra.
        return candidates.filter { sourceOf(it) != CaptureSource.CSV }.minByOrNull(::dist)?.let { MatchDecision.Doubt(it.id) } ?: MatchDecision.New
    }

    /** Junta [p] (de [source]) en [m]: se queda con el dato más completo. Un aviso confirma lo «detectado» por Transacción. */
    fun merge(m: Movement, p: CaptureParse.Payment, source: String, rules: List<MerchantRule>): Movement {
        val merchant = when {
            m.merchant.isBlank() -> p.merchant
            p.merchant.isNotBlank() && Merchant.key(p.merchant).length > Merchant.key(m.merchant).length + 3 && source != CaptureSource.TRANSACTION -> p.merchant
            else -> m.merchant
        }
        val confirms = source != CaptureSource.TRANSACTION && p.status != MoveKind.PENDING
        val status = when {
            m.status == MoveKind.PENDING && confirms -> if (merchant.isBlank()) MoveKind.REVIEW else ""
            m.status == MoveKind.REVIEW && merchant.isNotBlank() && p.status != MoveKind.REVIEW -> ""
            else -> m.status
        }
        val category = if ((m.category == "Otros" || m.category.isBlank()) && merchant.isNotBlank()) Classify.category(merchant, false, rules) else m.category
        val placeholder = m.note.isBlank() || m.note == CaptureOutcome.NO_MERCHANT_NOTE
        return m.copy(merchant = merchant, note = if (placeholder && merchant.isNotBlank()) Merchant.display(merchant) else m.note,
            card = m.card.ifBlank { p.card }, status = status, category = category)
    }
}

/** Códigos del historial. */
object CaptureOutcome {
    internal const val SAVED = "guardado"
    internal const val DETECTED = "detectado"
    internal const val REVIEW = "por-revisar"
    internal const val REFUND = "devolucion"
    internal const val MERGED = "fusionado"
    internal const val DOUBT = "posible-duplicado"
    internal const val DECLINED = "rechazado"
    internal const val DECLINED_HELD = "rechazado-anulado"
    internal const val REPEATED = "repetido"
    internal const val PAUSED = "pausado"
    internal const val SOURCE_OFF = "fuente-apagada"
    internal const val BROKEN = "json-roto"
    internal const val NO_MERCHANT_NOTE = "Pago con tarjeta (sin comercio)"

    fun label(code: String): String = when (code) {
        SAVED -> "Guardado"
        DETECTED -> "Detectado (falta que lo confirme un aviso)"
        REVIEW -> "Guardado por revisar"
        REFUND -> "Devolución guardada"
        MERGED -> "Mismo pago por otra vía: juntado"
        DOUBT -> "Posible duplicado: en «No cuentan» para revisar"
        DECLINED -> "Pago rechazado: no se guarda"
        DECLINED_HELD -> "Pago rechazado: el detectado pasa a «No cuentan»"
        REPEATED -> "Repetido: ya estaba"
        PAUSED -> "Captura pausada: no se guarda"
        SOURCE_OFF -> "Fuente apagada: no se guarda"
        BROKEN -> "Mensaje ilegible (JSON roto)"
        "sensible" -> "Traía un código o clave: descartado sin guardar"
        "sin-importe" -> "Sin importe: no se guarda"
        "no-es-un-pago" -> "No es un pago (saldo, promoción…)"
        "no-es-un-gasto" -> "Es un ingreso, no un gasto"
        "vacio" -> "Vacío"
        "sin-buzon" -> "Falta preparar el buzón de gastos"
        else -> code
    }

    /** ¿Cuenta como guardado (para el estado «último gasto»)? */
    fun isSaved(code: String) = code in setOf(SAVED, DETECTED, REVIEW, REFUND, MERGED, DOUBT)
}

/** Resultado de una importación: [code] de [CaptureOutcome] y el movimiento tocado, si lo hay. */
data class CaptureResult(val code: String, val movementId: String? = null, val sensitive: Boolean = false)

/** La captura: de un [CaptureInput] a Finanzas. */
object ExpenseCapture {
    internal const val INBOX_KEY = "gastos"
    internal const val LIST_NAME = "AllThis · Gastos"
    internal const val MAX_LOG = 200

    /** Buzón de Recordatorios «AllThis · Gastos» (lo engancha [Inboxes]). */
    val inbox = InboxSpec(INBOX_KEY, LIST_NAME, "Gastos al pagar con Apple Pay (Wallet, Transacción, Kutxabank)", setOf("gasto", "aviso", InboxParser.TEXT)) { store, m ->
        handleInbox(store, m, CaptureVia.REMINDER)
    }

    /** Huella corta (SHA-256 recortado): nunca el contenido. */
    internal fun hash(s: String): String = Sha256.digest(s.encodeToByteArray()).take(6).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    /** Del mensaje del buzón (JSON, enlace, título `AT|gasto|importe|comercio` o texto suelto) a [CaptureInput]. */
    fun inputOf(m: InboxMessage, via: String): CaptureInput {
        val f = m.fields
        fun get(vararg k: String) = k.firstNotNullOfOrNull { f[it]?.takeIf { v -> v.isNotBlank() } }.orEmpty()
        val link = m.link as? Incoming.Expense
        val title = get("titulo", "title", "banco", "app")
        val subtitle = get("subtitulo", "subtitle")
        var body = get("cuerpo", "mensaje", "body", "texto", "text")
        var amount = get("importe", "amount", "cantidad").ifBlank { link?.rawAmount.orEmpty() }
        var merchant = get("comercio", "merchant", "tienda").ifBlank { link?.merchant.orEmpty() }
        if (m.format == InboxFormat.TITLE) { if (amount.isBlank()) amount = get("p1"); if (merchant.isBlank()) merchant = get("p2") }
        if (m.format == InboxFormat.TEXT && body.isBlank()) body = get("texto")
        val card = get("tarjeta", "card").ifBlank { if (m.format == InboxFormat.TITLE) get("p3") else "" }
        val rawSource = get("fuente", "origen", "source")
        val created = get("creado").toLongOrNull()?.takeIf { it > 0 }
        val at = created ?: m.createdAt.takeIf { it > 0 } ?: Store.now()
        val date = get("fecha", "date").takeIf { it.isNotBlank() }?.let { BankCsv.date(it.take(30)) }
        val src = CaptureSource.normalize(rawSource, hasNotice = body.isNotBlank() || subtitle.isNotBlank(), hasAmount = amount.isNotBlank())
        return CaptureInput(src, via, IncomingLinks.clean(title, 200, false), IncomingLinks.clean(subtitle, 200, false), IncomingLinks.clean(body, 1_000, true),
            IncomingLinks.clean(amount, 40, false), IncomingLinks.clean(merchant, IncomingLinks.MAX_MERCHANT, false), IncomingLinks.clean(card, 40, false),
            date, at, m.itemId, isDemo = get("demo") == "1")
    }

    /** Lo que hace el buzón con un mensaje de gasto. */
    internal fun handleInbox(store: Store, m: InboxMessage, via: String): InboxOutcome {
        // El buzón de gastos necesita su propio consentimiento: un gasto que llega a otra lista se queda pendiente hasta prepararlo.
        if (via == CaptureVia.REMINDER && INBOX_KEY !in store.data.value.reminderListIds) return InboxOutcome.Keep("sin-buzon")
        val r = ingest(store, inputOf(m, via))
        return when (r.code) {
            CaptureOutcome.REPEATED -> InboxOutcome.Repeated
            in setOf(CaptureOutcome.SAVED, CaptureOutcome.DETECTED, CaptureOutcome.REVIEW, CaptureOutcome.REFUND, CaptureOutcome.MERGED,
                CaptureOutcome.DOUBT, CaptureOutcome.DECLINED_HELD) -> InboxOutcome.Saved(r.code, clearNotes = false)
            else -> InboxOutcome.Discarded(r.code, clearNotes = r.sensitive)
        }
    }

    private fun log(store: Store, i: CaptureInput, code: String, movementId: String? = null) {
        val e = CaptureEntry(newKey(), i.at, i.source, i.via, code, movementId.orEmpty(), i.fieldNames(), i.isDemo)
        store.update { d -> d.copy(captureLog = (d.captureLog + e).takeLast(MAX_LOG)) }
        // Registro técnico: solo códigos (nunca importe, comercio ni tarjeta).
        TechLog.event("gastos", code, "${i.source} ${i.via}")
    }

    /**
     * Guarda un gasto que llega. No pide permisos ni enseña pantallas. Devuelve qué ha pasado. Dos compras iguales (misma fuente,
     * mismo importe) se guardan las dos: solo se juntan avisos de fuentes distintas.
     */
    fun ingest(store: Store, i: CaptureInput): CaptureResult {
        val d0 = store.data.value
        val s = d0.capture
        if (s.paused && i.source != CaptureSource.TEST) return CaptureResult(CaptureOutcome.PAUSED).also { log(store, i, it.code) }
        if (i.source in s.offSources) return CaptureResult(CaptureOutcome.SOURCE_OFF).also { log(store, i, it.code) }
        val p = when (val r = CaptureTemplates.parse(i)) {
            is CaptureParse.Skip -> return CaptureResult(r.code, sensitive = r.sensitive).also { log(store, i, r.code) }
            is CaptureParse.Payment -> r
        }
        val key = "${CaptureMatch.PREFIX}${i.source}:" + hash("${i.via}|${i.msgId}|${i.at / 1000}|${p.cents}")
        d0.movements.firstOrNull { it.source == key }?.let { return CaptureResult(CaptureOutcome.REPEATED, it.id).also { r -> log(store, i, r.code, it.id) } }
        if (d0.heldMovements.any { it.source == key }) return CaptureResult(CaptureOutcome.REPEATED).also { log(store, i, it.code) }
        val date = i.date ?: Format.dayOf(i.at)
        if (p.declined) {
            // Un pago rechazado: si Transacción ya lo había «detectado», ese pasa a «No cuentan» como anulado (no se borra).
            val det = d0.movements.filter { it.status == MoveKind.PENDING && it.cents == p.cents && it.isDemo == i.isDemo && !it.income &&
                CaptureMatch.sourceOf(it) == CaptureSource.TRANSACTION && abs(it.createdAt - i.at) <= CaptureMatch.WINDOW_MS }.minByOrNull { abs(it.createdAt - i.at) }
            if (det != null) {
                store.update { d -> d.copy(movements = d.movements.filterNot { it.id == det.id }, heldMovements = d.heldMovements + det.copy(status = MoveKind.CANCELLED)) }
                return CaptureResult(CaptureOutcome.DECLINED_HELD, det.id).also { log(store, i, it.code, det.id) }
            }
            return CaptureResult(CaptureOutcome.DECLINED).also { log(store, i, it.code) }
        }
        when (val dec = CaptureMatch.decide(d0, p, i.source, i.at, date, i.isDemo)) {
            is MatchDecision.Merge -> {
                store.update { d -> d.copy(movements = d.movements.map { if (it.id == dec.movementId) CaptureMatch.merge(it, p, i.source, d.merchantRules) else it }) }
                log(store, i, CaptureOutcome.MERGED, dec.movementId)
                return CaptureResult(CaptureOutcome.MERGED, dec.movementId)
            }
            is MatchDecision.Doubt -> {
                val m = movementOf(store.data.value, p, i, key, date).copy(status = MoveKind.DUPLICATE)
                store.update { d -> d.copy(heldMovements = d.heldMovements + m) }
                log(store, i, CaptureOutcome.DOUBT, m.id)
                return CaptureResult(CaptureOutcome.DOUBT, m.id)
            }
            MatchDecision.New -> Unit
        }
        val m = movementOf(store.data.value, p, i, key, date)
        store.update { d -> d.copy(movements = d.movements + m) }
        val code = when {
            p.refund -> CaptureOutcome.REFUND
            m.status == MoveKind.PENDING && i.source == CaptureSource.TRANSACTION -> CaptureOutcome.DETECTED
            m.status == MoveKind.REVIEW -> CaptureOutcome.REVIEW
            else -> CaptureOutcome.SAVED
        }
        log(store, i, code, m.id)
        // «Gasto anotado» (opcional). Por la acción ya avisa la propia acción al pagar; aquí, lo que entra al abrir AllThis.
        if (s.notify && !i.isDemo && i.via != CaptureVia.ACTION && i.source != CaptureSource.TEST) {
            val body = (if (p.refund) "Devolución: " else "") + Format.money(m.cents) + (if (m.merchant.isNotBlank()) " en ${Merchant.display(m.merchant)}" else "") + " · ${m.category}"
            store.update { d -> d.copy(financeNotices = (d.financeNotices + FinanceNotice("captura|${m.id}", "Gasto anotado", body, Store.now() + 2_000)).takeLast(100)) }
        }
        return CaptureResult(code, m.id)
    }

    private fun movementOf(d: AppData, p: CaptureParse.Payment, i: CaptureInput, key: String, date: String): Movement {
        val category = if (p.merchant.isNotBlank()) Classify.category(p.merchant, false, d.merchantRules) else "Otros"
        val note = if (p.merchant.isNotBlank()) Merchant.display(p.merchant) else CaptureOutcome.NO_MERCHANT_NOTE
        return Movement(newKey(), p.cents, p.refund, category, note, date, i.at, source = key, merchant = p.merchant, isDemo = i.isDemo,
            kind = if (p.refund) MoveKind.REFUND else "", status = p.status, currency = if (p.currency == "EUR") "" else p.currency, card = p.card)
    }

    // ── Buzón de archivos de la acción «Registrar gasto en AllThis» (instalada directamente) ──

    private val _lastDrop = MutableStateFlow<String?>(null)
    /** Lo que pasó en la última lectura de los archivos de la acción (para el diagnóstico), o null si aún no se ha leído. */
    val lastDrop: StateFlow<String?> = _lastDrop

    /**
     * Lee los archivos que deja la acción en «Application Support/BuzonGastos» ([ExpenseDrop]) y los marca como tratados (no se
     * borran). Lo llama [AppTriggers] al abrir AllThis y al volver a ella. Devuelve cuántos se trataron.
     */
    fun syncDrop(store: Store): Int {
        val files = runCatching { ExpenseDrop.pending() }.getOrElse { TechLog.event("gastos", "accion-error", "leer"); return 0 }
        var n = 0
        for (f in files.sortedBy { it.createdAt }) {
            val item = InboxItem("accion:" + f.name, "", f.text, f.createdAt, "accion")
            val seen = Inboxes.seenEntry(store.data.value.inboxSeen, item)
            val ok: Boolean
            if (seen != null) ok = true
            else {
                val parsed = InboxParser.parse(item)
                val msg = (parsed as? InboxParse.Ok)?.msg
                if (msg == null || msg.format == InboxFormat.TEXT || msg.tipo !in inbox.accepts) {
                    // JSON roto o de otra versión: el archivo se deja apartado (.error) para verlo, y se apunta en el historial.
                    val code = if (parsed is InboxParse.Unsupported) "version-${parsed.version.coerceIn(0, 999)}" else CaptureOutcome.BROKEN
                    log(store, CaptureInput("desconocida", CaptureVia.ACTION, at = f.createdAt, msgId = f.name), code)
                    ok = false
                } else {
                    handleInbox(store, msg, CaptureVia.ACTION)
                    store.update { d -> d.copy(inboxSeen = (d.inboxSeen + Inboxes.fingerprint(item)).takeLast(Inboxes.MAX_SEEN)) }
                    ok = true
                }
            }
            ExpenseDrop.finish(f.name, ok)?.let { TechLog.event("gastos", "accion-error", "marcar") }
            n++
        }
        _lastDrop.value = if (n == 0) null else "Leídos $n archivo${if (n == 1) "" else "s"} de la acción."
        return n
    }

    // ── Probar ──

    /**
     * «Probar»: hace pasar un gasto de prueba de 0,01 € (marcado como de ejemplo) por el lector, la clasificación y el guardado, y
     * lo quita. Con el buzón preparado lo manda además por Recordatorios (ida y vuelta real); el recordatorio queda completado.
     */
    fun selfTest(store: Store, onResult: (String) -> Unit) {
        fun cleanUp(id: String?) {
            if (id == null) return
            store.update { d -> d.copy(movements = d.movements.filterNot { it.id == id && it.isDemo }, heldMovements = d.heldMovements.filterNot { it.id == id && it.isDemo }) }
        }
        val listId = store.data.value.reminderListIds[INBOX_KEY]
        if (listId == null || AppleReminders.status() != CalAccess.GRANTED) {
            val r = ingest(store, CaptureInput(CaptureSource.TEST, CaptureVia.TEST, amount = "0,01 €", merchant = "Prueba de AllThis", at = Store.now(),
                msgId = newKey(), isDemo = true))
            val ok = r.movementId != null && store.data.value.movements.any { it.id == r.movementId && it.isDemo }
            cleanUp(r.movementId)
            onResult(if (ok) "La prueba ha pasado por el lector, la clasificación y el guardado, y se ha quitado. " +
                (if (listId == null) "Falta preparar el buzón «$LIST_NAME» para que lleguen los gastos de los atajos." else RemindersText.explain(AppleReminders.status()))
                else "La prueba no ha llegado a Finanzas (${CaptureOutcome.label(r.code)}).")
            return
        }
        val json = """{"v":1,"tipo":"gasto","fuente":"prueba","importe":"0,01 €","comercio":"Prueba de AllThis","demo":"1","n":"${Store.now()}"}"""
        val (rid, err) = AppleReminders.add(listId, "AT|gasto", null, null, json)
        if (rid == null) return onResult(err ?: "No se pudo crear el recordatorio de prueba en «$LIST_NAME».")
        val before = store.data.value.captureLog.map { it.id }.toSet()
        Inboxes.sync(store, AppTrigger.MANUAL) { _ ->
            val e = store.data.value.captureLog.lastOrNull { it.id !in before && it.source == CaptureSource.TEST && it.isDemo }
            val ok = e != null && CaptureOutcome.isSaved(e.outcome)
            cleanUp(e?.movementId?.takeIf { it.isNotEmpty() })
            onResult(if (ok) "La prueba ha ido por Recordatorios («$LIST_NAME»), el lector, la clasificación y el guardado, y se ha quitado de Finanzas. " +
                "El recordatorio queda completado en Recordatorios (no se borra)."
                else "La prueba no ha llegado todavía. Vuelve a intentarlo en unos segundos." )
        }
    }

    // ── Estado para la pantalla ──

    /** Último gasto guardado de cada fuente (la línea del historial y su movimiento, si sigue). */
    fun lastBySource(d: AppData): Map<String, Pair<CaptureEntry, Movement?>> =
        d.captureLog.filter { CaptureOutcome.isSaved(it.outcome) && !it.isDemo }.groupBy { it.source }.mapValues { (_, l) ->
            val e = l.maxBy { it.at }
            e to (d.movements.firstOrNull { it.id == e.movementId } ?: d.heldMovements.firstOrNull { it.id == e.movementId })
        }

    /** Gastos «detectados» por Transacción que aún no ha confirmado ningún aviso. */
    fun unconfirmed(d: AppData): List<Movement> = d.movements.filter { it.status == MoveKind.PENDING && CaptureMatch.sourceOf(it) == CaptureSource.TRANSACTION && !it.isDemo }

    /** Valida un enlace de iCloud de un atajo. */
    fun validShortcutLink(s: String): Boolean = Regex("^https://www\\.icloud\\.com/shortcuts/[A-Za-z0-9]{20,64}/?$").matches(s.trim())

    /** Enlace para añadir el atajo con la app Atajos. */
    fun importLink(icloud: String): String = "shortcuts://import-shortcut?url=" + IncomingLinks.encodeValue(icloud.trim()) +
        "&name=" + IncomingLinks.encodeValue(SHORTCUT_NAME)

    internal const val SHORTCUT_NAME = "Registrar gasto en AllThis"

    /**
     * Receta exacta del atajo (dentro de la automatización: si la automatización llama a otro atajo, ese no recibe los datos).
     * [mode]: cómo está instalada AllThis; [source]: qué automatización.
     */
    fun recipe(source: String, direct: Boolean): List<String> {
        val fields = when (source) {
            CaptureSource.TRANSACTION -> "importe = «Importe», comercio = «Comercio», tarjeta = «Tarjeta»"
            else -> "titulo = «Título», subtitulo = «Subtítulo», cuerpo = «Cuerpo» (en algunas versiones, «Mensaje» o «Notificación»)"
        }
        return if (direct) listOf(
            "Dentro de la automatización, añade la acción «$SHORTCUT_NAME» (busca «AllThis» en las acciones).",
            "Rellena: Fuente = «${CaptureSource.label(source)}»; $fields. Lo que no tengas, déjalo vacío.",
            "No hace falta nada más: la acción guarda el gasto en segundo plano, sin abrir AllThis, y entra en Finanzas al abrirla.",
        ) else listOf(
            "Dentro de la automatización, añade la acción «Diccionario» con estas claves (todas de tipo Texto): v = 1, tipo = gasto, fuente = $source; $fields.",
            "Añade «Añadir recordatorio nuevo» (o «Crear recordatorio»): lista «$LIST_NAME», título «AT|gasto» y, en Notas, el «Diccionario».",
            "No uses «Ejecutar JavaScript» ni «Abrir URLs»: el gasto entra en AllThis la próxima vez que la abras, sin abrirla al pagar.",
        )
    }
}

/** Activa o pausa la captura. */
fun Store.setCapturePaused(paused: Boolean) = update { it.copy(capture = it.capture.copy(paused = paused)) }

/** Enciende o apaga una fuente. */
fun Store.setCaptureSource(source: String, on: Boolean) = update { d ->
    val off = d.capture.offSources.toMutableSet().apply { if (on) remove(source) else add(source) }.sorted()
    d.copy(capture = d.capture.copy(offSources = off))
}

/** Aviso «Gasto anotado». */
fun Store.setCaptureNotify(on: Boolean) {
    update { it.copy(capture = it.capture.copy(notify = on)) }
    runCatching { ExpenseDrop.setNotify(on) }
}

/** Guarda el enlace de iCloud del atajo (vacío = quitarlo). Devuelve el error para la persona, o null. */
fun Store.setCaptureShortcutLink(link: String): String? {
    val t = link.trim()
    if (t.isNotEmpty() && !ExpenseCapture.validShortcutLink(t)) return "Eso no es un enlace de iCloud de un atajo (https://www.icloud.com/shortcuts/…)."
    update { it.copy(capture = it.capture.copy(shortcutLink = t)) }
    return null
}

/** Corrige la categoría de un gasto capturado y aprende la regla de su comercio para los próximos. */
fun Store.recategorizeCaptured(movementId: String, category: String) {
    val m = data.value.movements.firstOrNull { it.id == movementId } ?: return
    updateMovement(m.copy(category = category, status = if (m.status == MoveKind.REVIEW && m.merchant.isNotBlank()) "" else m.status))
    learnCategory(m.merchant, category)
}

/** Confirma a mano un gasto «detectado» o «por revisar». */
fun Store.confirmCaptured(movementId: String) {
    val m = data.value.movements.firstOrNull { it.id == movementId } ?: return
    updateMovement(m.copy(status = ""))
}

/** Un archivo que dejó la acción «Registrar gasto en AllThis». */
data class DropFile(val name: String, val text: String, val createdAt: Long)

/**
 * Carpeta en la que la acción de Atajos (Swift, `iosApp/AllThis/ExpenseIntent.swift`) deja cada gasto como un archivo JSON, sin
 * abrir AllThis (iOS: «Application Support/BuzonGastos», protegida «hasta el primer desbloqueo»; escritorio: en memoria).
 * Dentro de LiveContainer la acción no existe y la carpeta está vacía.
 */
expect object ExpenseDrop {
    /** Los archivos «.json» sin tratar (los más antiguos primero, como mucho 200). */
    fun pending(): List<DropFile>
    /** Marca un archivo como tratado (lo renombra a «.hecho», o a «.error» si no se pudo leer); nunca lo borra. Null si fue bien. */
    fun finish(name: String, ok: Boolean): String?
    /** Deja (o quita) la marca para que la acción avise «Gasto recibido» al pagar. */
    fun setNotify(on: Boolean)
    /** Ruta del atajo firmado que viaja dentro de la app (un archivo .shortcut en la carpeta Resources), o null si no hay. */
    fun bundledShortcut(): String?
    /** Abre la hoja de compartir con el atajo firmado (para «Añadir el atajo»). */
    fun shareBundledShortcut(): Boolean
}
