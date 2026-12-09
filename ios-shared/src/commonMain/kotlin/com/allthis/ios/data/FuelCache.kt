package com.allthis.ios.data

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Precios de las gasolineras guardados en disco, como `MobilityRepository.fuel` de Android (`mobility/minetur.json.gz` en la
 * caché de la app): se usan sin descargar si tienen menos de 30 minutos, y sin conexión se enseña la última descarga con su
 * fecha (un precio antiguo nunca se presenta como actual).
 *
 * Va en Library/Caches de la app (iOS puede vaciarla si falta espacio; se vuelve a descargar). Solo es el listado público del
 * Ministerio: no lleva datos del usuario.
 */
internal object FuelCache {
    /** Igual que `MobilityRepository.FRESH_MS` de Android. */
    const val FRESH_MS = 30 * 60_000L

    data class Cached(val snapshot: Fuel.Snapshot, val downloadedAt: Long) {
        fun fresh(now: Long): Boolean = now - downloadedAt in 0 until FRESH_MS
    }

    private fun dir() = AppDisk.caches() + "/mobility"
    private fun dataPath() = dir() + "/minetur.json"
    private fun timePath() = dir() + "/minetur.at"

    /** Guarda la respuesta tal cual llegó (se volverá a leer con [Fuel.parse]) y cuándo se descargó. */
    fun save(text: String, now: Long): Boolean = AppDisk.writeText(dataPath(), text) && AppDisk.writeText(timePath(), now.toString())

    /** La última descarga guardada, o null si no hay o no se entiende. */
    fun load(): Cached? {
        val at = AppDisk.readText(timePath())?.trim()?.toLongOrNull() ?: return null
        val snap = AppDisk.readText(dataPath())?.let(Fuel::parse)?.takeIf { it.stations.isNotEmpty() } ?: return null
        return Cached(snap, at)
    }

    /** Aviso cuando se enseña una descarga antigua por no haber conexión. */
    @OptIn(ExperimentalTime::class)
    fun staleText(downloadedAt: Long, tz: TimeZone = TimeZone.currentSystemDefault()): String {
        val t = Instant.fromEpochMilliseconds(downloadedAt).toLocalDateTime(tz)
        val hm = "${t.hour.toString().padStart(2, '0')}:${t.minute.toString().padStart(2, '0')}"
        return "Sin conexión: precios descargados el ${Format.date(t.date.toString())} a las $hm. Pueden haber cambiado."
    }
}
