package com.allthis.core.data

import androidx.test.core.app.ApplicationProvider
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.data.model.Vehicle
import com.allthis.core.data.model.VehicleLog
import com.allthis.core.data.model.VehicleLogKind
import com.allthis.core.database.AllThisDatabase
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
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Bloque A3: avisos escalonados de ITV y seguro con base de datos real en memoria. Datos ficticios. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class A3DataTest {
    private val zone = ZoneId.systemDefault()
    private val today = LocalDate.of(2027, 1, 10)
    private var now = today.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    private lateinit var db: AllThisDatabase
    private lateinit var data: AllThisData

    private val noScheduler = object : ReminderScheduler {
        override suspend fun scheduleEvent(eventId: Long) {}
        override suspend fun cancelEvent(eventId: Long, alertIds: List<Long>) {}
        override suspend fun scheduleTask(taskId: Long) {}
        override suspend fun cancelTask(taskId: Long) {}
        override suspend fun rescheduleAll() {}
        override fun canScheduleExact() = true
    }

    private fun at(ms: Long): LocalDateTime = Instant.ofEpochMilli(ms).atZone(zone).toLocalDateTime()
    private fun ms(d: LocalDateTime) = d.atZone(zone).toInstant().toEpochMilli()

    @Before fun setUp() {
        AllThisData.reset()
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        db = AllThisDatabase.inMemory(ctx)
        data = AllThisData.init(ctx, { noScheduler }, db) { now }
    }

    @After fun tearDown() { db.close(); AllThisData.reset() }

    @Test fun `la ITV avisa primero 6 meses antes y Hecho pasa a la siguiente etapa`(): Unit = runBlocking {
        val due = LocalDate.of(2027, 9, 30)
        val id = data.garage.saveVehicle(Vehicle(name = "Coche Prueba", itvDue = due))
        val taskId = data.garage.vehicle(id)!!.itvTaskId!!
        var t = data.tasks.get(taskId)!!
        assertEquals(ModuleIds.MOBILITY, t.ownerModule)
        assertEquals(LocalDate.of(2027, 3, 30).atTime(10, 0), at(t.dueAt!!))
        assertEquals("La ITV de Coche Prueba vence en 6 meses", t.title)
        assertTrue(t.notify)

        // Suena el aviso y el usuario pulsa «Hecho»: la misma tarea pasa a 3 meses antes.
        now = ms(LocalDate.of(2027, 3, 30).atTime(10, 1))
        data.tasks.setDone(taskId, true)
        t = data.tasks.get(taskId)!!
        assertFalse(t.done)
        assertEquals(LocalDate.of(2027, 6, 30).atTime(10, 0), at(t.dueAt!!))
        assertEquals("La ITV de Coche Prueba vence en 3 meses", t.title)
        assertEquals(taskId, data.garage.vehicle(id)!!.itvTaskId) // no se crean tareas nuevas
    }

    @Test fun `el trabajo periodico mueve las etapas pasadas sin atender`(): Unit = runBlocking {
        val due = LocalDate.of(2027, 9, 30)
        val id = data.garage.saveVehicle(Vehicle(name = "Moto", itvDue = due))
        val taskId = data.garage.vehicle(id)!!.itvTaskId!!
        // Pasan meses sin tocar el aviso: el 20 de septiembre toca el de 1 semana.
        now = ms(LocalDate.of(2027, 9, 20).atTime(12, 0))
        data.garage.refreshStages()
        val t = data.tasks.get(taskId)!!
        assertEquals(LocalDate.of(2027, 9, 23).atTime(10, 0), at(t.dueAt!!))
        assertEquals("La ITV de Moto vence en 1 semana", t.title)
    }

    @Test fun `en la ultima etapa Hecho la da por vista y queda hecha`(): Unit = runBlocking {
        val due = today.plusDays(1)
        val id = data.garage.saveVehicle(Vehicle(name = "Furgo", itvDue = due))
        val taskId = data.garage.vehicle(id)!!.itvTaskId!!
        assertEquals(due.atTime(10, 0), at(data.tasks.get(taskId)!!.dueAt!!)) // solo queda la del mismo día
        now = ms(due.atTime(10, 5))
        data.tasks.setDone(taskId, true)
        assertTrue(data.tasks.get(taskId)!!.done)
        data.garage.refreshStages() // no la resucita
        assertTrue(data.tasks.get(taskId)!!.done)
    }

    @Test fun `seguro desde un mes antes y una ITV pasada sigue a la vista sin sonar`(): Unit = runBlocking {
        val id = data.garage.saveVehicle(Vehicle(name = "Coche", insuranceRenewal = LocalDate.of(2027, 6, 1), itvDue = today.minusDays(3)))
        val v = data.garage.vehicle(id)!!
        val ins = data.tasks.get(v.insuranceTaskId!!)!!
        assertEquals(LocalDate.of(2027, 5, 1).atTime(10, 0), at(ins.dueAt!!))
        assertEquals("El seguro de Coche vence en 1 mes", ins.title)
        val itv = data.tasks.get(v.itvTaskId!!)!!
        assertFalse(itv.notify)
        assertTrue(itv.title.startsWith("La ITV de Coche: vencimiento el"))
    }

    @Test fun `apuntar la ITV pasada cambia la fecha y reinicia las etapas`(): Unit = runBlocking {
        val id = data.garage.saveVehicle(Vehicle(name = "Coche", itvDue = today.plusDays(20)))
        val taskId = data.garage.vehicle(id)!!.itvTaskId!!
        data.garage.saveLog(VehicleLog(vehicleId = id, kind = VehicleLogKind.ITV, date = today, nextDate = today.plusYears(2)), toFinance = false)
        val v = data.garage.vehicle(id)!!
        assertEquals(today.plusYears(2), v.itvDue)
        assertEquals(taskId, v.itvTaskId)
        assertEquals(today.plusYears(2).minusMonths(6).atTime(10, 0), at(data.tasks.get(taskId)!!.dueAt!!))
    }

    @Test fun `quitar la fecha borra el aviso`(): Unit = runBlocking {
        val id = data.garage.saveVehicle(Vehicle(name = "Coche", itvDue = today.plusDays(100)))
        val v = data.garage.vehicle(id)!!
        data.garage.saveVehicle(v.copy(itvDue = null))
        assertNull(data.garage.vehicle(id)!!.itvTaskId)
        assertNull(data.tasks.get(v.itvTaskId!!))
    }

    @Test fun `el mantenimiento por km se adelanta al acercarse a los km y solo una vez`(): Unit = runBlocking {
        val v = data.garage.saveVehicle(Vehicle(name = "Coche Prueba"))
        // Cambio de aceite a los 10 000 km: próximo a los 25 000 km o dentro de un año.
        val oil = data.garage.saveLog(VehicleLog(vehicleId = v, kind = VehicleLogKind.MAINTENANCE, title = "Aceite", date = today, odometerKm = 10_000, nextKm = 25_000, nextDate = today.plusYears(1)), toFinance = false)
        val taskId = data.garage.log(oil)!!.reminderTaskId!!
        assertTrue(data.tasks.get(taskId)!!.dueAt!! > now + 300L * 86_400_000)
        // Repostaje a 24 000 km: aún lejos (más de 500 km), no cambia.
        data.garage.saveLog(VehicleLog(vehicleId = v, kind = VehicleLogKind.FUEL, date = today, odometerKm = 24_000), toFinance = false)
        assertTrue(data.tasks.get(taskId)!!.dueAt!! > now + 300L * 86_400_000)
        // A 24 600 km (a menos de 500): el aviso pasa a ahora y suena.
        data.garage.saveLog(VehicleLog(vehicleId = v, kind = VehicleLogKind.FUEL, date = today, odometerKm = 24_600), toFinance = false)
        val t = data.tasks.get(taskId)!!
        assertEquals(now + 60_000, t.dueAt)
        assertTrue(t.notify)
        assertTrue(t.notes.contains("24600 km") && t.notes.contains("25000 km"))
        // Más tarde, otro repostaje no lo vuelve a mover (ya avisó).
        now += 3_600_000
        assertEquals(0, data.garage.checkKmDue(data.garage.vehicle(v)!!, 24_900))
    }

    @Test fun `solo cuenta el ultimo mantenimiento de cada tipo y se crea aviso si solo habia km`(): Unit = runBlocking {
        val v = data.garage.saveVehicle(Vehicle(name = "Coche Prueba"))
        val old = data.garage.saveLog(VehicleLog(vehicleId = v, kind = VehicleLogKind.MAINTENANCE, title = "Neumáticos", date = today.minusYears(3), odometerKm = 5_000, nextKm = 20_000), toFinance = false)
        val new = data.garage.saveLog(VehicleLog(vehicleId = v, kind = VehicleLogKind.MAINTENANCE, title = "Neumáticos", date = today.minusDays(5), odometerKm = 21_000, nextKm = 60_000), toFinance = false)
        assertNull(data.garage.log(new)!!.reminderTaskId)
        assertEquals(0, data.garage.checkKmDue(data.garage.vehicle(v)!!, 22_000))
        assertNull(data.garage.log(old)!!.reminderTaskId)
        // Al llegar cerca de los 60 000 km se crea el aviso del último cambio.
        assertEquals(1, data.garage.checkKmDue(data.garage.vehicle(v)!!, 59_700))
        val task = data.tasks.get(data.garage.log(new)!!.reminderTaskId!!)!!
        assertEquals(ModuleIds.MOBILITY, task.ownerModule)
        assertFalse(task.done)
    }
}
