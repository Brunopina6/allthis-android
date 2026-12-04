package com.allthis.app

import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.allthis.core.ai.AiHub
import com.allthis.core.ai.LocalLlm
import com.allthis.core.data.AllThisData
import com.allthis.core.security.InsecureTestWrapper
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Capturas de la IA local. En las pruebas NO hay modelo real: «Organizar» usa un motor falso con texto fijo. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h880dp-xxhdpi")
class AiScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val hub get() = AiHub.get(AllThisData.get.appContext)

    @Before fun setUp() {
        AllThisData.get.keyWrapper = InsecureTestWrapper()
        // Robolectric no simula un procesador de 64 bits; el Redmi sí lo tiene (arm64-v8a).
        org.robolectric.util.ReflectionHelpers.setStaticField(android.os.Build::class.java, "SUPPORTED_64_BIT_ABIS", arrayOf("arm64-v8a"))
    }

    @After fun tearDown() = runBlocking {
        hub.llmOverride = null
        hub.prefs.setConsent(false)
        hub.prefs.setModel(null)
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(2_500)
        compose.onRoot().captureRoboImage("screenshots/$name.png")
    }

    private fun openAi() {
        repeat(3) { compose.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp() }; compose.waitForIdle() }
        compose.onAllNodesWithText("IA").onFirst().performClick()
        compose.waitForIdle()
    }

    private fun waitText(text: String) = runCatching { compose.waitUntil(5_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() } }.onFailure { println(compose.onRoot(useUnmergedTree = false).printToString(maxDepth = 30)); throw it }.getOrThrow()

    @Test fun introAndModels() {
        openAi()
        waitText("Activar la IA local")
        shot("57_ia_presentacion")
        compose.onAllNodesWithText("Activar la IA local").onFirst().performClick()
        waitText("Qwen3 0,6B")
        shot("58_ia_modelos")
    }

    @Test fun organizeWithFakeEngine() {
        hub.llmOverride = object : LocalLlm {
            override suspend fun generate(system: String, prompt: String, maxOutputTokens: Int) =
                "TAREA | Llamar al taller | mañana llamar al taller a las 9\nTAREA | Comprar pilas | comprar pilas\nNOTA | Regalo para Ana | idea: un libro de cocina para Ana"
            override fun stop() {}
            override fun close() {}
        }
        runBlocking { hub.prefs.setConsent(true) }
        openAi()
        waitText("Proponer tareas y notas")
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("mañana llamar al taller a las 9, comprar pilas; idea: un libro de cocina para Ana")
        compose.onAllNodesWithText("Proponer tareas y notas").onFirst().performClick()
        waitText("Revisa antes de guardar")
        shot("59_ia_organizar")
    }
}
