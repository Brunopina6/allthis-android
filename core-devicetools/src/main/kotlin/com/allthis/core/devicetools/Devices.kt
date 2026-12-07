package com.allthis.core.devicetools

/** Un equipo guardado. La clave ADB de cada equipo se guarda aparte y cifrada (feature-devicetools). */
data class SavedDevice(
    val id: String,
    val alias: String,
    val host: String,
    val port: Int,
    val manufacturer: String? = null,
    val model: String? = null,
    val androidVersion: String? = null,
    val lastConnected: Long? = null,
    /** El TV aceptó alguna vez la clave de AllThis. */
    val authorized: Boolean = false,
) {
    val endpoint: LanEndpoint? get() = LanAddress.fromDiscovered(host, port)
    val subtitle: String get() = listOfNotNull(
        listOfNotNull(manufacturer, model).joinToString(" ").ifBlank { null },
        androidVersion?.let { "Android $it" },
    ).joinToString(" · ").ifBlank { "Sin datos todavía" }

    companion object {
        private val ID = Regex("^[a-z0-9]{6,32}$")
        fun isValidId(id: String) = ID.matches(id)
    }
}

/**
 * Lista de equipos en texto (una línea por equipo, campos separados por tabulador). Los textos se limpian de
 * tabuladores y saltos de línea; una línea dañada se ignora sin perder las demás.
 */
object DeviceCodec {
    private const val HEADER = "allthis-devicetools-v1"

    fun encode(devices: List<SavedDevice>): String = buildString {
        appendLine(HEADER)
        devices.forEach { d ->
            appendLine(
                listOf(d.id, clean(d.alias), d.host, d.port.toString(), clean(d.manufacturer), clean(d.model), clean(d.androidVersion),
                    d.lastConnected?.toString().orEmpty(), if (d.authorized) "1" else "0").joinToString("\t"),
            )
        }
    }

    fun decode(text: String): List<SavedDevice> = text.lineSequence().drop(1).mapNotNull { line ->
        val f = line.split('\t')
        if (f.size < 9 || !SavedDevice.isValidId(f[0])) return@mapNotNull null
        val port = f[3].toIntOrNull() ?: return@mapNotNull null
        LanAddress.fromDiscovered(f[2], port) ?: return@mapNotNull null
        SavedDevice(f[0], f[1].ifBlank { "TV" }, f[2], port, f[4].ifBlank { null }, f[5].ifBlank { null }, f[6].ifBlank { null },
            f[7].toLongOrNull(), f[8] == "1")
    }.distinctBy { it.id }.toList()

    fun clean(s: String?): String = s.orEmpty().map { if (it == '\t' || it == '\n' || it == '\r' || it.isISOControl()) ' ' else it }.joinToString("").trim().take(60)
}
