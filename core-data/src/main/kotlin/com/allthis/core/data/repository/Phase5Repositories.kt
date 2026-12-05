package com.allthis.core.data.repository

import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.data.Clock
import com.allthis.core.data.model.FinTransaction
import com.allthis.core.data.model.MobFavorite
import com.allthis.core.data.model.Place
import com.allthis.core.data.model.PlaceTrigger
import com.allthis.core.data.model.ShoppingItem
import com.allthis.core.data.model.TaskItem
import com.allthis.core.data.model.TaskKind
import com.allthis.core.data.model.Vehicle
import com.allthis.core.data.model.VehicleLog
import com.allthis.core.data.model.VehicleLogKind
import com.allthis.core.data.model.localDay
import com.allthis.core.data.model.toEntity
import com.allthis.core.data.model.toModel
import com.allthis.core.database.dao.GarageDao
import com.allthis.core.database.dao.PlaceDao
import com.allthis.core.database.dao.ShoppingDao
import com.allthis.core.database.entity.MobFavoriteEntity
import com.allthis.core.database.entity.MobPriceEntity
import com.allthis.core.database.entity.PlaceEntity
import com.allthis.core.database.entity.ShoppingItemEntity
import com.allthis.core.finance.Money
import com.allthis.core.finance.TxSource
import com.allthis.core.finance.TxType
import com.allthis.core.mobility.ChargingPoint
import com.allthis.core.mobility.Economy
import com.allthis.core.mobility.FencePlanner
import com.allthis.core.mobility.FenceSpec
import com.allthis.core.mobility.FillUp
import com.allthis.core.mobility.FuelEconomy
import com.allthis.core.mobility.FuelSnapshot
import com.allthis.core.mobility.LatLon
import com.allthis.core.mobility.Maintenance
import com.allthis.core.mobility.MineturParser
import com.allthis.core.mobility.Overpass
import com.allthis.core.mobility.PlaceKind
import com.allthis.core.mobility.PlaceReminderRule
import com.allthis.core.mobility.PlaceSpec
import com.allthis.core.shopping.Aisle
import com.allthis.core.shopping.Estimate
import com.allthis.core.shopping.KnownPrice
import com.allthis.core.shopping.Purchase
import com.allthis.core.shopping.ShoppingEstimate
import com.allthis.core.shopping.ShoppingSuggestions
import com.allthis.core.shopping.ShoppingText
import com.allthis.core.shopping.Suggestion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import com.allthis.core.organize.Expiry
import com.allthis.core.organize.ExpiryPlans
import com.allthis.core.organize.ExpiryStage
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

// =====================================================================================================
// NODE-LOC · Lugares y recordatorios por ubicación
// =====================================================================================================

class PlaceRepository(
    private val dao: PlaceDao,
    private val tasks: TaskRepository,
    private val clock: Clock,
    private val diagnostics: DiagnosticsRepository,
) {
    /** Cambia cuando hay que revisar las geovallas registradas (lugares o recordatorios por ubicación). */
    private val _fencesChanged = MutableStateFlow(0L)
    val fencesChanged: StateFlow<Long> = _fencesChanged
    fun touchFences() { _fencesChanged.value = _fencesChanged.value + 1 }

    fun observePlaces(): Flow<List<Place>> = dao.observe().map { l -> l.map { it.toModel() } }
    suspend fun places(): List<Place> = dao.all().map { it.toModel() }
    suspend fun place(id: Long): Place? = dao.get(id)?.toModel()
    suspend fun home(): Place? = dao.home()?.toModel()

    suspend fun save(p: Place): Long {
        val now = clock.now()
        val prev = if (p.id != 0L) dao.get(p.id) else null
        // Solo puede haber un domicilio: el anterior pasa a «Otro» (no se borra).
        if (p.kind == PlaceKind.HOME) dao.all().filter { it.kind == "HOME" && it.id != p.id }.forEach { dao.upsert(it.copy(kind = "OTHER", updatedAt = now)) }
        val e = PlaceEntity(p.id, p.name.trim().ifBlank { p.kind.label }, p.kind.name, p.position.lat, p.position.lon, p.radiusMeters.coerceIn(FencePlanner.MIN_RADIUS, FencePlanner.MAX_RADIUS), p.isDemo, prev?.createdAt ?: now, now)
        val id = dao.upsert(e).let { if (p.id != 0L) p.id else it }
        diagnostics.log("NODE-LOC", "INFO", if (prev == null) "place created #$id kind=${p.kind}" else "place updated #$id")
        touchFences()
        return id
    }

    /** Borra el lugar (acción del usuario). Sus recordatorios se conservan como recordatorios normales. */
    suspend fun delete(id: Long) {
        dao.detachTasks(id); dao.delete(id)
        diagnostics.log("NODE-LOC", "INFO", "place deleted #$id")
        touchFences()
    }

    fun observePlaceTasks(): Flow<List<TaskItem>> = dao.observePendingPlaceTasks().map { l -> l.map { it.toModel() } }

    /** Geovallas necesarias ahora mismo. */
    suspend fun fencePlan(leaveHomeAlert: Boolean): List<FenceSpec> {
        val specs = places().map { PlaceSpec(it.id, it.kind, it.position, it.radiusMeters) }
        val triggers = dao.pendingPlaceTasks().filter { it.placeTrigger != null }.groupBy { it.placeId!! }.mapValues { (_, l) -> l.mapNotNull { it.placeTrigger }.toSet() }
        return FencePlanner.plan(specs, leaveHomeAlert, triggers)
    }

    /**
     * Android avisó de que se entró o salió de [placeId]. Devuelve los recordatorios que deben avisar ahora
     * (y los marca para no repetirlos en una hora). No completa ni modifica ninguna tarea.
     */
    suspend fun onTransition(placeId: Long, enter: Boolean): List<TaskItem> {
        val now = clock.now()
        val due = dao.pendingPlaceTasks().filter { it.placeId == placeId && PlaceReminderRule.shouldFire(it.placeTrigger, enter, it.placeFiredAt, now) }
        due.forEach { dao.markPlaceFired(it.id, now) }
        return due.map { it.toModel() }
    }

    /** Crea o actualiza un recordatorio por ubicación (reutiliza las tareas: aparece en Recordatorios). */
    suspend fun saveReminder(task: TaskItem, placeId: Long, trigger: PlaceTrigger): Long {
        val id = tasks.save(task.copy(placeId = placeId, placeTrigger = trigger, kind = TaskKind.REMINDER, notify = task.dueAt != null && task.notify))
        touchFences()
        return id
    }
}

// =====================================================================================================
// NODE-MOV · Gasolineras, puntos de recarga y favoritos
// =====================================================================================================

/** Acceso a la red aislado para poder probar sin Internet. */
interface DataFetcher {
    fun get(url: String): InputStream
    fun postForm(url: String, field: String, value: String): InputStream
}

class HttpDataFetcher(private val userAgent: String) : DataFetcher {
    private fun open(url: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000; readTimeout = 60_000
        setRequestProperty("User-Agent", userAgent)
        setRequestProperty("Accept", "application/json")
        setRequestProperty("Accept-Encoding", "gzip")
    }

    private fun body(c: HttpURLConnection): InputStream {
        val code = c.responseCode
        if (code !in 200..299) { c.disconnect(); throw java.io.IOException("El servicio respondió $code") }
        return if (c.contentEncoding.equals("gzip", ignoreCase = true)) GZIPInputStream(c.inputStream) else c.inputStream
    }

    override fun get(url: String): InputStream = body(open(url))

    override fun postForm(url: String, field: String, value: String): InputStream {
        val c = open(url)
        c.requestMethod = "POST"; c.doOutput = true
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
        c.outputStream.use { it.write("$field=${URLEncoder.encode(value, "UTF-8")}".toByteArray()) }
        return body(c)
    }
}

data class FuelData(val snapshot: FuelSnapshot, val downloadedAt: Long, val fromCache: Boolean, val stale: Boolean, val error: String? = null)
data class ChargerData(val points: List<ChargingPoint>, val downloadedAt: Long, val fromCache: Boolean, val error: String? = null)

class MobilityRepository(
    private val cacheDir: File,
    private val dao: GarageDao,
    private val clock: Clock,
    private val diagnostics: DiagnosticsRepository,
    private val fetcher: () -> DataFetcher,
) {
    private val fuelFile get() = File(cacheDir, "mobility/minetur.json.gz")
    private val lock = Mutex()
    @Volatile private var fuelMemory: FuelData? = null
    private val chargerMemory = HashMap<String, ChargerData>()

    /**
     * Precios oficiales de todas las gasolineras de España. Se descargan como mucho cada 30 minutos (el Ministerio
     * los actualiza varias veces al día). Sin conexión se usa la última descarga indicando su fecha: un precio
     * antiguo nunca se presenta como actual.
     */
    suspend fun fuel(force: Boolean = false): FuelData = lock.withLock {
        withContext(Dispatchers.IO) {
            val now = clock.now()
            val mem = fuelMemory ?: readFuelCache()
            if (!force && mem != null && now - mem.downloadedAt < FRESH_MS) return@withContext mem.copy(fromCache = true, stale = false).also { fuelMemory = it }
            try {
                val tmp = File(fuelFile.parentFile, "minetur.tmp").apply { parentFile?.mkdirs() }
                // El Ministerio cambió de dirección: se prueba la actual y, si falla, la antigua.
                var last: Exception? = null
                var found: FuelSnapshot? = null
                for (url in MineturParser.URLS) {
                    try {
                        fetcher().get(url).use { input -> GZIPOutputStream(tmp.outputStream()).use { input.copyTo(it) } }
                        val s = GZIPInputStream(tmp.inputStream()).reader(Charsets.UTF_8).use { MineturParser.parse(it) }
                        if (!s.ok || s.stations.isEmpty()) throw java.io.IOException("Respuesta sin estaciones")
                        found = s; break
                    } catch (e: Exception) { last = e }
                }
                val snap = found ?: throw (last ?: java.io.IOException("Sin servidores"))
                tmp.renameTo(fuelFile) || run { tmp.copyTo(fuelFile, overwrite = true); tmp.delete() }
                fuelFile.setLastModified(now)
                diagnostics.log("NODE-MOV", "INFO", "fuel downloaded stations=${snap.stations.size}")
                FuelData(snap, now, fromCache = false, stale = false).also { fuelMemory = it; recordFavoritePrices(it) }
            } catch (e: Exception) {
                diagnostics.log("NODE-MOV", "WARN", "fuel download failed ${e.javaClass.simpleName}")
                mem?.copy(fromCache = true, stale = true, error = message(e)) ?: FuelData(FuelSnapshot("", emptyList(), false), 0, fromCache = false, stale = true, error = message(e))
            }
        }
    }

    private fun readFuelCache(): FuelData? = runCatching {
        if (!fuelFile.exists()) return null
        val snap = GZIPInputStream(fuelFile.inputStream()).reader(Charsets.UTF_8).use { MineturParser.parse(it) }
        FuelData(snap, fuelFile.lastModified(), fromCache = true, stale = clock.now() - fuelFile.lastModified() > FRESH_MS)
    }.getOrNull()

    /**
     * Puntos de recarga cercanos (OpenStreetMap, vía Overpass). Se guardan una hora por zona para no repetir consultas.
     * Los servidores públicos de Overpass se saturan a menudo (502/504 al instante): se reintenta con esperas crecientes
     * y, si aun así no responden, se muestran los últimos puntos descargados de esa zona (guardados en el móvil) con su fecha.
     */
    suspend fun chargers(center: LatLon, radiusKm: Double, force: Boolean = false): ChargerData = withContext(Dispatchers.IO) {
        val key = String.format(java.util.Locale.US, "%.2f,%.2f,%d", center.lat, center.lon, radiusKm.toInt())
        val now = clock.now()
        val cached = synchronized(chargerMemory) { chargerMemory[key] } ?: readChargerCache(center, radiusKm)
        if (!force && cached != null && now - cached.downloadedAt < 60 * 60_000L) return@withContext cached.copy(fromCache = true)
        try {
            val query = Overpass.chargersQuery(center, (radiusKm * 1000).toInt())
            var last: Exception? = null
            var raw: String? = null
            var found: List<ChargingPoint>? = null
            attempts@ for (wait in chargerBackoffMs) {
                if (wait > 0) kotlinx.coroutines.delay(wait)
                for (url in Overpass.SERVERS) {
                    try {
                        val text = fetcher().postForm(url, "data", query).reader(Charsets.UTF_8).use { it.readText() }
                        found = Overpass.parse(text.reader()); raw = text
                        break@attempts
                    } catch (e: Exception) { last = e }
                }
                // Sin Internet no tiene sentido esperar.
                if (last is java.net.UnknownHostException || last is java.net.ConnectException) break
            }
            val pts = found ?: throw (last ?: java.io.IOException("Sin servidores"))
            diagnostics.log("NODE-MOV", "INFO", "chargers downloaded count=${pts.size}")
            raw?.let { writeChargerCache(center, radiusKm, it) }
            ChargerData(pts, now, fromCache = false).also { synchronized(chargerMemory) { chargerMemory[key] = it } }
        } catch (e: Exception) {
            diagnostics.log("NODE-MOV", "WARN", "chargers download failed ${e.javaClass.simpleName}")
            cached?.copy(fromCache = true, error = message(e)) ?: ChargerData(emptyList(), 0, fromCache = false, error = message(e))
        }
    }

    /** Esperas entre rondas; las pruebas las ponen a 0. */
    internal var chargerBackoffMs: LongArray = CHARGER_BACKOFF_MS

    private val chargerDir get() = File(cacheDir, "mobility/chargers")

    /** Guarda la última respuesta de cada zona (centro y radio en el nombre). Como mucho [CHARGER_FILES] zonas. */
    private fun writeChargerCache(center: LatLon, radiusKm: Double, json: String) = runCatching {
        chargerDir.mkdirs()
        val name = String.format(java.util.Locale.US, "%.4f_%.4f_%.1f.json.gz", center.lat, center.lon, radiusKm)
        java.util.zip.GZIPOutputStream(File(chargerDir, name).outputStream()).writer(Charsets.UTF_8).use { it.write(json) }
        chargerDir.listFiles().orEmpty().sortedByDescending { it.lastModified() }.drop(CHARGER_FILES).forEach { it.delete() }
    }

    /** Zona guardada que cubre la búsqueda (su círculo contiene el actual), la más reciente. */
    private fun readChargerCache(center: LatLon, radiusKm: Double): ChargerData? = runCatching {
        chargerDir.listFiles().orEmpty().mapNotNull { f ->
            val p = f.name.removeSuffix(".json.gz").split('_')
            val c = LatLon(p.getOrNull(0)?.toDoubleOrNull() ?: return@mapNotNull null, p.getOrNull(1)?.toDoubleOrNull() ?: return@mapNotNull null)
            val r = p.getOrNull(2)?.toDoubleOrNull() ?: return@mapNotNull null
            f.takeIf { com.allthis.core.mobility.Geo.distanceMeters(c, center) / 1000 + radiusKm <= r + 0.5 }
        }.maxByOrNull { it.lastModified() }?.let { f ->
            val pts = GZIPInputStream(f.inputStream()).reader(Charsets.UTF_8).use { Overpass.parse(it) }
            ChargerData(pts, f.lastModified(), fromCache = true)
        }
    }.getOrNull()

    private fun message(e: Exception) = when (e) {
        is java.net.UnknownHostException, is java.net.ConnectException -> "Sin conexión a Internet"
        is java.net.SocketTimeoutException -> "El servicio tarda demasiado en responder"
        else -> if (e.message.orEmpty().matches(Regex("El servicio respondió 50[234]"))) "El servicio está saturado o en mantenimiento" else e.message?.takeIf { it.startsWith("El servicio") || it.startsWith("Respuesta") } ?: "No se pudieron descargar los datos"
    }

    // ---- favoritos e historial de precios
    fun observeFavorites(): Flow<List<MobFavorite>> = dao.observeFavorites().map { l -> l.map { it.toModel() } }

    suspend fun setFavorite(kind: String, externalId: String, name: String, address: String, position: LatLon, favorite: Boolean) {
        if (favorite) {
            dao.insertFavorite(MobFavoriteEntity(0, kind, externalId, name, address, position.lat, position.lon, clock.now()))
            fuelMemory?.let { recordFavoritePrices(it) }
        } else dao.deleteFavorite(kind, externalId)
    }

    /** Guarda el precio del día de las gasolineras favoritas: así se puede ver cómo evoluciona. */
    private suspend fun recordFavoritePrices(d: FuelData) {
        val favs = dao.favorites().filter { it.kind == "FUEL" }.map { it.externalId }.toSet()
        if (favs.isEmpty()) return
        val day = localDay(d.downloadedAt).toString()
        val rows = d.snapshot.stations.filter { it.id in favs }.flatMap { s -> s.prices.map { (p, v) -> MobPriceEntity(0, "FUEL", s.id, p, v, day, "MINETUR") } }
        if (rows.isNotEmpty()) dao.insertPrices(rows)
    }

    suspend fun priceHistory(stationId: String, product: String): List<Pair<LocalDate, Long>> =
        dao.priceHistory("FUEL", stationId, product).map { LocalDate.parse(it.observedOn) to it.priceMilli }

    suspend fun recordUserPrice(kind: String, externalId: String, product: String, priceMilli: Long, day: LocalDate) =
        dao.insertPrices(listOf(MobPriceEntity(0, kind, externalId, product, priceMilli, day.toString(), "USER")))

    companion object {
        const val FRESH_MS = 30 * 60_000L
        /** Esperas antes de cada ronda de servidores (Overpass responde 502 al instante cuando está lleno). */
        val CHARGER_BACKOFF_MS = longArrayOf(0, 3_000, 8_000, 15_000)
        const val CHARGER_FILES = 20
    }
}

// =====================================================================================================
// NODE-MOV · Mi garaje (vehículos, repostajes, ITV, seguros y mantenimiento)
// =====================================================================================================

class GarageRepository(
    private val dao: GarageDao,
    private val tasks: TaskRepository,
    private val finance: FinanceRepository,
    private val clock: Clock,
    private val diagnostics: DiagnosticsRepository,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    companion object { /** Margen con el que se avisa antes de llegar a los km del próximo mantenimiento. */ const val KM_MARGIN = 500 }

    fun observeVehicles(): Flow<List<Vehicle>> = dao.observeVehicles().map { l -> l.map { it.toModel() } }
    fun observeLogs(): Flow<List<VehicleLog>> = dao.observeLogs().map { l -> l.map { it.toModel() } }
    suspend fun vehicle(id: Long): Vehicle? = dao.vehicle(id)?.toModel()
    suspend fun logsOf(id: Long): List<VehicleLog> = dao.logsOf(id).map { it.toModel() }
    suspend fun log(id: Long): VehicleLog? = dao.log(id)?.toModel()

    private fun at10(d: LocalDate) = d.atTime(LocalTime.of(10, 0)).atZone(zone).toInstant().toEpochMilli()

    /** Recordatorio de garaje (ITV, seguro, mantenimiento): tarea del nodo de recordatorios con dueño «Movilidad». */
    private suspend fun syncReminder(existing: Long?, day: LocalDate?, daysBefore: Int, title: String, notes: String, demo: Boolean): Long? {
        if (day == null) { existing?.let { tasks.delete(it) }; return null }
        val due = at10(day.minusDays(daysBefore.toLong()))
        val prev = existing?.let { tasks.get(it) }
        return tasks.save((prev ?: TaskItem(title = "", kind = TaskKind.REMINDER)).copy(
            title = title, notes = notes, dueAt = due, hasTime = true, notify = due > clock.now(), done = false,
            ownerModule = ModuleIds.MOBILITY, isDemo = demo, masked = false,
        ))
    }

    /**
     * A3: aviso escalonado de una caducidad (ITV, seguro). Un solo recordatorio que se coloca en la siguiente etapa
     * (6 meses, 3, 2, 1, 15 días, 1 semana, 2 días, 1 día y el mismo día, a las 10:00). Si ya no queda ninguna etapa,
     * queda el recordatorio del día del vencimiento (pasado y sin sonar) para que siga a la vista hasta que se resuelva.
     */
    private suspend fun syncStaged(existing: Long?, due: LocalDate?, stages: List<ExpiryStage>, what: String, notes: String, demo: Boolean): Long? {
        if (due == null) { existing?.let { tasks.delete(it) }; return null }
        val now = clock.now()
        val next = Expiry.next(due, java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDateTime(), stages)
        val dueAt = next?.at?.atZone(zone)?.toInstant()?.toEpochMilli() ?: at10(due)
        val title = if (next == null) "$what: vencimiento el ${fmt(due)}" else "$what vence ${next.stage.label}"
        val prev = existing?.let { tasks.get(it) }
        return tasks.save((prev ?: TaskItem(title = "", kind = TaskKind.REMINDER)).copy(
            title = title, notes = notes, dueAt = dueAt, hasTime = true, notify = dueAt > now, done = false,
            ownerModule = ModuleIds.MOBILITY, isDemo = demo, masked = false,
        ))
    }

    private suspend fun syncExpiries(v: Vehicle, prevItv: Long?, prevIns: Long?): Pair<Long?, Long?> {
        val itv = syncStaged(prevItv, v.itvDue, ExpiryPlans.ITV, "La ITV de ${v.title}", "Vence el ${fmt(v.itvDue)}. Pide cita con antelación.", v.isDemo)
        val ins = syncStaged(prevIns, v.insuranceRenewal, ExpiryPlans.RENEWAL, "El seguro de ${v.title}",
            listOfNotNull("Vence el ${fmt(v.insuranceRenewal)}", v.insurer.ifBlank { null }, v.insuranceCents?.let { Money.format(it) }).joinToString(" · "), v.isDemo)
        return itv to ins
    }

    /** «Hecho» en el aviso de una etapa: queda visto y se programa la siguiente etapa (si queda alguna). */
    suspend fun onTaskDone(taskId: Long): Boolean {
        val e = dao.vehicles().firstOrNull { it.itvTaskId == taskId || it.insuranceTaskId == taskId } ?: return false
        val v = e.toModel()
        val isItv = e.itvTaskId == taskId
        val stages = if (isItv) ExpiryPlans.ITV else ExpiryPlans.RENEWAL
        val due = if (isItv) v.itvDue else v.insuranceRenewal
        if (due == null || Expiry.next(due, java.time.Instant.ofEpochMilli(clock.now()).atZone(zone).toLocalDateTime(), stages) == null) return true
        val (itv, ins) = syncExpiries(v, if (isItv) taskId else null, if (isItv) null else taskId)
        if ((if (isItv) itv else ins) != taskId) dao.upsertVehicle(v.copy(itvTaskId = itv, insuranceTaskId = ins).toEntity(e.createdAt, clock.now()))
        diagnostics.log("NODE-MOV", "INFO", "expiry stage advanced #${v.id}")
        return true
    }

    /**
     * Red de seguridad (trabajo periódico): un aviso cuya etapa ya pasó sin tocarlo se mueve a la siguiente.
     * Los que el usuario dio por hechos en la última etapa se respetan.
     */
    private suspend fun isStale(id: Long?, now: Long) = id != null && tasks.get(id)?.let { !it.done && (it.dueAt ?: 0) < now } == true

    suspend fun refreshStages() {
        val now = clock.now()
        for (e in dao.vehicles()) {
            if (e.archived) continue
            if (isStale(e.itvTaskId, now) || isStale(e.insuranceTaskId, now)) {
                val v = e.toModel()
                val (itv, ins) = syncExpiries(v, e.itvTaskId, e.insuranceTaskId)
                if (itv != e.itvTaskId || ins != e.insuranceTaskId) dao.upsertVehicle(v.copy(itvTaskId = itv, insuranceTaskId = ins).toEntity(e.createdAt, now))
            }
        }
    }

    suspend fun saveVehicle(v: Vehicle): Long {
        val now = clock.now()
        val prev = if (v.id != 0L) dao.vehicle(v.id) else null
        val (itvTask, insTask) = syncExpiries(v, prev?.itvTaskId, prev?.insuranceTaskId)
        val e = v.copy(itvTaskId = itvTask, insuranceTaskId = insTask).toEntity(prev?.createdAt ?: now, now)
        val id = dao.upsertVehicle(e).let { if (v.id != 0L) v.id else it }
        diagnostics.log("NODE-MOV", "INFO", if (prev == null) "vehicle created #$id" else "vehicle updated #$id")
        return id
    }

    /** Borra el vehículo y su historial (acción del usuario). Los gastos ya pasados a Finanzas se conservan allí. */
    suspend fun deleteVehicle(id: Long) {
        val v = dao.vehicle(id) ?: return
        listOfNotNull(v.itvTaskId, v.insuranceTaskId).forEach { tasks.delete(it) }
        dao.logsOf(id).mapNotNull { it.reminderTaskId }.forEach { tasks.delete(it) }
        dao.deleteVehicle(id)
        diagnostics.log("NODE-MOV", "INFO", "vehicle deleted #$id")
    }

    /**
     * Guarda un repostaje, recarga o mantenimiento. Si tiene importe y [toFinance], se registra en Finanzas;
     * si ya existe ese gasto (p. ej. detectado por el aviso del banco) se ENLAZA en vez de duplicarlo.
     */
    suspend fun saveLog(l: VehicleLog, toFinance: Boolean): Long {
        val now = clock.now()
        val prev = if (l.id != 0L) dao.log(l.id) else null
        val v = dao.vehicle(l.vehicleId)?.toModel() ?: error("Vehículo inexistente")
        var log = l
        // Próximo mantenimiento: por defecto, el intervalo orientativo del tipo.
        if (l.kind == VehicleLogKind.MAINTENANCE && l.nextDate == null && l.nextKm == null) {
            Maintenance.of(l.title)?.let { t -> val d = Maintenance.nextDue(t, l.date, l.odometerKm); log = log.copy(nextDate = d.date, nextKm = d.km) }
        }
        val label = maintenanceLabel(log)
        val reminder = if (log.kind in setOf(VehicleLogKind.MAINTENANCE, VehicleLogKind.REPAIR) && log.nextDate != null)
            syncReminder(prev?.reminderTaskId, log.nextDate, 7, "$label · ${v.title}", listOfNotNull("Próximo: ${fmt(log.nextDate)}", log.nextKm?.let { "o a los $it km" }).joinToString(" "), log.isDemo)
        else { prev?.reminderTaskId?.let { tasks.delete(it) }; null }
        var txId = log.transactionId ?: prev?.transactionId
        if (toFinance && txId == null && (log.amountCents ?: 0) > 0) {
            val occurred = log.date.atTime(LocalTime.NOON).atZone(zone).toInstant().toEpochMilli()
            val merchant = log.placeName.ifBlank { "${log.kind.label} · ${v.title}" }
            txId = finance.findMatchingTransaction(log.amountCents!!, occurred, merchant)?.id
                ?: finance.save(FinTransaction(
                    amountCents = log.amountCents, type = TxType.EXPENSE, merchant = merchant,
                    categoryKey = if (log.kind == VehicleLogKind.FUEL || log.kind == VehicleLogKind.CHARGE) "gasolineras" else "transporte",
                    note = listOfNotNull(v.title, log.quantity?.let { q -> "%.2f %s".format(java.util.Locale.forLanguageTag("es-ES"), q, if (log.kind == VehicleLogKind.CHARGE) "kWh" else "L") }).joinToString(" · "),
                    occurredAt = occurred, source = TxSource.VEHICLE, isDemo = log.isDemo,
                ))
        }
        val id = dao.upsertLog(log.copy(reminderTaskId = reminder, transactionId = txId).toEntity(prev?.createdAt ?: now, now)).let { if (l.id != 0L) l.id else it }
        // El cuentakilómetros del vehículo avanza con el dato más alto registrado.
        if (log.odometerKm != null && (v.odometerKm ?: 0) < log.odometerKm) dao.upsertVehicle(dao.vehicle(v.id)!!.copy(odometerKm = log.odometerKm, updatedAt = now))
        log.odometerKm?.let { km -> checkKmDue(v, km) }
        if (log.kind == VehicleLogKind.ITV && log.nextDate != null) saveVehicle(v.copy(itvDue = log.nextDate))
        diagnostics.log("NODE-MOV", "INFO", "vehicle log saved #$id kind=${log.kind}")
        return id
    }

    /**
     * A3: mantenimiento por kilómetros. Si el cuentakilómetros llega a menos de [KM_MARGIN] km del «próximo a los X km»
     * de un mantenimiento (solo el último de cada tipo), su recordatorio se adelanta a ahora, una sola vez.
     * Si no tenía recordatorio (solo por km), se crea. Devuelve cuántos avisos se han adelantado.
     */
    suspend fun checkKmDue(v: Vehicle, km: Int): Int {
        val now = clock.now()
        val latest = dao.logsOf(v.id).map { it.toModel() }
            .filter { it.kind in setOf(VehicleLogKind.MAINTENANCE, VehicleLogKind.REPAIR) }
            .groupBy { maintenanceLabel(it).lowercase() }
            .mapNotNull { (_, l) -> l.maxWithOrNull(compareBy<VehicleLog>({ it.date }, { it.id })) }
            .filter { it.nextKm != null && km >= it.nextKm - KM_MARGIN }
        var moved = 0
        for (l in latest) {
            val prev = l.reminderTaskId?.let { tasks.get(it) }
            if (prev != null && (prev.done || (prev.dueAt ?: 0) <= now)) continue
            val title = "${maintenanceLabel(l)} · ${v.title}"
            val notes = "Llevas $km km; toca a los ${l.nextKm} km" + (l.nextDate?.let { " o el ${fmt(it)}" } ?: "") + "."
            val id = tasks.save((prev ?: TaskItem(title = "", kind = TaskKind.REMINDER)).copy(
                title = title, notes = notes, dueAt = now + 60_000, hasTime = true, notify = !l.isDemo, done = false,
                ownerModule = ModuleIds.MOBILITY, isDemo = l.isDemo, masked = false,
            ))
            if (prev == null) dao.upsertLog(l.copy(reminderTaskId = id).toEntity(dao.log(l.id)?.createdAt ?: now, now))
            moved++
        }
        if (moved > 0) diagnostics.log("NODE-MOV", "INFO", "km reminders moved: $moved")
        return moved
    }

    suspend fun deleteLog(id: Long) {
        dao.log(id)?.reminderTaskId?.let { tasks.delete(it) }
        dao.deleteLog(id)
    }

    fun maintenanceLabel(l: VehicleLog) = if (l.kind == VehicleLogKind.MAINTENANCE) Maintenance.of(l.title)?.takeIf { it.key != "custom" }?.label ?: l.title.ifBlank { "Mantenimiento" } else l.title.ifBlank { l.kind.label }

    /** Consumo real (lleno a lleno) y gasto. */
    fun economy(logs: List<VehicleLog>, electric: Boolean): Economy = FuelEconomy.compute(
        logs.filter { it.kind == if (electric) VehicleLogKind.CHARGE else VehicleLogKind.FUEL }
            .map { FillUp(it.date, it.odometerKm, it.quantity ?: 0.0, it.amountCents, it.fullTank) },
    )

    private fun fmt(d: LocalDate?) = d?.let { "${it.dayOfMonth}/${it.monthValue}/${it.year}" } ?: ""
}

// =====================================================================================================
// NODE-SHP · Lista de la compra inteligente
// =====================================================================================================

class ShoppingRepository(
    private val dao: ShoppingDao,
    private val finance: FinanceRepository,
    private val clock: Clock,
    private val diagnostics: DiagnosticsRepository,
) {
    fun observeList(): Flow<List<ShoppingItem>> = dao.observeList().map { l -> l.map { it.toModel() } }
    suspend fun pendingCount(): Int = dao.pendingCount()
    suspend fun pending(): List<ShoppingItem> = dao.pending().map { it.toModel() }

    /** Añade uno o varios productos escritos o dictados. Si ya está pendiente, no se duplica (se actualiza la cantidad). */
    suspend fun addText(text: String, demo: Boolean = false): List<Long> = ShoppingText.parseMany(text).map { p ->
        val key = ShoppingText.key(p.name)
        val now = clock.now()
        val existing = dao.pendingByKey(key)
        if (existing != null) {
            if (p.quantity.isNotBlank() && p.quantity != existing.quantity) dao.upsert(existing.copy(quantity = p.quantity, updatedAt = now))
            existing.id
        } else dao.upsert(ShoppingItemEntity(0, p.name, key, p.quantity, Aisle.guess(p.name).name, "", false, null, false, 0, demo, now, now))
    }.also { diagnostics.log("NODE-SHP", "INFO", "items added count=${it.size}") }

    suspend fun update(i: ShoppingItem) {
        val prev = dao.get(i.id) ?: return
        dao.upsert(prev.copy(name = i.name.trim(), productKey = ShoppingText.key(i.name), quantity = i.quantity.trim(), category = i.aisle.name, note = i.note, updatedAt = clock.now()))
    }

    /** Marcar o desmarcar como comprado: SIEMPRE una acción explícita del usuario en la lista. */
    suspend fun setPurchased(id: Long, purchased: Boolean) {
        val now = clock.now()
        dao.setPurchased(id, purchased, if (purchased) now else null, now)
    }

    /** Retira los comprados de la lista; quedan en el historial para aprender la frecuencia. */
    suspend fun clearPurchased(): Int = dao.archivePurchased(clock.now())

    suspend fun delete(id: Long) = dao.delete(id)

    /** «Quizá necesites»: historial de la lista y de tus tickets. Solo sugerencias. */
    suspend fun suggestions(): List<Suggestion> {
        val items = dao.all()
        val history = items.filter { it.purchasedAt != null }.map { Purchase(it.productKey, it.name, localDay(it.purchasedAt!!)) } +
            finance.observePrices().first().map { Purchase(ShoppingText.key(it.productName), it.productName.lowercase().replaceFirstChar { c -> c.uppercase() }, it.date) }
        val onList = items.filter { !it.archived && !it.purchased }.map { it.productKey }.toSet()
        return ShoppingSuggestions.suggest(history, onList, localDay(clock.now()))
    }

    /** Coste estimado con tus últimos precios (de tus tickets) y la tienda donde saldría más barato. */
    suspend fun estimate(items: List<ShoppingItem>): Estimate {
        val prices = finance.observePrices().first().map { KnownPrice(it.productKey, it.store, it.unitPriceCents, it.date) }
        return ShoppingEstimate.estimate(items.filter { !it.purchased }.map { it.productKey }, prices)
    }

    /** Productos pendientes que aparecen en un ticket: se proponen para marcarlos (el usuario confirma). */
    suspend fun matchesInReceipt(receiptId: Long): List<ShoppingItem> {
        val lines = finance.receiptLines(receiptId).map { ShoppingText.key(it.name) }
        return pending().filter { item -> lines.any { l -> l == item.productKey || item.productKey.split(' ').all { w -> l.split(' ').any { it.startsWith(w) } } } }
    }
}
