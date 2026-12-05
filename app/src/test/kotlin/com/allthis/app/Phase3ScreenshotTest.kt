package com.allthis.app

import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.allthis.core.data.AllThisData
import com.allthis.core.data.model.DocumentCategory
import com.allthis.core.data.repository.OcrScheduler
import com.allthis.core.security.InsecureTestWrapper
import com.allthis.core.security.UnlockSession
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream

/** Capturas de la fase 3 (seguridad y copias) con datos de DEMOSTRACIÓN creados por la prueba. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h880dp-xxhdpi")
class Phase3ScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @After fun tearDown() { UnlockSession.lockAll() }

    private fun shot(name: String) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(2_500)
        compose.onRoot().captureRoboImage("screenshots/$name.png")
    }

    private fun openProfileRow(label: String) {
        compose.onNodeWithText("Perfil").performClick()
        compose.waitForIdle()
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(label))
        compose.onNodeWithText(label).performClick()
        compose.waitForIdle()
    }

    @Test fun backupScreen() {
        // Robolectric no tiene Android Keystore.
        AllThisData.get.keyWrapper = InsecureTestWrapper()
        openProfileRow("Copias de seguridad")
        shot("19_copias")
        compose.onNodeWithText("Contraseña").performTextInput("mi frase de recuperación")
        compose.onNodeWithText("Repite la contraseña").performTextInput("mi frase de recuperación")
        compose.onNodeWithText("Guardar contraseña").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Hacer copia ahora").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Hacer copia ahora").performClick()
        compose.waitUntil(20_000) { compose.onAllNodesWithText("Última copia", substring = true).fetchSemanticsNodes().isNotEmpty() }
        shot("20_copia_hecha")
    }

    @Test fun securityScreen() {
        openProfileRow("Seguridad y privacidad")
        shot("21_seguridad")
    }

    @Test fun vault() {
        val data = AllThisData.get
        data.keyWrapper = InsecureTestWrapper()
        runBlocking {
            data.ocrScheduler = OcrScheduler { }
            val bytes = "%PDF-1.4 nómina".toByteArray()
            val f = data.files.store(ByteArrayInputStream(bytes), "nomina_noviembre.pdf", "application/pdf", null) { _, _ -> }.file
            val id = data.documents.createFromFile(f, "Nómina noviembre", DocumentCategory.PAYROLL)
            data.documents.moveToVault(id)
            val d = data.files.store(ByteArrayInputStream("%PDF dni".toByteArray()), "dni.pdf", "application/pdf", null) { _, _ -> }.file
            data.documents.moveToVault(data.documents.createFromFile(d, "DNI (ambas caras)", DocumentCategory.IDENTITY))
        }
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Archivos"))
        // Que la tarjeta no quede tapada por la barra inferior.
        compose.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp(startY = centerY, endY = centerY - 500f) }; compose.waitForIdle()
        compose.onNodeWithText("Archivos").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Documentos").onFirst().performClick(); compose.waitForIdle() // subnodo dentro del área
        shot("22_archivos_boveda")
        compose.onNodeWithText("Bóveda privada").performClick()
        compose.waitForIdle()
        // En Robolectric el teléfono no tiene bloqueo de pantalla: la bóveda explica cómo activarlo.
        shot("23_boveda_bloqueada")
        UnlockSession.unlock(UnlockSession.VAULT)
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Nómina noviembre").fetchSemanticsNodes().isNotEmpty() }
        shot("24_boveda")
    }

    @Test fun appLockedNeverLocksUserOut() {
        runBlocking { AllThisData.get.security.setAppLock(true) }
        // Robolectric: el «teléfono» no tiene bloqueo de pantalla → se explica y se permite continuar.
        compose.waitUntil(10_000) { compose.onAllNodesWithText("El teléfono no tiene bloqueo de pantalla").fetchSemanticsNodes().isNotEmpty() }
        shot("25_app_bloqueada")
        compose.onNodeWithText("Continuar").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Buscar en AllThis…").fetchSemanticsNodes().isNotEmpty() }
        org.junit.Assert.assertFalse(runBlocking { AllThisData.get.security.current().appLock })
    }
}
