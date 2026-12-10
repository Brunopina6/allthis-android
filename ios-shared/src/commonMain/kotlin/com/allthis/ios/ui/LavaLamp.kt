package com.allthis.ios.ui

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// ── Lámpara de lava de las cápsulas de cumpleaños (iPhone 0.14, 10-dic) ──
// Cálculo puro (sin Compose) de dónde está cada gota de cera en un instante: funciones de seno y coseno con fases distintas,
// deterministas y baratas. LavaCapsules.kt solo dibuja lo que sale de aquí.

/** Una gota de cera: centro ([x], [y]) y radio [r] en píxeles. [tail]: la cola que se estira detrás de una gota que se mueve. */
data class LavaDrop(val x: Float, val y: Float, val r: Float, val tail: Boolean = false)

/**
 * Dónde pueden estar las gotas: la cápsula interior, de [left] a [right] y de [top] a [bottom] con los extremos redondos
 * (radio = la mitad del lado corto), y dentro de ella solo por debajo de [ceiling] (el nivel del líquido).
 */
data class LavaZone(val left: Float, val top: Float, val right: Float, val bottom: Float, val ceiling: Float)

/** Un punto del puente entre dos gotas. */
data class LavaPoint(val x: Float, val y: Float)

/**
 * Puente blando entre dos gotas cercanas (metaball): sale de [p1] y [p2] en el borde de la primera, llega a [p3] y [p4] en el
 * borde de la segunda, y [h1]…[h4] son los tiradores de las dos curvas (p1→p3 y p4→p2).
 */
data class LavaNeck(
    val p1: LavaPoint, val p2: LavaPoint, val p3: LavaPoint, val p4: LavaPoint,
    val h1: LavaPoint, val h2: LavaPoint, val h3: LavaPoint, val h4: LavaPoint,
)

object LavaLamp {
    /** Un bucle completo en segundos: los periodos de las gotas (8–20 s) y de la superficie lo dividen, así no hay saltos. */
    val loopSeconds = 120f

    /** Instante de reposo (animaciones apagadas): unas gotas abajo, otras a media altura, quietas y sin cola. */
    val restSeconds = 4f

    /** Gotas como mucho (las cápsulas usan 6 y 4). */
    val maxDrops = 7

    /** Altura máxima de la ola de la superficie, en fracción del alto de la cápsula grande (como en LiquidPill). */
    val surfaceAmp = 0.045f

    /**
     * Zona de las gotas en la cápsula grande de [w] × [h] px con el líquido al [level] (0..1 del alto): [inset] px hacia dentro
     * del cristal, y el techo [margin] px por debajo del valle más hondo que puede tener la ola. El techo no depende de la
     * ola de ese instante: si la siguiera, el tamaño y el recorrido de las gotas latirían con ella.
     */
    fun pillZone(w: Float, h: Float, level: Float, inset: Float, margin: Float): LavaZone =
        LavaZone(inset, inset, w - inset, h - inset, ceiling = h * (1f - level) + h * surfaceAmp + margin)

    private const val twoPi = (2 * PI).toFloat()

    // Una fila por gota: sitio a lo ancho (0..1), periodo de subida y bajada (s), periodo del vaivén (s), fase y tamaño relativo.
    private val spots = floatArrayOf(0.08f, 0.40f, 0.68f, 0.92f, 0.24f, 0.80f, 0.54f)
    private val periods = floatArrayOf(15f, 20f, 12f, 10f, 20f, 15f, 12f)
    // En la cápsula fina recorren todo lo largo: periodos más largos para que vayan igual de despacio.
    private val stripPeriods = floatArrayOf(20f, 15f, 20f, 15f, 20f, 12f, 15f)
    private val sways = floatArrayOf(20f, 12f, 15f, 10f, 8f, 20f, 15f)
    private val phases = floatArrayOf(0f, 0.37f, 0.71f, 0.18f, 0.55f, 0.9f, 0.29f)
    private val sizes = floatArrayOf(1f, 0.78f, 0.9f, 0.7f, 0.84f, 0.74f, 0.64f)

    /**
     * Gotas en el instante [seconds] (cíclico cada [loopSeconds]) para una cuenta atrás al [progress] (0..1).
     * - [rise] = true (cápsula grande): suben despacio hasta el nivel, se paran, bajan y se paran abajo (lámpara de lava), con un
     *   leve vaivén a lo ancho. false (cápsula fina): se desplazan a lo largo de la parte llena, de un extremo a otro.
     * - [moving] = false: posición de reposo, sin colas (animaciones apagadas).
     * Con progreso 0 no hay gotas; aparecen y crecen en el primer 15 % del camino. Siempre dentro de la cápsula y bajo el nivel.
     */
    fun drops(
        seconds: Float,
        progress: Float,
        zone: LavaZone,
        count: Int,
        rise: Boolean,
        moving: Boolean,
        maxRadius: Float = Float.MAX_VALUE,
    ): List<LavaDrop> {
        val p = if (progress.isNaN()) 0f else progress.coerceIn(0f, 1f)
        val n = count.coerceIn(0, maxDrops)
        val w = zone.right - zone.left
        val h = zone.bottom - zone.top
        if (p <= 0f || n == 0 || !(w > 0f) || !(h > 0f) || seconds.isNaN()) return emptyList()
        val corner = min(w, h) / 2f
        // Centros siempre en el tramo recto de la cápsula: así basta con vigilar la altura para que la gota quepa entera.
        var xa = zone.left + corner
        var xb = zone.right - corner
        if (xa > xb) { xa = (zone.left + zone.right) / 2f; xb = xa }
        val roof = max(zone.top, zone.ceiling)
        val depth = zone.bottom - roof
        if (!(depth > 0f)) return emptyList()
        val rMax = minOf(maxRadius, depth * (if (rise) 0.3f else 0.38f), corner * 0.9f)
        if (!(rMax > 0f)) return emptyList()
        val s = if (moving) seconds else restSeconds
        val out = ArrayList<LavaDrop>(n * 2)
        for (i in 0 until n) {
            val grow = ((p - i * 0.02f) / 0.05f).coerceIn(0f, 1f)
            val r = rMax * sizes[i] * grow
            if (r < 0.5f) continue
            val th = twoPi * (s / (if (rise) periods[i] else stripPeriods[i]) + phases[i])
            val v = sin(th)
            val tailR = r * 0.62f
            val off = r * 0.95f * abs(v)
            // Hasta 0,38 r la cola queda entera dentro de la gota: aparece y desaparece sin saltos.
            val withTail = moving && off > r * 0.38f
            if (rise) {
                // 0 abajo, 1 arriba; el coseno hace que se detengan un momento arriba y abajo, como la cera de verdad.
                val travel = 0.5f - 0.5f * cos(th)
                val sway = 0.08f * sin(twoPi * (s / sways[i] + phases[i] * 1.7f))
                val x = xa + (xb - xa) * (spots[i] + sway).coerceIn(0f, 1f)
                val yLow = zone.bottom - r
                val yHigh = roof + r
                val y = yLow + (yHigh - yLow) * travel
                out += LavaDrop(x, y, r)
                // La cola queda detrás de la gota (abajo si sube, arriba si baja): parece que se estira.
                if (withTail) out += LavaDrop(x, (y + (if (v > 0f) off else -off)).coerceIn(roof + tailR, zone.bottom - tailR), tailR, tail = true)
            } else {
                val travel = 0.5f - 0.5f * cos(th)
                val x = xa + (xb - xa) * travel
                val mid = (roof + zone.bottom) / 2f
                val y = mid + (depth / 2f - r) * 0.5f * sin(twoPi * (s / sways[i] + phases[i]))
                out += LavaDrop(x, y, r)
                if (withTail) out += LavaDrop((x + (if (v > 0f) -off else off)).coerceIn(xa, xb), y, tailR, tail = true)
            }
        }
        return out
    }

    /** ¿Cabe la gota [d] entera dentro de la cápsula de [zone] y por debajo de su nivel? (margen [eps] en píxeles). */
    fun inside(d: LavaDrop, zone: LavaZone, eps: Float = 0.01f): Boolean {
        val w = zone.right - zone.left
        val h = zone.bottom - zone.top
        if (!(w > 0f) || !(h > 0f) || d.r < 0f) return false
        if (d.y - d.r < zone.ceiling - eps) return false
        val corner = min(w, h) / 2f
        if (d.r > corner + eps) return false
        // La cápsula es el rectángulo central ensanchado `corner` en todas direcciones: la gota cabe si su centro dista de él
        // como mucho `corner - r`.
        val cx = d.x.coerceIn(zone.left + corner, max(zone.left + corner, zone.right - corner))
        val cy = d.y.coerceIn(zone.top + corner, max(zone.top + corner, zone.bottom - corner))
        return hypot(d.x - cx, d.y - cy) <= corner - d.r + eps
    }

    /**
     * Puente entre [a] y [b] si están cerca (como las metaballs): se ensancha al acercarse y se adelgaza hasta desaparecer al
     * separarse, sin saltos. Null si están lejos, si una está dentro de la otra o si alguna no tiene tamaño.
     */
    fun neck(a: LavaDrop, b: LavaDrop): LavaNeck? {
        val r1 = a.r
        val r2 = b.r
        if (!(r1 > 0f) || !(r2 > 0f)) return null
        val d = hypot(b.x - a.x, b.y - a.y)
        val touch = r1 + r2
        val reach = touch * 1.6f
        if (!(d > abs(r1 - r2)) || d >= reach) return null
        val u1: Float
        val u2: Float
        if (d < touch) {
            u1 = acos(((r1 * r1 + d * d - r2 * r2) / (2 * r1 * d)).coerceIn(-1f, 1f))
            u2 = acos(((r2 * r2 + d * d - r1 * r1) / (2 * r2 * d)).coerceIn(-1f, 1f))
        } else {
            u1 = 0f
            u2 = 0f
        }
        // Apertura: plena si se tocan; al alejarse se cierra hasta cero justo al llegar a `reach`.
        val v = 0.5f * (1f - ((d - touch) / (reach - touch)).coerceIn(0f, 1f))
        val between = atan2(b.y - a.y, b.x - a.x)
        val spread = acos(((r1 - r2) / d).coerceIn(-1f, 1f))
        val pi = PI.toFloat()
        val a1 = between + u1 + (spread - u1) * v
        val a2 = between - u1 - (spread - u1) * v
        val a3 = between + pi - u2 - (pi - u2 - spread) * v
        val a4 = between - pi + u2 + (pi - u2 - spread) * v
        fun at(x: Float, y: Float, ang: Float, len: Float) = LavaPoint(x + cos(ang) * len, y + sin(ang) * len)
        val p1 = at(a.x, a.y, a1, r1)
        val p2 = at(a.x, a.y, a2, r1)
        val p3 = at(b.x, b.y, a3, r2)
        val p4 = at(b.x, b.y, a4, r2)
        val handle = min(v * 2.4f, hypot(p1.x - p3.x, p1.y - p3.y) / touch) * min(1f, d * 2f / touch)
        val half = pi / 2f
        return LavaNeck(
            p1, p2, p3, p4,
            h1 = at(p1.x, p1.y, a1 - half, r1 * handle),
            h2 = at(p2.x, p2.y, a2 + half, r1 * handle),
            h3 = at(p3.x, p3.y, a3 + half, r2 * handle),
            h4 = at(p4.x, p4.y, a4 - half, r2 * handle),
        )
    }
}
