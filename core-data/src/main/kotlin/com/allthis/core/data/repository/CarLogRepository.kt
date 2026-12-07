package com.allthis.core.data.repository

import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.data.Clock
import com.allthis.core.data.model.DriveEntry
import com.allthis.core.data.model.LifeRecord
import com.allthis.core.data.model.Parking
import com.allthis.core.data.model.ParkingSource
import com.allthis.core.data.model.RecordKind
import com.allthis.core.data.model.toDriveEntry
import com.allthis.core.data.model.toParking
import com.allthis.core.data.model.toRecord
import com.allthis.core.mobility.LatLon
import com.allthis.core.organize.Drive
import com.allthis.core.organize.DrivePurpose
import com.allthis.core.organize.Drives
import com.allthis.core.organize.ParkingMeter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Qué hizo un evento del Bluetooth del coche (para la notificación y las pruebas). */
data class CarEvent(
    val parkingId: Long? = null,
    val driveId: Long? = null,
    /** El coche se volvió a conectar enseguida: se continúa el trayecto anterior. */
    val resumed: Boolean = false,
    /** Aparcamiento que se dio por recogido al conectar el coche. */
    val pickedUpId: Long? = null,
)

// =====================================================================================================
// 0.9.21 · Mi garaje › aparcamiento (NODE-APC) y trayectos (NODE-TRY). Todo sobre RecordRepository (life_records),
// así que hereda copias, protección por módulo, isDemo y avisos con dueño. Nunca se borra nada solo: un aparcamiento
// viejo pasa al historial (done) y un trayecto corto no se elimina.
// =====================================================================================================

class CarLogRepository(
    private val records: RecordRepository,
    private val garage: GarageRepository,
    private val clock: Clock,
    private val diagnostics: DiagnosticsRepository,
) {
    companion object {
        /** Dos desconexiones seguidas (dos dispositivos del mismo coche) no crean dos aparcamientos. */
        const val DUPLICATE_PARKING_MS = 2 * 60_000L
    }

    private fun Long.toLdt(): LocalDateTime = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDateTime()

    // ------------------------------------------------------------------ aparcamiento
    fun observeParkings(): Flow<List<Parking>> =
        records.observe(ModuleIds.PARKING).map { l -> l.mapNotNull { it.toParking() }.sortedByDescending { it.at } }

    suspend fun parkings(): List<Parking> = records.byModule(ModuleIds.PARKING).mapNotNull { it.toParking() }.sortedByDescending { it.at }
    suspend fun parking(id: Long): Parking? = records.get(id)?.toParking()

    /** El aparcamiento actual: el más reciente sin recoger. */
    suspend fun current(): Parking? = parkings().firstOrNull { !it.done }

    /**
     * Guarda dónde está el coche ahora. Los aparcamientos anteriores sin recoger pasan al historial (no se borran).
     * Los ejemplos solo se apartan cuando aparca el usuario de verdad, nunca al revés.
     */
    suspend fun park(at: Long, position: LatLon?, accuracyMeters: Int?, source: ParkingSource, address: String = "", isDemo: Boolean = false): Long {
        parkings().filter { !it.done && (it.isDemo || !isDemo) }.forEach { records.setDone(it.id, true) }
        val id = records.save(Parking(at = at, position = position?.takeIf { it.valid }, accuracyMeters = accuracyMeters, address = address,
            source = source, isDemo = isDemo).toRecord())
        diagnostics.log("NODE-APC", "INFO", "parking saved source=$source located=${position != null}")
        return id
    }

    /** Guarda nota, foto, dirección o parquímetro de un aparcamiento. */
    suspend fun update(p: Parking): Long {
        val prev = records.get(p.id) ?: throw IllegalArgumentException("El aparcamiento ya no existe")
        return records.save(p.toRecord().copy(sortOrder = prev.sortOrder, doneAt = prev.doneAt))
    }

    suspend fun setAddress(id: Long, address: String) {
        val p = parking(id) ?: return
        if (address.isNotBlank() && p.address != address) update(p.copy(address = address.trim()))
    }

    /** Parquímetro: [minutes] desde ahora con aviso [warnMinutes] antes (tarea con dueño «parking»). null lo quita. */
    suspend fun setMeter(id: Long, minutes: Int?, warnMinutes: Int = Parking.DEFAULT_WARN_MINUTES) {
        val p = parking(id) ?: return
        if (minutes == null) { update(p.copy(meterEndsAt = null)); return }
        ParkingMeter.check(minutes, warnMinutes)?.let { throw IllegalArgumentException(it) }
        update(p.copy(meterEndsAt = clock.now() + minutes * 60_000L, warnMinutes = warnMinutes))
        diagnostics.log("NODE-APC", "INFO", "meter set minutes=$minutes warn=$warnMinutes")
    }

    /** Coche recogido: pasa al historial y se quita el aviso del parquímetro. */
    suspend fun pickUp(id: Long) = records.setDone(id, true)

    /** Borra un aparcamiento (lo pide el usuario, con confirmación). La foto la borra quien tiene acceso a los archivos. */
    suspend fun delete(id: Long) = records.delete(id)

    // ------------------------------------------------------------------ trayectos
    fun observeDrives(): Flow<List<DriveEntry>> =
        records.observe(ModuleIds.DRIVES).map { l -> l.mapNotNull { it.toDriveEntry() }.sortedByDescending { it.drive.start } }

    suspend fun drives(): List<DriveEntry> = records.byModule(ModuleIds.DRIVES).mapNotNull { it.toDriveEntry() }.sortedByDescending { it.drive.start }

    /** Precio por km en milésimas de euro (null = sin coste). */
    fun observePrice(): Flow<Long?> =
        records.observe(ModuleIds.DRIVES).map { l -> l.firstOrNull { it.kind == RecordKind.DRIVE_SETTINGS }?.target?.takeIf { it > 0 } }

    suspend fun price(): Long? = observePrice().first()

    suspend fun setPrice(milli: Long?) {
        require(milli == null || milli in 1..Drives.MAX_PRICE_MILLI) { "Escribe un precio por km válido" }
        val existing = records.byModule(ModuleIds.DRIVES).firstOrNull { it.kind == RecordKind.DRIVE_SETTINGS }
        records.save((existing ?: LifeRecord(kind = RecordKind.DRIVE_SETTINGS, title = "Coste por km")).copy(target = milli))
    }

    suspend fun saveDrive(entry: DriveEntry): Long {
        Drives.check(entry.drive)?.let { throw IllegalArgumentException(it) }
        val id = records.save(entry.toRecord())
        diagnostics.log("NODE-TRY", "INFO", if (entry.id == 0L) "drive created auto=${entry.drive.auto}" else "drive updated")
        return id
    }

    suspend fun setPurpose(id: Long, purpose: DrivePurpose) {
        val e = records.get(id)?.toDriveEntry() ?: return
        if (e.drive.purpose != purpose) saveDrive(e.copy(drive = e.drive.copy(purpose = purpose)))
    }

    suspend fun deleteDrive(id: Long) = records.delete(id)

    /** Si solo hay un vehículo en el garaje, los trayectos automáticos se le asignan. */
    private suspend fun onlyVehicle() = garage.observeVehicles().first().singleOrNull()

    // ------------------------------------------------------------------ Bluetooth del coche
    /**
     * El coche se ha conectado: el aparcamiento actual pasa a «recogido» y empieza un trayecto (o continúa el anterior si
     * el Bluetooth se cortó hace menos de [Drives.RESUME_MINUTES] minutos).
     */
    suspend fun onCarConnected(at: Long, position: LatLon?, autoTrips: Boolean): CarEvent {
        val picked = current()?.takeIf { !it.isDemo && it.at <= at }
        picked?.let { pickUp(it.id) }
        if (!autoTrips) return CarEvent(pickedUpId = picked?.id)
        val all = drives().filter { it.drive.auto && !it.isDemo }
        all.firstOrNull { it.drive.isOpen }?.let { return CarEvent(driveId = it.id, pickedUpId = picked?.id) }
        val last = all.firstOrNull()
        if (last != null && Drives.shouldResume(last.drive.end, at.toLdt())) {
            val d = last.drive.copy(end = null, to = null, meters = null, source = com.allthis.core.organize.DistanceSource.NONE)
            saveDrive(last.copy(drive = d))
            return CarEvent(driveId = last.id, resumed = true, pickedUpId = picked?.id)
        }
        val v = onlyVehicle()
        val id = saveDrive(DriveEntry(0, Drive(at.toLdt(), null, DrivePurpose.PERSONAL, from = position?.takeIf { it.valid }, vehicle = v?.name.orEmpty(), auto = true), v?.id))
        return CarEvent(driveId = id, pickedUpId = picked?.id)
    }

    /**
     * El coche se ha desconectado: termina el trayecto en curso (distancia aproximada en línea recta si hay los dos
     * puntos) y guarda el aparcamiento. Sin ubicación se guarda igual, con la hora, para completarlo a mano.
     */
    suspend fun onCarDisconnected(at: Long, position: LatLon?, accuracyMeters: Int?, autoParking: Boolean, autoTrips: Boolean): CarEvent {
        val pos = position?.takeIf { it.valid }
        var driveId: Long? = null
        if (autoTrips) {
            drives().firstOrNull { it.drive.auto && it.drive.isOpen && !it.isDemo }?.let { open ->
                val end = at.toLdt().let { if (it.isBefore(open.drive.start)) open.drive.start else it }
                val (meters, source) = Drives.resolve(null, null, null, open.drive.from, pos)
                driveId = saveDrive(open.copy(drive = open.drive.copy(end = end, to = pos, meters = meters, source = source)))
            }
        }
        var parkingId: Long? = null
        if (autoParking) {
            val recent = parkings().firstOrNull { it.source == ParkingSource.BLUETOOTH && !it.isDemo && kotlin.math.abs(at - it.at) < DUPLICATE_PARKING_MS }
            parkingId = recent?.id ?: park(at, pos, accuracyMeters, ParkingSource.BLUETOOTH)
            // Si la segunda desconexión trae ubicación y la primera no, se completa.
            if (recent != null && recent.position == null && pos != null) update(recent.copy(position = pos, accuracyMeters = accuracyMeters))
        }
        return CarEvent(parkingId = parkingId, driveId = driveId)
    }
}
