package com.allthis.core.organize

import com.allthis.core.mobility.Geo
import com.allthis.core.mobility.LatLon
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Duration
import java.time.LocalDateTime
import java.time.YearMonth
import java.util.Locale
import kotlin.math.roundToLong

// =====================================================================================================
// 0.9.21 · Mi garaje › NODE-APC (aparcamiento) y NODE-TRY (trayectos). Lógica pura, sin Android, probada en JVM.
//
// - No se graba la ruta GPS: la distancia automática es la línea recta entre el punto de inicio y el de fin, y
//   siempre se presenta como «aprox.» (la real por carretera es mayor). Para la declaración de km lo fiable es el
//   cuentakilómetros o los km escritos a mano.
// - Distancias en metros (Long) y precios en milésimas de euro por km (Long): sin coma flotante en el dinero.
// =====================================================================================================

/** Tipo de trayecto para la declaración de kilómetros. */
enum class DrivePurpose(val label: String) {
    WORK("Laboral"), PERSONAL("Personal");

    companion object { fun parse(s: String?): DrivePurpose = entries.firstOrNull { it.name == s } ?: PERSONAL }
}

/** De dónde sale la distancia de un trayecto (de más fiable a menos). */
enum class DistanceSource(val label: String, val code: String) {
    ODOMETER("Cuentakilómetros", "odo"),
    TYPED("Km escritos", "typed"),
    STRAIGHT_LINE("Aprox. en línea recta", "line"),
    NONE("Sin distancia", "none");

    val approximate get() = this == STRAIGHT_LINE

    companion object { fun parse(code: String?): DistanceSource = entries.firstOrNull { it.code == code } ?: NONE }
}

/** Un trayecto. [end] = null mientras el coche sigue conectado (trayecto en curso). */
data class Drive(
    val start: LocalDateTime,
    val end: LocalDateTime?,
    val purpose: DrivePurpose = DrivePurpose.PERSONAL,
    val meters: Long? = null,
    val source: DistanceSource = DistanceSource.NONE,
    val vehicle: String = "",
    val from: LatLon? = null,
    val to: LatLon? = null,
    val odoStartMeters: Long? = null,
    val odoEndMeters: Long? = null,
    /** Creado por el Bluetooth del coche (no a mano). */
    val auto: Boolean = false,
    val note: String = "",
) {
    val isOpen get() = end == null
    val day get() = start.toLocalDate()
}

/** Resumen de un mes (solo trayectos terminados). Los costes son null si no hay precio por km. */
data class DriveMonth(
    val month: YearMonth,
    val count: Int,
    val workCount: Int,
    val personalCount: Int,
    val workMeters: Long,
    val personalMeters: Long,
    /** Parte de los km que es solo una aproximación en línea recta. */
    val approxMeters: Long,
    /** Trayectos sin distancia conocida. */
    val withoutDistance: Int,
    val minutes: Long,
    val workCostCents: Long?,
    val personalCostCents: Long?,
) {
    val totalMeters get() = workMeters + personalMeters
    val totalCostCents get() = if (workCostCents == null || personalCostCents == null) null else workCostCents + personalCostCents
}

object Drives {
    /** Si el coche se vuelve a conectar en este margen, se continúa el mismo trayecto (cortes del Bluetooth). */
    const val RESUME_MINUTES = 3L
    /** Un cuentakilómetros no da saltos así en un trayecto: probablemente un número mal escrito. */
    const val MAX_TRIP_METERS = 2_000_000L
    /** Precio por km máximo aceptado (10 €/km), para cazar errores al escribir. */
    const val MAX_PRICE_MILLI = 10_000L

    private val es = Locale.forLanguageTag("es-ES")

    /** Distancia en línea recta redondeada al metro; null si falta un punto o no es válido. */
    fun straightLineMeters(a: LatLon?, b: LatLon?): Long? {
        if (a == null || b == null || !a.valid || !b.valid) return null
        return Geo.distanceMeters(a, b).roundToLong()
    }

    /**
     * Km escritos por el usuario → metros. Acepta «12345», «12345,6», «12.345,6», «12 345.6» y «12345.67».
     * null si no es un número válido o es negativo.
     */
    fun parseKm(text: String): Long? {
        val t = text.trim().replace(" ", "").replace(" ", "").removeSuffix("km").removeSuffix("Km").removeSuffix("KM").trim()
        if (t.isEmpty() || t.any { !it.isDigit() && it != ',' && it != '.' }) return null
        val normalized = when {
            ',' in t && '.' in t -> if (t.lastIndexOf(',') > t.lastIndexOf('.')) t.replace(".", "").replace(',', '.') else t.replace(",", "")
            ',' in t -> if (t.count { it == ',' } > 1) return null else t.replace(',', '.')
            // «12.345» con un solo punto y tres cifras detrás es un separador de miles en español.
            t.count { it == '.' } == 1 && t.substringAfter('.').length == 3 && t.substringBefore('.').length in 1..3 -> t.replace(".", "")
            t.count { it == '.' } > 1 -> t.replace(".", "")
            else -> t
        }
        val km = normalized.toBigDecimalOrNull() ?: return null
        if (km.signum() < 0) return null
        return km.multiply(BigDecimal(1000)).setScale(0, RoundingMode.HALF_UP).toLong()
    }

    /** Error de las lecturas del cuentakilómetros, o null si son válidas. */
    fun checkOdometer(startMeters: Long?, endMeters: Long?): String? = when {
        startMeters == null -> "Escribe los km iniciales"
        endMeters == null -> "Escribe los km finales"
        endMeters < startMeters -> "Los km finales no pueden ser menores que los iniciales"
        endMeters - startMeters > MAX_TRIP_METERS -> "Más de ${MAX_TRIP_METERS / 1000} km en un trayecto: revisa las lecturas"
        else -> null
    }

    /** Error de un trayecto antes de guardarlo, o null si es válido. */
    fun check(d: Drive): String? = when {
        d.end != null && d.end.isBefore(d.start) -> "La llegada no puede ser anterior a la salida"
        d.source == DistanceSource.ODOMETER -> checkOdometer(d.odoStartMeters, d.odoEndMeters)
        d.meters != null && d.meters < 0 -> "Escribe una distancia válida"
        d.meters != null && d.meters > MAX_TRIP_METERS -> "Más de ${MAX_TRIP_METERS / 1000} km en un trayecto: revisa la distancia"
        else -> null
    }

    /** Distancia que se guarda: cuentakilómetros > km escritos > línea recta (aprox.) > nada. */
    fun resolve(odoStart: Long?, odoEnd: Long?, typedMeters: Long?, from: LatLon?, to: LatLon?): Pair<Long?, DistanceSource> {
        if (odoStart != null && odoEnd != null && odoEnd >= odoStart) return (odoEnd - odoStart) to DistanceSource.ODOMETER
        if (typedMeters != null) return typedMeters to DistanceSource.TYPED
        straightLineMeters(from, to)?.let { return it to DistanceSource.STRAIGHT_LINE }
        return null to DistanceSource.NONE
    }

    /** Minutos del trayecto (uno abierto cuenta hasta [now]). */
    fun minutes(d: Drive, now: LocalDateTime): Long = Duration.between(d.start, d.end ?: now).toMinutes().coerceAtLeast(0)

    /** Coste en céntimos: metros × (milésimas de € por km) / 10 000, redondeado al céntimo. */
    fun costCents(meters: Long, priceMilliPerKm: Long): Long =
        BigDecimal(meters).multiply(BigDecimal(priceMilliPerKm)).divide(BigDecimal(10_000), 0, RoundingMode.HALF_UP).toLong()

    /** «0,26» o «0.19 €/km» → milésimas de euro por km (260, 190). Hasta 3 decimales; null si no vale. */
    fun parsePrice(text: String): Long? {
        val t = text.trim().removeSuffix("€/km").removeSuffix("€").trim().replace(',', '.')
        if (t.isEmpty() || t.count { it == '.' } > 1 || t.any { !it.isDigit() && it != '.' }) return null
        val v = t.toBigDecimalOrNull() ?: return null
        if (v.scale() > 3) return null
        val milli = v.multiply(BigDecimal(1000)).toLong()
        return milli.takeIf { it in 1..MAX_PRICE_MILLI }
    }

    /** Resumen del mes [month]: solo trayectos terminados que empiezan en ese mes. */
    fun month(drives: List<Drive>, month: YearMonth, priceMilliPerKm: Long?): DriveMonth {
        val list = drives.filter { !it.isOpen && YearMonth.from(it.start) == month }
        val work = list.filter { it.purpose == DrivePurpose.WORK }
        val personal = list.filter { it.purpose == DrivePurpose.PERSONAL }
        val wm = work.sumOf { it.meters ?: 0 }
        val pm = personal.sumOf { it.meters ?: 0 }
        return DriveMonth(
            month, list.size, work.size, personal.size, wm, pm,
            list.filter { it.source.approximate }.sumOf { it.meters ?: 0 },
            list.count { it.meters == null },
            list.sumOf { Duration.between(it.start, it.end!!).toMinutes().coerceAtLeast(0) },
            priceMilliPerKm?.let { costCents(wm, it) }, priceMilliPerKm?.let { costCents(pm, it) },
        )
    }

    /** ¿Continuar el último trayecto en vez de empezar otro? (el coche se reconectó enseguida). */
    fun shouldResume(lastEnd: LocalDateTime?, now: LocalDateTime): Boolean =
        lastEnd != null && !now.isBefore(lastEnd) && Duration.between(lastEnd, now).toMinutes() < RESUME_MINUTES

    // ------------------------------------------------------------------ formato
    /** «12,3 km» (un decimal por debajo de 100 km, sin decimales a partir de ahí). */
    fun formatKm(meters: Long): String {
        val km = BigDecimal(meters).divide(BigDecimal(1000), 1, RoundingMode.HALF_UP)
        return if (km >= BigDecimal(100)) "${km.setScale(0, RoundingMode.HALF_UP).toPlainString()} km"
        else km.toPlainString().replace('.', ',') + " km"
    }

    /** Km con tres decimales y coma para el CSV («12,345»). */
    fun kmDecimal(meters: Long): String = BigDecimal(meters).divide(BigDecimal(1000), 3, RoundingMode.HALF_UP).toPlainString().replace('.', ',')

    fun formatEuros(cents: Long): String = String.format(es, "%,.2f €", cents / 100.0)

    /** «0,26 €/km». */
    fun formatPrice(milli: Long): String {
        val v = BigDecimal(milli).divide(BigDecimal(1000), 3, RoundingMode.UNNECESSARY).stripTrailingZeros()
        val s = if (v.scale() < 2) v.setScale(2) else v
        return s.toPlainString().replace('.', ',') + " €/km"
    }

    /** «25 min», «1 h 05 min». */
    fun formatMinutes(m: Long): String = if (m < 60) "$m min" else "${m / 60} h %02d min".format(m % 60)

    private fun hm(t: LocalDateTime) = "%02d:%02d".format(t.hour, t.minute)

    /**
     * CSV para la declaración de kilómetros (con «;», como el resto de exportaciones). Una fila por trayecto terminado,
     * ordenado por salida. La columna «Cálculo» dice de dónde salen los km; los «aprox.» son en línea recta.
     */
    fun csv(drives: List<Drive>, priceMilliPerKm: Long?): String {
        val header = mutableListOf("Fecha", "Salida", "Llegada", "Duración (min)", "Km", "Cálculo", "Tipo", "Vehículo",
            "Km iniciales", "Km finales", "Detección", "Nota")
        if (priceMilliPerKm != null) header += "Coste (€)"
        val rows = drives.filter { !it.isOpen }.sortedBy { it.start }.map { d ->
            val end = d.end!!
            val row = mutableListOf(
                d.day.toString(), hm(d.start), hm(end) + if (end.toLocalDate().isAfter(d.day)) " (+1)" else "",
                Duration.between(d.start, end).toMinutes().coerceAtLeast(0).toString(),
                d.meters?.let { kmDecimal(it) } ?: "", d.source.label, d.purpose.label, d.vehicle,
                d.odoStartMeters?.let { kmDecimal(it) } ?: "", d.odoEndMeters?.let { kmDecimal(it) } ?: "",
                if (d.auto) "Bluetooth" else "Manual", d.note,
            )
            if (priceMilliPerKm != null) row += d.meters?.let { BigDecimal(costCents(it, priceMilliPerKm)).movePointLeft(2).toPlainString().replace('.', ',') } ?: ""
            row
        }
        return Csv.table(header, rows)
    }
}

// ---------------------------------------------------------------------------------------- Aparcamiento

/** Parquímetro: cuándo avisar y cuánto queda. */
object ParkingMeter {
    const val MAX_MINUTES = 24 * 60

    /**
     * Momento del aviso: [minutesBefore] antes del fin. Si ese momento ya pasó pero el tiempo aún no se ha acabado,
     * se avisa al acabar; si ya se acabó, no hay aviso (null).
     */
    fun warnAt(endsAt: LocalDateTime, minutesBefore: Int, now: LocalDateTime): LocalDateTime? {
        val warn = endsAt.minusMinutes(minutesBefore.coerceAtLeast(0).toLong())
        return when {
            warn.isAfter(now) -> warn
            endsAt.isAfter(now) -> endsAt
            else -> null
        }
    }

    /** Minutos que quedan, redondeando hacia arriba (59 s → 1 min); 0 si ya terminó. */
    fun remainingMinutes(endsAt: LocalDateTime, now: LocalDateTime): Long {
        val s = Duration.between(now, endsAt).seconds
        return if (s <= 0) 0 else (s + 59) / 60
    }

    /** Error de los datos del parquímetro, o null si valen. */
    fun check(durationMinutes: Int, warnMinutes: Int): String? = when {
        durationMinutes <= 0 -> "Elige cuánto tiempo has pagado"
        durationMinutes > MAX_MINUTES -> "Como mucho 24 horas"
        warnMinutes < 0 -> "El aviso no puede ser negativo"
        warnMinutes >= durationMinutes -> "El aviso tiene que ser antes de que se acabe el tiempo"
        else -> null
    }

    /** «Quedan 42 min», «Quedan 1 h 05 min» o «Se acabó a las 18:30». */
    fun label(endsAt: LocalDateTime, now: LocalDateTime): String {
        val left = remainingMinutes(endsAt, now)
        return if (left > 0) "Quedan ${Drives.formatMinutes(left)}" else "Se acabó a las %02d:%02d".format(endsAt.hour, endsAt.minute)
    }
}

/** Coordenadas guardadas como texto, siempre con punto decimal (independiente del idioma del móvil). */
object Coords {
    fun format(p: LatLon): String = String.format(Locale.ROOT, "%.6f,%.6f", p.lat, p.lon)

    fun parse(s: String?): LatLon? {
        val parts = s?.split(',')?.map { it.trim() } ?: return null
        if (parts.size != 2) return null
        val lat = parts[0].toDoubleOrNull() ?: return null
        val lon = parts[1].toDoubleOrNull() ?: return null
        return LatLon(lat, lon).takeIf { it.valid }
    }

    /** Para enseñar en pantalla, con el formato internacional de los mapas («43.26270, -2.93500»). */
    fun display(p: LatLon): String = String.format(Locale.ROOT, "%.5f, %.5f", p.lat, p.lon)
}

/**
 * Pares clave=valor en un solo texto («m=1200;src=line»), para datos auxiliares de un registro sin cambiar el esquema.
 * Escapa «%», «;» y «=»; las claves desconocidas se conservan al leer.
 */
object KeyValues {
    private fun esc(s: String) = s.replace("%", "%25").replace(";", "%3B").replace("=", "%3D")
    private fun unesc(s: String) = s.replace("%3D", "=").replace("%3B", ";").replace("%25", "%")

    fun encode(values: Map<String, String?>): String =
        values.filterValues { !it.isNullOrEmpty() }.entries.joinToString(";") { (k, v) -> esc(k) + "=" + esc(v!!) }

    fun decode(text: String?): Map<String, String> {
        if (text.isNullOrBlank()) return emptyMap()
        return text.split(';').mapNotNull { part ->
            val i = part.indexOf('=')
            if (i <= 0) null else unesc(part.substring(0, i)) to unesc(part.substring(i + 1))
        }.toMap()
    }
}
