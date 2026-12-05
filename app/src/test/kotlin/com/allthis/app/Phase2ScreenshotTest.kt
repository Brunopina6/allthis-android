package com.allthis.app

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.allthis.core.data.AllThisData
import com.allthis.core.data.model.DocumentCategory
import com.allthis.core.data.model.OcrState
import com.allthis.core.data.repository.OcrScheduler
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.ZoneId

/** Capturas de las pantallas de la fase 2 con datos de DEMOSTRACIÓN creados por la propia prueba. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h880dp-xxhdpi")
class Phase2ScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun shot(name: String) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(2_500)
        compose.onRoot().captureRoboImage("screenshots/$name.png")
    }

    private fun openTile(label: String) {
        // Hasta el final: así la rejilla queda por encima de la barra inferior y el toque llega al acceso.
        repeat(3) { compose.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp() }; compose.waitForIdle() }
        compose.onAllNodesWithText(label).onFirst().performClick()
        compose.waitForIdle()
    }

    private fun seedDocuments() = runBlocking {
        val data = AllThisData.get
        data.ocrScheduler = OcrScheduler { }
        val bmp = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888)
        Canvas(bmp).apply {
            drawColor(android.graphics.Color.WHITE)
            val p = Paint().apply { color = android.graphics.Color.rgb(60, 60, 60); textSize = 42f }
            drawText("TICKET", 200f, 120f, p); drawText("Lavadora X 499,00 €", 60f, 260f, p)
            p.color = android.graphics.Color.rgb(94, 143, 98); drawRect(60f, 320f, 540f, 340f, p)
        }
        val png = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val img = data.files.store(ByteArrayInputStream(png), "ticket_lavadora.png", "image/png", png.size.toLong()) { _, _ -> }.file
        val t = data.documents.createFromFile(img, "Ticket lavadora", DocumentCategory.TICKETS, tags = listOf("garantía", "hogar"))
        data.documents.setOcr(t, "TICKET\nElectrodomésticos López\nLavadora X 499,00 €\nGarantía 3 años", OcrState.DONE)
        val pdfBytes = "%PDF-1.4 demo".toByteArray()
        val pdf = data.files.store(ByteArrayInputStream(pdfBytes), "Contrato alquiler.pdf", "application/pdf", null) { _, _ -> }.file
        data.documents.createFromFile(pdf, "Contrato de alquiler", DocumentCategory.CONTRACTS)
        val zone = ZoneId.systemDefault()
        val pass = data.documents.createLink("https://www.ejemplo.es/cita-pasaporte", "Cita renovación pasaporte", DocumentCategory.IDENTITY)
        data.documents.get(pass)?.let { data.documents.save(it.copy(expiresAt = LocalDate.now(zone).plusDays(41).atStartOfDay(zone).toInstant().toEpochMilli(), remindDaysBefore = 30)) }
        val zip = data.files.store(ByteArrayInputStream(ByteArray(2_400_000) { (it % 7).toByte() }), "fotos_viaje.zip", "application/zip", null) { _, _ -> }.file
        data.documents.createFromFile(zip, "Fotos del viaje", DocumentCategory.PHOTOS, inInbox = true)
        t
    }

    @Test fun inbox() {
        runBlocking { AllThisData.get.demo.seed() }
        seedDocuments()
        compose.waitForIdle()
        openTile("Mi mente")
        compose.onAllNodesWithText("Vaciar mi mente").onFirst().performClick(); compose.waitForIdle() // subnodo dentro del área
        shot("10_mi_mente")
    }

    @Test fun documents() {
        val ticket = seedDocuments()
        compose.waitForIdle()
        openTile("Archivos")
        compose.onAllNodesWithText("Documentos").onFirst().performClick(); compose.waitForIdle() // subnodo dentro del área
        shot("11_archivos")
        compose.onNodeWithText("Ticket lavadora").performClick()
        shot("12_documento")
        compose.activity.onBackPressedDispatcher.onBackPressed()
        compose.waitForIdle()
        compose.onAllNodesWithText("Cita renovación pasaporte").onFirst().performClick()
        shot("13_documento_caducidad")
    }

    @Test fun calendarViews() {
        runBlocking { AllThisData.get.demo.seed() }
        compose.waitForIdle()
        compose.onNodeWithText("Calendario").performClick()
        compose.onNodeWithText("Semana").performClick()
        shot("14_calendario_semana")
        compose.onNodeWithText("Día").performClick()
        shot("15_calendario_dia")
    }

    @Test fun search() {
        runBlocking { AllThisData.get.demo.seed() }
        seedDocuments()
        compose.waitForIdle()
        Thread.sleep(1500) // el índice se construye en segundo plano
        compose.onNodeWithText("Buscar en AllThis…").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Buscar en AllThis").onFirst().performTextInput("lavadra")
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Ticket lavadora").fetchSemanticsNodes().isNotEmpty() }
        shot("16_buscador")
    }

    @Test fun quickAdd() {
        compose.onNodeWithContentDescription("Añadir").performClick()
        shot("17_anadir")
    }
}

/** Pantalla de importación al compartir un enlace desde otra app. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h880dp-xxhdpi")
class ShareScreenshotTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun shareLink() {
        val intent = Intent(ApplicationProvider.getApplicationContext(), ShareActivity::class.java)
            .setAction(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, "Receta de lasaña de verduras https://www.ejemplo.es/recetas/lasana")
        ActivityScenario.launch<ShareActivity>(intent).use {
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(1_500)
            compose.onRoot().captureRoboImage("screenshots/18_compartir.png")
        }
    }
}
