package com.allthis.core.bank

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import com.allthis.core.data.AllThisData
import com.allthis.core.data.ReminderScheduler
import com.allthis.core.data.repository.IngestResult
import com.allthis.core.database.AllThisDatabase
import com.allthis.core.finance.ParsedOperation
import com.allthis.core.finance.RawNotification
import com.allthis.core.finance.TxStatus
import com.allthis.core.finance.TxType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** 0.9.5: aviso de «gasto anotado», preselección de apps conocidas. Avisos FICTICIOS (comercios «Prueba»). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CaptureNoticeTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private lateinit var db: AllThisDatabase
    private lateinit var data: AllThisData
    private lateinit var settings: BankNotificationSettings
    private val now = 1_790_000_000_000L
    private val wallet = "com.google.android.apps.walletnfcrel"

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
        shadowOf(ctx as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        settings = BankNotificationSettings(ctx)
        settings.setEnabled(true, now)
        settings.setNotifyCaptured(true)
        settings.setPackage(wallet, true)
    }

    @After fun tearDown() = runBlocking {
        settings.setPackage(wallet, false); settings.setEnabled(false)
        db.close(); AllThisData.reset()
    }

    private fun op(merchant: String?, status: TxStatus = TxStatus.CONFIRMED, type: TxType = TxType.EXPENSE) =
        ParsedOperation(480, "EUR", merchant, type, status, null, now, wallet, "google_wallet", "f")

    private fun posted() = shadowOf(ctx.getSystemService(NotificationManager::class.java)).allNotifications

    @Test fun texts_say_what_was_saved_and_hide_details_when_protected() {
        val saved = IngestResult.Saved(1, TxStatus.CONFIRMED)
        val (t, x) = CaptureNotifier.texts(op("Cafetería Prueba"), saved, hidden = false)!!
        assertTrue(t, t.startsWith("Gasto anotado: 4,80") && t.endsWith("· Cafetería Prueba"))
        assertTrue(x.contains("gráficos"))
        assertTrue(CaptureNotifier.texts(op(null, TxStatus.REVIEW), IngestResult.Saved(1, TxStatus.REVIEW), false)!!.second.contains("comercio"))
        assertTrue(CaptureNotifier.texts(op("Prueba"), IngestResult.PossibleDuplicate(2, 1), false)!!.first.contains("repetida"))
        assertTrue(CaptureNotifier.texts(op("Prueba", type = TxType.INCOME), saved, false)!!.first.startsWith("Ingreso anotado"))
        val hidden = CaptureNotifier.texts(op("Cafetería Prueba"), saved, hidden = true)!!
        assertTrue("sin importe ni comercio", !hidden.first.contains("4,80") && !hidden.second.contains("Prueba"))
        assertNull(CaptureNotifier.texts(op("Prueba"), IngestResult.Repeated(1), false))
    }

    @Test fun a_captured_payment_posts_one_quiet_notice(): Unit = runBlocking {
        val s = Robolectric.setupService(BankNotificationService::class.java)
        val n = RawNotification(wallet, "Cafetería Prueba", "4,80 € con Visa •••• 9876", postedAt = now, key = "w1")
        s.handle(n)
        assertEquals(1, posted().size)
        val notice = posted().single()
        assertTrue(notice.extras.getCharSequence(NotificationCompat.EXTRA_TITLE).toString().contains("Cafetería Prueba"))
        // El mismo aviso repetido no vuelve a avisar.
        s.handle(n)
        assertEquals(1, posted().size)
    }

    @Test fun no_notice_when_the_user_turns_it_off(): Unit = runBlocking {
        settings.setNotifyCaptured(false)
        Robolectric.setupService(BankNotificationService::class.java)
            .handle(RawNotification(wallet, "Cafetería Prueba", "4,80 € con Visa •••• 9876", postedAt = now, key = "w2"))
        assertEquals(0, posted().size)
        assertEquals(1, data.finance.observeTransactions().first().size)
    }

    @Test fun known_apps_are_preselected_only_if_none_was_chosen(): Unit = runBlocking {
        settings.current().packages.forEach { settings.setPackage(it, false) }
        val apps = listOf(InstalledApp(wallet, "Google Wallet", "Google Wallet"), InstalledApp("com.example.notes", "Notas", null))
        assertEquals(listOf("Google Wallet"), settings.preselectKnownApps(apps))
        assertEquals(setOf(wallet), settings.current().packages)
        assertEquals("ya había una elegida: no se toca", emptyList<String>(), settings.preselectKnownApps(apps))
    }
}
