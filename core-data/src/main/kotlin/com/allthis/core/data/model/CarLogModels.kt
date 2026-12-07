package com.allthis.core.data.model

import com.allthis.core.mobility.LatLon
import com.allthis.core.organize.Coords
import com.allthis.core.organize.DistanceSource
import com.allthis.core.organize.Drive
import com.allthis.core.organize.DrivePurpose
import com.allthis.core.organize.KeyValues
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

// =====================================================================================================
// 0.9.21 · Mi garaje › aparcamiento (NODE-APC) y trayectos (NODE-TRY) sobre life_records.
// =====================================================================================================

/** Cómo se guardó un aparcamiento. */
enum class ParkingSource(val label: String) { BLUETOOTH("Al desconectar el coche"), MANUAL("Guardado a mano") }

data class Parking(
    val id: Long = 0,
    /** Hora a la que se aparcó (epoch ms). */
    val at: Long,
    val position: LatLon? = null,
    /** Precisión de la ubicación en metros (si Android la dio). */
    val accuracyMeters: Int? = null,
    val address: String = "",
    val note: String = "",
    /** Ruta de la foto relativa a la carpeta privada de la app. */
    val photo: String? = null,
    /** Fin del parquímetro (epoch ms) o null. */
    val meterEndsAt: Long? = null,
    val warnMinutes: Int = DEFAULT_WARN_MINUTES,
    val source: ParkingSource = ParkingSource.MANUAL,
    /** Coche recogido: ya es historial. */
    val done: Boolean = false,
    val isDemo: Boolean = false,
) {
    companion object { const val DEFAULT_WARN_MINUTES = 10 }
}

private fun Long.toLdt(): LocalDateTime = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDateTime()
private fun LocalDateTime.millis(): Long = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

fun LifeRecord.toParking(): Parking? {
    if (kind != RecordKind.PARKING) return null
    val meta = KeyValues.decode(unit)
    return Parking(
        id, target ?: createdAt, Coords.parse(place), meta["acc"]?.toIntOrNull(), meta["addr"].orEmpty(), note, meta["photo"],
        progress, everyDays ?: Parking.DEFAULT_WARN_MINUTES,
        ParkingSource.entries.firstOrNull { it.name == status } ?: ParkingSource.MANUAL, done, isDemo,
    )
}

fun Parking.toRecord(): LifeRecord = LifeRecord(
    id = id, kind = RecordKind.PARKING, title = "Aparcamiento", place = position?.let { Coords.format(it) }.orEmpty(),
    status = source.name, note = note, date = at.toLdt().toLocalDate(), target = at, progress = meterEndsAt, everyDays = warnMinutes,
    unit = KeyValues.encode(mapOf("addr" to address, "acc" to accuracyMeters?.toString(), "photo" to photo)), done = done,
    doneAt = if (done) at.toLdt().toLocalDate() else null, isDemo = isDemo,
)

/** Un trayecto guardado, con el vehículo del garaje (si se eligió). */
data class DriveEntry(val id: Long, val drive: Drive, val vehicleId: Long? = null, val isDemo: Boolean = false)

fun LifeRecord.toDriveEntry(): DriveEntry? {
    if (kind != RecordKind.DRIVE) return null
    val start = target ?: return null
    val m = KeyValues.decode(unit)
    val drive = Drive(
        start.toLdt(), progress?.toLdt(), DrivePurpose.parse(status), m["m"]?.toLongOrNull(), DistanceSource.parse(m["src"]),
        person, Coords.parse(m["from"]), Coords.parse(m["to"]), m["odo0"]?.toLongOrNull(), m["odo1"]?.toLongOrNull(), m["auto"] == "1", note,
    )
    return DriveEntry(id, drive, m["veh"]?.toLongOrNull(), isDemo)
}

fun DriveEntry.toRecord(): LifeRecord = LifeRecord(
    id = id, kind = RecordKind.DRIVE, title = "Trayecto", person = drive.vehicle, status = drive.purpose.name, note = drive.note,
    date = drive.day, target = drive.start.millis(), progress = drive.end?.millis(),
    unit = KeyValues.encode(mapOf(
        "m" to drive.meters?.toString(), "src" to drive.source.code.takeIf { drive.source != DistanceSource.NONE },
        "from" to drive.from?.let { Coords.format(it) }, "to" to drive.to?.let { Coords.format(it) },
        "odo0" to drive.odoStartMeters?.toString(), "odo1" to drive.odoEndMeters?.toString(),
        "veh" to vehicleId?.toString(), "auto" to if (drive.auto) "1" else null,
    )),
    isDemo = isDemo,
)
