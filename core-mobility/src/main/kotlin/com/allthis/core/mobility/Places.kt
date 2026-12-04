package com.allthis.core.mobility

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

enum class PlaceKind(val label: String) { HOME("Casa"), WORK("Trabajo"), SHOP("Tienda"), OTHER("Otro") }

data class PlaceSpec(val id: Long, val kind: PlaceKind, val position: LatLon, val radiusMeters: Int)

/** Geovalla que debe estar registrada en Android. */
data class FenceSpec(val placeId: Long, val position: LatLon, val radiusMeters: Int, val enter: Boolean, val exit: Boolean) {
    val requestId get() = "place-$placeId"
}

object FencePlanner {
    /** Android admite hasta 100 geovallas por app. */
    const val MAX_FENCES = 100
    const val MIN_RADIUS = 100
    const val MAX_RADIUS = 2000

    /**
     * Geovallas necesarias: el domicilio (si el aviso al salir de casa está activo) y cada lugar con recordatorios
     * pendientes, con las transiciones que piden. Sin necesidad, no se registra ninguna (ahorra batería y privacidad).
     */
    fun plan(places: List<PlaceSpec>, leaveHomeAlert: Boolean, pendingTriggers: Map<Long, Set<String>>): List<FenceSpec> {
        val out = LinkedHashMap<Long, FenceSpec>()
        if (leaveHomeAlert) places.firstOrNull { it.kind == PlaceKind.HOME }?.let { h ->
            out[h.id] = FenceSpec(h.id, h.position, h.radiusMeters.coerceIn(MIN_RADIUS, MAX_RADIUS), enter = false, exit = true)
        }
        for ((placeId, triggers) in pendingTriggers) {
            val p = places.firstOrNull { it.id == placeId } ?: continue
            val prev = out[placeId]
            out[placeId] = FenceSpec(
                p.id, p.position, p.radiusMeters.coerceIn(MIN_RADIUS, MAX_RADIUS),
                enter = (prev?.enter ?: false) || "ARRIVE" in triggers,
                exit = (prev?.exit ?: false) || "LEAVE" in triggers,
            )
        }
        return out.values.filter { it.enter || it.exit }.take(MAX_FENCES)
    }
}

/** Reglas del aviso «tienes cosas en la lista de la compra» al salir de casa. */
object LeaveHomeRule {
    /** No repetir el aviso en este intervalo (p. ej. bajar la basura y volver). */
    const val COOLDOWN_MS = 3 * 60 * 60 * 1000L

    fun shouldNotify(pendingItems: Int, lastNotifiedAt: Long?, now: Long, zone: ZoneId, quietFrom: LocalTime = LocalTime.of(23, 0), quietTo: LocalTime = LocalTime.of(7, 0)): Boolean {
        if (pendingItems <= 0) return false
        if (lastNotifiedAt != null && now - lastNotifiedAt < COOLDOWN_MS) return false
        val t = Instant.ofEpochMilli(now).atZone(zone).toLocalTime()
        val quiet = if (quietFrom > quietTo) t >= quietFrom || t < quietTo else t >= quietFrom && t < quietTo
        return !quiet
    }
}

/** Recordatorios por ubicación: un aviso por llegada/salida, sin repetirlo en una hora. */
object PlaceReminderRule {
    const val REPEAT_MS = 60 * 60 * 1000L
    fun shouldFire(trigger: String?, transitionEnter: Boolean, lastFiredAt: Long?, now: Long): Boolean {
        val matches = (trigger == "ARRIVE" && transitionEnter) || (trigger == "LEAVE" && !transitionEnter)
        return matches && (lastFiredAt == null || now - lastFiredAt >= REPEAT_MS)
    }
}
