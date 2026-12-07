package com.allthis.core.devicetools

/** Una línea de `pm list packages [--show-versioncode]`. */
data class PackageLine(val name: String, val versionCode: Long? = null)

/** Datos del equipo según `getprop`. */
data class DeviceInfo(val manufacturer: String?, val model: String?, val androidVersion: String?, val sdk: Int?, val device: String?) {
    val title: String get() = listOfNotNull(manufacturer?.replaceFirstChar { it.uppercase() }, model).joinToString(" ").ifBlank { "Equipo Android" }

    companion object {
        fun fromProps(p: Map<String, String>) = DeviceInfo(
            manufacturer = p["ro.product.manufacturer"]?.takeIf { it.isNotBlank() },
            model = p["ro.product.model"]?.takeIf { it.isNotBlank() },
            androidVersion = p["ro.build.version.release"]?.takeIf { it.isNotBlank() },
            sdk = p["ro.build.version.sdk"]?.trim()?.toIntOrNull(),
            device = p["ro.product.device"]?.takeIf { it.isNotBlank() },
        )
    }
}

data class PackageDetails(val versionName: String?, val versionCode: Long?, val enabledState: Int?)

data class AppSize(val appBytes: Long?, val dataBytes: Long?, val cacheBytes: Long?) {
    val total: Long? get() = listOfNotNull(appBytes, dataBytes, cacheBytes).takeIf { it.isNotEmpty() }?.sum()
}

data class MemInfo(val totalKb: Long, val availableKb: Long) {
    val usedFraction: Float get() = if (totalKb > 0) ((totalKb - availableKb).toFloat() / totalKb).coerceIn(0f, 1f) else 0f
}

data class CpuSample(val idle: Long, val total: Long)

data class DiskUsage(val totalKb: Long, val usedKb: Long, val availableKb: Long)

/**
 * Analizadores de salidas de texto del TV. Toleran líneas raras (avisos, salidas de fabricantes): lo que no
 * entienden lo ignoran y, si no hay dato, devuelven null para que la UI diga «No disponible».
 */
object Parsers {
    private val PKG_LINE = Regex("^package:([^\\s]+)(?:\\s+versionCode:(\\d+))?.*$")

    fun packages(output: String): List<PackageLine> = output.lineSequence().mapNotNull { line ->
        val m = PKG_LINE.find(line.trim()) ?: return@mapNotNull null
        // Con -f la línea es «package:/data/app/…/base.apk=com.x»: nos quedamos con el nombre.
        val raw = m.groupValues[1].substringAfterLast('=')
        // «android» (el propio sistema) no tiene forma de paquete normal: se lista, pero ningún comando lo acepta.
        if (!PackageName.isValid(raw) && raw != "android") null else PackageLine(raw, m.groupValues[2].toLongOrNull())
    }.distinctBy { it.name }.toList()

    /** ¿Aparece exactamente este paquete en la salida de `pm list packages …`? (el filtro de pm es por subcadena). */
    fun containsPackage(output: String, name: String): Boolean = packages(output).any { it.name == name }

    private val PROP = Regex("^\\[([^\\]]+)]: \\[(.*)]$")
    fun getprop(output: String): Map<String, String> = output.lineSequence().mapNotNull { l ->
        PROP.find(l.trim())?.let { it.groupValues[1] to it.groupValues[2] }
    }.toMap()

    private val VERSION_NAME = Regex("^\\s*versionName=(\\S+)", RegexOption.MULTILINE)
    private val VERSION_CODE = Regex("^\\s*versionCode=(\\d+)", RegexOption.MULTILINE)
    private val ENABLED = Regex("User 0:.*?\\benabled=(\\d)")
    fun packageDetails(output: String) = PackageDetails(
        versionName = VERSION_NAME.find(output)?.groupValues?.get(1),
        versionCode = VERSION_CODE.find(output)?.groupValues?.get(1)?.toLongOrNull(),
        enabledState = ENABLED.find(output)?.groupValues?.get(1)?.toIntOrNull(),
    )

    /**
     * `dumpsys diskstats` publica tres listas alineadas: «Package Names», «App Sizes», «App Data Sizes» y «Cache Sizes».
     * Algunos fabricantes no lo incluyen: entonces el mapa sale vacío y el tamaño es «No disponible».
     */
    fun diskStats(output: String): Map<String, AppSize> {
        fun list(label: String): List<String>? = Regex("^$label:\\s*\\[(.*)]\\s*$", RegexOption.MULTILINE).find(output)
            ?.groupValues?.get(1)?.split(',')?.map { it.trim().trim('"') }?.filter { it.isNotEmpty() }
        val names = list("Package Names") ?: return emptyMap()
        val app = list("App Sizes")?.map { it.toLongOrNull() }
        val data = list("App Data Sizes")?.map { it.toLongOrNull() }
        val cache = list("Cache Sizes")?.map { it.toLongOrNull() }
        return names.withIndex().filter { PackageName.isValid(it.value) }.associate { (i, n) ->
            n to AppSize(app?.getOrNull(i), data?.getOrNull(i), cache?.getOrNull(i))
        }
    }

    fun memInfo(output: String): MemInfo? {
        fun kb(key: String) = Regex("^$key:\\s+(\\d+)\\s*kB", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE)).find(output)?.groupValues?.get(1)?.toLongOrNull()
        val total = kb("MemTotal") ?: return null
        val avail = kb("MemAvailable") ?: ((kb("MemFree") ?: return null) + (kb("Cached") ?: 0))
        if (total <= 0 || avail < 0 || avail > total) return null
        return MemInfo(total, avail)
    }

    fun cpuSample(output: String): CpuSample? {
        val line = output.lineSequence().firstOrNull { it.startsWith("cpu ") } ?: return null
        val v = line.removePrefix("cpu ").trim().split(Regex("\\s+")).mapNotNull { it.toLongOrNull() }
        if (v.size < 4) return null
        val idle = v[3] + (v.getOrNull(4) ?: 0) // idle + iowait
        return CpuSample(idle, v.sum())
    }

    /** Uso de CPU entre dos muestras de /proc/stat, 0–100. */
    fun cpuUsage(a: CpuSample, b: CpuSample): Int? {
        val total = b.total - a.total
        val idle = b.idle - a.idle
        if (total <= 0 || idle < 0 || idle > total) return null
        return (((total - idle) * 100) / total).toInt()
    }

    /** `df -k /data`: la última línea con números (las de algunos `toybox` vienen partidas en dos). */
    fun df(output: String): DiskUsage? {
        val tokens = output.lines().drop(1).joinToString(" ").trim().split(Regex("\\s+"))
        val nums = tokens.mapNotNull { it.toLongOrNull() }
        if (nums.size < 3) return null
        val (total, used, avail) = nums.take(3)
        if (total <= 0 || used < 0 || avail < 0) return null
        return DiskUsage(total, used, avail)
    }

    private val THERMAL = Regex("Temperature\\{mValue=([-0-9.]+),\\s*mType=(-?\\d+),\\s*mName=([^,}]*)")

    /**
     * Temperatura en °C. Primero `dumpsys thermalservice` (la de la CPU, tipo 0, o la primera válida);
     * si no, `thermal_zone0` (miligrados). Fuera de 1–130 °C se descarta: algunos equipos dan valores ficticios.
     */
    fun temperature(thermalService: String?, zone0: String?): Float? {
        val readings = thermalService?.let { THERMAL.findAll(it).mapNotNull { m -> m.groupValues[1].toFloatOrNull()?.let { v -> m.groupValues[2].toInt() to v } }.toList() }.orEmpty()
            .filter { it.second in 1f..130f }
        readings.firstOrNull { it.first == 0 }?.let { return it.second }
        readings.firstOrNull()?.let { return it.second }
        val raw = zone0?.trim()?.toFloatOrNull() ?: return null
        val c = if (raw > 1000) raw / 1000f else raw
        return c.takeIf { it in 1f..130f }
    }
}

/** Captura de pantalla: si casi todo es negro, probablemente el contenido está protegido (DRM) o la pantalla apagada. */
object ScreenCheck {
    fun looksBlack(argbPixels: IntArray, threshold: Int = 16, ratio: Float = 0.995f): Boolean {
        if (argbPixels.isEmpty()) return true
        val dark = argbPixels.count { p ->
            val r = (p shr 16) and 0xFF; val g = (p shr 8) and 0xFF; val b = p and 0xFF
            r <= threshold && g <= threshold && b <= threshold
        }
        return dark >= argbPixels.size * ratio
    }

    private val PNG = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    fun isPng(bytes: ByteArray) = bytes.size > 8 && PNG.indices.all { bytes[it] == PNG[it] }
}
