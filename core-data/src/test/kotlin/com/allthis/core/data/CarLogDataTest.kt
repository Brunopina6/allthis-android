package com.allthis.core.data

import androidx.test.core.app.ApplicationProvider
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.data.model.DriveEntry
import com.allthis.core.data.model.ParkingSource
import com.allthis.core.data.model.Vehicle
import com.allthis.core.data.repository.SearchCategory
import com.allthis.core.database.AllThisDatabase
import com.allthis.core.mobility.LatLon
import com.allthis.core.organize.DistanceSource
import com.allthis.core.organize.Drive
import com.allthis.core.organize.DrivePurpose
import com.allthis.core.organize.Drives
import kotlinx.coroutines.flow.first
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
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId

/** 0.9.21 · Mi garaje: aparcamiento, parquímetro y trayectos con base de datos real en memoria. Datos ficticios. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CarLogDataTest {
    private val zone = ZoneId.systemDefault()
    private val today = LocalDate.of(2026, 12, 15)
    private var now = today.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    private lateinit var db: AllThisDatabase
    private lateinit var data: AllThisData
    private val car get() = data.carLog

    private val scheduler = object : ReminderScheduler {
        override suspend fun scheduleEvent(eventId: Long) {}
        override suspend fun cancelEvent(eventId: Long, alertIds: List<Long>) {}
        override suspend fun scheduleTask(taskId: Long) {}
        override suspend fun cancelTask(taskId: Long) {}
        override suspend fun rescheduleAll() {}
        override fun canScheduleExact() = true
    }

    private val plaza = LatLon(43.2610, -2.9390)
    private val office = LatLon(43.3000, -2.9800)

    @Before fun setUp() {
        AllThisData.reset()
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        db = AllThisDatabase.inMemory(ctx)
        data = AllThisData.init(ctx, { scheduler }, db) { now }
    }

    @After fun tearDown() { db.close(); AllThisData.reset() }

    private fun ms(t: LocalDateTime) = t.atZone(zone).toInstant().toEpochMilli()

    @Test fun `guardar aqui y el anterior pasa al historial sin borrarse`(): Unit = runBlocking {
        val first = car.park(now - 3_600_000, plaza, 15, ParkingSource.MANUAL)
        val second = car.park(now, office, 8, ParkingSource.MANUAL)
        val all = car.parkings()
        assertEquals(listOf(second, first), all.map { it.id })
        assertTrue(car.parking(first)!!.done)
        assertEquals(second, car.current()!!.id)
        val p = car.current()!!
        assertEquals(office.lat, p.position!!.lat, 1e-6)
        assertEquals(8, p.accuracyMeters)
        // Nota, dirección y foto se guardan sin tocar la ubicación.
        car.update(p.copy(note = "Planta -2, plaza 47", photo = "parking/1.jpg"))
        car.setAddress(p.id, "Calle Mayor 3")
        val after = car.parking(p.id)!!
        assertEquals("Planta -2, plaza 47", after.note)
        assertEquals("parking/1.jpg", after.photo)
        assertEquals("Calle Mayor 3", after.address)
        assertEquals(office.lon, after.position!!.lon, 1e-6)
        car.delete(first)
        assertNull(car.parking(first))
    }

    @Test fun `parquimetro crea un aviso con duenio antes de que se acabe y se quita al recoger el coche`(): Unit = runBlocking {
        val id = car.park(now, plaza, null, ParkingSource.MANUAL)
        car.setMeter(id, 60, 10)
        val p = car.parking(id)!!
        assertEquals(now + 60 * 60_000L, p.meterEndsAt)
        val rec = data.records.get(id)!!
        val task = data.tasks.get(rec.reminderTaskId!!)!!
        assertEquals(ModuleIds.PARKING, task.ownerModule)
        assertEquals(now + 50 * 60_000L, task.dueAt)
        assertEquals("Parquímetro: quedan 10 min", task.title)
        // Datos no válidos: no se guarda nada.
        assertTrue(runCatching { car.setMeter(id, 30, 30) }.isFailure)
        assertEquals(now + 60 * 60_000L, car.parking(id)!!.meterEndsAt)
        // Recoger el coche quita el aviso.
        car.pickUp(id)
        assertNull(data.records.get(id)!!.reminderTaskId)
        assertNull(data.tasks.get(task.id))
    }

    @Test fun `quitar el parquimetro borra su aviso`(): Unit = runBlocking {
        val id = car.park(now, plaza, null, ParkingSource.MANUAL)
        car.setMeter(id, 30, 5)
        val task = data.records.get(id)!!.reminderTaskId!!
        car.setMeter(id, null)
        assertNull(car.parking(id)!!.meterEndsAt)
        assertNull(data.records.get(id)!!.reminderTaskId)
        assertNull(data.tasks.get(task))
    }

    @Test fun `bluetooth conectar y desconectar crea trayecto con distancia aproximada y aparcamiento`(): Unit = runBlocking {
        data.garage.saveVehicle(Vehicle(name = "Mi coche"))
        val parkedBefore = car.park(now - 7_200_000, office, null, ParkingSource.MANUAL)
        val start = now
        val c = car.onCarConnected(start, office, autoTrips = true)
        assertEquals("al arrancar, el aparcamiento anterior queda como recogido", parkedBefore, c.pickedUpId)
        assertTrue(car.parking(parkedBefore)!!.done)
        val open = car.drives().single()
        assertTrue(open.drive.isOpen)
        assertTrue(open.drive.auto)
        assertEquals("Mi coche", open.drive.vehicle)
        assertNotNull(open.vehicleId)

        now = start + 25 * 60_000L
        val d = car.onCarDisconnected(now, plaza, 10, autoParking = true, autoTrips = true)
        val closed = car.drives().single { it.id == open.id }.drive
        assertFalse(closed.isOpen)
        assertEquals(DistanceSource.STRAIGHT_LINE, closed.source)
        assertEquals(Drives.straightLineMeters(office, plaza), closed.meters)
        assertEquals(25L, Drives.minutes(closed, LocalDateTime.now()))
        val parking = car.parking(d.parkingId!!)!!
        assertEquals(ParkingSource.BLUETOOTH, parking.source)
        assertEquals(now, parking.at)
        assertFalse(parking.done)
    }

    @Test fun `sin ubicacion se guarda igual la hora y un corte corto del bluetooth continua el trayecto`(): Unit = runBlocking {
        car.onCarConnected(now, null, autoTrips = true)
        now += 10 * 60_000L
        val first = car.onCarDisconnected(now, null, null, autoParking = true, autoTrips = true)
        val p = car.parking(first.parkingId!!)!!
        assertNull(p.position)
        assertEquals(DistanceSource.NONE, car.drives().single().drive.source)
        // Segunda desconexión casi a la vez (otro dispositivo del mismo coche): no hay segundo aparcamiento, se completa el primero.
        val dup = car.onCarDisconnected(now + 30_000, plaza, 20, autoParking = true, autoTrips = true)
        assertEquals(first.parkingId, dup.parkingId)
        assertEquals(1, car.parkings().size)
        assertNotNull(car.parking(first.parkingId!!)!!.position)
        // Se reconecta al minuto: sigue el mismo trayecto (no se crea otro ni se borra nada).
        now += 60_000L
        val again = car.onCarConnected(now, null, autoTrips = true)
        assertTrue(again.resumed)
        assertEquals(1, car.drives().size)
        assertTrue(car.drives().single().drive.isOpen)
        assertTrue("el aparcamiento de ese corte queda recogido, no borrado", car.parking(first.parkingId!!)!!.done)
        // Ya con tiempo: otro trayecto.
        now += 20 * 60_000L
        car.onCarDisconnected(now, null, null, autoParking = false, autoTrips = true)
        now += 10 * 60_000L
        assertFalse(car.onCarConnected(now, null, autoTrips = true).resumed)
        assertEquals(2, car.drives().size)
    }

    @Test fun `con la deteccion de trayectos apagada solo se guarda el aparcamiento`(): Unit = runBlocking {
        car.onCarConnected(now, plaza, autoTrips = false)
        val e = car.onCarDisconnected(now + 60_000, plaza, 5, autoParking = true, autoTrips = false)
        assertTrue(car.drives().isEmpty())
        assertNotNull(e.parkingId)
        assertNull(e.driveId)
    }

    @Test fun `trayectos a mano validados resumen del mes y precio por km`(): Unit = runBlocking {
        val day = today.minusDays(2)
        val odo = Drive(day.atTime(8, 0), day.atTime(8, 40), DrivePurpose.WORK, 24_000, DistanceSource.ODOMETER, odoStartMeters = 1_000_000, odoEndMeters = 1_024_000)
        val id = car.saveDrive(DriveEntry(0, odo))
        car.saveDrive(DriveEntry(0, Drive(day.atTime(18, 0), day.atTime(18, 30), DrivePurpose.PERSONAL, 12_500, DistanceSource.TYPED, note = "Cine")))
        // Un cuentakilómetros al revés no se guarda.
        assertTrue(runCatching { car.saveDrive(DriveEntry(0, odo.copy(odoStartMeters = 2_000_000))) }.isFailure)
        assertEquals(2, car.drives().size)
        car.setPrice(260)
        assertEquals(260L, car.observePrice().first())
        val month = Drives.month(car.drives().map { it.drive }, YearMonth.from(day), car.price())
        assertEquals(24_000L, month.workMeters)
        assertEquals(12_500L, month.personalMeters)
        assertEquals(624L, month.workCostCents)
        // Cambiar a personal desde la lista.
        car.setPurpose(id, DrivePurpose.PERSONAL)
        assertEquals(DrivePurpose.PERSONAL, car.drives().single { it.id == id }.drive.purpose)
        assertEquals(1_000_000L, car.drives().single { it.id == id }.drive.odoStartMeters)
        assertTrue(runCatching { car.setPrice(0) }.isFailure)
        car.setPrice(null)
        assertNull(car.price())
        car.deleteDrive(id)
        assertEquals(1, car.drives().size)
    }

    @Test fun `ni el aparcamiento ni los trayectos entran en el buscador y los ejemplos se borran solos`(): Unit = runBlocking {
        car.park(now, plaza, null, ParkingSource.MANUAL)
        car.update(car.current()!!.copy(note = "Planta azul"))
        car.saveDrive(DriveEntry(0, Drive(today.atTime(9, 0), today.atTime(9, 30), note = "Reunion azul", meters = 1000, source = DistanceSource.TYPED)))
        data.demoRecords.seed()
        // El ejemplo no aparta el aparcamiento del usuario.
        assertFalse(car.parkings().first { !it.isDemo }.done)
        assertTrue(car.parkings().any { it.isDemo })
        assertTrue(car.drives().any { it.isDemo })
        // El parquímetro de ejemplo no programa avisos.
        assertTrue(data.records.byModule(ModuleIds.PARKING).filter { it.isDemo }.all { it.reminderTaskId == null })
        // Un registro que sí se indexa sirve de testigo: cuando aparece, el índice ya está al día.
        data.records.save(com.allthis.core.data.model.LifeRecord(kind = com.allthis.core.data.model.RecordKind.LENT, title = "Paraguas azul"))
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO)
        data.searchIndexer.start(scope)
        var hits = 0
        repeat(60) { if (hits == 0) { kotlinx.coroutines.delay(50); hits = data.search.search("azul").total } }
        assertEquals(listOf(ModuleIds.LENT), data.search.search("azul").groups[SearchCategory.RECORDS]!!.map { it.kind })
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        data.demoRecords.removeDemo()
        assertTrue(car.parkings().none { it.isDemo })
        assertTrue(car.drives().none { it.isDemo })
        assertEquals(1, car.parkings().size)
        assertEquals(1, car.drives().size)
    }
}
