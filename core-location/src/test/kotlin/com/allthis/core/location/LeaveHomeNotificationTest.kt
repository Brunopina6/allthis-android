package com.allthis.core.location

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.data.AllThisData
import com.allthis.core.data.ReminderScheduler
import com.allthis.core.data.model.Place
import com.allthis.core.data.model.PlaceTrigger
import com.allthis.core.data.model.TaskItem
import com.allthis.core.database.AllThisDatabase
import com.allthis.core.mobility.LatLon
import com.allthis.core.mobility.PlaceKind
import com.allthis.core.notifications.AllThisNotifications
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Aviso al salir de casa y recordatorios por ubicación (NODE-LOC). Lugares y productos ficticios.
 * Regla clave: abrir o recibir el aviso de la compra NUNCA marca, archiva ni borra productos.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LeaveHomeNotificationTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private lateinit var db: AllThisDatabase
    private lateinit var data: AllThisData
    private var now = LocalDateTime.of(2026, 12, 15, 18, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val nm get() = ctx.getSystemService(NotificationManager::class.java)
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
        data.security.setModuleProtected(ModuleIds.SHOPPING, false)
        data.mobilityPrefs.setLeaveHomeAlert(true)
        data.mobilityPrefs.markLeaveNotified(0)
        shadowOf(ctx.applicationContext as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        nm.cancelAll()
    }

    @After fun tearDown(): Unit = runBlocking {
        data.security.setModuleProtected(ModuleIds.SHOPPING, false); data.mobilityPrefs.setLeaveHomeAlert(false)
        db.close(); AllThisData.reset()
    }

    private fun shown(): Notification? = shadowOf(nm).getNotification(PlaceEvents.NOTIFICATION_LEAVE_HOME)

    @Test fun `al salir de casa avisa de la compra sin acciones y sin tocar la lista`(): Unit = runBlocking {
        val home = data.places.save(Place(name = "Casa Prueba", kind = PlaceKind.HOME, position = LatLon(43.26, -2.93)))
        data.shopping.addText("Leche, pan, huevos")
        val before = db.shoppingDao().all()

        PlaceEvents.onTransition(ctx, home, enter = false)
        val n = assertNotNull(shown()).let { shown()!! }
        assertTrue(n.extras.getCharSequence(Notification.EXTRA_TITLE).toString().contains("3 productos"))
        assertTrue(n.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("Leche"))
        assertTrue("sin botones que modifiquen la lista", n.actions.isNullOrEmpty())
        assertEquals(listOf(ModuleIds.SHOPPING), n.extras.getStringArray(AllThisNotifications.EXTRA_MODULES)?.toList())
        // Abrir la notificación solo lanza la app en la lista de la compra.
        val intent = shadowOf(n.contentIntent).savedIntent
        assertEquals(ModuleIds.SHOPPING, intent.getStringExtra("com.allthis.OPEN_MODULE"))
        assertTrue(shadowOf(n.contentIntent).isActivityIntent)
        assertEquals("la lista queda exactamente igual", before, db.shoppingDao().all())

        // No se repite en 3 horas.
        nm.cancelAll(); now += 60 * 60_000
        PlaceEvents.onTransition(ctx, home, enter = false)
        assertNull(shown())
        // Entrar en casa no avisa de la compra.
        now += 4 * 60 * 60_000
        PlaceEvents.onTransition(ctx, home, enter = true)
        assertNull(shown())
    }

    @Test fun `sin productos pendientes, de noche o con el aviso apagado no se molesta`(): Unit = runBlocking {
        val home = data.places.save(Place(name = "Casa Prueba", kind = PlaceKind.HOME, position = LatLon(43.26, -2.93)))
        PlaceEvents.onTransition(ctx, home, enter = false)
        assertNull("lista vacía", shown())
        data.shopping.addText("Pan")
        now = LocalDateTime.of(2026, 12, 15, 23, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        PlaceEvents.onTransition(ctx, home, enter = false)
        assertNull("horas de descanso", shown())
        now = LocalDateTime.of(2026, 12, 16, 10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        data.mobilityPrefs.setLeaveHomeAlert(false)
        PlaceEvents.onTransition(ctx, home, enter = false)
        assertNull("aviso desactivado", shown())
    }

    @Test fun `con la compra protegida el aviso no muestra productos`(): Unit = runBlocking {
        val home = data.places.save(Place(name = "Casa Prueba", kind = PlaceKind.HOME, position = LatLon(43.26, -2.93)))
        data.shopping.addText("Regalo sorpresa")
        data.security.setModuleProtected(ModuleIds.SHOPPING, true)
        PlaceEvents.onTransition(ctx, home, enter = false)
        val n = shown()!!
        assertFalse(n.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("Regalo"))
        assertFalse(n.extras.getCharSequence(Notification.EXTRA_TITLE).toString().contains("Regalo"))
    }

    @Test fun `un recordatorio al llegar avisa con el nombre del lugar y sigue pendiente`(): Unit = runBlocking {
        val shop = data.places.save(Place(name = "Ferretería Prueba", kind = PlaceKind.SHOP, position = LatLon(43.25, -2.92)))
        val t = data.places.saveReminder(TaskItem(title = "Comprar tornillos"), shop, PlaceTrigger.ARRIVE)
        PlaceEvents.onTransition(ctx, shop, enter = true)
        val n = shadowOf(nm).allNotifications.firstOrNull { it.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() == "Comprar tornillos" }
        assertNotNull(n)
        assertTrue(n!!.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("Al llegar a Ferretería Prueba"))
        assertFalse(data.tasks.get(t)!!.done)
    }
}
