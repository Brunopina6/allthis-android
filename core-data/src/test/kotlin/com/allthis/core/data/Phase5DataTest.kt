package com.allthis.core.data

import androidx.test.core.app.ApplicationProvider
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.data.model.FinTransaction
import com.allthis.core.data.model.Place
import com.allthis.core.data.model.PlaceTrigger
import com.allthis.core.data.model.TaskItem
import com.allthis.core.data.model.Vehicle
import com.allthis.core.data.model.VehicleLog
import com.allthis.core.data.model.VehicleLogKind
import com.allthis.core.data.repository.DataFetcher
import com.allthis.core.data.repository.SearchCategory
import com.allthis.core.database.AllThisDatabase
import com.allthis.core.finance.TxSource
import com.allthis.core.mobility.MineturParser
import com.allthis.core.mobility.Overpass
import com.allthis.core.mobility.LatLon
import com.allthis.core.mobility.PlaceKind
import com.allthis.core.security.InsecureTestWrapper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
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
import java.io.IOException
import java.io.InputStream
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Fase 5: lugares, garaje, compra y movilidad con base de datos real en memoria.
 * Los datos de red son FICHEROS FICTICIOS con el formato documentado (sin Internet en las pruebas).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Phase5DataTest {
    private val zone = ZoneId.systemDefault()
    private var now = LocalDateTime.of(2026, 12, 15, 12, 0).atZone(zone).toInstant().toEpochMilli()
    private lateinit var db: AllThisDatabase
    private lateinit var data: AllThisData
    private var fetches = 0
    private var offline = false
    private val failing = mutableSetOf<String>()
    private val asked = mutableListOf<String>()

    private val noScheduler = object : ReminderScheduler {
        override suspend fun scheduleEvent(eventId: Long) {}
        override suspend fun cancelEvent(eventId: Long, alertIds: List<Long>) {}
        override suspend fun scheduleTask(taskId: Long) {}
        override suspend fun cancelTask(taskId: Long) {}
        override suspend fun rescheduleAll() {}
        override fun canScheduleExact() = true
    }

    private val fakeNet = object : DataFetcher {
        private fun res(name: String): InputStream { fetches++; if (offline) throw java.net.UnknownHostException("sin red"); return javaClass.classLoader!!.getResourceAsStream(name) }
        private fun check(url: String) { asked += url; if (url in failing) throw java.io.IOException("El servicio respondió 503") }
        override fun get(url: String) = check(url).let { res("minetur_ficticio.json") }
        override fun postForm(url: String, field: String, value: String) = check(url).let { res("overpass_ficticio.json") }
    }

    @Before fun setUp() {
        AllThisData.reset()
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        java.io.File(ctx.cacheDir, "mobility").deleteRecursively()
        db = AllThisDatabase.inMemory(ctx)
        data = AllThisData.init(ctx, { noScheduler }, db) { now }
        data.keyWrapper = InsecureTestWrapper(5)
        data.dataFetcher = fakeNet
        runBlocking { data.finance.ensureCategories() }
    }

    @After fun tearDown() { db.close(); AllThisData.reset() }

    // ---------------- Compra
    @Test fun `la lista no duplica productos y marcar comprado es explícito`(): Unit = runBlocking {
        data.shopping.addText("Leche x2, pan, plátanos")
        data.shopping.addText("leche x3")
        val list = data.shopping.observeList().first()
        assertEquals(3, list.size)
        assertTrue(list.first { it.productKey.startsWith("leche") }.quantity.contains("3"))
        assertTrue(list.none { it.purchased })
        // Consultar la lista (como hace la notificación al salir de casa) no cambia nada.
        repeat(3) { data.shopping.pending(); data.shopping.pendingCount() }
        assertEquals(3, data.shopping.pendingCount())
        val pan = list.first { it.name.lowercase().startsWith("pan") }
        data.shopping.setPurchased(pan.id, true)
        assertEquals(2, data.shopping.pendingCount())
        // Retirar comprados archiva (no borra): sigue sirviendo para el historial.
        assertEquals(1, data.shopping.clearPurchased())
        assertEquals(2, data.shopping.observeList().first().size)
        assertEquals(3, db.shoppingDao().all().size)
    }

    // ---------------- Garaje
    @Test fun `el repostaje se enlaza al gasto del banco sin duplicarlo y la ITV crea un aviso de Movilidad`(): Unit = runBlocking {
        val today = LocalDate.of(2026, 12, 15)
        val v = data.garage.saveVehicle(Vehicle(name = "Coche Prueba", itvDue = today.plusDays(60), insuranceRenewal = today.plusDays(90), odometerKm = 10_000))
        val vehicle = data.garage.vehicle(v)!!
        val itv = data.tasks.get(vehicle.itvTaskId!!)!!
        assertEquals(ModuleIds.MOBILITY, itv.ownerModule)
        assertTrue(itv.title.contains("ITV"))
        assertNotNull(vehicle.insuranceTaskId)

        // El banco ya registró el cargo de la gasolinera.
        val bankTx = data.finance.save(FinTransaction(amountCents = 6_000, merchant = "GASOLINERA PRUEBA", categoryKey = "gasolineras",
            occurredAt = LocalDateTime.of(2026, 12, 15, 9, 0).atZone(zone).toInstant().toEpochMilli(), source = TxSource.NOTIFICATION), userCategory = false)
        val logId = data.garage.saveLog(VehicleLog(vehicleId = v, kind = VehicleLogKind.FUEL, date = today, odometerKm = 10_500, quantity = 38.5, amountCents = 6_000, fullTank = true, placeName = "Gasolinera Prueba"), toFinance = true)
        assertEquals(bankTx, data.garage.log(logId)!!.transactionId)
        assertEquals(1, data.finance.observeTransactions().first().count { it.amountCents == 6_000L })
        assertEquals(10_500, data.garage.vehicle(v)!!.odometerKm)

        // Sin gasto previo: se crea uno nuevo, con origen «Garaje».
        val l2 = data.garage.saveLog(VehicleLog(vehicleId = v, kind = VehicleLogKind.MAINTENANCE, title = "oil", date = today, odometerKm = 10_500, amountCents = 9_000, placeName = "Taller Prueba"), toFinance = true)
        val tx = data.finance.transaction(data.garage.log(l2)!!.transactionId!!)!!
        assertEquals(TxSource.VEHICLE, tx.source)
        assertEquals("transporte", tx.categoryKey)
        // El mantenimiento calcula el próximo y crea su recordatorio.
        val log = data.garage.log(l2)!!
        assertEquals(today.plusMonths(12), log.nextDate)
        assertEquals(25_500, log.nextKm)
        assertEquals(ModuleIds.MOBILITY, data.tasks.get(log.reminderTaskId!!)!!.ownerModule)

        // Borrar el vehículo quita sus recordatorios pero conserva los gastos en Finanzas.
        data.garage.deleteVehicle(v)
        assertNull(data.tasks.get(itv.id))
        assertNotNull(data.finance.transaction(tx.id))
    }

    // ---------------- Lugares
    @Test fun `los recordatorios por lugar avisan una vez por hora y nunca se completan solos`(): Unit = runBlocking {
        val home = data.places.save(Place(name = "Casa Prueba", kind = PlaceKind.HOME, position = LatLon(43.26, -2.93), radiusMeters = 150))
        val other = data.places.save(Place(name = "Casa nueva", kind = PlaceKind.HOME, position = LatLon(43.27, -2.94)))
        // Solo puede haber un domicilio: el anterior pasa a «Otro», no se borra.
        assertEquals(PlaceKind.OTHER, data.places.place(home)!!.kind)
        assertEquals(other, data.places.home()!!.id)

        val t = data.places.saveReminder(TaskItem(title = "Sacar la basura"), other, PlaceTrigger.LEAVE)
        val plan = data.places.fencePlan(leaveHomeAlert = false)
        assertEquals(1, plan.size); assertTrue(plan[0].exit); assertFalse(plan[0].enter)

        assertTrue(data.places.onTransition(other, enter = true).isEmpty())
        assertEquals(listOf(t), data.places.onTransition(other, enter = false).map { it.id })
        now += 10 * 60_000
        assertTrue("no se repite antes de una hora", data.places.onTransition(other, enter = false).isEmpty())
        now += 60 * 60_000
        assertEquals(1, data.places.onTransition(other, enter = false).size)
        assertFalse(data.tasks.get(t)!!.done)

        // Con el aviso de «salir de casa» el domicilio también vigila la salida.
        assertTrue(data.places.fencePlan(leaveHomeAlert = true).any { it.placeId == other && it.exit })
        // Borrar el lugar conserva el recordatorio como recordatorio normal.
        data.places.delete(other)
        val kept = data.tasks.get(t)!!
        assertNull(kept.placeId)
        assertEquals("Sacar la basura", kept.title)
    }

    // ---------------- Gasolineras y recarga
    @Test fun `precios oficiales con caché de 30 minutos y copia antigua sin conexión`(): Unit = runBlocking {
        val first = data.mobility.fuel()
        assertFalse(first.fromCache); assertNull(first.error)
        assertEquals(1, fetches)
        assertTrue(first.snapshot.stations.size >= 4)
        now += 10 * 60_000
        assertTrue(data.mobility.fuel().fromCache)
        assertEquals("sin volver a descargar antes de 30 min", 1, fetches)
        now += 40 * 60_000
        offline = true
        val old = data.mobility.fuel()
        assertTrue(old.stale); assertNotNull(old.error)
        assertEquals("los precios antiguos se muestran con su fecha original", first.downloadedAt, old.downloadedAt)
        assertEquals(first.snapshot.stations.size, old.snapshot.stations.size)
    }

    @Test fun `favoritas guardan el historial de precios`(): Unit = runBlocking {
        val st = data.mobility.fuel().snapshot.stations.first()
        data.mobility.setFavorite("FUEL", st.id, st.displayName, st.address, st.position, true)
        val product = st.prices.keys.first()
        assertEquals(1, data.mobility.priceHistory(st.id, product).size)
        assertEquals(1, data.mobility.observeFavorites().first().size)
    }

    @Test fun `puntos de recarga desde OpenStreetMap y error claro sin conexión`(): Unit = runBlocking {
        val r = data.mobility.chargers(LatLon(43.263, -2.935), 5.0)
        assertTrue(r.points.isNotEmpty()); assertNull(r.error)
        offline = true
        val e = data.mobility.chargers(LatLon(40.0, -3.0), 5.0)
        assertTrue(e.points.isEmpty()); assertEquals("Sin conexión a Internet", e.error)
    }

    @Test fun `si la dirección actual del Ministerio u Overpass fallan se usa la siguiente`(): Unit = runBlocking {
        failing += MineturParser.URL_ALL
        val f = data.mobility.fuel(force = true)
        assertNull(f.error); assertTrue(f.snapshot.stations.isNotEmpty())
        assertEquals(listOf(MineturParser.URL_ALL, MineturParser.URL_ALL_OLD), asked.toList())
        asked.clear(); failing.clear(); failing += Overpass.URL
        val c = data.mobility.chargers(LatLon(43.263, -2.935), 5.0, force = true)
        assertNull(c.error); assertTrue(c.points.isNotEmpty()); assertEquals(Overpass.SERVERS.take(2), asked.toList())
        failing += MineturParser.URLS
        assertEquals("El servicio está saturado o en mantenimiento", data.mobility.fuel(force = true).error)
    }

    @Test fun `Overpass saturado, se reintenta y si no responde se muestran los puntos guardados de la zona`(): Unit = runBlocking {
        data.mobility.chargerBackoffMs = longArrayOf(0, 0, 0)
        val ok = data.mobility.chargers(LatLon(43.263, -2.935), 5.0)
        assertTrue(ok.points.isNotEmpty())
        asked.clear(); failing += Overpass.SERVERS
        // Otra búsqueda dentro de la misma zona (no está en memoria): se lee lo guardado en el móvil.
        val saved = data.mobility.chargers(LatLon(43.264, -2.936), 4.0, force = true)
        assertEquals("3 rondas por los 3 servidores", 9, asked.size)
        assertEquals(ok.points.size, saved.points.size); assertNotNull(saved.error); assertTrue(saved.fromCache)
        // Fuera de la zona guardada no se inventa nada.
        val far = data.mobility.chargers(LatLon(40.0, -3.0), 5.0, force = true)
        assertTrue(far.points.isEmpty()); assertNotNull(far.error)
    }

    // ---------------- Buscador y demo
    @Test fun `buscador encuentra vehículos y la compra, y la demo se elimina por completo`(): Unit = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        data.searchIndexer.start(scope)
        data.demo5.seed()
        var found = false
        repeat(50) {
            if (!found) {
                delay(100)
                val r = data.search.search("coche ejemplo")
                found = !r.groups[SearchCategory.MOBILITY].isNullOrEmpty()
            }
        }
        assertTrue(found)
        assertFalse(data.search.search("detergente").groups[SearchCategory.SHOPPING].isNullOrEmpty())
        assertTrue(data.garage.observeVehicles().first().all { it.isDemo })
        data.demo5.removeDemo()
        assertTrue(data.garage.observeVehicles().first().isEmpty())
        assertTrue(data.shopping.observeList().first().isEmpty())
        assertTrue("sin recordatorios de demo huérfanos", data.tasks.allRaw().none { it.ownerModule == ModuleIds.MOBILITY })
        scope.cancel()
    }
}
