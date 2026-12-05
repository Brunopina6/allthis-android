package com.allthis.core.bank

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.allthis.core.data.AllThisData
import com.allthis.core.data.ReminderScheduler
import com.allthis.core.database.AllThisDatabase
import com.allthis.core.finance.RawNotification
import com.allthis.core.finance.TxStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * NODE-BNK con avisos FICTICIOS (comercios «Prueba»). Comprueba consentimiento, selección de apps,
 * descarte de códigos y que no se guarda el texto del aviso. No sustituye a la prueba con avisos reales en un teléfono.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BankNotificationServiceTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private lateinit var db: AllThisDatabase
    private lateinit var data: AllThisData
    private lateinit var settings: BankNotificationSettings
    private val now = 1_790_000_000_000L
    private val kutxa = "com.kutxabank.android"

    private val noScheduler = object : ReminderScheduler {
        override suspend fun scheduleEvent(eventId: Long) {}
        override suspend fun cancelEvent(eventId: Long, alertIds: List<Long>) {}
        override suspend fun scheduleTask(taskId: Long) {}
        override suspend fun cancelTask(taskId: Long) {}
        override suspend fun rescheduleAll() {}
        override fun canScheduleExact() = true
    }

    @Before fun setUp(): Unit = runBlocking {
        AllThisData.reset()
        db = AllThisDatabase.inMemory(ctx)
        data = AllThisData.init(ctx, { noScheduler }, db) { now }
        data.finance.ensureCategories()
        settings = BankNotificationSettings(ctx)
        settings.setEnabled(false)
        settings.setPackage(kutxa, false)
    }

    @After fun tearDown() { db.close(); AllThisData.reset() }

    private fun service() = Robolectric.setupService(BankNotificationService::class.java)
    private fun raw(text: String, pkg: String = kutxa, key: String = "k") = RawNotification(pkg, "Kutxabank", text, postedAt = now, key = key)

    @Test fun nothing_is_read_without_consent_or_for_unselected_apps(): Unit = runBlocking {
        val s = service()
        s.handle(raw("Compra en SUPER PRUEBA por 10,00 EUR"))
        assertEquals(0, data.finance.observeTransactions().first().size)
        settings.setEnabled(true, now)
        s.handle(raw("Compra en SUPER PRUEBA por 10,00 EUR"))
        assertEquals("app no elegida", 0, data.finance.observeTransactions().first().size)
        settings.setPackage(kutxa, true)
        s.handle(raw("Compra en SUPER PRUEBA por 10,00 EUR"))
        assertEquals(1, data.finance.observeTransactions().first().size)
    }

    @Test fun consent_toggles_the_service_component(): Unit = runBlocking {
        val c = ComponentName(ctx, BankNotificationService::class.java)
        settings.setEnabled(true, now)
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, ctx.packageManager.getComponentEnabledSetting(c))
        assertTrue(settings.current().consentAt == now)
        settings.setEnabled(false)
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED, ctx.packageManager.getComponentEnabledSetting(c))
        assertEquals(null, settings.current().consentAt)
    }

    @Test fun codes_are_discarded_and_raw_text_is_never_stored(): Unit = runBlocking {
        settings.setEnabled(true, now); settings.setPackage(kutxa, true)
        val s = service()
        s.handle(raw("Tu código de verificación para la compra de 25,00 EUR es 482913", key = "otp"))
        assertEquals(0, data.finance.observeTransactions().first().size)
        assertEquals(1, settings.current().discardedSensitive)
        s.handle(raw("Compra con tarjeta 4111 1111 1111 1234 en BAR PRUEBA por 3,50 EUR", key = "card"))
        val tx = data.finance.observeTransactions().first().single()
        assertEquals(350L, tx.amountCents)
        // Nunca el número completo: como el aviso no venía enmascarado, no se guarda ni siquiera el final.
        assertEquals(null, tx.cardLast4)
        db.openHelper.readableDatabase.query("SELECT * FROM fin_transactions").use { c ->
            c.moveToFirst()
            for (i in 0 until c.columnCount) if (c.getType(i) == android.database.Cursor.FIELD_TYPE_STRING) {
                val v = c.getString(i)
                assertTrue("columna ${c.getColumnName(i)} contiene el número de tarjeta", !v.contains("4111"))
                assertTrue("columna ${c.getColumnName(i)} contiene el texto del aviso", !v.contains("Compra con tarjeta"))
            }
        }
        db.openHelper.readableDatabase.query("SELECT message FROM diagnostic_log").use { c ->
            while (c.moveToNext()) assertTrue(!c.getString(0).contains("BAR PRUEBA"))
        }
    }

    @Test fun repeated_notification_counts_once(): Unit = runBlocking {
        settings.setEnabled(true, now); settings.setPackage(kutxa, true)
        val before = settings.current().captured // los contadores se guardan entre pruebas
        val s = service()
        s.handle(raw("Compra en FARMACIA PRUEBA por 7,20 EUR", key = "same"))
        s.handle(raw("Compra en FARMACIA PRUEBA por 7,20 EUR", key = "same"))
        val l = data.finance.observeTransactions().first()
        assertEquals(1, l.size)
        assertEquals(TxStatus.CONFIRMED, l.single().status)
        assertEquals(before + 1, settings.current().captured)
    }
}
