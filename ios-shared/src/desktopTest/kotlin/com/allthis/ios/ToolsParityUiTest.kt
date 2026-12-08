package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.BonjourService
import com.allthis.ios.data.Digests
import com.allthis.ios.data.DiskSpace
import com.allthis.ios.data.DownloadQueue
import com.allthis.ios.data.Downloader
import com.allthis.ios.data.GitHub
import com.allthis.ios.data.Http
import com.allthis.ios.data.Net
import com.allthis.ios.data.NetInterface
import com.allthis.ios.data.NetProbe
import com.allthis.ios.data.Store
import com.allthis.ios.data.TcpOutcome
import com.allthis.ios.data.TlsRaw
import com.allthis.ios.data.Trash
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.Base64
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Pantallas: CyberLab · Red e Informes, File Finder (descargas), CleanThis y Asistente (resumen y servidor propio). */
class ToolsParityUiTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File

    @Before fun limpio() {
        dir = kotlin.io.path.createTempDirectory("allthis-ios-tools-ui").toFile()
        System.setProperty("allthis.ios.dir", dir.path)
        NetProbe.fakeInterfaces = null; NetProbe.fakeTcp = null; NetProbe.fakeTls = null; NetProbe.fakeBrowse = null; NetProbe.fakeResolve = null; NetProbe.fakeHead = null
        NetProbe.tcpLog.clear()
        Net.fake = null; Http.handler = null; Http.log.clear()
        Downloader.fake = null; Downloader.hold = false
        DownloadQueue.reset()
        BackupFiles.sharedText = null
        AppDisk.fakeSpace = null
    }

    private fun text(n: SemanticsNodeInteraction): String = n.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } ?: ""
    private fun textOf(tag: String) = text(rule.onNodeWithTag(tag))
    private fun scroll(list: String, tag: String) = rule.onNodeWithTag(list).performScrollToNode(hasTestTag(tag))

    private val leaf = Base64.getDecoder().decode("MIIB6TCCAY6gAwIBAgIUa17WsYTD9RWdp6yRWD8dVFJRcvEwCgYIKoZIzj0EAwIwMTEVMBMGA1UEAwwMZWplbXBsby50ZXN0MRgwFgYDVQQKDA9QcnVlYmFzIEFsbFRoaXMwHhcNMjYxMjA4MDEwNjUyWhcNMzYxMjA1MDEwNjUyWjAxMRUwEwYDVQQDDAxlamVtcGxvLnRlc3QxGDAWBgNVBAoMD1BydWViYXMgQWxsVGhpczBZMBMGByqGSM49AgEGCCqGSM49AwEHA0IABAa0sqEkEzhDZ0JMHpR7+vseGXW7tFY+WrC2x/4fo+mqRNogRzFAToA5EoPtMox+wI92IsG6sd723e7MjDryrLejgYMwgYAwHQYDVR0OBBYEFLQJJdd1+pD0j2yKRwEdztUX88JoMB8GA1UdIwQYMBaAFLQJJdd1+pD0j2yKRwEdztUX88JoMA8GA1UdEwEB/wQFMAMBAf8wLQYDVR0RBCYwJIIMZWplbXBsby50ZXN0gg4qLmVqZW1wbG8udGVzdIcEwKgBCjAKBggqhkjOPQQDAgNJADBGAiEAt+lHWD/n411yq9hTdkwA70n0+Id46375eb5WUtPrH+ICIQDDB5+0aJX08WvvAC+BVUpCtZv+ArdBE6YffKXferyeTQ==")

    @Test fun cyberLabRedPuertosEInformes() {
        NetProbe.fakeInterfaces = listOf(NetInterface("en0", "192.168.1.33", 24, false), NetInterface("pdp_ip0", "10.20.30.40", 32, false))
        NetProbe.fakeTcp = { _, p -> TcpOutcome(p == 22 || p == 23, if (p == 22 || p == 23) 4 else null, if (p == 22 || p == 23) null else "Rechazada") }
        NetProbe.fakeTls = { _, _ -> TlsRaw(listOf(leaf), false, "autofirmado") }
        NetProbe.fakeResolve = { h -> if (h == "ejemplo.test") listOf("192.168.1.10") else null }
        NetProbe.fakeBrowse = listOf(BonjourService("Impresora salón", "_ipp._tcp.", "impresora.local.", 631), BonjourService("Tele", "_googlecast._tcp."))
        Net.fake = { url -> if (url.startsWith("https://api.ipify.org")) "203.0.113.7" else null }
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.CyberLab) }
        rule.onNodeWithText("Red").performClick()

        rule.onNodeWithTag("ip-local").performClick()
        rule.onAllNodesWithTag("interfaz").assertCountEquals(2)
        assertTrue(text(rule.onAllNodesWithTag("interfaz")[0]).startsWith("Wi-Fi (en0): 192.168.1.33/24"))
        rule.onNodeWithTag("ip-publica").performClick()
        rule.waitForIdle()
        assertEquals("IP pública: 203.0.113.7", textOf("resultado-ip-publica"))

        rule.onNodeWithTag("dns-nombre").performTextInput("ejemplo.test")
        rule.onNodeWithTag("resolver").performClick()
        assertEquals("192.168.1.10", textOf("dns-resultado"))

        // Certificado
        scroll("cyberlab-lista", "tarjeta-tls")
        rule.onNodeWithTag("tls-host").performTextInput("www.ejemplo.test")
        rule.onNodeWithTag("comprobar-tls").performClick()
        rule.waitForIdle()
        assertTrue(textOf("tls-sujeto").contains("ejemplo.test"))
        assertTrue(textOf("tls-nombre").startsWith("El nombre coincide"))
        assertEquals("No es de confianza para iOS", textOf("tls-confianza"))
        assertTrue(textOf("tls-dias").startsWith("Quedan"))

        // Bonjour
        scroll("cyberlab-lista", "buscar-bonjour")
        rule.onNodeWithTag("buscar-bonjour").performClick()
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithTag("bonjour").fetchSemanticsNodes().size == 2)
        rule.onNodeWithText("• Impresora salón — impresora.local:631").assertExists()
        rule.onNodeWithTag("parar-bonjour").performClick()

        // Puertos: sin declarar el equipo como propio no se hace nada; una IP de Internet, nunca.
        scroll("cyberlab-lista", "tarjeta-puertos")
        rule.onNodeWithTag("ip-equipo").performTextInput("8.8.8.8")
        rule.onNodeWithTag("comprobar-puertos").performClick()
        assertTrue(textOf("puertos-mensaje").contains("Marca primero"))
        rule.onNodeWithTag("equipo-propio").performClick()
        rule.onNodeWithTag("comprobar-puertos").performClick()
        assertTrue(textOf("puertos-mensaje").contains("Internet"))
        assertTrue(NetProbe.tcpLog.isEmpty(), "nunca se intenta conectar a una IP pública")
        // Equipo propio de la red local.
        rule.onNodeWithTag("ip-equipo").performTextReplacement("192.168.1.20")
        rule.onNodeWithTag("comprobar-puertos").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("puerto-abierto").fetchSemanticsNodes().size == 2 }
        assertTrue(NetProbe.tcpLog.all { it.first == "192.168.1.20" })
        scroll("cyberlab-lista", "guardar-puertos")
        rule.onNodeWithTag("guardar-puertos").performClick()
        val saved = store.data.value.cyberReports.single()
        assertEquals("192.168.1.x", saved.target, "el informe no guarda la IP completa")
        assertTrue(saved.text.contains("Puerto 23 abierto · Telnet") && saved.severity == "Alto")

        // Informes
        rule.onNodeWithTag("cyberlab-lista").performScrollToNode(hasText("Informes"))
        rule.onNodeWithText("Informes").performClick()
        rule.onAllNodesWithTag("informe").assertCountEquals(1)
        rule.onNodeWithTag("informe").performClick()
        rule.onNodeWithTag("borrar-informe").performClick()
        rule.onNode(hasText("Borrar") and !hasTestTag("borrar-informe")).performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.cyberReports.isEmpty())
    }

    @Test fun cyberLabSha512DeUnArchivo() {
        val bytes = "%PDF-1.7 contenido".encodeToByteArray()
        // El archivo se lee a trozos desde su ruta (como lo da el selector de iOS).
        com.allthis.ios.data.FileIo.picked = listOf(java.io.File.createTempFile("cyberlab", ".bin").apply { deleteOnExit(); writeBytes(bytes) }.path)
        rule.setContent { AllThisIosApp(Store(), Screen.CyberLab) }
        rule.onNodeWithText("Archivo").performClick()
        rule.onNodeWithTag("elegir-archivo").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("huella-512").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(Digests.sha512(bytes), textOf("huella-512"))
        scroll("cyberlab-lista", "huella-esperada")
        rule.onNodeWithTag("huella-esperada").performTextInput(Digests.sha512(bytes))
        assertTrue(textOf("comparacion").startsWith("Coincide (SHA-512)"))
        com.allthis.ios.data.FileIo.picked = emptyList()
    }

    private val releases = """[{"tag_name":"v2.0","name":"v2.0","published_at":"2026-12-01T09:00:00Z","prerelease":false,"draft":false,"html_url":"x",
        "assets":[{"name":"app-2.0.zip","size":5,"download_count":1,"browser_download_url":"https://github.com/u/app/releases/download/v2.0/app-2.0.zip"},
                  {"name":"SHA256SUMS","size":80,"download_count":1,"browser_download_url":"https://github.com/u/app/releases/download/v2.0/SHA256SUMS"}]}]"""

    @Test fun finderDescargaVerificadaYPapelera() {
        val content = "hola!".encodeToByteArray()
        Net.fake = { url -> when { url == GitHub.releasesUrl("u/app") -> releases; url.endsWith("SHA256SUMS") -> "${Digests.sha256(content)}  app-2.0.zip\n"; else -> null } }
        Downloader.fake = { content }
        val store = Store()
        store.update { it.copy(finderFavs = listOf("u/app")) }
        rule.setContent { AllThisIosApp(store, Screen.Finder) }
        rule.onNodeWithText("u/app").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("descargar-app-2.0.zip").performClick()
        rule.waitUntil(10_000) { store.data.value.finderDownloads.isNotEmpty() }
        rule.waitForIdle()
        assertTrue(textOf("mensaje-descargar").contains("SHA-256 publicado"), textOf("mensaje-descargar"))
        val d = store.data.value.finderDownloads.single()
        assertEquals(true, d.verified)
        assertEquals("v2.0", store.data.value.finderSeen["u/app"], "abrir un favorito marca su versión como vista")
        assertTrue(File(dir, "Descargas/app-2.0.zip").exists())
        // Volver a la lista y mandarla a la papelera (se puede restaurar).
        rule.onNodeWithTag("descarga-en-cola").assertExists()
        // A la papelera de AllThis (se puede restaurar desde CleanThis).
        rule.runOnIdle { assertTrue(DownloadQueue.toTrash(store, d)) }
        assertTrue(store.data.value.finderDownloads.isEmpty())
        assertFalse(File(dir, "Descargas/app-2.0.zip").exists())
        assertEquals("Descargas/app-2.0.zip", Trash.entries().single().rel)
    }

    @Test fun finderAjustesYLimite() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Finder) }
        rule.onNodeWithText("1 GB").performClick()
        rule.waitForIdle()
        assertEquals(1024, store.data.value.finderMaxMb)
        assertFalse(store.data.value.finderNotify, "apagado por defecto")
        rule.onNode(isToggleable() and hasAnyAncestor(hasTestTag("avisos-version"))).performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.finderNotify)
    }

    private fun put(root: String, rel: String, size: Int = 10) = File(root, rel).apply { parentFile.mkdirs(); writeBytes(ByteArray(size) { (it % 7).toByte() }) }

    @Test fun cleanThisRevisaMueveYRestaura() {
        AppDisk.fakeSpace = DiskSpace(128L * 1024 * 1024 * 1024, 20L * 1024 * 1024 * 1024, 30L * 1024 * 1024 * 1024)
        val store = Store()
        store.update { it.copy(themeKey = "sage") }
        put(AppDisk.temp(), "cache/temporal.bin", 2048)
        put(AppDisk.caches(), "imagenes/miniatura.png", 4096)
        put(AppDisk.documents(), "Boveda/clave.bin", 60 * 1024 * 1024)
        assertTrue("tools.cleandroid" in IosAvailability.ready && "tools.cleandroid" !in IosAvailability.impossible)
        rule.setContent { AllThisIosApp(store, IosAvailability.ready.getValue("tools.cleandroid")) }
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("grupo").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("explicacion-ios").assertExists()
        assertTrue(textOf("espacio-libre").startsWith("Libre: 20,00 GB de 128,00 GB")) // formato de `SizeFormat` de Android: dos decimales desde GB (8-dic)
        // Grandes: el archivo de la Bóveda sale pero sin casilla.
        rule.onNodeWithText("Grandes").performClick()
        rule.onAllNodesWithTag("archivo-protegido").assertCountEquals(1)
        rule.onAllNodesWithTag("archivo-limpiable").assertCountEquals(0)
        // Temporales: revisión manual.
        rule.onNodeWithText("Temporales").performClick()
        rule.onAllNodesWithTag("archivo-limpiable").assertCountEquals(2)
        rule.onNodeWithTag("marcar-temporales").performClick()
        rule.onNodeWithTag("marcar-miniatura.png").performClick() // desmarcar uno
        rule.onNodeWithTag("mover-papelera").performClick()
        rule.onNodeWithTag("confirmar").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("mensaje-limpieza").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(textOf("mensaje-limpieza").startsWith("Movidos a la papelera: 1"))
        assertFalse(File(AppDisk.temp(), "cache/temporal.bin").exists())
        assertTrue(File(AppDisk.caches(), "imagenes/miniatura.png").exists(), "lo desmarcado no se toca")
        assertTrue(File(AppDisk.documents(), "Boveda/clave.bin").exists())
        // Papelera: restaurar.
        rule.onNodeWithText("Papelera").performClick()
        rule.onAllNodesWithTag("en-papelera").assertCountEquals(1)
        rule.onNodeWithTag("restaurar-temporal.bin").performClick()
        rule.waitForIdle()
        assertTrue(File(AppDisk.temp(), "cache/temporal.bin").exists())
        assertTrue(Trash.entries().isEmpty())
    }

    @Test fun cleanThisBorrarDefinitivoPideConfirmacion() {
        val f = put(AppDisk.temp(), "x.tmp")
        assertEquals(1, Trash.move(listOf(f.path)).moved)
        rule.setContent { AllThisIosApp(Store(), Screen.CleanThis) }
        rule.onNodeWithText("Papelera").performClick()
        rule.onNodeWithTag("marcar-papelera-x.tmp").performClick()
        rule.onNodeWithTag("borrar-definitivo").performClick()
        rule.onNodeWithText("Cancelar").performClick()
        assertEquals(1, Trash.entries().size, "cancelar no borra")
        rule.onNodeWithTag("borrar-definitivo").performClick()
        rule.onNodeWithTag("confirmar").performClick()
        rule.waitForIdle()
        assertTrue(Trash.entries().isEmpty())
    }

    @Test fun asistenteResumenYServidorPropio() {
        val store = Store()
        val today = com.allthis.ios.data.Format.today().toString()
        store.addTask("Llamar al banco", today)
        store.addMovement(1250, false, "Comida", "", today)
        Http.handler = { _, url, _, body ->
            assertEquals("http://192.168.1.10:11434/v1/chat/completions", url)
            assertTrue(body!!.decodeToString().contains("Llamar al banco"), "lleva el resumen porque se marcó")
            200 to """{"choices":[{"message":{"role":"assistant","content":"Llama al banco a primera hora."}}]}""".encodeToByteArray()
        }
        rule.setContent { AllThisIosApp(store, Screen.Assistant) }
        rule.onNodeWithText("Mi día").performClick()
        rule.onNodeWithText("• 1 tarea: Llamar al banco").assertExists()
        assertTrue(textOf("gastos-total").startsWith("Gastos: "))
        rule.onNodeWithText("Mi servidor").performClick()
        assertFalse(store.data.value.aiServer.on, "apagado por defecto")
        rule.onNodeWithTag("servidor-url").performTextInput("http://ia.ejemplo.com")
        rule.onNodeWithText("Sin cifrar (http) solo se permite en tu red local. Para Internet usa https.").assertExists()
        rule.onNodeWithTag("servidor-url").performTextReplacement("http://192.168.1.10:11434")
        rule.onNodeWithTag("servidor-modelo").performTextInput("llama3.2")
        rule.onNodeWithTag("guardar-servidor").performClick()
        rule.onNode(isToggleable() and hasAnyAncestor(hasTestTag("servidor-activo"))).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("servidor-pregunta").performTextInput("¿Qué hago primero?")
        rule.onNodeWithTag("incluir-resumen").performClick()
        rule.onNodeWithTag("vista-previa-envio").performClick()
        assertTrue(textOf("cuerpo-envio").contains("Llamar al banco"))
        assertTrue(Http.log.isEmpty(), "la vista previa no envía nada")
        rule.onNodeWithTag("enviar-servidor").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals("Llama al banco a primera hora.", textOf("respuesta-servidor"))
        assertEquals(1, Http.log.size)
        assertEquals(1, store.data.value.tasks.size, "la respuesta no hace nada por su cuenta")
    }
}
