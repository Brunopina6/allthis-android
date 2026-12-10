package com.allthis.ios

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.capsule.PillLook
import com.allthis.core.designsystem.theme.EventPalettes
import com.allthis.core.designsystem.theme.LocalVisualPrefs
import com.allthis.core.designsystem.theme.VisualPrefs
import com.allthis.ios.data.Birthdays
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.Family
import com.allthis.ios.data.FamilyKind
import com.allthis.ios.ui.HorizontalLavaCapsule
import com.allthis.ios.ui.LavaDrop
import com.allthis.ios.ui.LavaLamp
import com.allthis.ios.ui.LavaOrLiquidCapsule
import com.allthis.ios.ui.LavaOrLiquidPill
import com.allthis.ios.ui.LavaPill
import com.allthis.ios.ui.LavaZone
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * iPhone 0.14 (10-dic): las cápsulas de los cumpleaños, iguales por fuera, con una lámpara de lava dentro. Qué cuenta atrás es un
 * cumpleaños, dónde van las gotas (dentro de la cápsula, bajo el nivel, deterministas, sin gotas con progreso 0) y que las dos
 * cápsulas se dibujan con y sin animaciones.
 */
class LavaCumpleTest {
    @get:Rule val rule = createComposeRule()

    private fun ev(title: String, icon: String = "event", category: String = "", kind: String = "") =
        CountdownEvent("e", title, "2026-01-01", "2027-03-01", icon = icon, category = category, familyKind = kind)

    // ── ¿Es un cumpleaños? ──

    @Test fun cumpleanosPorIconoTipoCategoriaOTitulo() {
        assertTrue(Birthdays.isBirthday(ev("Ana", icon = "cake")))
        assertTrue(Birthdays.isBirthday(ev("Ana", kind = FamilyKind.BIRTHDAY)))
        assertTrue(Birthdays.isBirthday(ev("Ana", category = "Cumpleaños")))
        assertTrue(Birthdays.isBirthday(ev(Family.birthdayTitle("Ana"))))
        assertTrue(Birthdays.isBirthday(ev("cumpleaños mamá")))
        assertTrue(Birthdays.isBirthday(ev("  CUMPLEAÑOS DE LUIS")))
        assertTrue(Birthdays.isBirthday(ev("Cumple de la abuela")))
        assertTrue(Birthdays.isBirthday(ev("¡Feliz cumple, Ana!")))
        assertTrue(Birthdays.isBirthday(ev("Cumpleanos Pedro")))
    }

    @Test fun loQueNoEsCumpleanosSigueConLaCapsulaDeSiempre() {
        // Aniversario de Familia: categoría «Familia» e icono del corazón, pero no es un cumpleaños.
        assertFalse(Birthdays.isBirthday(ev("Aniversario", icon = FamilyKind.icon(FamilyKind.ANNIVERSARY), category = Family.CATEGORY, kind = FamilyKind.ANNIVERSARY)))
        assertFalse(Birthdays.isBirthday(ev("Viaje a Roma", icon = "flight")))
        assertFalse(Birthdays.isBirthday(ev("Cumplir 30 días sin azúcar")))
        assertFalse(Birthdays.isBirthday(ev("Regalo de cumpleaños para Ana")))
        assertFalse(Birthdays.isBirthday(ev("")))
        assertFalse(Birthdays.isBirthday(ev("Feliz")))
    }

    // ── Gotas ──

    private val zonas = listOf(
        // Cápsula grande de la cuenta atrás (≈ 320 × 118 dp a 3×) con el nivel a distintas alturas.
        LavaZone(18f, 18f, 942f, 336f, ceiling = 210f),
        LavaZone(18f, 18f, 942f, 336f, ceiling = 290f),
        LavaZone(18f, 18f, 942f, 336f, ceiling = 330f),
        // Parte llena de la cápsula fina del Inicio, corta y larga.
        LavaZone(4.5f, 4.5f, 37.5f, 37.5f, ceiling = 4.5f),
        LavaZone(4.5f, 4.5f, 300f, 37.5f, ceiling = 4.5f),
        // Una cápsula de pie (más alta que ancha).
        LavaZone(0f, 0f, 60f, 200f, ceiling = 90f),
    )

    @Test fun lasGotasSiempreQuedanDentroDeLaCapsulaYBajoElNivel() {
        var vistas = 0
        for (z in zonas) for (rise in listOf(true, false)) for (moving in listOf(true, false)) for (p in listOf(0.004f, 0.03f, 0.1f, 0.5f, 1f)) {
            var s = 0f
            while (s <= LavaLamp.loopSeconds) {
                val ds = LavaLamp.drops(s, p, z, count = 6, rise = rise, moving = moving)
                ds.forEach { d ->
                    vistas++
                    assertTrue(d.r > 0f, "radio $d")
                    assertTrue(LavaLamp.inside(d, z, eps = 0.01f), "fuera de la cápsula: $d en $z (s=$s, p=$p, rise=$rise)")
                    assertTrue(d.y - d.r >= z.ceiling - 0.01f, "por encima del nivel: $d en $z")
                    assertTrue(d.y + d.r <= z.bottom + 0.01f && d.x - d.r >= z.left - 0.01f && d.x + d.r <= z.right + 0.01f, "$d")
                }
                s += 0.37f
            }
        }
        assertTrue(vistas > 1000)
    }

    @Test fun sinProgresoNoHayGotas() {
        val z = zonas[0]
        for (s in listOf(0f, 3f, 61.5f, 119f)) {
            assertTrue(LavaLamp.drops(s, 0f, z, 6, rise = true, moving = true).isEmpty())
            assertTrue(LavaLamp.drops(s, -0.3f, z, 6, rise = false, moving = true).isEmpty())
            assertTrue(LavaLamp.drops(s, Float.NaN, z, 6, rise = true, moving = false).isEmpty())
        }
        // Sin líquido (el nivel en el fondo) o sin sitio tampoco.
        assertTrue(LavaLamp.drops(5f, 1f, z.copy(ceiling = z.bottom), 6, rise = true, moving = true).isEmpty())
        assertTrue(LavaLamp.drops(5f, 1f, LavaZone(10f, 10f, 10f, 40f, 10f), 6, rise = true, moving = true).isEmpty())
        assertTrue(LavaLamp.drops(5f, 1f, z, 0, rise = true, moving = true).isEmpty())
        // Con algo de progreso ya aparece la primera; al 100 % están todas (sin colas en reposo).
        assertTrue(LavaLamp.drops(5f, 0.02f, z, 6, rise = true, moving = true).isNotEmpty())
        assertEquals(6, LavaLamp.drops(5f, 1f, z, 6, rise = true, moving = false).size)
        assertEquals(4, LavaLamp.drops(5f, 1f, zonas[4], 4, rise = false, moving = false).size)
        assertTrue(LavaLamp.drops(5f, 1f, z, 6, rise = true, moving = false).none { it.tail })
        // Nunca más de las que caben en la tabla.
        assertTrue(LavaLamp.drops(5f, 1f, z, 99, rise = true, moving = false).size <= LavaLamp.maxDrops)
    }

    @Test fun lasGotasSonDeterministasSeMuevenYElBucleNoSalta() {
        val z = zonas[0]
        assertEquals(LavaLamp.drops(17.3f, 0.7f, z, 6, true, true), LavaLamp.drops(17.3f, 0.7f, z, 6, true, true))
        assertTrue(LavaLamp.drops(17.3f, 0.7f, z, 6, true, true) != LavaLamp.drops(21.3f, 0.7f, z, 6, true, true), "las gotas deben moverse")
        // Quietas (animaciones apagadas): siempre en el mismo sitio, pase el tiempo que pase.
        assertEquals(LavaLamp.drops(0f, 0.7f, z, 6, true, false), LavaLamp.drops(77f, 0.7f, z, 6, true, false))
        // El instante 0 y el 120 son el mismo: el bucle infinito no da saltos.
        for (rise in listOf(true, false)) {
            val a = LavaLamp.drops(0f, 1f, z, 6, rise, true)
            val b = LavaLamp.drops(LavaLamp.loopSeconds, 1f, z, 6, rise, true)
            assertEquals(a.size, b.size)
            a.zip(b).forEach { (x, y) -> assertTrue(abs(x.x - y.x) < 0.5f && abs(x.y - y.y) < 0.5f && abs(x.r - y.r) < 0.5f, "$x / $y") }
        }
        // Movimiento lento: en 1/60 s ninguna gota se desplaza más de un par de píxeles (a 3×).
        val antes = LavaLamp.drops(30f, 1f, z, 6, true, true).filterNot { it.tail }
        val luego = LavaLamp.drops(30f + 1f / 60f, 1f, z, 6, true, true).filterNot { it.tail }
        antes.zip(luego).forEach { (x, y) -> assertTrue(hypot(x.x - y.x, x.y - y.y) < 3f, "$x → $y") }
    }

    @Test fun elTechoDeLaCapsulaGrandeQuedaBajoLaOlaYNoLate() {
        // Cápsula de la cuenta atrás: 320 × 118 dp a 3×, con el nivel de LiquidPill (17 %..43 %).
        val w = 960f
        val h = 354f
        for (p in listOf(0.05f, 0.5f, 1f)) {
            val level = 0.17f + 0.26f * p
            val z = LavaLamp.pillZone(w, h, level, inset = 18f, margin = 4.5f)
            // El valle más hondo de la ola (amplitud máxima) sigue por encima del techo de las gotas.
            assertTrue(z.ceiling >= h * (1f - level) + h * LavaLamp.surfaceAmp, "techo $z")
            assertEquals(LavaZone(18f, 18f, w - 18f, h - 18f, z.ceiling), z)
            // A lo largo del bucle, cada gota mantiene su tamaño (antes latía con la ola) y queda dentro.
            val radios = LavaLamp.drops(0f, p, z, 6, rise = true, moving = true).filterNot { it.tail }.map { it.r }
            assertTrue(radios.isNotEmpty(), "sin gotas al $p")
            var s = 0f
            while (s <= LavaLamp.loopSeconds) {
                val ds = LavaLamp.drops(s, p, z, 6, rise = true, moving = true)
                assertEquals(radios, ds.filterNot { it.tail }.map { it.r })
                ds.forEach { assertTrue(LavaLamp.inside(it, z), "fuera: $it") }
                s += 1.3f
            }
        }
    }

    @Test fun lasGotasSuben() {
        // En la cápsula grande, cada gota recorre de abajo arriba la parte llena a lo largo del ciclo.
        val z = zonas[0]
        val ys = (0..240).map { LavaLamp.drops(it * 0.5f, 1f, z, 6, rise = true, moving = true).filterNot { d -> d.tail }.first().y }
        assertTrue(ys.max() - ys.min() > (z.bottom - z.ceiling) * 0.3f, "la primera gota apenas sube: ${ys.min()}..${ys.max()}")
    }

    @Test fun puentesEntreGotasCercanas() {
        val a = LavaDrop(100f, 100f, 20f)
        assertNull(LavaLamp.neck(a, LavaDrop(200f, 100f, 20f)), "lejos: sin puente")
        assertNull(LavaLamp.neck(a, LavaDrop(102f, 100f, 5f)), "una dentro de otra: sin puente")
        assertNull(LavaLamp.neck(a, LavaDrop(130f, 100f, 0f)))
        val cerca = assertNotNull(LavaLamp.neck(a, LavaDrop(145f, 100f, 15f)))
        // Los extremos del puente están en el borde de cada gota.
        assertEquals(20f, hypot(cerca.p1.x - 100f, cerca.p1.y - 100f), 0.01f)
        assertEquals(20f, hypot(cerca.p2.x - 100f, cerca.p2.y - 100f), 0.01f)
        assertEquals(15f, hypot(cerca.p3.x - 145f, cerca.p3.y - 100f), 0.01f)
        assertEquals(15f, hypot(cerca.p4.x - 145f, cerca.p4.y - 100f), 0.01f)
        assertNotNull(LavaLamp.neck(a, LavaDrop(125f, 100f, 15f)), "solapadas: puente")
        // Al separarse, el puente se estrecha hasta casi nada antes de desaparecer (sin saltos).
        val casi = assertNotNull(LavaLamp.neck(a, LavaDrop(155.5f, 100f, 15f)))
        assertTrue(hypot(casi.p1.x - casi.p2.x, casi.p1.y - casi.p2.y) < hypot(cerca.p1.x - cerca.p2.x, cerca.p1.y - cerca.p2.y))
        assertEquals(LavaLamp.neck(a, LavaDrop(145f, 100f, 15f)), cerca)
    }

    // ── Cápsulas ──

    @Test fun lasCapsulasDeLavaSeDibujanConYSinAnimaciones() {
        var anim by mutableStateOf(true)
        rule.setContent {
            CompositionLocalProvider(LocalVisualPrefs provides VisualPrefs(animationsEnabled = anim)) {
                Column {
                    val pal = EventPalettes.Peach
                    for (look in PillLook.entries) LavaPill(0.5f, pal.liquidTop, pal.liquidBottom, look, Modifier.fillMaxWidth().height(118.dp), rim = pal.accent) {
                        Text("Cumpleaños de Ana · $look")
                    }
                    LavaPill(1f, pal.liquidTop, pal.liquidBottom, PillLook.GLASS, Modifier.fillMaxWidth().height(118.dp)) { Text("lleno") }
                    LavaPill(0f, pal.liquidTop, pal.liquidBottom, PillLook.GLASS, Modifier.fillMaxWidth().height(118.dp)) { Text("vacío") }
                    HorizontalLavaCapsule(0.42f, pal, Modifier.width(200.dp).height(14.dp))
                    HorizontalLavaCapsule(0f, pal, Modifier.width(96.dp).height(12.dp))
                    // Los envoltorios de la integración: lava en los cumpleaños, la cápsula de siempre en lo demás.
                    LavaOrLiquidPill(false, 0.3f, pal.liquidTop, pal.liquidBottom, PillLook.GLASS, Modifier.fillMaxWidth().height(118.dp)) { Text("normal") }
                    LavaOrLiquidPill(true, 0.6f, pal.liquidTop, pal.liquidBottom, PillLook.GLASS, Modifier.fillMaxWidth().height(118.dp)) { Text("cumple") }
                    LavaOrLiquidCapsule(true, 0.77f, pal, Modifier.width(96.dp).height(12.dp))
                    LavaOrLiquidCapsule(false, 0.66f, pal, Modifier.width(96.dp).height(12.dp))
                }
            }
        }
        // Encendidas, apagadas (gotas quietas) y otra vez encendidas.
        for (on in listOf(true, false, true)) {
            anim = on
            rule.mainClock.advanceTimeBy(2_000)
            rule.onNodeWithText("Cumpleaños de Ana · GLASS").assertExists()
            rule.onNodeWithText("Cumpleaños de Ana · NEON").assertExists()
            rule.onNodeWithText("lleno").assertExists()
            rule.onNodeWithContentDescription("100 % del camino").assertExists()
            rule.onNodeWithContentDescription("0 % del camino").assertExists()
            rule.onNodeWithContentDescription("Progreso 42 %").assertExists()
            rule.onNodeWithContentDescription("Progreso 0 %").assertExists()
            rule.onNodeWithText("normal").assertExists()
            rule.onNodeWithText("cumple").assertExists()
            rule.onNodeWithContentDescription("30 % del camino").assertExists()
            rule.onNodeWithContentDescription("60 % del camino").assertExists()
            rule.onNodeWithContentDescription("Progreso 77 %").assertExists()
            rule.onNodeWithContentDescription("Progreso 66 %").assertExists()
        }
    }
}
