package com.allthis.core.location

import android.app.Notification
import android.app.NotificationManager
import android.bluetooth.BluetoothDevice
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.data.AllThisData
import com.allthis.core.data.ReminderScheduler
import com.allthis.core.data.model.ParkingSource
import com.allthis.core.database.AllThisDatabase
import com.allthis.core.mobility.LatLon
import com.allthis.core.notifications.AllThisNotifications
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

/** 0.9.21 · Bluetooth del coche: elección, receptor activado solo cuando hace falta, evento sin ubicación y notificación. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CarBluetoothTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private lateinit var db: AllThisDatabase
    private lateinit var data: AllThisData
    private val now = LocalDateTime.of(2026, 12, 15, 18, 32).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val nm get() = ctx.getSystemService(NotificationManager::class.java)
    private val receiver get() = ComponentName(ctx, CarBluetoothReceiver::class.java)
    private val noScheduler = object : ReminderScheduler {
        override suspend fun scheduleEvent(eventId: Long) {}
        override suspend fun cancelEvent(eventId: Long, alertIds: List<Long>) {}
        override suspend fun scheduleTask(taskId: Long) {}
        override suspend fun cancelTask(taskId: Long) {}
        override suspend fun rescheduleAll() {}
        override fun canScheduleExact() = true
    }

    @Before fun setUp() {
        AllThisData.reset()
        db = AllThisDatabase.inMemory(ctx)
        data = AllThisData.init(ctx, { noScheduler }, db) { now }
        shadowOf(ctx.applicationContext as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        CarBluetooth.setSelected(ctx, emptyList())
        nm.cancelAll()
    }

    @After fun tearDown() {
        CarBluetooth.setSelected(ctx, emptyList()); CarBluetooth.setAutoParking(ctx, true); CarBluetooth.setAutoTrips(ctx, true)
        db.close(); AllThisData.reset()
    }

    private fun state() = ctx.packageManager.getComponentEnabledSetting(receiver)

    @Test fun `el receptor solo se activa con un coche elegido y algo que detectar`() {
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED, state())
        CarBluetooth.setSelected(ctx, listOf(CarDevice("00:11:22:33:44:55", "Coche | prueba")))
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, state())
        assertTrue(CarBluetooth.isCar(ctx, "00:11:22:33:44:55"))
        assertTrue(CarBluetooth.isCar(ctx, "00:11:22:33:44:55".lowercase()))
        assertFalse(CarBluetooth.isCar(ctx, "AA:BB:CC:DD:EE:FF"))
        assertFalse(CarBluetooth.isCar(ctx, null))
        assertEquals("Coche   prueba", CarBluetooth.selected(ctx).single().name)
        CarBluetooth.setAutoParking(ctx, false); CarBluetooth.setAutoTrips(ctx, false)
        assertEquals("sin nada que detectar se apaga", PackageManager.COMPONENT_ENABLED_STATE_DISABLED, state())
        CarBluetooth.setAutoTrips(ctx, true)
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, state())
    }

    @Test fun `un dispositivo que no es el coche no guarda nada`(): Unit = runBlocking {
        CarBluetooth.setSelected(ctx, listOf(CarDevice("00:11:22:33:44:55", "Coche")))
        val other = ctx.getSystemService(android.bluetooth.BluetoothManager::class.java).adapter.getRemoteDevice("AA:BB:CC:DD:EE:FF")
        CarBluetoothReceiver().onReceive(ctx, Intent(BluetoothDevice.ACTION_ACL_DISCONNECTED).putExtra(BluetoothDevice.EXTRA_DEVICE, other))
        CarBluetoothReceiver().onReceive(ctx, Intent("otra.accion"))
        assertTrue(data.carLog.parkings().isEmpty())
    }

    @Test fun `sin permiso de ubicacion se guarda la hora y la notificacion lo dice`(): Unit = runBlocking {
        CarBluetooth.setSelected(ctx, listOf(CarDevice("00:11:22:33:44:55", "Coche")))
        CarEvents.onConnected(ctx, now - 20 * 60_000L)
        CarEvents.onDisconnected(ctx, now)
        val p = data.carLog.current()!!
        assertNull(p.position)
        assertEquals(ParkingSource.BLUETOOTH, p.source)
        assertEquals(now, p.at)
        assertFalse(data.carLog.drives().single().drive.isOpen)
        val n: Notification = shadowOf(nm).getNotification(CarEvents.NOTIFICATION_PARKED)!!
        assertEquals("Aparcado a las 18:32, sin ubicación", n.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertTrue(n.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("Guardar aquí"))
        assertEquals(AllThisNotifications.CHANNEL_QUIET, n.channelId)
        // Al volver a conectar el coche el aviso se retira y el aparcamiento queda en el historial.
        CarEvents.onConnected(ctx, now + 3_600_000L)
        assertNull(shadowOf(nm).getNotification(CarEvents.NOTIFICATION_PARKED))
        assertTrue(data.carLog.parkings().single().done)
    }

    @Test fun `con ubicacion la notificacion ofrece ver el mapa y respeta el modulo protegido`(): Unit = runBlocking {
        val ok = CarEvents.notifyParked(ctx, now, LatLon(43.26, -2.93), "Calle Prueba 1, Bilbao")
        assertTrue(ok)
        var n = shadowOf(nm).getNotification(CarEvents.NOTIFICATION_PARKED)!!
        assertEquals("Aparcado en Calle Prueba 1, Bilbao", n.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals("Ver en el mapa", n.actions.single().title.toString())
        data.security.setModuleProtected(ModuleIds.PARKING, true)
        CarEvents.notifyParked(ctx, now, LatLon(43.26, -2.93), "Calle Prueba 1, Bilbao")
        n = shadowOf(nm).getNotification(CarEvents.NOTIFICATION_PARKED)!!
        assertEquals("Aviso protegido", n.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertTrue(n.actions.isNullOrEmpty())
        data.security.setModuleProtected(ModuleIds.PARKING, false)
    }

    @Test fun `un modulo desactivado no registra nada`(): Unit = runBlocking {
        data.prefs.setModuleEnabled(ModuleIds.PARKING, false)
        data.prefs.setModuleEnabled(ModuleIds.DRIVES, false)
        CarEvents.onConnected(ctx, now - 60_000L)
        CarEvents.onDisconnected(ctx, now)
        assertTrue(data.carLog.parkings().isEmpty())
        assertTrue(data.carLog.drives().isEmpty())
        data.prefs.setModuleEnabled(ModuleIds.PARKING, true)
        data.prefs.setModuleEnabled(ModuleIds.DRIVES, true)
    }
}
