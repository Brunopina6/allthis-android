package com.allthis.core.finance

import com.allthis.core.common.text.TextNormalizer
import java.security.MessageDigest
import kotlin.math.abs

/** Aviso tal y como lo entrega Android (solo en memoria: nunca se guarda el texto completo). */
data class RawNotification(
    val packageName: String,
    val title: String,
    val text: String,
    val bigText: String = "",
    val postedAt: Long,
    /** Clave de Android de la notificación (se repite cuando la app actualiza el mismo aviso). */
    val key: String = "",
)

/** Operación extraída. Lo que no venía en el aviso queda en null: nunca se inventa. */
data class ParsedOperation(
    val amountCents: Long,
    val currency: String,
    val merchant: String?,
    val type: TxType,
    val status: TxStatus,
    val cardLast4: String?,
    val occurredAt: Long,
    val sourceApp: String,
    val profile: String,
    /** Huella para reconocer el MISMO aviso reenviado o actualizado (no compras distintas). */
    val fingerprint: String,
)

sealed interface ParseOutcome {
    data class Operation(val op: ParsedOperation) : ParseOutcome
    /** Aviso sin importe o que no es una operación (promociones, saldo…): se descarta sin guardar nada. */
    data class Ignored(val reason: String) : ParseOutcome
    /** Contiene claves, códigos de un solo uso o similares: se descarta inmediatamente. */
    data object Sensitive : ParseOutcome
}

/** Apps conocidas. La compatibilidad real solo se puede confirmar con avisos reales en un teléfono. */
data class BankProfile(val id: String, val name: String, val packages: Set<String>, val note: String)

object BankProfiles {
    val KUTXABANK = BankProfile(
        "kutxabank", "Kutxabank", setOf("com.kutxabank.android", "es.redsys.walletmb.app.kutxa.pro"),
        "App Kutxabank y KutxabankPay. Formato de los avisos pendiente de verificar con avisos reales.",
    )
    val GOOGLE_WALLET = BankProfile(
        "google_wallet", "Google Wallet", setOf("com.google.android.apps.walletnfcrel"),
        "Pagos con el móvil. El aviso suele traer comercio e importe; pendiente de verificar con avisos reales.",
    )
    val REVOLUT = BankProfile(
        "revolut", "Revolut", setOf("com.revolut.revolut"),
        "Avisa de los pagos con su tarjeta, también si pagas con Google Wallet. Formato pendiente de verificar con avisos reales.",
    )
    val GENERIC = BankProfile("generic", "Otro banco o app de pagos", emptySet(), "Lectura genérica de avisos en español.")
    val known = listOf(KUTXABANK, GOOGLE_WALLET, REVOLUT)

    fun forPackage(pkg: String): BankProfile = known.firstOrNull { pkg in it.packages } ?: GENERIC

    // Palabras que suelen aparecer en el nombre o el paquete de apps de bancos y pagos (España y Europa).
    private val contains = listOf("bank", "banco", "banca", "caixa", "kutxa", "cajamar", "cajarural", "ruralvia", "bbva", "santander",
        "sabadell", "bankinter", "openbank", "unicaja", "abanca", "ibercaja", "imagin", "revolut", "number26", "transferwise",
        "paypal", "wallet", "bizum", "bnext", "myinvestor", "traderepublic", "monese", "vivid", "lydia", "cetelem", "cofidis")
    private val tokens = setOf("ing", "evo", "n26", "wise", "curve", "pay", "spay", "kutxabank", "plazo", "tarjeta", "tarjetas")

    /**
     * ¿Parece una app de banco, tarjeta o cartera? Solo mira el nombre visible y el paquete (no lee nada de la app).
     * Es una SUGERENCIA para el usuario: nunca se marca sola, salvo los perfiles conocidos.
     */
    fun looksLikePaymentApp(pkg: String, label: String): Boolean {
        if (forPackage(pkg) != GENERIC) return true
        val hay = (pkg + " " + label).lowercase()
        if (contains.any { it in hay.replace(" ", "") }) return true
        val parts = Regex("[^a-z0-9]+").split(hay).filter { it.isNotEmpty() }
        return parts.any { it in tokens || (it.length > 3 && (it.startsWith("pay") || it.endsWith("pay"))) }
    }
}

/**
 * Lector de avisos bancarios 100 % local.
 * - Descarta cualquier aviso con códigos OTP, claves o contraseñas (no se procesa ni se guarda).
 * - Del número de tarjeta solo conserva los 4 últimos dígitos, y solo si el aviso ya venía enmascarado.
 * - Si no hay importe, no hay operación. Si no hay comercio, el gasto queda «Por revisar».
 */
object BankNotificationParser {
    private val sensitive = Regex(
        "\\b(otp|c[oó]digo|codigo|clave|contrase[nñ]a|pin|cvv|cvc|verificaci[oó]n|firma|token|password|passcode|n[uú]mero secreto)\\b",
        RegexOption.IGNORE_CASE,
    )

    // 1.234,56 € | 12,30€ | EUR 12.30 | 12,30 EUR | € 4,00 | -12,30 €
    private const val NUM = "[-−]?\\d{1,3}(?:[.\\s\\u00A0]\\d{3})*(?:[.,]\\d{1,2})?|[-−]?\\d+(?:[.,]\\d{1,2})?"
    private val amountAfter = Regex("($NUM)\\s?(€|eur(?:os)?\\b|usd\\b|\\$|gbp\\b|£)", RegexOption.IGNORE_CASE)
    private val amountBefore = Regex("(€|eur\\b|usd\\b|\\$|gbp\\b|£)\\s?($NUM)", RegexOption.IGNORE_CASE)
    private val card = Regex("(?:tarjeta|card|visa|mastercard|maestro|amex|d[eé]bito|cr[eé]dito)[^\\d\\n]{0,20}?(?:[*•·x.]{2,}|termina(?:da)? en|acabada en|final)\\s?(\\d{4})", RegexOption.IGNORE_CASE)
    private val maskedCard = Regex("(?:[*•·]{2,}|x{2,})\\s?(\\d{4})\\b", RegexOption.IGNORE_CASE)
    private val longDigits = Regex("\\d{9,}")

    private val merchantPatterns = listOf(
        Regex("\\b(?:compra|pago|cargo|operaci[oó]n|has pagado|pagado|pagaste|gasto)\\b[^\\n]{0,40}?\\ben\\s+(.+?)(?=\\s+(?:por|con|el|de|a las|por importe|importe|fecha|\\d{1,2}[/:-])\\b|[.,;\\n(]|$)", RegexOption.IGNORE_CASE),
        Regex("\\ben\\s+([A-ZÁÉÍÓÚÑ0-9][A-ZÁÉÍÓÚÑ0-9 &'._*-]{2,40})(?=\\s+(?:por|con|el)\\b|[.,;\\n]|$)"),
        Regex("\\b(?:comercio|establecimiento|merchant)\\s*:?\\s+(.+?)(?=[.,;\\n]|$)", RegexOption.IGNORE_CASE),
        // Avisos en inglés (Revolut y otras apps con el móvil en inglés): «€4.50 at Mercadona».
        Regex("\\bat\\s+([A-ZÁÉÍÓÚÑ0-9][A-Za-zÁÉÍÓÚÑáéíóúñ0-9 &'._*-]{1,40}?)(?=\\s+(?:with|for|on|using)\\b|[.,;\\n(]|$)"),
        Regex("\\ba\\s+([A-ZÁÉÍÓÚÑ][A-ZÁÉÍÓÚÑ0-9 &'._*-]{2,40})(?=[.,;\\n]|$)"),
    )

    fun parse(n: RawNotification): ParseOutcome {
        val full = listOf(n.title, n.text, n.bigText).filter { it.isNotBlank() }.distinct().joinToString("\n")
        if (full.isBlank()) return ParseOutcome.Ignored("vacío")
        if (sensitive.containsMatchIn(full)) return ParseOutcome.Sensitive
        val profile = BankProfiles.forPackage(n.packageName)
        val norm = TextNormalizer.normalize(full)

        val amountMatch = findAmount(full) ?: return ParseOutcome.Ignored("sin importe")
        var cents = amountMatch.first
        val currency = amountMatch.second
        if (cents == 0L) return ParseOutcome.Ignored("importe cero")

        // Avisos informativos sin operación (saldo, límites, promociones).
        if (Regex("\\b(saldo disponible|tu saldo|saldo actual|limite|promocion|oferta|gana|sorteo|financia)\\b").containsMatchIn(norm) &&
            !Regex("\\b(compra|pago|cargo|has pagado|has gastado|gastado|devolucion|abono|ingreso|transferencia|paid|payment|spent)\\b").containsMatchIn(norm)
        ) return ParseOutcome.Ignored("informativo")

        val type = when {
            Regex("\\b(devolucion|reembolso|abono de (?:la )?compra|te han devuelto|reintegro de compra|refund|refunded)\\b").containsMatchIn(norm) -> TxType.REFUND
            Regex("\\b(traspaso|transferencia (?:entre|a) (?:tus|mis) cuentas|entre cuentas propias)\\b").containsMatchIn(norm) -> TxType.TRANSFER
            Regex("\\b(has recibido|ingreso|te han enviado|transferencia recibida|abono de nomina|nomina|bizum recibido|recibido)\\b").containsMatchIn(norm) -> TxType.INCOME
            cents < 0 -> TxType.EXPENSE
            else -> TxType.EXPENSE
        }
        cents = abs(cents)
        val status = when {
            Regex("\\b(anulad[ao]|anulacion|cancelad[ao]|denegad[ao]|rechazad[ao]|no autorizad[ao]|fallid[ao])\\b").containsMatchIn(norm) -> TxStatus.CANCELLED
            Regex("\\b(pendiente|retenid[ao]|retencion|preautorizacion|en proceso)\\b").containsMatchIn(norm) -> TxStatus.PENDING
            else -> TxStatus.CONFIRMED
        }
        val last4 = card.find(full)?.groupValues?.get(1) ?: maskedCard.find(full)?.groupValues?.get(1)

        var merchant = extractMerchant(full, n.title, profile)
        if (merchant != null && (merchant.length < 2 || longDigits.containsMatchIn(merchant))) merchant = null
        val finalStatus = if (merchant == null && type == TxType.EXPENSE && status == TxStatus.CONFIRMED) TxStatus.REVIEW else status

        return ParseOutcome.Operation(
            ParsedOperation(
                amountCents = cents, currency = currency, merchant = merchant?.let(Merchants::display), type = type, status = finalStatus,
                cardLast4 = last4, occurredAt = n.postedAt, sourceApp = n.packageName, profile = profile.id,
                fingerprint = fingerprint(n.packageName, norm),
            ),
        )
    }

    private fun findAmount(text: String): Pair<Long, String>? {
        val a = amountAfter.find(text)?.let { m -> Money.parse(m.groupValues[1])?.let { it to cur(m.groupValues[2]) } }
        if (a != null) return a
        return amountBefore.find(text)?.let { m -> Money.parse(m.groupValues[2])?.let { it to cur(m.groupValues[1]) } }
    }

    private fun cur(s: String) = when (s.lowercase().trim()) { "$", "usd" -> "USD"; "£", "gbp" -> "GBP"; else -> "EUR" }

    private fun extractMerchant(full: String, title: String, profile: BankProfile): String? {
        for (p in merchantPatterns) {
            val m = p.find(full) ?: continue
            val v = clean(m.groupValues[1])
            if (v != null) return v
        }
        // Carteras (Google Wallet): el título del aviso suele ser el comercio y el texto el importe.
        if (profile == BankProfiles.GOOGLE_WALLET || profile == BankProfiles.REVOLUT || profile == BankProfiles.GENERIC) {
            val t = clean(title)
            if (t != null && findAmount(title) == null && !genericTitle(t)) return t
        }
        return null
    }

    private fun genericTitle(t: String): Boolean {
        val n = TextNormalizer.normalize(t)
        return Regex("\\b(kutxabank|google wallet|google pay|wallet|banco|bank|pago realizado|pago|compra|aviso|notificacion|movimiento|tarjeta|cargo|operacion|bizum)\\b").containsMatchIn(n) &&
            n.split(' ').size <= 4
    }

    private fun clean(raw: String): String? {
        val v = raw.trim().trim('.', ',', ';', ':', '-', '*').replace(Regex("\\s+"), " ")
            .replace(Regex("(?i)\\s+(por|con)\\s*$"), "")
        if (v.isEmpty() || v.length > 48) return null
        if (findAmount(v) != null) return null
        if (Regex("(?i)^(tu|su|la|el) (tarjeta|cuenta)").containsMatchIn(v)) return null
        return v
    }

    fun fingerprint(pkg: String, normalizedText: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(pkg.toByteArray()); md.update(0); md.update(normalizedText.replace(Regex("\\s+"), " ").toByteArray())
        return md.digest().take(16).joinToString("") { "%02x".format(it) }
    }
}

/** Movimiento ya registrado, mínimo necesario para detectar duplicados. */
data class TxSnapshot(
    val id: Long,
    val amountCents: Long,
    val currency: String,
    val type: TxType,
    val merchant: String?,
    val occurredAt: Long,
    val sourceApp: String?,
    val fingerprint: String?,
    val cardLast4: String?,
    val status: TxStatus,
)

sealed interface DedupDecision {
    data object New : DedupDecision
    /** El mismo aviso repetido o actualizado por la misma app: se ignora. */
    data class SameNotification(val existingId: Long) : DedupDecision
    /** El banco y la cartera avisan de la misma compra: se guarda como «posible duplicado» para que el usuario decida. */
    data class LikelyDuplicate(val existingId: Long) : DedupDecision
}

/**
 * Deduplicación CONSERVADORA. Dos compras del mismo importe no se fusionan por eso solo:
 * - mismo aviso (misma huella) de la misma app en 30 min → se ignora;
 * - apps distintas (p. ej. Kutxabank + Google Wallet), mismo importe y moneda, ≤ 10 min, comercios compatibles
 *   y tarjeta compatible → posible duplicado (no cuenta en estadísticas hasta que el usuario lo confirme).
 * Misma app, mismo importe y distinto aviso → son compras distintas (dos cafés seguidos).
 */
object Deduplicator {
    const val SAME_NOTIFICATION_WINDOW_MS = 30 * 60_000L
    const val CROSS_APP_WINDOW_MS = 10 * 60_000L

    fun decide(op: ParsedOperation, recent: List<TxSnapshot>): DedupDecision {
        recent.firstOrNull { it.fingerprint == op.fingerprint && it.sourceApp == op.sourceApp && abs(it.occurredAt - op.occurredAt) <= SAME_NOTIFICATION_WINDOW_MS }
            ?.let { return DedupDecision.SameNotification(it.id) }
        val candidate = recent.filter { t ->
            t.status != TxStatus.DUPLICATE && t.status != TxStatus.CANCELLED &&
                t.sourceApp != null && t.sourceApp != op.sourceApp &&
                t.amountCents == op.amountCents && t.currency == op.currency && sameDirection(t.type, op.type) &&
                abs(t.occurredAt - op.occurredAt) <= CROSS_APP_WINDOW_MS &&
                merchantsCompatible(t.merchant, op.merchant) &&
                (t.cardLast4 == null || op.cardLast4 == null || t.cardLast4 == op.cardLast4)
        }.minByOrNull { abs(it.occurredAt - op.occurredAt) }
        return candidate?.let { DedupDecision.LikelyDuplicate(it.id) } ?: DedupDecision.New
    }

    private fun sameDirection(a: TxType, b: TxType) = a == b || (a == TxType.EXPENSE && b == TxType.EXPENSE)

    /** Compatibles si falta uno de los dos o si comparten la primera palabra significativa. */
    fun merchantsCompatible(a: String?, b: String?): Boolean {
        if (a.isNullOrBlank() || b.isNullOrBlank()) return true
        val ka = Merchants.key(a); val kb = Merchants.key(b)
        if (ka.isEmpty() || kb.isEmpty()) return true
        if (ka == kb) return true
        val ba = ka.substringBefore(' '); val bb = kb.substringBefore(' ')
        return ba == bb || ka.contains(bb) || kb.contains(ba)
    }
}
