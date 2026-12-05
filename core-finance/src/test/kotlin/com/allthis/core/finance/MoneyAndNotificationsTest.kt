package com.allthis.core.finance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DATOS FICTICIOS. Los textos de aviso imitan formatos habituales en español; NO son avisos reales de Kutxabank
 * ni de Google Wallet (la compatibilidad real se debe confirmar en un teléfono con avisos reales).
 */
class MoneyAndNotificationsTest {
    private val t0 = 1_800_000_000_000L

    @Test fun moneyParseAndFormat() {
        assertEquals(1234L, Money.parse("12,34"))
        assertEquals(123456L, Money.parse("1.234,56"))
        assertEquals(123456L, Money.parse("1,234.56"))
        assertEquals(1250L, Money.parse("12.5"))
        assertEquals(-320L, Money.parse("-3,20 €"))
        assertEquals(100000L, Money.parse("1.000"))
        assertNull(Money.parse("abc"))
        assertEquals("1.234,56 €", Money.format(123456))
        assertEquals("−0,05 €", Money.format(-5))
        assertEquals("+12,00 €", Money.format(1200, signed = true))
        assertEquals(18, Money.percent(18, 100))
        assertEquals(-18, Money.change(10000, 8200))
    }

    private fun n(pkg: String, title: String, text: String, at: Long = t0) = RawNotification(pkg, title, text, postedAt = at, key = "k")

    @Test fun kutxabankStylePurchase() {
        val r = BankNotificationParser.parse(n("com.kutxabank.android", "Kutxabank", "Compra con tarjeta ****1234 en MERCADONA BILBAO por 23,45 EUR")) as ParseOutcome.Operation
        assertEquals(2345L, r.op.amountCents)
        assertEquals("EUR", r.op.currency)
        assertEquals("Mercadona Bilbao", r.op.merchant)
        assertEquals("1234", r.op.cardLast4)
        assertEquals(TxType.EXPENSE, r.op.type)
        assertEquals(TxStatus.CONFIRMED, r.op.status)
        assertEquals("kutxabank", r.op.profile)
    }

    @Test fun googleWalletStyleTitleIsMerchant() {
        val r = BankNotificationParser.parse(n("com.google.android.apps.walletnfcrel", "Cafetería Ficticia", "4,80 € con Visa •••• 9876")) as ParseOutcome.Operation
        assertEquals(480L, r.op.amountCents)
        assertEquals("Cafetería Ficticia", r.op.merchant)
        assertEquals("9876", r.op.cardLast4)
        assertEquals("google_wallet", r.op.profile)
    }

    @Test fun refundsIncomeCancelledPendingAndReview() {
        val refund = BankNotificationParser.parse(n("bank.x", "Banco", "Devolución de compra en ZARA por 19,99 €")) as ParseOutcome.Operation
        assertEquals(TxType.REFUND, refund.op.type)
        val income = BankNotificationParser.parse(n("bank.x", "Banco", "Has recibido una transferencia de 150,00 €")) as ParseOutcome.Operation
        assertEquals(TxType.INCOME, income.op.type)
        val cancelled = BankNotificationParser.parse(n("bank.x", "Banco", "Operación denegada: compra en TIENDA FICTICIA por 50,00 €")) as ParseOutcome.Operation
        assertEquals(TxStatus.CANCELLED, cancelled.op.status)
        val pending = BankNotificationParser.parse(n("bank.x", "Banco", "Cargo pendiente en GASOLINERA FICTICIA por 60,00 €")) as ParseOutcome.Operation
        assertEquals(TxStatus.PENDING, pending.op.status)
        // Sin comercio: se guarda para revisar, sin inventar el comercio.
        val review = BankNotificationParser.parse(n("bank.x", "Movimiento", "Pago con tarjeta de 12,00 €")) as ParseOutcome.Operation
        assertNull(review.op.merchant)
        assertEquals(TxStatus.REVIEW, review.op.status)
    }

    @Test fun sensitiveAndInformationalAreDiscarded() {
        assertEquals(ParseOutcome.Sensitive, BankNotificationParser.parse(n("bank.x", "Banco", "Tu código de verificación es 123456 para pagar 20,00 €")))
        assertEquals(ParseOutcome.Sensitive, BankNotificationParser.parse(n("bank.x", "Banco", "Introduce la clave OTP 998877")))
        assertTrue(BankNotificationParser.parse(n("bank.x", "Banco", "Tienes un mensaje nuevo")) is ParseOutcome.Ignored)
        assertTrue(BankNotificationParser.parse(n("bank.x", "Banco", "Tu saldo disponible es 1.200,00 €")) is ParseOutcome.Ignored)
    }

    @Test fun fullCardNumbersAreNeverKept() {
        val r = BankNotificationParser.parse(n("bank.x", "Banco", "Compra en FARMACIA FICTICIA por 8,50 € tarjeta 4111111111111111")) as ParseOutcome.Operation
        assertNull(r.op.cardLast4)
        assertTrue(r.op.merchant!!.none { it.isDigit() })
    }

    private fun snap(op: ParsedOperation, id: Long) = TxSnapshot(id, op.amountCents, op.currency, op.type, op.merchant, op.occurredAt, op.sourceApp, op.fingerprint, op.cardLast4, op.status)

    @Test fun dedupIsConservative() {
        val bank = (BankNotificationParser.parse(n("com.kutxabank.android", "Kutxabank", "Compra con tarjeta ****1234 en MERCADONA por 23,45 EUR")) as ParseOutcome.Operation).op
        val wallet = (BankNotificationParser.parse(n("com.google.android.apps.walletnfcrel", "Mercadona", "23,45 € con Visa •••• 1234", t0 + 60_000)) as ParseOutcome.Operation).op
        val again = (BankNotificationParser.parse(n("com.kutxabank.android", "Kutxabank", "Compra con tarjeta ****1234 en MERCADONA por 23,45 EUR", t0 + 5_000)) as ParseOutcome.Operation).op
        val secondCoffee = (BankNotificationParser.parse(n("com.kutxabank.android", "Kutxabank", "Compra con tarjeta ****1234 en CAFE FICTICIO por 1,50 EUR", t0)) as ParseOutcome.Operation).op
        val thirdCoffee = (BankNotificationParser.parse(n("com.kutxabank.android", "Kutxabank", "Compra con tarjeta ****1234 en CAFE FICTICIO por 1,50 EUR.", t0 + 120_000)) as ParseOutcome.Operation).op
        val recent = listOf(snap(bank, 1), snap(secondCoffee, 2))
        assertEquals(DedupDecision.LikelyDuplicate(1), Deduplicator.decide(wallet, recent))
        assertEquals(DedupDecision.SameNotification(1), Deduplicator.decide(again, recent))
        // Mismo importe, misma app y otro aviso: es otra compra.
        assertEquals(DedupDecision.New, Deduplicator.decide(thirdCoffee, recent))
        // Otra app, mismo importe pero comercio distinto: no es duplicado.
        val otherShop = wallet.copy(merchant = "Eroski", fingerprint = "x")
        assertEquals(DedupDecision.New, Deduplicator.decide(otherShop, recent))
        // Otra app, mismo importe, pero 30 minutos después: no es duplicado.
        val late = wallet.copy(occurredAt = t0 + 30 * 60_000, fingerprint = "y")
        assertEquals(DedupDecision.New, Deduplicator.decide(late, recent))
    }

    @Test fun classifierUsesDictionaryAndLearnedCorrections() {
        assertEquals("supermercados", Classifier.classify("MERCADONA S.A. 2345 BILBAO").categoryKey)
        assertEquals("gasolineras", Classifier.classify("E.S. REPSOL GETXO").categoryKey)
        assertEquals("suscripciones", Classifier.classify("NETFLIX.COM").categoryKey)
        assertEquals("farmacias", Classifier.classify("Farmacia Ficticia").categoryKey)
        assertEquals(Categories.OTHER, Classifier.classify("Comercio Desconocido Ficticio").categoryKey)
        val learned = mapOf(Merchants.key("Comercio Desconocido Ficticio") to "hogar", Merchants.key("Mercadona Bilbao") to "alimentacion")
        assertEquals("hogar", Classifier.classify("COMERCIO DESCONOCIDO FICTICIO", learned).categoryKey)
        // La corrección se aplica a otros establecimientos de la misma cadena.
        assertEquals("alimentacion", Classifier.classify("MERCADONA GETXO", learned).categoryKey)
        assertEquals(Categories.TRANSFER, Classifier.classify("Traspaso", type = TxType.TRANSFER).categoryKey)
    }

    /**
     * Formato visto el 5-dic en el Redmi del propietario al pagar con Google Wallet y una tarjeta Revolut
     * (comercio, importe y dígitos cambiados por FICTICIOS): Wallet y Revolut avisan los dos.
     */
    @Test fun walletWithRevolutCardAndRevolutNotice() {
        val w = (BankNotificationParser.parse(n("com.google.android.apps.walletnfcrel", "CAFETERIA PRUEBA", "4,20 € con Revolut Visa ••1234")) as ParseOutcome.Operation).op
        assertEquals(420L, w.amountCents)
        assertEquals("1234", w.cardLast4)
        assertEquals(TxStatus.CONFIRMED, w.status)
        assertTrue(w.merchant!!.contains("Prueba", ignoreCase = true))

        val rv = BankNotificationParser.parse(n("com.revolut.revolut", "Cafeteria Prueba", "\uD83D\uDECD\uFE0F Has gastado 4,20 € Saldo de EUR: 95,10 €", t0 + 2_000))
        assertTrue("«saldo» no debe convertirlo en informativo: $rv", rv is ParseOutcome.Operation)
        val r = (rv as ParseOutcome.Operation).op
        assertEquals(420L, r.amountCents)
        assertEquals("Cafeteria Prueba", r.merchant)
        assertEquals("revolut", r.profile)

        val snap = TxSnapshot(1, w.amountCents, w.currency, w.type, w.merchant, w.occurredAt, w.sourceApp, w.fingerprint, w.cardLast4, w.status)
        assertTrue("la misma compra avisada por Wallet y Revolut", Deduplicator.decide(r, listOf(snap)) is DedupDecision.LikelyDuplicate)
    }

    @Test fun englishNoticeAtMerchant() {
        val r = (BankNotificationParser.parse(n("com.revolut.revolut", "Revolut", "You paid €4.50 at Bakery Test")) as ParseOutcome.Operation).op
        assertEquals(450L, r.amountCents)
        assertEquals("Bakery Test", r.merchant)
    }

    @Test fun suggestsBankAndPaymentAppsByName() {
        val yes = listOf(
            "com.bbva.bbvacontigo" to "BBVA", "es.bancosantander.apps" to "Santander", "de.number26.android" to "N26",
            "com.revolut.revolut" to "Revolut", "com.ejemplo.app" to "Mi Banco", "com.paypal.android.p2pmobile" to "PayPal",
            "com.google.android.apps.walletnfcrel" to "Wallet", "www.ingdirect.nativeframe" to "ING", "com.samsung.android.spay" to "Samsung Pay",
        )
        yes.forEach { (p, l) -> assertTrue("$l debería sugerirse", BankProfiles.looksLikePaymentApp(p, l)) }
        val no = listOf("com.whatsapp" to "WhatsApp", "com.spotify.music" to "Spotify", "com.android.chrome" to "Chrome",
            "com.booking" to "Booking.com", "com.google.android.youtube" to "YouTube", "com.discord" to "Discord")
        no.forEach { (p, l) -> assertTrue("$l no debería sugerirse", !BankProfiles.looksLikePaymentApp(p, l)) }
    }
}
