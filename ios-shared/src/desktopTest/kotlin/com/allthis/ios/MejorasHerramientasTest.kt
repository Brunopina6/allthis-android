package com.allthis.ios

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.AppThemes
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.Channel
import com.allthis.ios.data.CleanRecord
import com.allthis.ios.data.IptvRules
import com.allthis.ios.data.M3u
import com.allthis.ios.data.Net
import com.allthis.ios.data.NetLink
import com.allthis.ios.data.NetPath
import com.allthis.ios.data.Playlist
import com.allthis.ios.data.Severity
import com.allthis.ios.data.ShareNames
import com.allthis.ios.data.Store
import com.allthis.ios.ui.Contrast
import com.allthis.ios.ui.favoriteTint
import com.allthis.ios.ui.severityTextColor
import com.allthis.ios.ui.warningTextColor
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Mejoras de Herramientas (9-dic): errores corregidos, huecos de IPTV frente a Android y pulido. */
class MejorasHerramientasTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-mejoras-herr").toFile().path)
        Net.fake = null; Net.fakeProbe = null; BackupFiles.toPick = null; BackupFiles.lastShared = null
        NetPath.link = NetLink.UNKNOWN
    }

    @After fun despues() { Net.fakeProbe = null; com.allthis.ios.data.NetProbe.fakeResolve = null; NetPath.link = NetLink.UNKNOWN; ThemeState.current = AppThemes.Classic }

    // ───────────── 1. Temporizadores: «Crear sin empezar» con duración no válida ─────────────

    @Test fun crearSinEmpezarConDuracionNoValidaNoCierraLaApp() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Timers) }
        rule.onNodeWithTag("minutos").performTextClearance()
        rule.onNodeWithTag("crear-temporizador").performClick() // vacío: antes, NullPointerException
        rule.onNodeWithTag("minutos").performTextInput("0")
        rule.onNodeWithTag("crear-temporizador").performClick() // 0 minutos: igual
        rule.waitForIdle()
        assertTrue(store.data.value.timers.isEmpty(), "no se crea nada con una duración no válida")
        rule.onNodeWithText("Elige una duración entre 1 segundo y 24 horas.").assertExists()
        // Con una duración válida sí se crea, parado.
        rule.onNodeWithTag("minutos").performTextClearance()
        rule.onNodeWithTag("minutos").performTextInput("2")
        rule.onNodeWithTag("crear-temporizador").performClick()
        rule.waitForIdle()
        val t = store.data.value.timers.single()
        assertEquals(120, t.totalSec); assertFalse(t.running)
    }

    // ───────────── 2 y 3. IPTV: vista previa sin resumen repetido y archivo cortado ─────────────

    private val conGuia = """
        #EXTM3U url-tvg="https://guia.example.org/epg.xml"
        #EXTINF:-1 group-title="Noticias",Uno
        https://tv.example.org/uno.m3u8
        #EXTINF:-1 group-title="Noticias",Uno HD
        https://tv.example.org/uno.m3u8
        #EXTINF:-1 group-title="Cine",Dos
        https://tv.example.org/dos.m3u8
    """.trimIndent()

    @Test fun vistaPreviaSinResumenRepetido() {
        rule.setContent { AllThisIosApp(Store(), Screen.Iptv) }
        rule.onNodeWithTag("pegar-m3u").performTextInput(conGuia)
        rule.onNodeWithTag("revisar").performClick()
        rule.waitForIdle()
        // Dos líneas de resumen (duplicados fusionados y guía): antes salían cuatro, cada una dos veces.
        rule.onAllNodesWithTag("resumen-iptv").assertCountEquals(2)
        rule.onAllNodesWithTag("iptv-cortado").assertCountEquals(0)
    }

    @Test fun archivoCortadoSeAvisa() {
        val cortado = "#EXTM3U\n#EXTINF:-1,Uno\nhttps://tv.example.org/uno.m3u8\n#EXTINF:-1,Dos"
        assertTrue(M3u.parse(cortado).truncated)
        assertFalse(M3u.parse(conGuia).truncated)
        assertFalse(M3u.parse("https://tv.example.org/a.m3u8").truncated)
        rule.setContent { AllThisIosApp(Store(), Screen.Iptv) }
        rule.onNodeWithTag("pegar-m3u").performTextInput(cortado)
        rule.onNodeWithTag("revisar").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("iptv-cortado").assertTextContains("parece cortado", substring = true)
    }

    // ───────────── 4. Exportar: nombre de archivo seguro y guía conservada ─────────────

    @Test fun nombresDeArchivoSeguros() {
        assertEquals("Deportes 12 HD.m3u", IptvRules.fileName("Deportes 1/2: HD"))
        assertEquals("lista.m3u", IptvRules.fileName("///"))
        assertEquals("Fútbol_y-cine.m3u", IptvRules.fileName("Fútbol_y-cine"))
        assertEquals(40 + 4, IptvRules.fileName("x".repeat(80)).length)
        assertEquals("a-b-c.m3u", ShareNames.safe("a/b:c.m3u"))
        assertEquals("-x", ShareNames.safe("../x"))
        assertEquals("archivo", ShareNames.safe("  "))
        val largo = ShareNames.safe("n".repeat(300) + ".csv")
        assertEquals(120, largo.length); assertTrue(largo.endsWith(".csv"))
    }

    @Test fun guiaSeGuardaYSeExportaConNombreSeguro() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Iptv) }
        rule.onNodeWithTag("pegar-m3u").performTextInput(conGuia)
        rule.onNodeWithTag("revisar").performClick()
        rule.onNodeWithTag("nombre-lista").performTextInput("Casa 1/2")
        rule.onNodeWithTag("guardar-lista").performClick()
        rule.waitForIdle()
        val p = store.data.value.playlists.single()
        assertEquals(listOf("https://guia.example.org/epg.xml"), p.epg, "la guía de la cabecera se guarda con la lista")
        rule.onNodeWithText("Casa 1/2").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Exportar sin credenciales").performClick()
        val (name, text) = BackupFiles.lastShared!!
        assertEquals("Casa 12.m3u", name, "sin «/», que en el iPhone impedía escribir el archivo")
        assertTrue(text.startsWith("#EXTM3U url-tvg=\"https://guia.example.org/epg.xml\""), text)
    }

    // ───────────── 5. Canales repetidos de una lista antigua ─────────────

    @Test fun canalesRepetidosNoCierranLaLista() {
        val store = Store()
        val c = Channel("Uno", "https://tv.example.org/uno.m3u8")
        store.update { it.copy(playlists = listOf(Playlist("p1", "Antigua", listOf(c, c, Channel("Dos", "https://tv.example.org/dos.m3u8")), 1))) }
        assertEquals(3, IptvRules.keys(store.data.value.playlists.single().channels).toSet().size)
        rule.setContent { AllThisIosApp(store, Screen.Iptv) }
        rule.onNodeWithText("Antigua").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag("canal").assertCountEquals(3)
    }

    // ───────────── 6. Comprobar: permiso declarado y sin conexión, como Android ─────────────

    @Test fun reglasDeComprobacion() {
        val p = Playlist("p", "L", listOf(Channel("Uno", "https://a.example/1")))
        assertEquals("Marca antes «Tengo permiso para comprobar esta lista».", IptvRules.blockReason(p, NetLink.UNMETERED))
        assertEquals("Sin conexión: conéctate a una red para comprobar la lista.", IptvRules.blockReason(p.copy(permission = true), NetLink.OFFLINE))
        assertNull(IptvRules.blockReason(p.copy(permission = true), NetLink.METERED))
        assertNull(IptvRules.blockReason(p.copy(permission = true), NetLink.UNKNOWN))
    }

    @Test fun sinPermisoOSinConexionNoSeHaceNingunaPeticion() {
        var calls = 0
        Net.fakeProbe = { calls++; 200 }
        com.allthis.ios.data.NetProbe.fakeResolve = { listOf("93.184.216.34") }
        val store = Store()
        store.update { it.copy(playlists = listOf(Playlist("p1", "Mía", listOf(Channel("Uno", "https://a.example/1"), Channel("Dos", "https://a.example/2")), 1))) }
        rule.setContent { AllThisIosApp(store, Screen.Iptv) }
        rule.onNodeWithText("Mía").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Comprobar (hasta 30)").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("aviso-comprobar").assertTextContains("Tengo permiso", substring = true)
        assertEquals(0, calls, "sin permiso no se conecta con ningún servidor")

        // Cancelar el diálogo no marca nada.
        rule.onNodeWithTag("permiso-iptv").performClick()
        rule.onNodeWithText("Cancelar").performClick()
        rule.waitForIdle()
        assertFalse(store.data.value.playlists.single().permission)

        rule.onNodeWithTag("permiso-iptv").performClick()
        rule.onNodeWithText("¿Tienes permiso?").assertExists()
        rule.onNodeWithTag("confirmar-permiso").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.playlists.single().permission, "se guarda con la lista")
        rule.onAllNodesWithTag("aviso-comprobar").assertCountEquals(0)

        NetPath.link = NetLink.OFFLINE
        rule.onNodeWithText("Comprobar (hasta 30)").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("aviso-comprobar").assertTextContains("Sin conexión", substring = true)
        assertEquals(0, calls)

        NetPath.link = NetLink.UNMETERED
        rule.onNodeWithText("Comprobar (hasta 30)").performClick()
        rule.waitUntil(3000) { store.data.value.playlists.single().channels.all { it.lastState.isNotBlank() } }
        assertEquals(2, calls)
        rule.waitForIdle()
        rule.onNodeWithTag("diagnostico").assertTextContains("Comprobados 2: 2 responden")
    }

    @Test fun listaAutorizadaSeMarcaYAvisoDeCredencialesAlExportar() {
        val store = Store()
        store.update {
            it.copy(playlists = listOf(Playlist("p1", "Proveedor", listOf(
                Channel("Uno", "http://iptv.example.com:8080/live/pepe/secreta/1.ts"), Channel("Dos", "https://a.example/2.m3u8")), 1, permission = true)))
        }
        rule.setContent { AllThisIosApp(store, Screen.Iptv) }
        rule.onNodeWithText("Comprobación autorizada").assertExists()
        rule.onNodeWithText("Proveedor").performClick()
        rule.waitForIdle()
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("aviso-exportar"))
        rule.onNodeWithTag("aviso-exportar").assertTextContains("1 canal lleva usuario, clave o token", substring = true)
    }

    // ───────────── 7. Contraste de los niveles de riesgo en los siete temas ─────────────

    @Test fun nivelesDeRiesgoLegiblesEnTodosLosTemas() {
        // Antes: sobre la tarjeta blanca del tema Clásico el melocotón no llegaba ni a 3:1 y el amarillo se quedaba en 3:1 (texto: 4,5:1).
        ThemeState.current = AppThemes.Classic
        assertTrue(Contrast.ratio(AllThisColors.Peach, AllThisColors.Surface) < 3.0)
        assertTrue(Contrast.ratio(AllThisColors.Yellow, AllThisColors.Surface) < Contrast.MIN_TEXT)
        for (theme in AppThemes.all) {
            ThemeState.current = theme
            for (s in Severity.entries) {
                val r = Contrast.ratio(severityTextColor(s), AllThisColors.Surface)
                assertTrue(r >= Contrast.MIN_TEXT, "${theme.name} · ${s.label}: contraste ${"%.2f".format(r)}")
            }
            assertTrue(Contrast.ratio(warningTextColor(), AllThisColors.Surface) >= Contrast.MIN_TEXT, "${theme.name}: aviso de huellas débiles")
            assertTrue(Contrast.ratio(favoriteTint(), AllThisColors.Surface) >= 3.0, "${theme.name}: estrella de favorito")
        }
        // Lo que ya se lee no cambia.
        ThemeState.current = AppThemes.Classic
        assertEquals(AllThisColors.Ink, Contrast.readable(AllThisColors.Ink, AllThisColors.Surface))
    }

    // ───────────── 8. CleanThis: borrar el historial pide confirmación ─────────────

    @Test fun borrarHistorialDeLimpiezasPideConfirmacion() {
        val store = Store()
        store.addCleanRecord(CleanRecord(Store.now(), CleanRecord.TRASHED, 3, 4096))
        rule.setContent { AllThisIosApp(store, Screen.CleanThis) }
        rule.waitForIdle()
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("borrar-historial-limpieza"))
        rule.onNodeWithTag("borrar-historial-limpieza").performClick()
        rule.waitForIdle()
        assertEquals(1, store.data.value.cleanHistory.size, "un toque no borra nada")
        rule.onNodeWithText("Cancelar").performClick()
        rule.waitForIdle()
        assertEquals(1, store.data.value.cleanHistory.size)
        rule.onNodeWithTag("borrar-historial-limpieza").performClick()
        rule.onNodeWithTag("confirmar").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.cleanHistory.isEmpty())
        rule.onNodeWithTag("mensaje-limpieza").assertTextContains("Historial de limpiezas borrado.")
    }
}
