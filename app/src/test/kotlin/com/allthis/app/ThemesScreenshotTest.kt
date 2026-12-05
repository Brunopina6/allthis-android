package com.allthis.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.allthis.core.data.AllThisData
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Capturas de los temas (Salvia, Terracota, Esmeralda, Amatista, Azul y Neón) con datos de DEMOSTRACIÓN y un nombre
 * ficticio: Inicio arriba y desplazado, Agenda, Módulos y Perfil. Se guardan en app/screenshots/themes/.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h880dp-xxhdpi")
class ThemesScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun shot(name: String) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(2_500)
        compose.onRoot().captureRoboImage("screenshots/themes/$name.png")
    }

    private fun tab(label: String) {
        compose.onNodeWithContentDescription(label).performClick()
        compose.mainClock.advanceTimeBy(800)
    }

    private fun tour(key: String, profileTab: String = "Perfil", middleTab: String? = "Módulos") {
        runBlocking {
            AllThisData.get.demo.seed()
            AllThisData.get.prefs.setUserName("Alex")
            AllThisData.get.prefs.setAppTheme(key)
        }
        compose.mainClock.advanceTimeBy(1_000)
        shot("${key}_1_inicio")
        repeat(2) { compose.onRoot().performTouchInput { swipeUp() } }
        shot("${key}_2_inicio_abajo")
        tab("Agenda")
        shot("${key}_3_agenda")
        middleTab?.let { tab(it); shot("${key}_4_${java.text.Normalizer.normalize(it.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("[^a-z ]"), "").replace(' ', '_')}") }
        tab(profileTab)
        shot("${key}_5_perfil")
    }

    @After fun reset() { runBlocking {
        AllThisData.get.prefs.setAppTheme("classic")
        AllThisData.get.prefs.setUserName("")
        AllThisData.get.prefs.setThemeTints("")
    } }

    @Test fun sage() = tour("sage", profileTab = "Más", middleTab = "Mi mente")
    @Test fun terracotta() = tour("terracotta")
    @Test fun emerald() = tour("emerald")
    @Test fun amethyst() = tour("amethyst")
    @Test fun blue() = tour("blue")
    @Test fun neon() = tour("neon")

    /** Un tono alternativo por tema (Inicio) y el selector de tonos en Perfil. */
    private fun tinted(key: String, tint: String, profile: Boolean = false) {
        runBlocking {
            AllThisData.get.demo.seed()
            AllThisData.get.prefs.setUserName("Alex")
            AllThisData.get.prefs.setThemeTints("$key=$tint")
            AllThisData.get.prefs.setAppTheme(key)
        }
        compose.mainClock.advanceTimeBy(1_000)
        shot("tono_${key}_${tint}")
        if (profile) {
            tab("Perfil")
            compose.onAllNodes(androidx.compose.ui.test.hasScrollAction()).onFirst().performScrollToNode(androidx.compose.ui.test.hasText("Tono de", substring = true))
            compose.onRoot().performTouchInput { swipeUp(startY = centerY, endY = centerY - 500f) }
            shot("tono_${key}_selector")
        }
    }

    @Test fun tintSage() = tinted("sage", "eucalyptus")
    @Test fun tintTerracotta() = tinted("terracotta", "coral", profile = true)
    @Test fun tintEmerald() = tinted("emerald", "jade")
    @Test fun tintAmethyst() = tinted("amethyst", "orchid")
    @Test fun tintBlue() = tinted("blue", "indigo")
    @Test fun tintNeon() = tinted("neon", "magenta")
}
