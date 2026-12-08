package com.allthis.ios

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.AndroidImport
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppVersion
import com.allthis.ios.data.Arch
import com.allthis.ios.data.Calc
import com.allthis.ios.data.Channel
import com.allthis.ios.data.CleanDupes
import com.allthis.ios.data.CleanHistory
import com.allthis.ios.data.CleanItem
import com.allthis.ios.data.CleanRecord
import com.allthis.ios.data.Confidence
import com.allthis.ios.data.DiskArea
import com.allthis.ios.data.FileGroup
import com.allthis.ios.data.FinderFollow
import com.allthis.ios.data.FinderUpdates
import com.allthis.ios.data.GitHub
import com.allthis.ios.data.IptvNorm
import com.allthis.ios.data.IptvQuery
import com.allthis.ios.data.IptvSecrets
import com.allthis.ios.data.IptvState
import com.allthis.ios.data.M3u
import com.allthis.ios.data.MagicBytes
import com.allthis.ios.data.Money
import com.allthis.ios.data.Playlist
import com.allthis.ios.data.Pomodoro
import com.allthis.ios.data.PortAdvice
import com.allthis.ios.data.PreStage
import com.allthis.ios.data.QrHistory
import com.allthis.ios.data.QrInfo
import com.allthis.ios.data.QrItem
import com.allthis.ios.data.QrMake
import com.allthis.ios.data.SizeFormat
import com.allthis.ios.data.SplitBill
import com.allthis.ios.data.Store
import com.allthis.ios.data.TimerMath
import com.allthis.ios.data.Units
import com.allthis.ios.data.Vat
import com.allthis.ios.data.VersionDetector
import com.allthis.ios.data.VersionKind
import com.allthis.ios.data.VersionSort
import com.allthis.ios.data.WifiInfo
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.math.PI
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Revisión de Herramientas función a función frente a Android (8-dic). Los casos de datos son los de las pruebas de
 * Android (`CalculatorsTest`, `TimersTest`, `QrCodesTest`, `ChannelQueryTest`, `M3uParserTest`, `SecretsAndOcrTest`,
 * `VersionsTest`, `SizeReviewHistoryTest`), adaptados a los nombres del iPhone. Listas IPTV y credenciales ficticias.
 */
class HerramientasRevisionTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-herramientas").toFile().path)
    }

    // ---------- Calculadoras (CalculatorsTest) ----------

    private fun e(s: String, deg: Boolean = true) = Calc.eval(s, deg)

    @Test fun calculadoraComoAndroid() {
        assertEquals(14.0, e("2+3*4"))
        assertEquals(20.0, e("(2+3)×4"))
        assertEquals(-1.0, e("−3+2"))
        assertEquals(2.5, e("5÷2"))
        assertEquals(3.75, e("1,5 + 2,25"))
        assertEquals(512.0, e("2^3^2"))
        assertEquals(-4.0, e("-2^2"))
        assertEquals(6.0, e("2(1+2)"))
        assertEquals(0.2, e("20%"), 1e-12)
        assertEquals(30.0, e("200*15%"), 1e-9)
        assertEquals(3.0, e("√9"))
        assertEquals(1.0, e("sin(90)"), 1e-12)
        assertEquals(0.0, e("sin(180)"), 1e-12)
        assertEquals(0.0, e("sin(pi)", deg = false), 1e-12)
        assertEquals(2.0, e("log(100)"), 1e-12)
        assertEquals(1.0, e("ln(e)"), 1e-12)
        assertEquals(PI * 2, e("2π"), 1e-12)
        for (bad in listOf("1/0", "(2+3", "2+", "sqrt(-1)", "tan(90)", "hola(2)", "1.2.3", "2;3")) {
            assertFailsWith<Calc.Error>(bad) { e(bad) }
        }
        assertEquals("0,3", Calc.format(e("0.1+0.2")))
        assertEquals("1234567", Calc.format(1234567.0))
        assertEquals("0,3333333333", Calc.format(1.0 / 3))
        assertEquals("0", Calc.format(0.0))
        assertEquals("235,215", Calc.format(235.2145833, significant = 6))
        assertEquals("1,5×10^15", Calc.format(1.5e15))
        assertEquals("2×10^-7", Calc.format(2e-7))
        assertEquals(3e15, e(Calc.format(1.5e15) + "×2"), 1.0)
        assertEquals(4e-7, e(Calc.format(2e-7) + "×2"), 1e-20)
    }

    @Test fun ivaRepartoYPorcentajes() {
        assertEquals(Vat.Breakdown(10000, 2100, 12100), Vat.fromBase(10000, 21))
        assertEquals(Vat.Breakdown(10000, 2100, 12100), Vat.fromTotal(12100, 21))
        val b = Vat.fromTotal(999, 10)
        assertEquals(908, b.baseCents); assertEquals(91, b.vatCents); assertEquals(999, b.baseCents + b.vatCents)
        assertEquals(Vat.Breakdown(500, 0, 500), Vat.fromBase(500, 0))
        val r = SplitBill.split(10000, 3)
        assertEquals(listOf(3334L, 3333L, 3333L), r.shares)
        val t = SplitBill.split(4550, 4, tipPercent = 10)
        assertEquals(455, t.tipCents); assertEquals(5005, t.totalCents); assertEquals(5005, t.shares.sum())
        assertFailsWith<IllegalArgumentException> { SplitBill.split(100, 0) }
        assertEquals(1250L, SplitBill.cents("12,5")); assertNull(SplitBill.cents("-1"))
        assertEquals("1.234,50 €", SplitBill.money(123450))
        assertEquals(-20.0, Money.change(50.0, 40.0)!!, 1e-9)
        assertNull(Money.change(0.0, 1.0))
    }

    @Test fun unidadesComoAndroid() {
        assertEquals(1.609344, Units.convert("Longitud", 1.0, "milla", "km")!!, 1e-9)
        assertEquals(212.0, Units.convert("Temperatura", 100.0, "°C", "°F")!!, 1e-9)
        assertEquals(0.0, Units.convert("Temperatura", 273.15, "K", "°C")!!, 1e-9)
        assertEquals(100.0, Units.convert("Velocidad", 27.7777777778, "m/s", "km/h")!!, 1e-6)
        assertEquals(20.0, Units.convert("Consumo", 5.0, "l/100 km", "km/l")!!, 1e-9)
        assertEquals(47.04, Units.convert("Consumo", 5.0, "l/100 km", "mpg (EE. UU.)")!!, 0.01)
        assertEquals(1.073741824, Units.convert("Datos", 1.0, "GiB", "GB")!!, 1e-9)
        assertEquals(1.0, Units.convert("Tiempo", 7.0, "día", "semana")!!, 1e-12)
        assertNull(Units.convert("Consumo", 0.0, "km/l", "l/100 km"))
        for ((g, us) in Units.groups) {
            assertTrue(us.size >= 2, g)
            for (a in us) for (b in us) assertEquals(7.5, Units.convert(g, Units.convert(g, 7.5, a.name, b.name)!!, b.name, a.name)!!, 1e-9, "$g ${a.name}→${b.name}")
        }
    }

    // ---------- Temporizadores y pomodoro (TimersTest) ----------

    @Test fun pomodoroYTiempos() {
        var s = Pomodoro.WORK to 1
        val seen = mutableListOf(s)
        repeat(4) { s = Pomodoro.next(s.first, s.second, 2); seen += s }
        assertEquals(listOf(Pomodoro.WORK to 1, Pomodoro.BREAK to 1, Pomodoro.WORK to 2, Pomodoro.LONG to 2, Pomodoro.WORK to 1), seen)
        assertFalse(Pomodoro.valid(0, 5, 15, 4))
        assertEquals(1, TimerMath.remaining(10_200, 10_000))
        assertEquals(0, TimerMath.remaining(10_000, 10_500))
        assertEquals(60, TimerMath.remaining(70_000, 10_000))
        assertEquals("1:15", TimerMath.format(75))
        assertEquals("1:02:05", TimerMath.format(3725))
        assertEquals("0:00", TimerMath.format(-3))
        assertEquals("1 h 30 min", TimerMath.label(5400))
        assertEquals("45 s", TimerMath.label(45))

        val store = Store()
        val id = store.addPomodoro("Estudio", 50, 10, 20, 2, start = false)
        store.nextPhase(id)
        var t = store.data.value.timers.single()
        assertEquals(Pomodoro.BREAK to 1, t.phase to t.round)
        assertEquals(600, t.totalSec); assertTrue(t.running)
        store.nextPhase(id); store.nextPhase(id)
        t = store.data.value.timers.single()
        assertEquals(Pomodoro.LONG to 2, t.phase to t.round); assertEquals(20 * 60, t.totalSec)
        store.resetPomodoro(id)
        t = store.data.value.timers.single()
        assertEquals(Pomodoro.WORK to 1, t.phase to t.round); assertFalse(t.running)
        store.editTimer(id, "Lectura", 0, 30, 5, 15, 3)
        assertEquals(Triple("Lectura", 30, 3), store.data.value.timers.single().let { Triple(it.label, it.workMin, it.rounds) })
    }

    @Test fun pantallaDePomodoro() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Timers) }
        rule.onNodeWithText("Pomodoro").performClick()
        rule.onNodeWithTag("nombre-pomodoro").performTextInput("Estudio")
        rule.onNodeWithTag("empezar-pomodoro").performClick()
        rule.waitForIdle()
        val t = store.data.value.timers.single()
        assertTrue(t.pomodoro); assertEquals("Estudio", t.label); assertEquals(25 * 60, t.totalSec)
        rule.onNodeWithTag("fase").assertExists()
    }

    // ---------- QR (QrCodesTest, sin ZXing) ----------

    @Test fun codigosQrComoAndroid() {
        val raw = QrMake.wifi(WifiInfo("Mi;Red", "a\"b:c,d\\e", "WPA", hidden = true))!!
        assertEquals("WIFI:T:WPA;S:Mi\\;Red;P:a\\\"b\\:c\\,d\\\\e;H:true;;", raw)
        val w = QrInfo.wifi(raw)!!
        assertEquals("Mi;Red", w.ssid); assertEquals("a\"b:c,d\\e", w.password); assertTrue(w.hidden); assertEquals("WPA", w.security)
        assertEquals("WIFI:T:nopass;S:Bar;;", QrMake.wifi(WifiInfo("Bar", "ignorada", "nopass")))
        assertNull(QrMake.wifi(WifiInfo("", "x")))
        assertNull(QrMake.wifi(WifiInfo("Red", "", "WPA")))
        assertEquals("nopass", QrInfo.wifi("WIFI:S:Bar;;")!!.security)

        val secret = QrMake.wifi(WifiInfo("Casa", "secreta"))!!
        assertFalse(QrInfo.preview(secret).contains("secreta"))
        assertTrue(QrInfo.preview(secret, reveal = true).contains("secreta"))
        assertTrue(QrInfo.hasSecret(secret)); assertFalse(QrInfo.hasSecret("https://example.org"))

        assertEquals("https://example.org", QrMake.url("example.org"))
        assertEquals("http://example.org/x", QrMake.url(" http://example.org/x "))
        for (bad in listOf("javascript:alert(1)", "intent://x#Intent;end", "ftp://example.org", "no es un enlace", "localhost")) assertNull(QrMake.url(bad), bad)

        val v = QrMake.contact("Ana, López", "+34 600 11 22 33", "ana@example.org", "Taller; S.L.")!!
        assertTrue(v.startsWith("BEGIN:VCARD\nVERSION:3.0\n"))
        assertTrue(v.contains("FN:Ana\\, López\n")); assertTrue(v.contains("TEL:+34600112233\n")); assertTrue(v.contains("ORG:Taller\\; S.L.\n"))
        assertEquals("Contacto: Ana, López", QrInfo.preview(v))
        assertNull(QrMake.contact(""))

        assertEquals("mailto:a@example.org?subject=Hola%20y%20adi%C3%B3s", QrMake.email("a@example.org", "Hola y adiós"))
        assertNull(QrMake.email("no-es-correo"))
        assertEquals("tel:+34600112233", QrMake.phone("+34 600-11-22-33"))
        assertEquals("SMSTO:600112233:Llego tarde", QrMake.sms("600 11 22 33", "Llego tarde"))
        assertNull(QrMake.phone("12"))

        val ev = QrMake.event("Cena", LocalDate(2027, 1, 9), LocalTime(21, 0), LocalTime(23, 30), "Casa")!!
        assertTrue(ev.contains("DTSTART:20270109T210000\n")); assertTrue(ev.contains("DTEND:20270109T233000\n")); assertTrue(ev.contains("LOCATION:Casa\n"))
        val d = QrMake.event("Vacaciones", LocalDate(2027, 8, 1), allDay = true, endDay = LocalDate(2027, 8, 3))!!
        assertTrue(d.contains("DTSTART;VALUE=DATE:20270801\n")); assertTrue(d.contains("DTEND;VALUE=DATE:20270804\n"))
        assertNull(QrMake.event("Mal", LocalDate(2027, 1, 9), LocalTime(21, 0), LocalTime(20, 0)))
        assertEquals("Evento: Cena", QrInfo.preview(ev))

        assertEquals("WIFI", QrInfo.kindOf("WIFI:S:x;;"))
        assertEquals("URL", QrInfo.kindOf("https://example.org"))
        assertEquals("PRODUCT", QrInfo.kindOf("8410000000000"))
        assertEquals("PHONE", QrInfo.kindOf("tel:600"))
        assertEquals("TEXT", QrInfo.kindOf("hola"))
        assertTrue(QrInfo.insecureHttp("http://example.org")); assertNull(QrInfo.safeUrl("javascript:x"))
    }

    @Test fun historialQrConFiltrosNombreYVaciado() {
        val list = listOf(
            QrItem("1", "https://example.org", "leído", 1, favorite = true),
            QrItem("2", "hola", "creado", 2, label = "Saludo"),
            QrItem("3", "8410000000000", "leído", 3),
        )
        assertEquals(listOf("1"), QrHistory.filter(list, "Favoritos", "").map { it.id })
        assertEquals(listOf("1", "3"), QrHistory.filter(list, "Leídos", "").map { it.id })
        assertEquals(listOf("2"), QrHistory.filter(list, "Creados", "").map { it.id })
        assertEquals(listOf("2"), QrHistory.filter(list, "Todo", "saludo").map { it.id })

        val store = Store()
        store.addQr("https://example.org", "leído")
        store.addQr("hola", "creado", "Saludo")
        val first = store.data.value.qr.first { it.text == "https://example.org" }
        store.toggleQrFav(first.id)
        store.renameQr(first.id, "  Mi web  ")
        assertEquals("Mi web", store.data.value.qr.first { it.id == first.id }.label)
        assertEquals(1, store.clearQrHistory())
        assertEquals(listOf(first.id), store.data.value.qr.map { it.id }) // el favorito se queda
    }

    @Test fun pantallaQrVaciaSinTocarFavoritos() {
        val store = Store()
        store.addQr("https://example.org", "leído")
        store.addQr("hola", "creado")
        store.toggleQrFav(store.data.value.qr.first { it.text == "hola" }.id)
        rule.setContent { AllThisIosApp(store, Screen.QrRead) }
        rule.onNodeWithText("Creados").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Todo").performClick()
        rule.onNodeWithTag("vaciar-qr").performClick()
        rule.onNodeWithText("Borrar").performClick()
        rule.waitForIdle()
        assertEquals(listOf("hola"), store.data.value.qr.map { it.text })
    }

    // ---------- IPTV (SecretsAndOcrTest, ChannelQueryTest, M3uParserTest) ----------

    private val pass = "S3creta!"

    @Test fun credencialesIptvOcultasYQuitadas() {
        assertEquals("http://•••@tv.example:8080/live.m3u8", IptvSecrets.mask("http://pepe:$pass@tv.example:8080/live.m3u8"))
        assertEquals("http://tv.example:8080/get.php?username=•••&password=•••&type=m3u_plus&output=ts",
            IptvSecrets.mask("http://tv.example:8080/get.php?username=pepe&password=$pass&type=m3u_plus&output=ts"))
        assertEquals("http://tv.example/live/•••/•••/1234.ts", IptvSecrets.mask("http://tv.example/live/pepe/$pass/1234.ts"))
        assertEquals("https://cdn.example/a.m3u8?token=•••&lang=es", IptvSecrets.mask("https://cdn.example/a.m3u8?token=abc123&lang=es"))
        assertEquals("https://cdn.example/a.m3u8?API_KEY=•••", IptvSecrets.mask("https://cdn.example/a.m3u8?API_KEY=zzz"))
        val plain = "https://tv.example/canales/noticias/index.m3u8?lang=es"
        assertEquals(plain, IptvSecrets.mask(plain)); assertFalse(IptvSecrets.hasSecrets(plain))

        val text = "Usuario: pepe\nContraseña: $pass\nLista: http://tv.example/get.php?username=pepe&password=$pass&type=m3u"
        assertFalse(IptvSecrets.maskText(text).contains(pass))
        val visual = IptvSecrets.visualMask(text)
        assertEquals(text.length, visual.length); assertFalse(visual.contains(pass))

        assertEquals("http://tv.example:8080/live.m3u8", IptvSecrets.strip("http://pepe:$pass@tv.example:8080/live.m3u8"))
        assertEquals("http://tv.example/get.php?type=m3u_plus", IptvSecrets.strip("http://tv.example/get.php?username=pepe&password=$pass&type=m3u_plus"))
        assertEquals("https://cdn.example/a.m3u8", IptvSecrets.strip("https://cdn.example/a.m3u8?token=abc"))
        assertFalse(IptvSecrets.strip("http://tv.example/live/pepe/$pass/1234.ts").contains(pass))

        // Ni toString ni la exportación por defecto llevan la clave.
        val ch = Channel("Uno", "http://pepe:$pass@tv.example/1.m3u8", "Gen\"eral", tvgId = "uno")
        val p = Playlist("p", "Mi lista", listOf(ch))
        listOf(ch.toString(), p.toString(), M3u.export(p)).forEach { assertFalse(it.contains(pass), it) }
        assertTrue(M3u.export(p, includeCredentials = true).contains(pass))
        assertTrue(M3u.export(p).contains("group-title=\"Gen'eral\""))
    }

    private fun ch(name: String, group: String, state: String = "", latency: Long = -1, fav: Boolean = false) =
        Channel(name, "https://tv.example/${name.length}.m3u8?token=secreto", group, favorite = fav, lastState = state, latencyMs = latency)

    private val canales = listOf(
        ch("Ñandú TV", "Infantil", IptvState.OK, 300),
        ch("Atlántico", "Noticias", IptvState.ERROR, 50, fav = true),
        ch("Cine clásico", ""),
        ch("Boletín", "noticias", IptvState.OK, 120, fav = true),
    )

    @Test fun ordenFiltrosYBuscadorDeCanales() {
        fun names(sort: String) = IptvQuery.apply(canales, sort = sort).map { it.name.take(3) }
        assertEquals(listOf("Atl", "Bol", "Cin", "Ñan"), names("Nombre"))
        assertEquals(listOf("Ñan", "Atl", "Bol", "Cin"), names("Categoría"))
        assertEquals(listOf("Ñan", "Atl", "Cin", "Bol"), names("Importación"))
        assertEquals(listOf("Bol", "Ñan", "Atl", "Cin"), names("Estado"))
        assertEquals(listOf("Bol", "Ñan", "Atl", "Cin"), names("Latencia"))
        assertEquals(listOf("Atlántico"), IptvQuery.apply(canales, text = "atlantico").map { it.name })
        assertEquals(listOf("Ñandú TV"), IptvQuery.apply(canales, text = "NANDU").map { it.name })
        assertTrue(IptvQuery.apply(canales, text = "secreto").isEmpty()) // la URL no se busca
        assertEquals(2, IptvQuery.apply(canales, group = "NOTICIAS").size)
        assertEquals(listOf("Cine clásico"), IptvQuery.apply(canales, group = IptvNorm.NO_GROUP).map { it.name })
        assertEquals(2, IptvQuery.apply(canales, onlyFavorites = true).size)
        assertEquals(listOf("Cine clásico"), IptvQuery.apply(canales, onlyUnchecked = true).map { it.name })
        assertEquals(listOf("Infantil" to 1, "Noticias" to 2, IptvNorm.NO_GROUP to 1), IptvQuery.groups(canales))
        assertEquals(1, IptvQuery.summary(canales)[IptvState.ERROR])
    }

    @Test fun listaM3uComoAndroid() {
        val good = """
            #EXTM3U url-tvg="https://epg.example/guia.xml.gz" x-tvg-url="https://epg2.example/g.xml"
            #EXTINF:-1 tvg-id="uno.es" tvg-name="Canal Uno" tvg-logo="https://img.example/uno.png" group-title="Generalistas",Canal Uno HD
            https://tv.example/uno/index.m3u8
            #EXTINF:0 tvg-id="dos.es" group-title="Noticias",Canal Dos
            #EXTVLCOPT:http-user-agent=Prueba
            http://tv.example:8080/dos.ts

            #EXTINF:123.5,Programa grabado
            https://vod.example/programa.mp4
        """.trimIndent()
        val r = M3u.parse(good)
        assertEquals(listOf("https://epg.example/guia.xml.gz", "https://epg2.example/g.xml"), r.epg)
        assertEquals(3, r.channels.size)
        val uno = r.channels[0]
        assertEquals(listOf("Canal Uno HD", "uno.es", "Canal Uno", "https://img.example/uno.png", "Generalistas"), listOf(uno.name, uno.tvgId, uno.tvgName, uno.logo, uno.group))
        assertEquals("http://tv.example:8080/dos.ts", r.channels[1].url)
        assertEquals("", r.channels[2].group)
        assertEquals(3, M3u.parse("﻿" + good.replace("\n", "\r\n")).channels.size)

        val odd = """
            #EXTM3U
            #EXTINF:-1 TVG-ID='comillas.simples' tvg-logo=https://img.example/sin-comillas.png group-title="Cine, series y más" tvg-name="",Película, con coma
            https://tv.example/a.m3u8
            #EXTINF:-1 tvg-name="L'Équipe" group-title="  | DEPORTES |  ",L'Équipe 21
            https://tv.example/b.m3u8
            #EXTINF:-1,Con grupo aparte
            #EXTGRP:Música
            https://tv.example/d.m3u8
        """.trimIndent()
        val o = M3u.parse(odd).channels
        assertEquals("comillas.simples", o[0].tvgId)
        assertEquals("https://img.example/sin-comillas.png", o[0].logo)
        assertEquals("Cine, series y más", o[0].group)
        assertEquals("Película, con coma", o[0].name)
        assertEquals("L'Équipe 21", o[1].name)
        assertEquals("DEPORTES", o[1].group)
        assertEquals("Música", o[2].group)

        val dup = """
            #EXTM3U
            #EXTINF:-1 tvg-logo="https://img.example/a1.png" group-title="Noticias",Noticias 24
            https://TV.Example:443/news/index.m3u8
            #EXTINF:-1 tvg-logo="https://img.example/a2.png" group-title="noticias",Noticias 24 HD
            https://tv.example/news/index.m3u8#frag
            #EXTINF:-1,Noticias (copia)
            https://tv.example/news/index.m3u8
            #EXTINF:-1,Otro
            https://tv.example/news/INDEX.m3u8
        """.trimIndent()
        val p = M3u.parse(dup)
        assertEquals(2, p.channels.size); assertEquals(2, p.merged)
        assertEquals("Noticias 24", p.channels[0].name)
        assertEquals(listOf("Noticias 24 HD", "Noticias (copia)"), p.channels[0].altNames)
        assertEquals(listOf("https://img.example/a2.png"), p.channels[0].altLogos)
        assertEquals("Otro", p.channels[1].name)
        assertEquals("http://tv.example/x", IptvNorm.urlKey("HTTP://TV.EXAMPLE:80/x"))

        val groups = """
            #EXTM3U
            #EXTINF:-1 group-title="Deportes",A
            https://tv.example/a
            #EXTINF:-1 group-title="DEPORTES ",B
            https://tv.example/b
            #EXTINF:-1 group-title="| deportes |",C
            https://tv.example/c
            #EXTINF:-1 group-title="Infantil",   Dibujos    animados
            https://tv.example/d
        """.trimIndent()
        val g = M3u.parse(groups).channels
        assertEquals(listOf("Deportes", "Deportes", "Deportes", "Infantil"), g.map { it.group })
        assertEquals("Dibujos animados", g[3].name)
        assertEquals("deportes", IptvNorm.key("  DEPÓRTES "))
    }

    @Test fun comprobacionSoloDeLoPermitido() {
        assertEquals(IptvState.UNSUPPORTED, IptvState.precheck("rtmp://tv.example/x", false))
        assertEquals(IptvState.BLOCKED, IptvState.precheck("http://192.168.1.20:8080/x.ts", false))
        assertNull(IptvState.precheck("http://192.168.1.20:8080/x.ts", true))
        assertEquals(IptvState.BLOCKED, IptvState.precheck("http://localhost/x", false))
        assertEquals(IptvState.BLOCKED, IptvState.precheck("http://0.0.0.0/x", true))
        assertNull(IptvState.precheck("https://tv.example/x.m3u8", false))
        assertEquals(IptvState.OK, IptvState.of(200)); assertEquals(IptvState.AUTH, IptvState.of(403)); assertEquals(IptvState.NO_ANSWER, IptvState.of(null))
    }

    @Test fun pantallaDeListaConRedLocal() {
        val store = Store()
        val id = store.addPlaylist("Casa", listOf(Channel("NAS", "http://192.168.1.5/a.ts", "Local"), Channel("Uno", "https://tv.example/1.m3u8", "Web")))
        store.setChannelCheck(id, "http://192.168.1.5/a.ts", IptvState.BLOCKED, -1)
        assertEquals(IptvState.BLOCKED, store.data.value.playlists.single().channels.first().lastState)
        store.setPlaylistLocal(id, true)
        assertTrue(store.data.value.playlists.single().localNetwork)
    }

    // ---------- File Finder (VersionsTest) ----------

    private fun v(s: String) = AppVersion.parse(s)
    private fun assertNewer(newer: String, older: String) = assertTrue(v(newer) > v(older), "$newer debería ser mayor que $older")

    @Test fun versionesComoAndroid() {
        assertNewer("v2.10", "v2.9"); assertNewer("2.10.0", "2.9.9"); assertNewer("1.0.10", "1.0.9"); assertNewer("10.0", "9.99.99"); assertNewer("1.2.3.4", "1.2.3")
        assertEquals(0, v("1.0").compareTo(v("1.0.0"))); assertEquals(0, v("v1.2.0").compareTo(v("V1.2")))
        assertEquals(listOf(2L, 10L, 1L), v("v2.10.1").numbers)
        assertEquals(listOf(1L, 4L), v("release-1.4").numbers)
        assertEquals(Confidence.HIGH, v("release-1.4").confidence)
        assertEquals(Confidence.MEDIUM, v("myapp@3.0").confidence)
        assertEquals("2.10.1", v("v2.10.1").normalized)

        val ordered = listOf("1.0-dev", "1.0-alpha", "1.0-alpha.2", "1.0-beta", "1.0-beta.3", "1.0-rc1", "1.0-rc.2", "1.0", "1.0.1-alpha", "1.0.1")
        assertEquals(ordered, ordered.shuffled(java.util.Random(4)).map(::v).sorted().map { it.raw })
        assertTrue(v("1.0-beta").isPrerelease); assertFalse(v("1.0").isPrerelease)
        assertEquals(PreStage.RC, v("2.0.0-preview3").pre!!.stage)
        assertEquals(PreStage.ALPHA, v("1.0a1").pre!!.stage)
        assertEquals(2L, v("1.0b2").pre!!.number)
        assertEquals(PreStage.DEV, v("3.1-SNAPSHOT").pre!!.stage)
        assertNewer("2.0.0", "2.0.0-rc.10"); assertNewer("2.0.0-rc.10", "2.0.0-rc.9")

        assertTrue(v("1.0.0+build.5").samePrecedence(v("1.0.0")))
        assertNewer("1.0.0+12", "1.0.0+5"); assertNewer("1.0.1+1", "1.0.0+999")
        assertEquals("build.7", v("1.0.0-beta.2+build.7").build)

        assertEquals(VersionKind.DATE, v("20240101").kind); assertEquals(Confidence.MEDIUM, v("20240101").confidence)
        assertNewer("2024.03.15", "2024.01.31"); assertEquals(VersionKind.SEMANTIC, v("20241301").kind)

        val items = listOf("latest", "v1.0", "nightly-build", "v2.0", "v1.5")
        assertEquals(listOf("v1.0", "v1.5", "v2.0", "latest", "nightly-build"), VersionSort.sort(items, true) { v(it) })
        assertEquals(listOf("v2.0", "v1.5", "v1.0", "latest", "nightly-build"), VersionSort.sort(items, false) { v(it) })
        assertEquals(Confidence.NONE, v("").confidence)

        assertEquals(VersionKind.AMBIGUOUS, v("V12.0.3.0.TKHMIXM").kind)
        assertEquals(VersionKind.AMBIGUOUS, v("1.2.3.4.5.6").kind)
        assertEquals(listOf(21L), v("r21").numbers); assertTrue(v("r22") > v("r21"))
        assertEquals(Confidence.HIGH, v("v1.4.0-release").confidence)
        assertEquals(Confidence.MEDIUM, v("v5").confidence)
    }

    @Test fun versionDesdeElNombreYArquitectura() {
        fun d(n: String) = VersionDetector.fromFileName(n)
        assertEquals("2.10.1", d("MyApp-v2.10.1-arm64-v8a-release.apk").normalized)
        assertEquals(Confidence.HIGH, d("MyApp-v2.10.1-arm64-v8a-release.apk").confidence)
        assertEquals("1.4.2", d("tool_1.4.2_x86_64.tar.gz").normalized)
        assertEquals("3.0.0-beta.2", d("app-3.0.0-beta.2-universal.apk").normalized)
        assertEquals("0.9", d("app-armeabi-v7a-0.9.apk").normalized)
        assertEquals("1.2", d("Player-1.2-minapi21-1080p.apk").normalized)
        assertEquals("4.1", d("video-x264-4.1.zip").normalized)
        assertEquals(VersionKind.DATE, d("backup_20240101.zip").kind)
        assertEquals(Confidence.LOW, d("installer-5.exe").confidence)
        assertFalse(d("README.pdf").known); assertFalse(d("arm64-v8a.apk").known)
        assertEquals(Confidence.MEDIUM, d("plugin-1.2-for-host-3.4.zip").confidence)
        assertEquals("2.0", d("../dir/app-2.0.apk").normalized)
        assertEquals("1.5.0", VersionDetector.forAsset("v1.5.0", "app-latest.apk").normalized)
        assertEquals("2.1", VersionDetector.forAsset("latest", "app-2.1.apk").normalized)
        assertEquals("arm64-v8a", Arch.of("tool-aarch64.tar.gz")); assertEquals("x86_64", Arch.of("tool-amd64.deb"))
        assertEquals("x86", Arch.of("app-x86.apk")); assertNull(Arch.of("app.apk"))
    }

    @Test fun ultimaVersionEnlaceYBusquedas() {
        fun r(tag: String, date: String, pre: Boolean = false) = GitHub.Release(tag, tag, date, pre, emptyList(), "")
        // La API puede no venir ordenada: manda la fecha y, a igual fecha, la versión.
        val list = listOf(r("v2.9", "2026-11-01"), r("v3.0-rc1", "2026-12-05", pre = true), r("v2.10", "2026-11-01"), r("v1.0", "2025-01-01"))
        assertEquals("v2.10", FinderUpdates.latestTag(list))
        assertEquals("v3.0-rc1", FinderFollow.newest(list, includePrerelease = true)!!.tag)
        assertEquals("v3.0-rc1", FinderUpdates.latestTag(listOf(r("v3.0-rc1", "2026-12-05", pre = true))))
        assertTrue(FinderFollow.isNewer(r("v2.10", "2026-11-01"), "v2.9", "2026-11-01"))
        assertFalse(FinderFollow.isNewer(r("v2.9", "2026-10-01"), "v2.10", "2026-11-01"))

        assertEquals("ana/app", GitHub.repoFromLink("https://github.com/ana/app.git"))
        assertEquals("ana/app", GitHub.repoFromLink(" ana/app "))
        assertNull(GitHub.repoFromLink("../.."))
        assertNull(GitHub.repoFromLink("buscar algo"))

        val store = Store()
        store.addFinderSearch("Scrcpy"); store.addFinderSearch("otra"); store.addFinderSearch("scrcpy")
        assertEquals(listOf("scrcpy", "otra"), store.data.value.finderHistory)
        repeat(60) { store.addFinderSearch("q$it") }
        assertEquals(50, store.data.value.finderHistory.size)
        store.clearFinderSearches()
        assertTrue(store.data.value.finderHistory.isEmpty())
    }

    // ---------- CyberLab y CleanThis ----------

    @Test fun puertosComoAndroid() {
        assertEquals(33, PortAdvice.common.size) // los mismos 33 que `PortAdvice` de Android
        for (p in listOf(25, 110, 143, 2323, 3306, 5432, 6379, 7547, 8009, 8883, 9000, 27017)) assertTrue(p in PortAdvice.common, "$p")
        assertEquals("MongoDB", PortAdvice.of(27017).service)
        assertEquals("Desconocido", PortAdvice.of(12345).service)
    }

    @Test fun tamanosComoAndroid() {
        assertEquals("0 B", SizeFormat.bytes(0))
        assertEquals("1023 B", SizeFormat.bytes(1023))
        assertEquals("1,0 KB", SizeFormat.bytes(1024))
        assertEquals("1,5 KB", SizeFormat.bytes(1536))
        assertEquals("10 KB", SizeFormat.bytes(10 * 1024))
        assertEquals("512 KB", SizeFormat.bytes(512 * 1024))
        assertEquals("1,0 MB", SizeFormat.bytes(1024L * 1024 - 1))
        assertEquals("1,5 MB", SizeFormat.bytes(1_572_864))
        assertEquals("250 MB", SizeFormat.bytes(250L * 1024 * 1024))
        assertEquals("1,00 GB", SizeFormat.bytes(1L shl 30))
        assertEquals("119,24 GB", SizeFormat.bytes(128_035_676_160))
        assertEquals("2,00 TB", SizeFormat.bytes(2L shl 40))
        assertEquals("—", SizeFormat.bytes(-1))
        assertEquals("≈ 1,5 MB", SizeFormat.of(1_572_864, real = false))
        assertEquals("No disponible", SizeFormat.of(null, real = true))
        assertEquals(33, SizeFormat.percent(1, 3)); assertEquals(0, SizeFormat.percent(10, 0))
        assertEquals("sin cambios", SizeFormat.delta(100, 100))
        assertEquals("+1,0 KB", SizeFormat.delta(0, 1024)); assertEquals("−1,0 KB", SizeFormat.delta(1024, 0))
        assertEquals("1,0 MB", MagicBytes.size(1_048_575)) // antes «1024,0 KB»
    }

    @Test fun historialYDuplicadosDeCleanThis() {
        var h = emptyList<CleanRecord>()
        h = CleanHistory.add(h, CleanRecord(1, CleanRecord.TRASHED, 0, 0)) // nada movido: no se apunta
        assertTrue(h.isEmpty())
        repeat(70) { h = CleanHistory.add(h, CleanRecord(it + 1L, CleanRecord.TRASHED, 1, 1024, 5000, 6024)) }
        assertEquals(CleanHistory.MAX_ENTRIES, h.size); assertEquals(70L, h.first().at)
        assertEquals("A la papelera: 1 (1,0 KB) · espacio libre medido: +1,0 KB", CleanHistory.line(h.first()))
        assertFalse(Json.encodeToString(CleanRecord.serializer(), h.first()).contains("/")) // sin rutas

        fun item(p: String, size: Long, mod: Long, prot: String? = null) = CleanItem(p, DiskArea.DOCS, p, size, mod, FileGroup.entries.first(), prot)
        val g = listOf(item("/a", 100, 1), item("/b", 100, 2), item("/c", 100, 3))
        assertEquals(setOf("/b", "/c"), CleanDupes.propose(g, CleanDupes.Keep.OLDEST))
        assertEquals(setOf("/a", "/b"), CleanDupes.propose(g, CleanDupes.Keep.NEWEST))
        assertEquals(setOf("/a", "/c"), CleanDupes.keepOnly(g, "/b"))
        assertEquals(setOf("/a", "/c"), CleanDupes.propose(listOf(item("/a", 100, 1), item("/b", 100, 2, "En uso"), item("/c", 100, 3)), CleanDupes.Keep.OLDEST))
        assertEquals(200, CleanDupes.reclaimable(listOf(g)))

        val store = Store()
        store.addCleanRecord(CleanRecord(5, CleanRecord.PURGED, 2, 2048))
        assertEquals(1, store.data.value.cleanHistory.size)
        store.clearCleanHistory(); assertTrue(store.data.value.cleanHistory.isEmpty())
    }

    // ---------- Asistente ----------

    @Test fun tareaConHoraDesdeElAsistente() {
        val store = Store()
        store.addTask("Llamar", "2026-12-10", "18:00")
        store.addTask("Sin fecha", null, "09:00")
        assertEquals("18:00", store.data.value.tasks.first { it.title == "Llamar" }.time)
        assertNull(store.data.value.tasks.first { it.title == "Sin fecha" }.time)
    }

    // ---------- Datos antiguos y copia de Android ----------

    @Test fun datosAntiguosSeSiguenLeyendo() {
        val old = """{"version":1,"timers":[{"id":"t","label":"Pasta","totalSec":600}],"qr":[{"id":"q","text":"hola","origin":"leído","at":1}],
            "playlists":[{"id":"p","name":"L","channels":[{"name":"Uno","url":"https://tv.example/1.m3u8"}]}],"finderHistory":["a"]}"""
        val d = Json { ignoreUnknownKeys = true }.decodeFromString(AppData.serializer(), old)
        val t = d.timers.single()
        assertEquals(Triple("timer", Pomodoro.WORK, 1), Triple(t.kind, t.phase, t.round)); assertFalse(t.pomodoro)
        assertEquals("" to "", d.qr.single().label to d.qr.single().format)
        val c = d.playlists.single().channels.single()
        assertEquals(Triple("", -1L, ""), Triple(c.lastState, c.latencyMs, c.tvgId)); assertFalse(d.playlists.single().localNetwork)
        assertTrue(d.cleanHistory.isEmpty()); assertEquals("", d.ecbCache)
    }

    @Test fun copiaDeAndroidConNombreDeQrYPomodoro() {
        val tables = JsonArray(listOf(
            table("qr_history", listOf("id", "raw", "source", "format", "label", "favorite", "isDemo", "createdAt"),
                listOf(1, "8410000000000", "SCANNED", "EAN_13", "Leche", 1, 0, 5), listOf(2, "hola", "GENERATED", "QR", "", 0, 0, 6),
                listOf(3, "demo", "SCANNED", "QR", "", 0, 1, 7)),
            table("tool_timers", listOf("id", "label", "kind", "durationSec", "workMin", "breakMin", "longBreakMin", "rounds", "isDemo", "createdAt"),
                listOf(1, "Estudio", "POMODORO", 1500, 50, 10, 20, 3, 0, 1), listOf(2, "Pasta", "TIMER", 600, null, null, null, null, 0, 1)),
        ))
        val data = obj("tables" to tables).toString().encodeToByteArray()
        val manifest = obj("format" to 2, "app" to "AllThis", "appVersion" to "14.3.0").toString().encodeToByteArray()
        val d = AndroidImport.read(secureStream(zipOf(listOf("data.json" to data, "prefs.json" to "{}".encodeToByteArray(), "manifest.json" to manifest)), "k", 1000, 300), "k").data
        val leche = d.qr.single { it.text == "8410000000000" }
        assertEquals(Triple("Leche", "EAN_13", true), Triple(leche.label, leche.format, leche.favorite))
        assertEquals("creado" to "", d.qr.single { it.text == "hola" }.let { it.origin to it.format })
        assertEquals(2, d.qr.size) // la fila de ejemplo no se importa
        val pomo = d.timers.single { it.label == "Estudio" }
        assertTrue(pomo.pomodoro)
        assertEquals(listOf(50, 10, 20, 3), listOf(pomo.workMin, pomo.breakMin, pomo.longBreakMin, pomo.rounds))
        assertEquals(600, d.timers.single { it.label == "Pasta" }.totalSec)
    }

    // Ayudantes copiados de AndroidImportTest (formato `SecureStream` + `BackupEngine` de Android).
    private fun zipOf(entries: List<Pair<String, ByteArray>>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z -> for ((n, b) in entries) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
        return bos.toByteArray()
    }
    private fun js(v: Any?): JsonElement = when (v) { null -> JsonNull; is JsonElement -> v; is Number -> JsonPrimitive(v); is String -> JsonPrimitive(v); is Boolean -> JsonPrimitive(v); else -> error("$v") }
    private fun obj(vararg p: Pair<String, Any?>) = JsonObject(p.associate { it.first to js(it.second) })
    private fun table(name: String, cols: List<String>, vararg rows: List<Any?>) =
        obj("name" to name, "columns" to JsonArray(cols.map(::js)), "rows" to JsonArray(rows.map { JsonArray(it.map(::js)) }))
    private fun secureStream(plain: ByteArray, password: String, iterations: Int, chunk: Int): ByteArray {
        val rnd = SecureRandom()
        val salt = ByteArray(16).also(rnd::nextBytes); val prefix = ByteArray(8).also(rnd::nextBytes)
        val key = SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(password.toCharArray(), salt, iterations, 256)).encoded, "AES")
        val header = ByteBuffer.allocate(38).put("ALLTHIS1".toByteArray()).put(1).put(1).putInt(iterations).put(salt).put(prefix).array()
        val out = ByteArrayOutputStream().apply { write(header) }
        val parts = if (plain.isEmpty()) listOf(ByteArray(0)) else plain.toList().chunked(chunk).map { it.toByteArray() }
        parts.forEachIndexed { i, p ->
            val last = i == parts.lastIndex
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, ByteBuffer.allocate(12).put(prefix).putInt(i).array()))
            c.updateAAD(ByteBuffer.allocate(43).put(header).putInt(i).put(if (last) 1 else 0).array())
            val ct = c.doFinal(p)
            out.write(if (last) 1 else 0); out.write(ByteBuffer.allocate(4).putInt(ct.size).array()); out.write(ct)
        }
        return out.toByteArray()
    }
}
