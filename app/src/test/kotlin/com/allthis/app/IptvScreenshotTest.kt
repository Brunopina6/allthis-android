package com.allthis.app

import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.allthis.core.data.AllThisData
import com.allthis.core.iptv.CheckResult
import com.allthis.core.iptv.CheckStatus
import com.allthis.core.iptv.ImportSource
import com.allthis.core.iptv.IptvImporter
import com.allthis.core.iptv.IptvPlaylist
import com.allthis.core.security.InsecureTestWrapper
import com.allthis.core.security.UnlockSession
import com.allthis.feature.iptv.IptvStore
import com.allthis.feature.iptv.IptvViewModel
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * IPTV Analyzer (NODE-IPT) con una lista SINTÉTICA (dominios .example, credenciales inventadas). Los estados de la
 * captura son resultados guardados a mano en la prueba; no se hace ninguna petición de red.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h880dp-xxhdpi")
class IptvScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val data get() = AllThisData.get
    private lateinit var dir: File
    private val secret = "Ficticia123"

    private val m3u = """
        #EXTM3U url-tvg="https://epg.example/guia.xml"
        #EXTINF:-1 tvg-id="noticias" group-title="Noticias",Noticias 24 (ejemplo)
        https://tv.example/noticias/index.m3u8
        #EXTINF:-1 group-title="Noticias",Noticias 24 HD (ejemplo)
        https://TV.example/noticias/index.m3u8
        #EXTINF:-1 group-title="Deportes",Deportes 1 (ejemplo)
        http://tv.example:8080/live/usuario.demo/$secret/101.ts
        #EXTINF:-1 group-title="Cine",Cine clásico (ejemplo)
        http://tv.example:8080/get.php?username=usuario.demo&password=$secret&type=m3u_plus
        #EXTINF:-1 group-title="Música",Radio música (ejemplo)
        https://radio.example/musica.m3u8
        #EXTINF:-1 group-title="Infantil",Dibujos (ejemplo)
        https://tv.example/infantil/caido.m3u8
    """.trimIndent() + "\n"

    @Before fun seed() {
        data.keyWrapper = InsecureTestWrapper()
        val ctx = compose.activity.applicationContext
        dir = File(ctx.filesDir, "iptv")
        val store = IptvStore(dir) { data.secrets.getOrCreateKey(IptvViewModel.KEY) }
        val preview = IptvImporter.analyze(m3u)
        val now = System.currentTimeMillis()
        var p = IptvPlaylist.build("ejemplo", "Mi lista de ejemplo", now, ImportSource.FILE, preview) { "c$it" }.copy(permissionConfirmed = true)
        val results = listOf(
            CheckResult(CheckStatus.VALID_FORMAT, 200, 142, detail = "Cabecera HLS (#EXTM3U con #EXT-X-)", checkedAt = now),
            CheckResult(CheckStatus.ACCESSIBLE, 200, 310, detail = "Los primeros bytes parecen MPEG-TS", checkedAt = now),
            CheckResult(CheckStatus.HTTP_ERROR, 401, 95, detail = "401: requiere identificarse", checkedAt = now),
            CheckResult(CheckStatus.VALID_FORMAT, 206, 88, checkedAt = now),
            CheckResult(CheckStatus.TIMEOUT, detail = "El servidor no respondió a tiempo", checkedAt = now),
        )
        p = p.copy(channels = p.channels.mapIndexed { i, c -> results.getOrNull(i)?.let { c.withResult(it) } ?: c }.mapIndexed { i, c -> if (i == 0) c.copy(favorite = true) else c })
        store.save(p)
    }

    @After fun tearDown() {
        dir.deleteRecursively()
        UnlockSession.lockAll()
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(2_500)
        compose.onRoot().captureRoboImage("screenshots/$name.png")
    }

    private fun waitText(text: String) = compose.waitUntil(8_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    @Test fun iptvAnalyzer() {
        repeat(3) { compose.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp() }; compose.waitForIdle() }
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Herramientas"))
        compose.onAllNodesWithText("Herramientas").onFirst().performClick()
        compose.waitForIdle()
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("IPTV Analyzer"))
        compose.onAllNodesWithText("IPTV Analyzer").onFirst().performClick()
        waitText("Mi lista de ejemplo")
        shot("100_iptv")

        compose.onAllNodesWithText("Mi lista de ejemplo").onFirst().performClick()
        waitText("Tengo permiso para comprobar")
        // La lista es perezosa: se baja hasta los canales para que se compongan.
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Deportes 1 (ejemplo)"))
        waitText("Noticias 24 (ejemplo)")
        // Ninguna contraseña en pantalla: solo «•••».
        assertFalse(compose.onAllNodesWithText(secret, substring = true).fetchSemanticsNodes().isNotEmpty())
        shot("101_iptv_lista")
    }
}
