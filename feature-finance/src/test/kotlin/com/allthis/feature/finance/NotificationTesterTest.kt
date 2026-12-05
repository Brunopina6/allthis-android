package com.allthis.feature.finance

import com.allthis.core.finance.BankNotificationParser
import com.allthis.core.finance.RawNotification
import org.junit.Assert.assertTrue
import org.junit.Test

/** «Probar un aviso» (0.9.5): explica qué se anotaría, con avisos FICTICIOS. */
class NotificationTesterTest {
    private fun d(title: String, text: String, pkg: String = "com.google.android.apps.walletnfcrel") =
        describeParse(BankNotificationParser.parse(RawNotification(pkg, title, text, postedAt = 0L)))

    @Test fun explains_a_wallet_payment() {
        val r = d("Cafetería Prueba", "4,80 € con Visa •••• 9876")
        assertTrue(r.toString(), r[0].startsWith("Se anotaría: Gasto de 4,80"))
        assertTrue(r.toString(), r.any { it == "Comercio: Cafetería Prueba" } && r.any { it.contains("9876") })
    }

    @Test fun explains_why_nothing_would_be_saved() {
        assertTrue(d("Google Wallet", "Añade tu tarjeta")[0].contains("no se encuentra un importe"))
        assertTrue(d("Banco", "Tu código de verificación es 1234 para 5,00 €")[0].contains("código"))
    }
}
