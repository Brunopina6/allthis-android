package com.allthis.app

import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.allthis.core.data.AllThisData
import com.allthis.core.data.model.EmergencySection
import com.allthis.core.data.model.LifeRecord
import com.allthis.core.data.model.RecordKind
import com.allthis.core.security.UnlockSession
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Capturas de los registros personales y el ciclo menstrual (0.9.18) con datos de EJEMPLO ficticios. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h880dp-xxhdpi")
class RecordsScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val data get() = AllThisData.get

    @Before fun seed() { runBlocking { data.demoRecords.seed() } }

    @After fun tearDown() {
        runBlocking { data.demoRecords.removeDemo() }
        UnlockSession.lockAll()
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(2_500)
        compose.onRoot().captureRoboImage("screenshots/$name.png")
    }

    private fun waitText(text: String) = compose.waitUntil(5_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    /** Inicio → área → subnodo (si el área tiene uno solo, se abre directamente). */
    private fun open(area: String, sub: String?) {
        repeat(3) { compose.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp() }; compose.waitForIdle() }
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(area))
        compose.onAllNodesWithText(area).onFirst().performClick()
        compose.waitForIdle()
        if (sub != null) {
            compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(sub))
            compose.onAllNodesWithText(sub).onFirst().performClick()
            compose.waitForIdle()
        }
    }

    @Test fun objetosPrestados() {
        open("Hogar", "Objetos prestados")
        waitText("Taladro (ejemplo)")
        shot("79_objetos_prestados")
    }

    @Test fun plantas() {
        open("Hogar", "Plantas y jardín")
        waitText("Potus (ejemplo)")
        shot("80_plantas")
    }

    @Test fun dineroPrestado() {
        open("Finanzas", "Dinero prestado y gastos compartidos")
        waitText("Saldo por persona")
        shot("81_dinero_prestado")
    }

    @Test fun viajes() {
        open("Viajes", null)
        waitText("Lisboa (ejemplo)")
        shot("82_viajes")
    }

    @Test fun diario() {
        open("Mi mente", "Diario y recuerdos")
        waitText("Tal día como hoy")
        shot("83_diario")
    }

    @Test fun objetivosYHabitos() {
        open("Agenda", "Objetivos y hábitos")
        waitText("Leer 20 minutos (ejemplo)")
        shot("84_objetivos_habitos")
    }

    @Test fun cicloMenstrual() {
        open("Salud", "Ciclo menstrual")
        waitText("Días fértiles (estimado)")
        shot("85_ciclo_menstrual")
    }

    @Test fun mascotas() {
        open("Familia", "Mascotas")
        waitText("Vacuna trivalente")
        shot("86_mascotas")
    }

    @Test fun regalos() {
        open("Familia", "Regalos y relaciones")
        waitText("Libro de fotografía")
        shot("87_regalos")
    }

    @Test fun dondeGuarde() {
        open("Hogar", "Dónde guardé las cosas")
        waitText("Pasaportes (ejemplo)")
        shot("88_donde_guarde")
    }

    // ---------------- 0.9.19
    @Test fun despensa() {
        open("Hogar", "Despensa y caducidades")
        waitText("Leche (ejemplo)")
        shot("89_despensa")
    }

    @Test fun listaDeDeseos() {
        open("Compras", "Precios y deseos")
        waitText("Cafetera (ejemplo)")
        shot("90_lista_deseos")
    }

    @Test fun fichaDeEmergencia() {
        // La ficha nunca lleva ejemplos en la app; estos datos ficticios solo existen en esta prueba (isDemo para limpiarlos).
        runBlocking {
            listOf(
                LifeRecord(kind = RecordKind.EMERGENCY, title = "0+", status = EmergencySection.BLOOD.name, isDemo = true),
                LifeRecord(kind = RecordKind.EMERGENCY, title = "Penicilina", note = "Urticaria", status = EmergencySection.ALLERGY.name, isDemo = true),
                LifeRecord(kind = RecordKind.EMERGENCY, title = "Asma leve", status = EmergencySection.CONDITION.name, isDemo = true),
                LifeRecord(kind = RecordKind.EMERGENCY, title = "Salbutamol inhalador", note = "Si hay crisis", status = EmergencySection.MEDICATION.name, isDemo = true),
                LifeRecord(kind = RecordKind.EMERGENCY, title = "Hermana", person = "Nombre ficticio", place = "600 000 000", status = EmergencySection.CONTACT.name, isDemo = true),
            ).forEach { data.records.save(it) }
        }
        open("Salud", "Ficha de emergencia")
        waitText("Penicilina")
        shot("91_ficha_emergencia")
    }

    @Test fun repartosEntreVarios() {
        open("Finanzas", "Dinero prestado y gastos compartidos")
        waitText("Saldo por persona")
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Casa rural (ejemplo)"))
        compose.waitForIdle()
        compose.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp(startY = bottom * 0.8f, endY = bottom * 0.35f) }
        compose.waitForIdle()
        shot("92_repartos")
    }

    // ---------------- 0.9.20
    @Test fun recetas() {
        open("Hogar", "Recetas y menú semanal")
        waitText("Tortilla de patatas (ejemplo)")
        compose.onAllNodesWithText("Ver receta").onFirst().performClick()
        compose.waitForIdle()
        shot("93_recetas")
    }

    @Test fun menuSemanal() {
        open("Hogar", "Recetas y menú semanal")
        waitText("Tortilla de patatas (ejemplo)")
        compose.onAllNodesWithText("Menú semanal").onFirst().performClick()
        compose.waitForIdle()
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Copiar lo que falta"))
        compose.waitForIdle()
        shot("94_menu_semanal")
    }

    @Test fun suministros() {
        open("Hogar", "Suministros")
        waitText("Luz de casa (ejemplo)")
        shot("95_suministros")
    }

    @Test fun fichaje() {
        open("Trabajo", "Fichaje y horas")
        waitText("Fichar entrada")
        // La semana anterior siempre tiene los fichajes de ejemplo completos.
        compose.onAllNodesWithContentDescription("Semana anterior").onFirst().performClick()
        compose.waitForIdle()
        waitText("Volver a esta semana")
        shot("96_fichaje")
    }

    // 0.9.21 · Mi garaje (pantallas en feature-mobility, datos de ejemplo en RecordsDemo)
    @Test fun aparcamiento() {
        open("Mi garaje", "Aparcamiento por Bluetooth")
        waitText("Plaza del Ejemplo 4 (ejemplo)")
        waitText("Quedan")
        shot("97_aparcamiento")
    }

    @Test fun trayectos() {
        open("Mi garaje", "Trayectos")
        waitText("Laborales")
        // Los ejemplos son de los últimos días: el día 1 del mes, el de ayer cae en el mes anterior.
        if (java.time.LocalDate.now().dayOfMonth == 1) {
            compose.onAllNodesWithContentDescription("Mes anterior").onFirst().performClick()
            compose.waitForIdle()
        }
        waitText("Visita a un cliente (ejemplo)")
        shot("98_trayectos")
    }
}
